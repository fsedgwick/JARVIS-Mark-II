package com.google.ai.edge.gallery.ui.common.asr

import android.os.SystemClock
import com.google.ai.edge.gallery.services.asr.AsrServiceError
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import com.google.ai.edge.gallery.ui.common.OnAppBackgroundedEffect
import com.google.ai.edge.gallery.ui.common.PermissionAccessKind
import com.google.ai.edge.gallery.ui.common.rememberPermissionAccessState
import com.google.ai.edge.gallery.ui.common.tts.TtsPlaybackController
import com.google.ai.edge.gallery.ui.common.tts.TtsPlaybackState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val jarvisWakeWord = Regex(
    "^\\s*hey[\\s,.-]+jarvis\\b[\\s,.:!?-]*",
    RegexOption.IGNORE_CASE
)

internal data class JarvisHeardQuestion(val activated: Boolean, val question: String)

internal fun resolveJarvisQuestion(transcript: String, activated: Boolean): JarvisHeardQuestion {
    val wakeWord = jarvisWakeWord.find(transcript)

    return when {

        wakeWord != null -> JarvisHeardQuestion(
            activated = true,
            question = transcript.substring(wakeWord.range.last + 1).trim()
        )

        activated -> JarvisHeardQuestion(activated = true, question = transcript)

        else -> JarvisHeardQuestion(activated = false, question = "")
    }
}

private val unfinished = Regex(
    """(?i)\b(the|a|an|of|for|in|and|or|between|with|versus|about|called|named|from|to|who won|can you|could you)[,.… ]*$"""
)

internal fun questionPauseMs(question: String): Long = when {
    question.isBlank() -> 3200L
    unfinished.containsMatchIn(question) -> 4200L
    else -> 2200L
}

private val stopPhrase = Regex(
    """\bjarvis[\s,.!?—:;-]+stop\b[\s,.!?—:;-]*""",
    RegexOption.IGNORE_CASE
)

// ASR updates are cumulative and can revise earlier words. Never forward an unanchored
// revision, since it may contain the assistant's own voice.
internal class JarvisInterruption {
    private var ignoredCommands = 0
    var interrupted = false
        private set

    fun accept(transcript: String, spoken: String, stop: () -> Unit): String {
        val command = stopPhrase.findAll(transcript).drop(ignoredCommands).firstOrNull() ?: return ""
        if (!interrupted) {
            if (stopPhrase.containsMatchIn(spoken)) {
                // The same echo remains in cumulative updates after playback advances.
                ignoredCommands++
                return ""
            }
            interrupted = true
            stop()
        }
        return transcript.substring(command.range.last + 1).trim()
    }
}

internal enum class MicRecovery { WAIT_FOR_PLAYBACK, RESTART, STOP }

internal fun micRecovery(error: Exception?, monitoring: Boolean, previousFailures: Int): MicRecovery =
    when {
        error is AsrServiceError.AudioPermissionDenied || error is SecurityException ||
            error is AsrServiceError.ModelNotDownloaded ||
            error is AsrServiceError.HardwareNotSupported -> MicRecovery.STOP
        monitoring -> MicRecovery.WAIT_FOR_PLAYBACK
        previousFailures >= 2 -> MicRecovery.STOP
        else -> MicRecovery.RESTART
    }

internal fun micErrorMessage(error: Exception?): String = when (error) {
    is AsrServiceError.AudioPermissionDenied, is SecurityException ->
        "Allow microphone access for JARVIS in Android settings."
    is AsrServiceError.ModelNotDownloaded ->
        "Download the selected speech recognition model or choose another recognizer."
    is AsrServiceError.HardwareNotSupported ->
        "Choose a speech recognizer supported by this device."
    is AsrServiceError.ServiceDisconnected ->
        "Speech service disconnected (11). Update Speech Recognition & Synthesis by Google and restart the tablet."
    is AsrServiceError.RecognizerBusy ->
        "Speech recognizer busy. Close other voice apps and try again."
    is AsrServiceError.NetworkError ->
        "Speech recognition needs a connection. Check Wi-Fi or select an offline recognizer."
    is AsrServiceError.AudioRecordingFailed ->
        "Recording failed. Check Android microphone access and close other recording apps."
    null -> "Timed out starting speech recognition."
    else -> "${error.javaClass.simpleName}: ${error.message.orEmpty()}"
}

@Composable
fun JarvisHandsFreeControls(
    viewModel: ChatAsrDictationViewModel,
    ttsController: TtsPlaybackController?,
    assistantBusy: () -> Boolean,
    stopResponse: () -> Unit,
    enableSpeech: () -> Unit,
    onQuestion: (String) -> Unit
): Boolean {

    val context = androidx.compose.ui.platform.LocalContext.current
    var enabled by remember { mutableStateOf(false) }
    var listenAfterTap by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val recognitionState by viewModel.uiState.collectAsState()
    var lastHeard by remember { mutableStateOf("") }

    val latestStop by rememberUpdatedState(stopResponse)
    val latestOnQuestion by rememberUpdatedState(onQuestion)
    val latestAssistantBusy by rememberUpdatedState(assistantBusy)

    val permission = rememberPermissionAccessState(
        PermissionAccessKind.MICROPHONE
    )

    val voiceBusy = if (ttsController != null) {
        val playback by ttsController.playbackState.collectAsState()

        playback == TtsPlaybackState.PLAYING ||
            playback == TtsPlaybackState.PAUSED
    } else {
        false
    }

    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        JarvisWakeService.setBackground(false)
    }

    DisposableEffect(viewModel) {
        onDispose { JarvisWakeService.stop() }
    }

    OnAppBackgroundedEffect {
        if (JarvisWakeService.running) {
            JarvisWakeService.setBackground(true)
        } else if (enabled) {
            JarvisWakeService.stop()
            enabled = false
            viewModel.cancel()
        }
    }

    LaunchedEffect(enabled, viewModel, ttsController) {

        if (!enabled) {
            listenAfterTap = false
            return@LaunchedEffect
        }

        fun isBusy(): Boolean {
            val playback = ttsController?.playbackState?.value

            return latestAssistantBusy() ||
                playback == TtsPlaybackState.PLAYING ||
                playback == TtsPlaybackState.PAUSED
        }

        var activated = false
        var ownsSession = false
        var basicSession = false
        var failedAttempts = 0
        var resetRecognizer = false

        try {

            delay(1000)

            while (isActive && enabled) {

                JarvisWakeService.showListening(false)
                if (viewModel.isDictatingOrPending) {
                    delay(250)
                    continue
                }

                if (ttsController?.playbackState?.value == TtsPlaybackState.PAUSED) {
                    delay(100)
                    continue
                }

                if (listenAfterTap) {
                    activated = true
                    listenAfterTap = false
                }

                if (resetRecognizer) {
                    status = "REINITIALISING MICROPHONE"
                    viewModel.resetHandsFreeRecognizer()
                    resetRecognizer = false
                    delay(400)
                    continue
                }

                val playing = ttsController?.playbackState?.value == TtsPlaybackState.PLAYING
                if (!playing && isBusy()) {
                    delay(100)
                    continue
                }

                val interruption = if (playing) JarvisInterruption() else null
                fun sessionAllowed(): Boolean =
                    if (interruption != null && !interruption.interrupted) {
                        ttsController?.playbackState?.value == TtsPlaybackState.PLAYING
                    } else {
                        !isBusy()
                    }

                status = if (activated) {
                    "LISTENING FOR YOUR QUESTION"
                } else {
                    "SAY HEY JARVIS"
                }

                // Already mid-conversation (the wake word isn't required for this utterance): give
                // up on a follow-up question sooner than a fresh "Say Hey Jarvis" listen, so staying
                // quiet after JARVIS answers drops back to requiring the wake word within a few
                // seconds instead of sitting in "listening" for the full question time limit.
                val isFollowUpListen = activated
                val maxRecordingMs = if (isFollowUpListen) 7000 else 20000

                var result: String? = null
                var failed = false
                var heardSpeech = false
                var previousTranscript = ""
                var recordingStarted = 0L

                val sessionStarted = SystemClock.elapsedRealtime()
                var lastActivity = sessionStarted

                ownsSession = true

                fun onEnded(transcript: String, error: Boolean) {
                    result = transcript
                    failed = error
                }

                if (interruption != null && ttsController != null) {
                    viewModel.startHandsFree(basicSession, { text ->
                        if (!enabled || !sessionAllowed()) {
                            ""
                        } else {
                            val spoken = ttsController.sentences.value
                                .getOrNull(ttsController.currentSentenceIndex.value)?.cleanSpokenText.orEmpty()
                            interruption.accept(text, spoken) {
                                ttsController.stop()
                                activated = true
                                status = "LISTENING FOR YOUR QUESTION"
                                recordingStarted = SystemClock.elapsedRealtime()
                                lastActivity = recordingStarted
                                heardSpeech = false
                            }
                        }
                    }, ::onEnded)
                } else {
                    viewModel.startHandsFree(basicSession, null, ::onEnded)
                }

                delay(100)

                while (
                    isActive &&
                    enabled &&
                    sessionAllowed() &&
                    viewModel.isDictatingOrPending &&
                    result == null
                ) {

                    val now = SystemClock.elapsedRealtime()
                    val state = viewModel.uiState.value

                    if (state.isDictating) {

                        // Playback can last longer than a normal question. Start the
                        // follow-up window only once the command has stopped the voice.
                        if (interruption != null && !interruption.interrupted) {
                            delay(100)
                            continue
                        }

                        if (recordingStarted == 0L) {
                            recordingStarted = now
                            lastActivity = now
                        }

                        if (
                            state.audioLevel > 0.12f ||
                            state.transcript != previousTranscript
                        ) {
                            heardSpeech = true
                            lastActivity = now
                        }

                        previousTranscript = state.transcript
                        if (JarvisWakeService.running) {
                            JarvisWakeService.showListening(
                                activated || jarvisWakeWord.containsMatchIn(state.transcript)
                            )
                        }

                        // While only the wake word has been heard so far (no question text yet),
                        // a slow ASR engine's catch-up lag can easily look like silence right after
                        // "Hey Jarvis" and cut the recording off before the question is captured.
                        // Give that case a longer grace period than a genuine end-of-question pause.
                        val questionSoFar = resolveJarvisQuestion(state.transcript, activated).question
                        val silenceThresholdMs = questionPauseMs(questionSoFar)

                        val silenceDetected =
                            heardSpeech && now - lastActivity >= silenceThresholdMs

                        val timeLimit =
                            now - recordingStarted >= when {
                                questionSoFar.isNotBlank() -> 30000
                                interruption != null -> 7000
                                else -> maxRecordingMs
                            }

                        if (silenceDetected || timeLimit) {

                            viewModel.finishAndSend { transcript ->
                                result = transcript
                            }

                            var waited = 0

                            while (
                                isActive &&
                                enabled &&
                                sessionAllowed() &&
                                viewModel.isDictatingOrPending &&
                                result == null &&
                                waited < 6000
                            ) {
                                delay(100)
                                waited += 100
                            }

                            break
                        }

                    } else if (now - sessionStarted >= 20000) {
                        failed = true
                        break
                    }

                    delay(100)
                }

                if (viewModel.isDictatingOrPending) {
                    viewModel.cancel()
                }

                JarvisWakeService.showListening(false)
                ownsSession = false

                if (!enabled) break
                if (interruption != null && !interruption.interrupted && !failed) {
                    // Discard all speaker audio, allowing the speaker to drain at natural end.
                    delay(if (sessionAllowed() || listenAfterTap) 100 else 1000)
                    continue
                }
                if (isBusy() && !failed) {
                    continue
                }

                if (failed) {
                    val error = viewModel.lastDictationError
                    // Keep the simpler request for the rest of this hands-free activation.
                    if (error is AsrServiceError.ServiceDisconnected) basicSession = true
                    val monitoring = interruption != null && !interruption.interrupted
                    when (micRecovery(error, monitoring, failedAttempts)) {
                        MicRecovery.WAIT_FOR_PLAYBACK -> {
                            // Some devices cannot record while the speaker is active.
                            // Keep hands-free enabled and resume once this reply has drained.
                            status = "LISTENING AFTER REPLY"
                            while (isActive && enabled && isBusy()) delay(100)
                            if (!enabled) break
                            delay(1000)
                        }
                        MicRecovery.RESTART -> {
                            failedAttempts++
                            status = "RESTARTING MICROPHONE"
                            delay(1500)
                        }
                        MicRecovery.STOP -> {
                            status = "MICROPHONE ERROR: " + micErrorMessage(error)
                            enabled = false
                            break
                        }
                    }
                    resetRecognizer = true
                    continue
                }

                failedAttempts = 0

                val transcript = result.orEmpty().trim()
                // Some engines end the utterance immediately after the command.
                if (interruption?.interrupted == true && transcript.isBlank() &&
                    SystemClock.elapsedRealtime() - recordingStarted < 7000
                ) continue

                lastHeard = transcript.ifBlank { "(No speech recognised)" }

                val resolved = resolveJarvisQuestion(transcript, activated)
                activated = resolved.activated
                val question = resolved.question

                if (activated && question.isNotBlank()) {

                    // Stay activated for a fluent conversation: the next utterance is heard as a
                    // follow-up question without needing to repeat "Hey Jarvis", within the shorter
                    // follow-up listening window above. Staying quiet there naturally falls back to
                    // requiring the wake word again.
                    status = "PROCESSING"

                    resetRecognizer = true
                    latestOnQuestion(question)

                    for (tick in 1..15) {
                        if (ttsController?.playbackState?.value == TtsPlaybackState.PLAYING) break
                        delay(100)
                    }
                    continue

                } else if (activated && transcript.isBlank()) {
                    activated = false
                }

                delay(400)
            }

        } finally {
            JarvisWakeService.stop()
            if (ownsSession) {
                viewModel.cancel()
            }
        }
    }

    Column {
        Row {
            TextButton(
                onClick = {
                    if (enabled) {
                        enabled = false
                        context.disableBackgroundVoice()
                        viewModel.cancel()
                        status = ""
                    } else {
                        permission.requestOrRun {
                            enabled = true
                            status = "SAY HEY JARVIS"
                        }
                    }
                }
            ) {
                Text(
                    if (enabled) {
                        "HANDS-FREE: ON"
                    } else {
                        "HANDS-FREE: OFF"
                    }
                )
            }

            if (enabled && voiceBusy && ttsController != null) {
                TextButton(onClick = {
                    listenAfterTap = true
                    ttsController.dismiss()
                }) { Text("STOP & LISTEN") }
            }
        }

        BackgroundVoiceControl(ready = !assistantBusy(), enableSpeech = enableSpeech) {
            enabled = true
            status = "SAY HEY JARVIS"
            JarvisWakeService.start(context.applicationContext) {
                enabled = false
                viewModel.cancel()
                latestStop()
                ttsController?.stop()
                if (!status.startsWith("MICROPHONE ERROR")) {
                    status = "Background voice stopped. Check microphone and notification access if unexpected."
                }
            }
        }
        if (enabled) {
            Text(
                when {
                    voiceBusy && recognitionState.isDictating -> "SAY “JARVIS STOP” TO INTERRUPT"
                    voiceBusy && status == "LISTENING AFTER REPLY" -> status
                    voiceBusy -> "JARVIS SPEAKING"
                    assistantBusy() -> "PROCESSING"
                    else -> status
                }
            )
        } else if (status.isNotBlank()) {
            Text(status)
        }
    }

     if (enabled) {
        Text("Recording: ${recognitionState.isDictating}")
        Text("Live: ${recognitionState.transcript}")
        Text("Last heard: $lastHeard")
    }

    return enabled
}
