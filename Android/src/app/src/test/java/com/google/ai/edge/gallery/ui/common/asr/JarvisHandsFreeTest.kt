package com.google.ai.edge.gallery.ui.common.asr

import com.google.ai.edge.gallery.services.asr.AsrServiceError
import com.google.ai.edge.gallery.services.asr.AsrRecordingOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHandsFreeTest {

    @Test
    fun `activates and strips wake word from the start of the transcript`() {
        val result = resolveJarvisQuestion("Hey Jarvis what's the weather", activated = false)

        assertTrue(result.activated)
        assertEquals("what's the weather", result.question)
    }

    @Test
    fun `wake word is case insensitive and tolerates punctuation between words`() {
        val result = resolveJarvisQuestion("hey, jarvis, what time is it", activated = false)

        assertTrue(result.activated)
        assertEquals("what time is it", result.question)
    }

    @Test
    fun `wake word alone with no question leaves an empty question`() {
        val result = resolveJarvisQuestion("HEY JARVIS", activated = false)

        assertTrue(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `transcript without the wake word does not activate`() {
        val result = resolveJarvisQuestion("just some random speech", activated = false)

        assertFalse(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `wake word must appear at the start, not mid sentence`() {
        val result = resolveJarvisQuestion("not hey jarvis at start", activated = false)

        assertFalse(result.activated)
        assertEquals("", result.question)
    }

    @Test
    fun `jarvis must be a whole word, not a prefix of a longer word`() {
        val result = resolveJarvisQuestion("hey jarvisophone", activated = false)

        assertFalse(result.activated)
    }

    @Test
    fun `once activated the next transcript is treated as the question without needing the wake word`() {
        val result = resolveJarvisQuestion("what's the weather", activated = true)

        assertTrue(result.activated)
        assertEquals("what's the weather", result.question)
    }

    @Test
    fun `a fresh wake word while already activated still re-strips the prefix`() {
        val result = resolveJarvisQuestion("hey jarvis turn on the lights", activated = true)

        assertTrue(result.activated)
        assertEquals("turn on the lights", result.question)
    }

    @Test
    fun interruptsOnceAndKeepsOnlyTheFollowUp() {
        val listener = JarvisInterruption()
        var stops = 0
        fun hear(text: String) = listener.accept(text, "") { stops++ }
        assertEquals("", hear("speaker echo hey Jarvis"))
        assertEquals(0, stops)
        assertEquals("", hear("speaker echo hey Jarvis, STOP!"))
        assertEquals(1, stops)
        assertEquals("What time is it?", hear("echo Jarvis stop. What time is it?"))
        assertEquals("", hear("unanchored revision"))
        assertEquals(1, stops)
    }

    @Test
    fun ignoresOrdinarySpeechAndTheAssistantExplainingTheCommand() {
        for (text in listOf("stop", "Jarvis", "Jarvis stopped", "notjarvis stop", "Hey Jarvis")) {
            assertEquals("", JarvisInterruption().accept(text, "") { error("unexpected stop") })
        }
        val listener = JarvisInterruption()
        assertEquals("", listener.accept("Jarvis stop", "Say Jarvis, stop!") { error("echo") })
        assertEquals("", listener.accept("Jarvis stop next sentence", "") { error("stale echo") })
        assertFalse(listener.interrupted)
        assertEquals("tell me", listener.accept("Jarvis stop next sentence Jarvis stop tell me", "") {})
        assertTrue(listener.interrupted)
    }

    @Test
    fun playbackFailureDoesNotExhaustOrdinaryListeningRetries() {
        val busy = AsrServiceError.RecognizerBusy()
        assertEquals(MicRecovery.WAIT_FOR_PLAYBACK, micRecovery(busy, true, 2))
        assertEquals(MicRecovery.WAIT_FOR_PLAYBACK, micRecovery(null, true, 0))
        assertEquals(MicRecovery.RESTART, micRecovery(busy, false, 0))
        assertEquals(MicRecovery.RESTART, micRecovery(null, false, 1))
        assertEquals(MicRecovery.STOP, micRecovery(busy, false, 2))
    }

    @Test
    fun androidDisconnectRetriesBeforeShowingServiceGuidance() {
        val disconnected = AsrServiceError.ServiceDisconnected()
        assertEquals(MicRecovery.RESTART, micRecovery(disconnected, false, 0))
        assertEquals(MicRecovery.STOP, micRecovery(disconnected, false, 2))
        assertTrue(micErrorMessage(disconnected).contains("Google"))
    }

    @Test
    fun configurationErrorsGiveGuidanceWithoutRetries() {
        for (error in listOf(AsrServiceError.AudioPermissionDenied(), SecurityException(),
            AsrServiceError.ModelNotDownloaded(), AsrServiceError.HardwareNotSupported())) {
            assertEquals(MicRecovery.STOP, micRecovery(error, false, 0))
            assertEquals(MicRecovery.STOP, micRecovery(error, true, 0))
            assertTrue(micErrorMessage(error).isNotBlank())
        }
    }

    @Test
    fun playbackAutomaticallyRequestsLiveAudioEvenAfterErrorEleven() {
        val options = AsrRecordingOptions(showInterimResults = false)
        for (basic in listOf(true, false)) {
            val monitor = options.forHandsFree(basic, monitoring = true)
            assertTrue(monitor.playbackMonitor)
            assertTrue(monitor.showInterimResults)
            assertFalse(monitor.basicMicrophoneSession)
        }
    }

    @Test
    fun normalListeningKeepsMicrophoneRecoveryAndUserSettings() {
        val options = AsrRecordingOptions(showInterimResults = false)
        val listening = options.forHandsFree(basic = true, monitoring = false)
        assertFalse(listening.playbackMonitor)
        assertFalse(listening.showInterimResults)
        assertTrue(listening.basicMicrophoneSession)
    }

    @Test
    fun waitsLongerWhenTheSpeakerPausesMidQuestion() {
        assertEquals(4200L, questionPauseMs("Who won the"))
        assertEquals(4200L, questionPauseMs("What is the difference between..."))
        assertEquals(2200L, questionPauseMs("Who won the World Cup in 1998?"))
        assertEquals(3200L, questionPauseMs(""))
    }

    @Test
    fun floatingLogoRequiresAnActiveBackgroundConversationAndPermission() {
        for (mask in 0..15) {
            assertEquals(mask == 15, shouldShowWakeLogo(
                active = mask and 1 != 0, background = mask and 2 != 0,
                listening = mask and 4 != 0, allowed = mask and 8 != 0,
            ))
        }
    }

    @Test
    fun backgroundWakePhraseAcceptsTheQuestionInTheSameUtterance() {
        assertEquals("what is the time?", resolveJarvisQuestion("Hey Jarvis, what is the time?", false).question)
        assertFalse(resolveJarvisQuestion("We said hey Jarvis earlier", false).activated)
    }

    @Test
    fun backgroundVoiceNeedsConsentAndAReadyVisibleChat() {
        assertEquals(WakeSetup.ASK, wakeSetup(null, true, true, true))
        assertEquals(WakeSetup.NONE, wakeSetup(false, true, true, true))
        assertEquals(WakeSetup.ASK, wakeSetup(true, true, true, false))
        assertEquals(WakeSetup.NONE, wakeSetup(true, false, true, true))
        assertEquals(WakeSetup.NONE, wakeSetup(true, true, false, true))
        assertEquals(WakeSetup.START, wakeSetup(true, true, true, true))
    }
}
