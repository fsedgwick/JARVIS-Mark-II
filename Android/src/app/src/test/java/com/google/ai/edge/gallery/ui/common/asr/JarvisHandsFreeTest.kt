package com.google.ai.edge.gallery.ui.common.asr

import com.google.ai.edge.gallery.services.asr.AsrServiceError
import com.google.ai.edge.gallery.services.asr.AsrRecordingOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisHandsFreeTest {
    @Test
    fun quietFollowUpExpiresWithoutSendingButWakeAndSpokenQuestionsStayOpen() {
        val activity = QuestionActivity()
        activity.update(1000, "", 0.16f)
        assertFalse(activity.idleAfterReply(2499, 1000, true))
        assertTrue(activity.idleAfterReply(2500, 1000, true))
        val delayed = QuestionActivity()
        delayed.update(2499, "", 0.6f)
        assertFalse(delayed.idleAfterReply(2500, 1000, true))
        assertFalse(delayed.finished(2500, 1000, true))
        assertFalse(activity.idleAfterReply(2500, 1000, false))
        activity.update(2499, "what", 0.4f)
        assertFalse(activity.idleAfterReply(2500, 1000, true))
        assertFalse(activity.finished(2500, 1000, true))
    }

    @Test
    fun turnOffRequiresAnAddressedStandaloneCommand() {
        assertTrue(isTurnOffCommand("Jarvis turn off"))
        assertTrue(isTurnOffCommand("Hey, JARVIS, turn off!"))
        assertFalse(isTurnOffCommand("Jarvis turn off the light"))
        assertFalse(isTurnOffCommand("turn off"))
        assertFalse(isTurnOffCommand("Jarvis stop"))
        assertFalse(isTurnOffCommand("Jarvis turn off", "Say Jarvis, turn off."))
    }

    @Test
    fun firstLaunchConsentGoesStraightToAndroidPermissionsOnlyWhenReady() {
        assertEquals(WakeSetup.REQUEST, wakeSetup(true, true, true, false, initial = true))
        assertEquals(WakeSetup.NONE, wakeSetup(false, true, true, true, initial = true))
        assertEquals(WakeSetup.NONE, wakeSetup(true, true, false, false, initial = true))
    }


    @Test
    fun `preview shows live words then latest exchange while expansion keeps earlier turns`() {
        val first = listOf(BubbleLine(true, "One?"), BubbleLine(false, "First"))
        val question = BubbleLine(true, "Two?")
        val latest = listOf(question, BubbleLine(false, "Second"))
        assertEquals(listOf(question), bubbleLines(first, "Two?", false))
        assertEquals(first + question, bubbleLines(first, "Two?", true))
        assertEquals(latest, bubbleLines(first + latest, "", false))
        assertEquals(first + latest, bubbleLines(first + latest + BubbleLine(false, " "), "", true))
    }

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
    fun firstQuestionsAndFollowUpsOnlyFinishAfter1500msOfSilence() {
        for (followUp in listOf(false, true)) {
            for (elapsed in listOf(2000L, 30000L, 600000L, 7200000L)) {
                assertFalse(shouldFinishListen(true, 0, elapsed, followUp))
                assertFalse(shouldFinishListen(true, 1499, elapsed, followUp))
                assertTrue(shouldFinishListen(true, 1500, elapsed, followUp))
            }
        }
    }

    @Test
    fun idleWindowsDoNotCutOffSpeechOrSubmitAnEmptyWakePhrase() {
        assertFalse(shouldFinishListen(false, 1500, 1500, true))
        assertTrue(shouldFinishListen(false, 7000, 7000, true))
        assertTrue(shouldFinishListen(false, 20000, 20000, false))
        assertEquals(JarvisHeardQuestion(true, ""), resolveJarvisQuestion("Hey Jarvis", false))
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

    @Test
    fun steadyMicrophoneNoiseCannotHoldACompleteQuestionOpen() {
        val activity = QuestionActivity()
        val text = "Hey Jarvis what time is it"
        for (now in 0L..1500L step 100L) {
            activity.update(now, if (now == 0L) text else "$text?", 0.17f)
            assertEquals(now == 1500L, activity.finished(now, 0L, false))
        }
        assertEquals("what time is it", resolveJarvisQuestion(text, false).question)
    }

    @Test
    fun newWordsExtendTheWindowForLongQuestions() {
        val activity = QuestionActivity()
        for (now in 0L..60000L step 1000L) {
            activity.update(now, "question part $now", 0f)
            assertFalse(activity.finished(now, 0L, true))
        }
        assertFalse(activity.finished(61499L, 0L, true))
        assertTrue(activity.finished(61500L, 0L, true))
    }

    @Test
    fun noiseAloneCannotKeepFollowUpOpen() {
        val activity = QuestionActivity()
        for (now in 0L..7000L step 100L) {
            activity.update(now, "", 0.6f)
            assertEquals(now == 7000L, activity.finished(now, 0L, true))
        }
    }
}
