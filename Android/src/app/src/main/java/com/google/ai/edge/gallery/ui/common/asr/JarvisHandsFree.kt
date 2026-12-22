package com.google.ai.edge.gallery.ui.common.asr

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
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

@Composable
fun JarvisHandsFreeControls(
    viewModel: ChatAsrDictationViewModel,
    ttsController: TtsPlaybackController?,
    assistantBusy: Boolean,
    onQuestion: (String) -> Unit
): Boolean {

    var enabled by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val recognitionState by viewModel.uiState.collectAsState()
var lastHeard by remember { mutableStateOf("") }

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

    OnAppBackgroundedEffect {
        if (enabled) {
            enabled = false
            viewModel.cancel()
        }
    }

    LaunchedEffect(enabled, viewModel, ttsController) {

        if (!enabled) {
            return@LaunchedEffect
        }

        fun isBusy(): Boolean {
            val playback = ttsController?.playbackState?.value

            return latestAssistantBusy ||
                playback == TtsPlaybackState.PLAYING ||
                playback == TtsPlaybackState.PAUSED
        }

        var activated = false
        var ownsSession = false
        var failedAttempts = 0
        var resetRecognizer = false

        try {

            delay(1000)

            while (isActive && enabled) {

                if (isBusy()) {

                    // Don't clear conversation state here: becoming busy right after we triggered a
                    // question is the normal flow (JARVIS is now answering it), and we want to keep
                    // listening for a follow-up without the wake word once it's done. If there's no
                    // follow-up, the shorter follow-up listening window above naturally falls back to
                    // requiring "Hey Jarvis" again.

                    if (ownsSession) {
                        viewModel.cancel()
                        ownsSession = false
                    }

                    while (
                        isActive &&
                        enabled &&
                        isBusy()
                    ) {
                        delay(200)
                    }

                    delay(1000)
                    continue
                }

                if (viewModel.isDictatingOrPending) {
                    delay(250)
                    continue
                }

                if (resetRecognizer) {
    status = "REINITIALISING MICROPHONE"

    viewModel.resetHandsFreeRecognizer()

    resetRecognizer = false

    delay(400)
    continue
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

                viewModel.start { transcript, error ->
                    result = transcript
                    failed = error
                }

                delay(100)

                while (
                    isActive &&
                    enabled &&
                    !isBusy() &&
                    viewModel.isDictatingOrPending &&
                    result == null
                ) {

                    val now = SystemClock.elapsedRealtime()
                    val state = viewModel.uiState.value

                    if (state.isDictating) {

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

                        // While only the wake word has been heard so far (no question text yet),
                        // a slow ASR engine's catch-up lag can easily look like silence right after
                        // "Hey Jarvis" and cut the recording off before the question is captured.
                        // Give that case a longer grace period than a genuine end-of-question pause.
                        val hasQuestionSoFar =
                            resolveJarvisQuestion(state.transcript, activated).question.isNotBlank()

                        val silenceThresholdMs = if (hasQuestionSoFar) 1600 else 3200

                        val silenceDetected =
                            heardSpeech && now - lastActivity >= silenceThresholdMs

                        val timeLimit =
                            now - recordingStarted >= maxRecordingMs

                        if (silenceDetected || timeLimit) {

                            viewModel.finishAndSend { transcript ->
                                result = transcript
                            }

                            var waited = 0

                            while (
                                isActive &&
                                enabled &&
                                !isBusy() &&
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

                ownsSession = false

                if (!enabled || isBusy()) {
                    activated = false
                    continue
                }

                if (failed) {

                    failedAttempts++

                    if (failedAttempts >= 3) {
                       status = "MICROPHONE ERROR: " +
    (viewModel.lastDictationError
        ?: "Timed out waiting for speech recognition")
                        enabled = false
                        break
                    }

                    status = "RESTARTING MICROPHONE"
                    delay(1500)
                    continue
                }

                failedAttempts = 0

                val transcript = result.orEmpty().trim()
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

                    delay(1500)

                } else if (activated && transcript.isBlank()) {
                    activated = false
                }

                delay(400)
            }

        } finally {
            if (ownsSession) {
                viewModel.cancel()
            }
        }
    }

    Column {

        TextButton(
            onClick = {
                if (enabled) {
                    enabled = false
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

        if (enabled) {
            Text(
                when {
                    voiceBusy -> "JARVIS SPEAKING"
                    assistantBusy -> "PROCESSING"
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
