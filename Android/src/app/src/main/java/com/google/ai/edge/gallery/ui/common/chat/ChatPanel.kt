/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.common.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.google.ai.edge.gallery.ui.tablet.controlTablet
import com.google.ai.edge.gallery.ui.tablet.tabletCommand
import com.google.ai.edge.gallery.ui.tablet.documentRequest
import com.google.ai.edge.gallery.ui.tablet.createDocument
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.google.ai.edge.gallery.ui.home.LocalLauncher
import com.google.ai.edge.gallery.ui.home.Page
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.proto.Skill
import com.google.ai.edge.gallery.ui.common.AudioAnimation
import com.google.ai.edge.gallery.ui.common.ErrorDialog
import com.google.ai.edge.gallery.ui.common.FloatingBanner
import com.google.ai.edge.gallery.ui.common.ScrollToBottomButton
import com.google.ai.edge.gallery.ui.common.asr.rememberChatAsrDictationViewModel
import com.google.ai.edge.gallery.ui.common.tts.ChatTtsControlBanner
import com.google.ai.edge.gallery.ui.common.tts.TtsChatEffects
import com.google.ai.edge.gallery.ui.common.asr.BubbleLine
import com.google.ai.edge.gallery.ui.common.asr.JarvisWakeService
import com.google.ai.edge.gallery.ui.common.tts.TtsPlaybackController
import com.google.ai.edge.gallery.ui.common.tts.TtsSpeakerButton
import com.google.ai.edge.gallery.ui.common.tts.rememberChatTtsScrollState
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.modelmanager.setAutoPlayTts
import com.google.ai.edge.gallery.ui.modelmanager.isTaskEligibleForAudioConfigOnboarding
import com.google.ai.edge.gallery.ui.modelmanager.refreshAudioConfigOnboardingState
import com.google.ai.edge.gallery.ui.theme.customColors
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val TAG = "AGChatPanel"
private const val SCROLL_ANIMATION_DURATION_MS = 300
private const val TEST_CHAT_LIMITED_NOTE_PROMO_ID =
    "test_chat_limited_functionality_note"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatPanel(
    modelManagerViewModel: ModelManagerViewModel,
    task: Task,
    selectedModel: Model,
    viewModel: ChatViewModel,
    innerPadding: PaddingValues,
    modifier: Modifier = Modifier,
    skillCount: Int = 0,
    mcpCount: Int = 0,
    onSendMessage: (Model, List<ChatMessage>) -> Unit,
    onRunAgainClicked: (Model, ChatMessage) -> Unit,
    onBenchmarkClicked: (Model, ChatMessage, warmUpIterations: Int, benchmarkIterations: Int) -> Unit,
    navigateUp: () -> Unit,
    onStreamImageMessage: (Model, ChatMessageImage) -> Unit = { _, _ -> },
    onStreamEnd: (Int) -> Unit = {},
    onStopButtonClicked: () -> Unit = {},
    onSkillClicked: () -> Unit = {},
    onMcpClicked: () -> Unit = {},
    onImageSelected: (bitmaps: List<Bitmap>, selectedBitmapIndex: Int) -> Unit = { _, _ -> },
    onFileSelected: (ChatMessageFile) -> Unit = {},
    showStopButtonInInputWhenInProgress: Boolean = false,
    showImagePicker: Boolean = false,
    showAudioPicker: Boolean = false,
    showTextFilePicker: Boolean = false,
    emptyStateComposable: @Composable (Model) -> Unit = {},
    onNewChatClicked: () -> Unit = {},
    ttsController: TtsPlaybackController? = null,
    availableSkills: List<Skill> = emptyList(),
) {
    val uiState by viewModel.uiState.collectAsState()

    val isJarvisChat = task.id == BuiltInTaskId.LLM_CHAT
    val workshop = if (isJarvisChat) com.google.ai.edge.gallery.ui.workshop.rememberWorkshop() else null

    val launcher=LocalLauncher.current
    val cover=launcher!=null && launcher.page!=Page.DETAILS
    if (workshop != null) {
        LaunchedEffect(launcher?.page) {
            if(launcher?.page==Page.WORKSHOP) {
                workshop.visible=true
                launcher.open(Page.HOME)
            }
        }
        androidx.compose.runtime.SideEffect {
            workshop.history = {
                com.google.ai.edge.gallery.ui.workshop.draftHistory(
                    viewModel.uiState.value.messagesByModel[selectedModel.name].orEmpty()
                )
            }
            workshop.answer = { prompt ->
                com.google.ai.edge.gallery.ui.workshop.workshopInference(selectedModel,prompt)
            }
            workshop.plan = { history ->
                com.google.ai.edge.gallery.ui.workshop.planDraft(selectedModel,history)
            }
            workshop.speak = { text ->
                if (ttsController?.isAvailable == true && modelManagerViewModel.ttsSettingsUiState.value.autoPlayTts) {
                    val id = "bench-" + java.util.UUID.randomUUID()
                    ttsController.streamAutoPlay(id, text, isDone = true)
                    ttsController.activeMessageId.value == id
                } else false
            }
        }
    }
    val messages =
        uiState.messagesByModel[selectedModel.name] ?: listOf()

    val modelInitStatus by
        selectedModel.initStatusFlow.collectAsState()

    val isLiveMetricsFlagEnabled = false
    val isTextFileInputEnabled = false

    val isLiveMetricsSupported =
        isLiveMetricsFlagEnabled && !selectedModel.isAiCore

    val hasLiveMetrics by
        remember(viewModel, selectedModel.name, isLiveMetricsSupported) {
            if (isLiveMetricsSupported) {
                viewModel.liveMetrics
                    .map { metrics ->
                        metrics != null &&
                            (metrics.metadata.modelName.isEmpty() ||
                                metrics.metadata.modelName == selectedModel.name)
                    }
                    .distinctUntilChanged()
            } else {
                flowOf(false)
            }
        }.collectAsStateWithLifecycle(initialValue = false)

    val showLiveMetrics = uiState.showLiveMetrics

    val isLiveMetricsToggleEnabled =
        hasLiveMetrics &&
            modelInitStatus is Model.InitializationStatus.Initialized &&
            !uiState.isResettingSession &&
            !uiState.inProgress

    val audioConfigOnboardingDismissedInSession by
        modelManagerViewModel
            .audioConfigOnboardingDismissedInSession
            .collectAsStateWithLifecycle()

    val audioConfigOnboardingPromoViewed by
        modelManagerViewModel
            .audioConfigOnboardingPromoViewed
            .collectAsStateWithLifecycle()

    if (isLiveMetricsFlagEnabled) {
        LaunchedEffect(viewModel, task.id, selectedModel) {
            viewModel.loadLiveMetricsVisibility(task.id)
            viewModel.observeLiveMetrics(selectedModel)
        }

        LaunchedEffect(
            isLiveMetricsToggleEnabled,
            task.id,
            audioConfigOnboardingDismissedInSession,
            audioConfigOnboardingPromoViewed,
        ) {
            if (isLiveMetricsToggleEnabled) {
                if (
                    !audioConfigOnboardingDismissedInSession &&
                    modelManagerViewModel.isTaskEligibleForAudioConfigOnboarding(task)
                ) {
                    val promoViewed =
                        audioConfigOnboardingPromoViewed
                            ?: modelManagerViewModel.refreshAudioConfigOnboardingState()

                    if (!promoViewed) {
                        return@LaunchedEffect
                    }
                }

                viewModel.maybeShowLiveMetricsPrompt(task.id)
            }
        }
    }

    val scope = rememberCoroutineScope()
    val writingDocument = remember { mutableStateOf(false) }

    val snackbarHostState = remember {
        SnackbarHostState()
    }

    val context = LocalContext.current

    val clipboard = remember(context) {
        context.getSystemService(
            Context.CLIPBOARD_SERVICE
        ) as ClipboardManager
    }

    val copyToClipboard: (String) -> Unit =
        remember(clipboard) {
            { text ->
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("message", text)
                )
            }
        }

    val imageCountToLastConfigChange =
        remember(messages) {
            var imageCount = 0

            for (message in messages.reversed()) {
                if (message is ChatMessageConfigValuesChange) {
                    break
                }

                if (message is ChatMessageImage) {
                    imageCount += message.bitmaps.size
                }
            }

            imageCount
        }

    val audioClipMesssageCountToLastconfigChange =
        remember(messages) {
            var audioClipMessageCount = 0

            for (message in messages.reversed()) {
                if (message is ChatMessageConfigValuesChange) {
                    break
                }

                if (message is ChatMessageAudioClip) {
                    audioClipMessageCount++
                }
            }

            audioClipMessageCount
        }

    var curMessage by remember {
        mutableStateOf("")
    }

    val focusManager = LocalFocusManager.current
    val listState = rememberScrollState()
    val density = LocalDensity.current

    var showBenchmarkConfigsDialog by remember {
        mutableStateOf(false)
    }

    val benchmarkMessage: MutableState<ChatMessage?> =
        remember {
            mutableStateOf(null)
        }

    var showErrorDialog by remember {
        mutableStateOf(false)
    }

    var customErrorMessage by remember {
        mutableStateOf<String?>(null)
    }

    var showFeedbackDialog by remember {
        mutableStateOf(false)
    }

    var isPositiveFeedback by remember {
        mutableStateOf(true)
    }

    var feedbackMessageIndex by remember {
        mutableIntStateOf(-1)
    }

    var showAudioRecorder by remember {
        mutableStateOf(false)
    }

    var curAmplitude by remember {
        mutableIntStateOf(0)
    }

    var pickedImagesCount by remember {
        mutableIntStateOf(0)
    }

    var pickedAudioClipsCount by remember {
        mutableIntStateOf(0)
    }

    var showImageLimitBanner by remember {
        mutableStateOf(false)
    }

    var showTestChatLimitedBanner by remember(task.id) {
        mutableStateOf(
            task.id == BuiltInTaskId.LLM_TEST &&
                !modelManagerViewModel.dataStoreRepository.hasViewedPromo(
                    TEST_CHAT_LIMITED_NOTE_PROMO_ID
                )
        )
    }

    val itemHeights = remember {
        mutableStateMapOf<Int, Int>()
    }

    val currentMessages by rememberUpdatedState(messages)

    var viewportHeightPx by remember {
        mutableIntStateOf(0)
    }

    val lastAgentMessage =
        (currentMessages.lastOrNull() as? ChatMessageText)
            ?.takeIf { it.side == ChatSide.AGENT }

    if (ttsController != null) {
        TtsChatEffects(
            controller = ttsController,
            modelManagerViewModel = modelManagerViewModel,
            selectedModelName = selectedModel.name,
            isResettingSession = uiState.isResettingSession,
            isStreaming = uiState.inProgress,
            lastAgentMessageId = lastAgentMessage?.id,
            lastAgentMessageContent = lastAgentMessage?.content,
            chat = if (isJarvisChat) {
                viewModel as? com.google.ai.edge.gallery.ui.llmchat.LlmChatViewModelBase
            } else null,
            capabilityName = task.id,
        )
    }

    val ttsScrollState =
        rememberChatTtsScrollState(
            ttsController = ttsController,
            listState = listState,
            viewportHeightPx = viewportHeightPx,
        )

    val ttsViewportPositionModifier =
        ttsScrollState.viewportPositionModifier

    val ttsUserScrollConnection =
        ttsScrollState.userScrollConnection

    var isAtBottom by remember {
        mutableStateOf(true)
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            !listState.canScrollForward
        }.collectLatest { rawAtBottom ->
            if (!rawAtBottom) {
                delay(500)
            }

            isAtBottom = rawAtBottom
        }
    }

    val lastUserMessageIndex by
        remember(currentMessages) {
            derivedStateOf {
                currentMessages.indexOfLast {
                    it is ChatMessageText &&
                        it.side == ChatSide.USER
                }
            }
        }

    val dynamicBottomPadding by remember {
        derivedStateOf {
            if (
                lastUserMessageIndex == -1 ||
                viewportHeightPx == 0
            ) {
                return@derivedStateOf 0.dp
            }

            var bottomContentHeight = 0
            var startIndex = lastUserMessageIndex

            if (startIndex > 0) {
                val prevMessage =
                    currentMessages.getOrNull(startIndex - 1)

                if (
                    prevMessage != null &&
                    (prevMessage is ChatMessageImage ||
                        prevMessage is ChatMessageAudioClip)
                ) {
                    startIndex -= 1
                }
            }

            for (i in startIndex until currentMessages.size) {
                bottomContentHeight += itemHeights[i] ?: 0
            }

            val paddingPx =
                maxOf(0, viewportHeightPx - bottomContentHeight)

            with(density) {
                paddingPx.toDp()
            }
        }
    }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (available.y > 0) {
                    focusManager.clearFocus()
                }

                return Offset.Zero
            }
        }
    }

    LaunchedEffect(showImageLimitBanner) {
        if (showImageLimitBanner) {
            delay(3000)
            showImageLimitBanner = false
        }
    }

    LaunchedEffect(modelInitStatus) {
        showErrorDialog =
            modelInitStatus is Model.InitializationStatus.Failed
    }

    LaunchedEffect(lastUserMessageIndex) {
        if (lastUserMessageIndex != -1) {
            val unused = awaitFrame()

            scrollToBottom(
                listState = listState,
                animate = true,
                animationDurationMs = SCROLL_ANIMATION_DURATION_MS * 2,
            )
        }
    }

    val dismissPromptModifier =
        if (
            uiState.showLiveMetricsPrompt &&
            isLiveMetricsToggleEnabled
        ) {
            Modifier.pointerInput(viewModel) {
                awaitEachGesture {
                    awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Final
                    )

                    do {
                        val event =
                            awaitPointerEvent(PointerEventPass.Final)
                    } while (event.changes.any { it.pressed })

                    viewModel.dismissLiveMetricsPrompt()
                }
            }
        } else {
            Modifier
        }

    val isShowingEmptyState =
        messages.isEmpty() &&
            pickedImagesCount == 0 &&
            pickedAudioClipsCount == 0

    val isDarkTheme =
        MaterialTheme.colorScheme.surface.luminance() < 0.5f

    val emptyStateGradientProgress by
        animateFloatAsState(
            targetValue =
                if (isShowingEmptyState && !showAudioRecorder) {
                    1f
                } else {
                    0f
                },
            animationSpec = tween(durationMillis = 300),
            label = "emptyStateGradientProgress",
        )

    val slashSkillOverlayState =
        rememberSlashSkillOverlayState()

    val recognizedSkillNames =
        remember(availableSkills) {
            availableSkills.mapTo(mutableSetOf()) {
                it.name
            }
        }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(dismissPromptModifier)
            .slashSkillOverlayContainer(slashSkillOverlayState),

        contentAlignment = Alignment.BottomCenter,
    ) {
        if (!isJarvisChat && emptyStateGradientProgress > 0f) {
            val colorStops =
                if (isDarkTheme) {
                    arrayOf(
                        0.5f to Color.Transparent,

                        0.75f to
                            MaterialTheme.colorScheme.primary.copy(
                                alpha = 0.25f * emptyStateGradientProgress
                            ),

                        1.0f to
                            MaterialTheme.colorScheme.inversePrimary.copy(
                                alpha = 0.55f * emptyStateGradientProgress
                            ),
                    )
                } else {
                    arrayOf(
                        0.5f to Color.Transparent,

                        1.0f to
                            MaterialTheme.colorScheme.inversePrimary.copy(
                                alpha = 0.50f * emptyStateGradientProgress
                            ),
                    )
                }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .background(
                        Brush.verticalGradient(
                            colorStops = colorStops
                        )
                    )
            )
        }

        AnimatedVisibility(
            showAudioRecorder,

            enter =
                slideInVertically(
                    animationSpec =
                        spring(
                            stiffness = Spring.StiffnessLow,
                            visibilityThreshold =
                                IntOffset.VisibilityThreshold,
                        )
                ) {
                    it
                } + fadeIn(
                    animationSpec = spring(
                        stiffness = Spring.StiffnessLow
                    )
                ),

            exit = fadeOut(),

            modifier = Modifier.graphicsLayer {
                alpha = 0.8f
            },
        ) {
            AudioAnimation(
                bgColor = MaterialTheme.colorScheme.surface,
                amplitude = curAmplitude
            )
        }

        val asrDictationViewModel=rememberChatAsrDictationViewModel(context)
        // The editor dialog must remain independent of the hidden chat layout.
        workshop?.let { com.google.ai.edge.gallery.ui.workshop.Workshop(it) }
        // Keep the hands-free session, model, TTS and history mounted across app switches.
        val chatLayout=if(cover) Modifier.clearAndSetSemantics { }.layout { measurable,constraints ->
            val panel=measurable.measure(constraints)
            layout(panel.width,panel.height) { }
        } else Modifier
        Column(
            modifier = modifier.then(chatLayout)
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            if (isJarvisChat && viewModel is com.google.ai.edge.gallery.ui.llmchat.LlmChatViewModelBase) {
                androidx.compose.foundation.layout.Row {
                    androidx.compose.material3.TextButton(onClick = { workshop?.visible = true }) {
                        androidx.compose.material3.Text("WORKSHOP")
                    }
                    com.google.ai.edge.gallery.ui.llmchat.MemoryPanel(viewModel) { ttsController?.stopMemorySpeech() }
                }
            }
            ChatTtsControlBanner(
                ttsController = ttsController
            )


  val jarvisHandsFreeEnabled =
    if (
        task.id == BuiltInTaskId.LLM_CHAT &&
        asrDictationViewModel != null
    ) {
        LaunchedEffect(viewModel, selectedModel.name) {
            viewModel.uiState.collect { JarvisWakeService.chatChanged() }
        }
        com.google.ai.edge.gallery.ui.common.asr.JarvisHandsFreeControls(
            messages = {
                viewModel.uiState.value.messagesByModel[selectedModel.name].orEmpty()
                    .filterIsInstance<ChatMessageText>()
                    .filter { it.side == ChatSide.USER || it.side == ChatSide.AGENT }
                    .map { BubbleLine(it.side == ChatSide.USER, it.content) }
            },
            viewModel = asrDictationViewModel,
            ttsController = ttsController,
            enableSpeech = { modelManagerViewModel.setAutoPlayTts(true) },
            stopResponse = { if (viewModel.uiState.value.inProgress) onStopButtonClicked() },
            workshop = workshop,
            guided = { workshop?.listening()==true },
            endGuidance = { workshop?.endSession() },
            assistantBusy = {
                val live = viewModel.uiState.value
                writingDocument.value || workshop?.building==true || workshop?.thinking==true || live.inProgress ||
                live.isResettingSession ||
                live.preparing ||
                selectedModel.initStatusFlow.value !is Model.InitializationStatus.Initialized
            },
            onQuestion = { question ->
                val deviceAction=tabletCommand(question)
                val document = documentRequest(question)
                if (document != null) {
                    if (!writingDocument.value) scope.launch {
                        writingDocument.value = true
                        val result = try {
                            val last = viewModel.uiState.value.messagesByModel[selectedModel.name].orEmpty()
                                .filterIsInstance<ChatMessageText>().lastOrNull { it.side == ChatSide.AGENT }?.content
                            context.createDocument(document, last) { prompt ->
                                workshop?.speak?.invoke("Writing your draft now.")
                                com.google.ai.edge.gallery.ui.workshop.workshopInference(selectedModel, prompt, 1600)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            "I could not complete that file request. Check Downloads."
                        } finally {
                            writingDocument.value = false
                        }
                        if (workshop?.speak?.invoke(result) != true) android.widget.Toast.makeText(context,result,android.widget.Toast.LENGTH_LONG).show()
                    }
                } else if(deviceAction!=null) {
                    val result=context.controlTablet(deviceAction)
                    if(workshop?.speak?.invoke(result)!=true) android.widget.Toast.makeText(context,result,android.widget.Toast.LENGTH_SHORT).show()
                } else if (workshop?.command(question, voice = true) != true) onSendMessage(
                    selectedModel,
                    listOf(
                        ChatMessageText(
                            content = question,
                            side = ChatSide.USER
                        )
                    )
                )
            }
        )
    } else {
        false
    }
            val asrDictationUiState =
              if (asrDictationViewModel != null && !jarvisHandsFreeEnabled) {
                    asrDictationViewModel.uiState
                        .collectAsStateWithLifecycle().value
                } else {
                    null
                }

            Box(
                contentAlignment = Alignment.BottomCenter,

                modifier = Modifier
                    .weight(1f)
                    .onSizeChanged {
                        viewportHeightPx = it.height
                    }
                    .then(ttsViewportPositionModifier),
            ) {
                val cdChatPanel =
                    stringResource(R.string.cd_chat_panel)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .nestedScroll(nestedScrollConnection)
                        .nestedScroll(ttsUserScrollConnection)
                        .verticalScroll(state = listState)
                        .semantics {
                            contentDescription = cdChatPanel
                        },

                    verticalArrangement = Arrangement.Top,
                ) {
                    ChatMessages(messages) { index, message ->

                        val imageHistoryCurIndex = remember {
                            mutableIntStateOf(0)
                        }

                        var hAlign: Alignment.Horizontal =
                            Alignment.End

                        var backgroundColor: Color =
                            MaterialTheme.customColors.userBubbleBgColor

                        var hardCornerAtLeftOrRight = false
                        var extraPaddingStart = 48.dp
                        var extraPaddingEnd = 0.dp

                        if (message.side == ChatSide.AGENT) {

                            hAlign = Alignment.Start

                            backgroundColor =
                                MaterialTheme.customColors.agentBubbleBgColor

                            hardCornerAtLeftOrRight = true
                            extraPaddingStart = 0.dp

                            if (
                                message.type !== ChatMessageType.LOADING &&
                                message.type !== ChatMessageType.WEBVIEW &&
                                message.type !== ChatMessageType.COLLAPSABLE_PROGRESS_PANEL
                            ) {
                                extraPaddingEnd = 48.dp
                            }

                            if (message.type == ChatMessageType.TEXT) {
                                extraPaddingStart = 0.dp
                                extraPaddingEnd = 0.dp
                            }

                        } else if (message.side == ChatSide.SYSTEM) {

                            extraPaddingStart = 24.dp
                            extraPaddingEnd = 24.dp

                            if (
                                message.type ==
                                ChatMessageType.PROMPT_TEMPLATES
                            ) {
                                extraPaddingStart = 12.dp
                                extraPaddingEnd = 12.dp

                            } else if (
                                message.type == ChatMessageType.DIVIDER
                            ) {
                                extraPaddingStart = 0.dp
                                extraPaddingEnd = 4.dp
                            }
                        }

                        if (message.type == ChatMessageType.IMAGE) {
                            backgroundColor = Color.Transparent
                        }

                        // J.A.R.V.I.S. CUSTOM MESSAGE BUBBLES

                        val jarvisTextBubble =
                            isJarvisChat &&
                                message is ChatMessageText &&
                                message.side != ChatSide.SYSTEM &&
                                !message.disableBubbleShape

                        if (jarvisTextBubble) {

                            backgroundColor =
                                if (message.side == ChatSide.AGENT) {
                                    Color(0xFF0D2030)
                                } else {
                                    Color(0xFF163C50)
                                }

                            if (message.side == ChatSide.AGENT) {
                                extraPaddingStart = 0.dp
                                extraPaddingEnd = 16.dp
                            }
                        }

                        val bubbleBorderRadius =
                            dimensionResource(
                                R.dimen.chat_bubble_corner_radius
                            )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { size ->
                                    if (itemHeights[index] != size.height) {
                                        itemHeights[index] = size.height
                                    }
                                }
                                .padding(
                                    start = 16.dp + extraPaddingStart,
                                    end = 12.dp + extraPaddingEnd,
                                    top = 6.dp,
                                    bottom = 6.dp,
                                ),

                            horizontalAlignment = hAlign,

                        ) messageColumn@{

                            var agentName =
                                if (isJarvisChat) {
                                    "J.A.R.V.I.S."
                                } else {
                                    stringResource(task.agentNameRes)
                                }

                            if (
                                !isJarvisChat &&
                                message.accelerator.isNotEmpty()
                            ) {
                                agentName =
                                    "$agentName on ${message.accelerator}"
                            }

                            if (!message.hideSenderLabel) {

                                if (
                                    message.side == ChatSide.AGENT &&
                                    ttsController != null
                                ) {

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),

                                        horizontalArrangement =
                                            Arrangement.SpaceBetween,

                                        verticalAlignment =
                                            Alignment.CenterVertically,
                                    ) {

                                        MessageSender(
                                            message = message,
                                            agentName = agentName,
                                            imageHistoryCurIndex =
                                                imageHistoryCurIndex.intValue,
                                        )

                                        if (
                                            ttsController.isAvailable &&
                                            message is ChatMessageText &&
                                            message.content.isNotBlank()
                                        ) {

                                            TtsSpeakerButton(
                                                messageId = message.id,
                                                messageText = message.content,
                                                controller = ttsController,
                                                capabilityName = task.id,
                                            )
                                        }
                                    }

                                } else {

                                    MessageSender(
                                        message = message,
                                        agentName = agentName,
                                        imageHistoryCurIndex =
                                            imageHistoryCurIndex.intValue,
                                    )
                                }
                            }

                            when (message) {

                                is ChatMessageLoading ->
                                    MessageBodyLoading(
                                        message = message
                                    )

                                is ChatMessageInfo ->
                                    MessageBodyInfo(
                                        message = message
                                    )

                                is ChatMessageWarning ->
                                    MessageBodyWarning(
                                        message = message
                                    )

                                is ChatMessageError ->
                                    MessageBodyError(
                                        message = message
                                    )

                                is ChatMessageConfigValuesChange ->
                                    MessageBodyConfigUpdate(
                                        message = message
                                    )

                                is ChatMessageDivider ->
                                    MessageBodyDivider(
                                        message = message
                                    )

                                is ChatMessagePromptTemplates ->
                                    MessageBodyPromptTemplates(
                                        message = message,
                                        task = task,

                                        onPromptClicked = { template ->

                                            onSendMessage(
                                                selectedModel,
                                                listOf(
                                                    ChatMessageText(
                                                        content = template.prompt,
                                                        side = ChatSide.USER
                                                    )
                                                ),
                                            )
                                        },
                                    )

                                else -> {

                                    var messageBubbleModifier: Modifier =
                                        Modifier

                                    val isAgentResponseText =
                                        message.type == ChatMessageType.TEXT &&
                                            message.side == ChatSide.AGENT

                                    if (jarvisTextBubble) {

                                        val shape =
                                            RoundedCornerShape(
                                                topStart = 16.dp,
                                                topEnd = 16.dp,

                                                bottomStart =
                                                    if (
                                                        message.side ==
                                                        ChatSide.AGENT
                                                    ) {
                                                        4.dp
                                                    } else {
                                                        16.dp
                                                    },

                                                bottomEnd =
                                                    if (
                                                        message.side ==
                                                        ChatSide.USER
                                                    ) {
                                                        4.dp
                                                    } else {
                                                        16.dp
                                                    },
                                            )

                                        messageBubbleModifier =
                                            Modifier
                                                .clip(shape)
                                                .background(backgroundColor)
                                                .border(
                                                    width = 1.dp,

                                                    color =
                                                        if (
                                                            message.side ==
                                                            ChatSide.AGENT
                                                        ) {
                                                            Color(0xFF244E63)
                                                        } else {
                                                            Color(0xFF3284A1)
                                                        },

                                                    shape = shape,
                                                )
                                                .padding(vertical = 8.dp)

                                    } else if (
                                        !message.disableBubbleShape &&
                                        !isAgentResponseText
                                    ) {

                                        if (
                                            message is ChatMessageImage &&
                                            message.bitmaps.size > 1
                                        ) {

                                            messageBubbleModifier =
                                                messageBubbleModifier.clip(
                                                    RoundedCornerShape(6.dp)
                                                )

                                        } else {

                                            messageBubbleModifier =
                                                messageBubbleModifier.clip(
                                                    MessageBubbleShape(
                                                        radius =
                                                            bubbleBorderRadius,

                                                        hardCornerAtLeftOrRight =
                                                            hardCornerAtLeftOrRight,
                                                    )
                                                )
                                        }

                                        messageBubbleModifier =
                                            messageBubbleModifier.background(
                                                backgroundColor
                                            )
                                    }

                                    Box(
                                        modifier = messageBubbleModifier
                                    ) {
                                        when (message) {

                                            is ChatMessageText ->

                                                MessageBodyText(
                                                    message = message,

                                                    inProgress =
                                                        uiState.inProgress,

                                                    horizontalPadding =
                                                        if (jarvisTextBubble) {
                                                            14.dp
                                                        } else if (
                                                            isAgentResponseText
                                                        ) {
                                                            0.dp
                                                        } else {
                                                            12.dp
                                                        },

                                                    onCopyClicked =
                                                        copyToClipboard,

                                                    ttsController =
                                                        ttsController,

                                                    recognizedSkillNames =
                                                        recognizedSkillNames,
                                                )

                                            is ChatMessageImage ->

                                                MessageBodyImage(
                                                    message = message,

                                                    onImageClicked =
                                                        onImageSelected
                                                )

                                            is ChatMessageAudioClip ->

                                                MessageBodyAudioClip(
                                                    message = message
                                                )

                                            is ChatMessageFile ->

                                                MessageBodyFile(
                                                    message = message,

                                                    onCopyClicked =
                                                        copyToClipboard,

                                                    onFileClicked =
                                                        onFileSelected,
                                                )

                                            is ChatMessageBenchmarkResult ->

                                                MessageBodyBenchmark(
                                                    message = message
                                                )

                                            is ChatMessageBenchmarkLlmResult ->

                                                MessageBodyBenchmarkLlm(
                                                    message = message,

                                                    modifier =
                                                        Modifier.wrapContentWidth(),
                                                )

                                            is ChatMessageWebView ->

                                                MessageBodyWebview(
                                                    message = message
                                                )

                                            is ChatMessageCollapsableProgressPanel ->

                                                MessageBodyCollapsableProgressPanel(
                                                    message = message
                                                )

                                            is ChatMessageThinking ->

                                                MessageBodyThinking(
                                                    thinkingText =
                                                        message.content,

                                                    inProgress =
                                                        message.inProgress,

                                                    onCopyClicked =
                                                        copyToClipboard,
                                                )

                                            else -> {}
                                        }
                                    }

                                    if (message.side == ChatSide.AGENT) {

                                        Row(
                                            verticalAlignment =
                                                Alignment.CenterVertically,

                                            horizontalArrangement =
                                                Arrangement.spacedBy(8.dp),
                                        ) {

                                            if (!isJarvisChat) {
                                                LatencyText(
                                                    message = message
                                                )
                                            }

                                            if (
                                                message is ChatMessageText &&
                                                !uiState.inProgress
                                            ) {

                                                IconButton(
                                                    onClick = {
                                                        copyToClipboard(
                                                            message.content
                                                        )
                                                    },

                                                    modifier =
                                                        Modifier.size(28.dp),
                                                ) {
                                                    Icon(
                                                        imageVector =
                                                            Icons.Rounded.ContentCopy,

                                                        contentDescription =
                                                            stringResource(
                                                                R.string.copy
                                                            ),

                                                        tint =
                                                            MaterialTheme
                                                                .colorScheme
                                                                .onSurfaceVariant
                                                                .copy(alpha = 0.6f),

                                                        modifier =
                                                            Modifier.size(18.dp),
                                                    )
                                                }

                                                if (
                                                    ttsController != null &&
                                                    ttsController.isAvailable &&
                                                    message.content.isNotBlank() &&
                                                    (!isJarvisChat ||
                                                        message.hideSenderLabel)
                                                ) {

                                                    TtsSpeakerButton(
                                                        messageId =
                                                            message.id,

                                                        messageText =
                                                            message.content,

                                                        controller =
                                                            ttsController,

                                                        capabilityName =
                                                            task.id,
                                                    )
                                                }
                                            }
                                        }

                                    } else if (
                                        message.side == ChatSide.USER
                                    ) {

                                        Row(
                                            verticalAlignment =
                                                Alignment.CenterVertically,

                                            horizontalArrangement =
                                                Arrangement.spacedBy(4.dp),
                                        ) {

                                            if (
                                                selectedModel.showRunAgainButton
                                            ) {

                                                MessageActionButton(
                                                    label =
                                                        stringResource(
                                                            R.string.run_again
                                                        ),

                                                    icon =
                                                        Icons.Rounded.Refresh,

                                                    onClick = {
                                                        onRunAgainClicked(
                                                            selectedModel,
                                                            message
                                                        )
                                                    },

                                                    enabled =
                                                        !uiState.inProgress,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(
                        modifier = Modifier
                            .height(dynamicBottomPadding)
                            .fillMaxWidth()
                    )
                }

                SnackbarHost(
                    hostState = snackbarHostState,

                    modifier =
                        Modifier.padding(vertical = 4.dp)
                )

                val isFirstInitializing =
                    modelInitStatus is Model.InitializationStatus.Initializing &&
                        modelManagerViewModel.isFirstInitialization(
                            selectedModel
                        )

                if (
                    messages.isEmpty() &&
                    pickedImagesCount == 0 &&
                    pickedAudioClipsCount == 0 &&
                    !isFirstInitializing
                ) {

                    if (
                        isJarvisChat &&
                        modelInitStatus is Model.InitializationStatus.Initialized
                    ) {
                        JarvisConversationWelcome()
                    } else {
                        emptyStateComposable(selectedModel)
                    }
                }

                ModelInitializingPanel(
                    visible = isFirstInitializing
                )

                FloatingBanner(
                    visible = showImageLimitBanner,

                    text =
                        pluralStringResource(
                            R.plurals.model_image_limit_message,
                            selectedModel.maxImageCount,
                            selectedModel.maxImageCount,
                        ),

                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            horizontal = 16.dp,
                            vertical = 8.dp
                        ),
                )

                FloatingBanner(
                    visible = showTestChatLimitedBanner,

                    text =
                        stringResource(
                            R.string.test_chat_limited_functionality_note
                        ),

                    actionLabel =
                        stringResource(R.string.dont_show_again),

                    onActionClick = {

                        showTestChatLimitedBanner = false

                        modelManagerViewModel.dataStoreRepository
                            .addViewedPromoId(
                                TEST_CHAT_LIMITED_NOTE_PROMO_ID
                            )
                    },

                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(
                            horizontal = 16.dp,
                            vertical = 8.dp
                        ),
                )

                DictationBottomFade(
                    visible =
                        asrDictationUiState?.isDictating == true,

                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(28.dp),
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),

                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                ) {

                    ScrollToBottomButton(
                        isAtBottom = isAtBottom,

                        onClick = {
                            scope.launch {
                                scrollToBottom(
                                    listState,
                                    animate = true
                                )
                            }
                        },
                    )
                }
            }

            val modelNotSupportImageMsg =
                stringResource(
                    R.string.model_not_support_image_message
                )

            val modelNotSupportAudioMsg =
                stringResource(
                    R.string.model_not_support_audio_message
                )

            val asrUnavailableMsg =
                stringResource(R.string.asr_error_unavailable)

            val imageLimitIgnoredMsg =
                stringResource(R.string.image_limit_ignored_message)

            val contextCompactionFailedMsg =
                stringResource(
                    R.string.context_compaction_failed_message
                )

            val contextCompactEnabled =
                task.isContextCompactSupported(selectedModel)

            val contextCompactionStatus =
                if (contextCompactEnabled) {

                    uiState.contextCompactionStatusByModel[
                        selectedModel.name
                    ] ?: ContextCompactionStatus.IDLE

                } else {
                    ContextCompactionStatus.IDLE
                }

            val isContextLimitReached =
                contextCompactEnabled &&
                    (contextCompactionStatus ==
                        ContextCompactionStatus.TOKEN_LIMIT_REACHED ||
                        contextCompactionStatus ==
                        ContextCompactionStatus.COMPACTING)

            if (contextCompactEnabled) {

                LaunchedEffect(task.id) {
                    viewModel.loadAutoCompact(task.id)
                }

                val isAutoCompactEnabled =
                    uiState.autoCompactByTask[task.id] ?: false

                ContextCompactionBanner(
                    status = contextCompactionStatus,

                    initialDefaultToBehavior =
                        isAutoCompactEnabled,

                    onDefaultToBehaviorChanged = {
                        defaultToBehavior ->

                        viewModel.setAutoCompact(
                            taskId = task.id,

                            enabled = defaultToBehavior,

                            model = selectedModel,

                            source =
                                AutoCompactionEnableSource.BANNER,
                        )

                        modelManagerViewModel
                            .updateConfigValuesUpdateTrigger()
                    },

                    onCompressClicked = { defaultToBehavior ->

                        viewModel.setAutoCompact(
                            taskId = task.id,

                            enabled = defaultToBehavior,

                            model = selectedModel,

                            source =
                                AutoCompactionEnableSource.BANNER,
                        )

                        modelManagerViewModel
                            .updateConfigValuesUpdateTrigger()

                        viewModel.compactContext(
                            model = selectedModel,

                            taskId = task.id,

                            triggerType =
                                ContextCompactionTriggerType.MANUAL,

                            onError = {
                                customErrorMessage =
                                    contextCompactionFailedMsg
                            },
                        )
                    },

                    onNewChatClicked = {

                        viewModel.setContextCompactionStatus(
                            selectedModel,
                            ContextCompactionStatus.IDLE
                        )

                        onNewChatClicked()
                    },

                    onDismissClicked = {

                        viewModel.setContextCompactionStatus(
                            selectedModel,
                            ContextCompactionStatus.IDLE
                        )
                    },
                )
            }

            if (hasLiveMetrics) {

                AnimatedVisibility(
                    visible = showLiveMetrics,

                    enter = fadeIn() + expandVertically(),

                    exit = fadeOut() + shrinkVertically(),
                ) {

                    LiveMetricsBar(
                        liveMetricsFlow =
                            viewModel.liveMetrics,

                        modelName =
                            selectedModel.name,

                        modifier =
                            Modifier.padding(
                                horizontal = 12.dp,
                                vertical = 4.dp
                            ),

                        isCompactingContext =
                            contextCompactionStatus ==
                                ContextCompactionStatus.COMPACTING,
                    )
                }
            }

            val modelManagerUiState by
                modelManagerViewModel.uiState
                    .collectAsStateWithLifecycle()

            // J.A.R.V.I.S. MESSAGE CONTROL PANEL

            val composerShape =
                RoundedCornerShape(20.dp)

            Column(
                modifier =
                    if (isJarvisChat) {
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 12.dp,
                                vertical = 8.dp
                            )
                            .background(
                                Color(0xFF0D2030),
                                composerShape
                            )
                            .border(
                                1.dp,
                                Color(0xFF24566C),
                                composerShape
                            )
                            .padding(4.dp)
                    } else {
                        Modifier.fillMaxWidth()
                    }

            ) {

                if (
                    isJarvisChat &&
                    (asrDictationUiState?.isDictating == true ||
                        showAudioRecorder)
                ) {

                    Text(
                        text =
                            if (
                                asrDictationUiState?.isDictating == true
                            ) {
                                "LISTENING"
                            } else {
                                "RECORDING AUDIO"
                            },

                        color = Color(0xFF31D2F5),

                        fontSize = 12.sp,

                        fontWeight = FontWeight.SemiBold,

                        letterSpacing = 1.5.sp,

                        modifier = Modifier.padding(
                            horizontal = 16.dp,
                            vertical = 4.dp
                        ),
                    )
                }

                MessageInputText(
                    task = task,

                    selectedModel =
                        modelManagerUiState.selectedModel,

                    curMessage = curMessage,

                    inProgress = uiState.inProgress,

                    isResettingSession =
                        uiState.isResettingSession,

                    modelPreparing =
                        uiState.preparing,

                    imageCount =
                        imageCountToLastConfigChange,

                    audioClipMessageCount =
                        audioClipMesssageCountToLastconfigChange,

                    skillCount = skillCount,

                    mcpCount = mcpCount,

                    modelInitializing =
                        modelInitStatus is Model.InitializationStatus.Initializing,

                    textFieldPlaceHolderRes =
                        task.textInputPlaceHolderRes,

                    onValueChanged = {
                        curMessage = it
                    },

                    onSendMessage = {

                        viewModel.dismissLiveMetricsPrompt()

                        ttsController?.stop()

                        val text = (it.singleOrNull() as? ChatMessageText)?.content
                        if (text == null || workshop?.command(text) != true) onSendMessage(selectedModel, it)

                        curMessage = ""

                        focusManager.clearFocus()
                    },

                    onOpenPromptTemplatesClicked = {

                        ttsController?.stop()

                        onSendMessage(
                            selectedModel,

                            listOf(
                                ChatMessagePromptTemplates(
                                    templates =
                                        selectedModel.llmProfile?.promptTemplates
                                            ?: emptyList(),

                                    showMakeYourOwn = false,
                                )
                            ),
                        )
                    },

                    onStopButtonClicked =
                        onStopButtonClicked,

                    onSetAudioRecorderVisible = { start ->

                        showAudioRecorder = start

                        if (!showAudioRecorder) {
                            curAmplitude = 0
                        }
                    },

                    onAmplitudeChanged = {
                        curAmplitude = it
                    },

                    onSkillsClicked =
                        onSkillClicked,

                    onMcpClicked =
                        onMcpClicked,

                    onPickedImagesChanged = {
                        pickedImagesCount = it.size
                    },

                    onPickedAudioClipsChanged = {
                        pickedAudioClipsCount = it.size
                    },

                    showPromptTemplatesInMenu = false,

                    showSkillsPicker =
                        task.id == BuiltInTaskId.LLM_AGENT_CHAT &&
                            !selectedModel.isAiCore,

                    showMcpPicker =
                        task.id == BuiltInTaskId.LLM_AGENT_CHAT &&
                            !selectedModel.isAiCore,

                    showLiveMetricsToggle =
                        hasLiveMetrics,

                    isLiveMetricsVisible =
                        showLiveMetrics,

                    showLiveMetricsPrompt =
                        uiState.showLiveMetricsPrompt,

                    onDismissLiveMetricsPrompt =
                        viewModel::dismissLiveMetricsPrompt,

                    onToggleLiveMetrics = {

                        viewModel.toggleLiveMetrics(
                            taskId = task.id,
                            model = selectedModel
                        )
                    },

                    showImagePicker =
                        showImagePicker,

                    showAudioPicker =
                        showAudioPicker,

                    showTextFilePicker =
                        showTextFilePicker &&
                            isTextFileInputEnabled,

                    showStopButtonWhenInProgress =
                        showStopButtonInInputWhenInProgress,

                    isContextLimitReached =
                        isContextLimitReached,

                    onImageLimitExceeded = {
                        showImageLimitBanner = true
                    },

                    onImagesIgnored = {

                        scope.launch {

                            snackbarHostState.showSnackbar(
                                message = imageLimitIgnoredMsg,

                                duration = SnackbarDuration.Short,
                            )
                        }
                    },

                    onModelNotSupportImage = {
                        customErrorMessage =
                            modelNotSupportImageMsg
                    },

                    onModelNotSupportAudio = {
                        customErrorMessage =
                            modelNotSupportAudioMsg
                    },

                    textInputHistory =
                        modelManagerUiState.textInputHistory,

                    onPromoteTextInputHistoryItem =
                        modelManagerViewModel::promoteTextInputHistoryItem,

                    onDeleteTextInputHistoryItem =
                        modelManagerViewModel::deleteTextInputHistory,

                    onClearTextInputHistory =
                        modelManagerViewModel::clearTextInputHistory,

                    asrDictationUiState =
                        asrDictationUiState,

                   onStartAsrDictation =
    if (jarvisHandsFreeEnabled) null
    else asrDictationViewModel?.let { vm -> vm::start },

                    onFinishAsrDictation =
                        asrDictationViewModel?.let { vm ->
                            vm::finish
                        },

                    onSendAsrDictation =
                        asrDictationViewModel?.let { vm ->
                            vm::finishAndSend
                        },

                    onCancelAsrDictation =
                        asrDictationViewModel?.let { vm ->
                            vm::cancel
                        },

                    onAsrDictationError = {
                        customErrorMessage =
                            asrUnavailableMsg
                    },

                    availableSkills =
                        availableSkills,

                    slashSkillOverlayState =
                        slashSkillOverlayState,
                )
            }
        }

        if(!cover) SlashSkillOverlayLayer(state=slashSkillOverlayState)
        if(launcher!=null) when(launcher.page) {
            Page.HOME,Page.WORKSHOP -> launcher.home()
            Page.CHAT -> if(workshop?.visible!=true) {
                val signal=asrDictationViewModel?.uiState?.collectAsState()?.value
                val playing=ttsController?.playbackState?.collectAsState()?.value ==
                    com.google.ai.edge.gallery.ui.common.tts.TtsPlaybackState.PLAYING
                com.google.ai.edge.gallery.ui.common.CircleChat(
                    if(signal?.isDictating==true) signal.audioLevel else 0f,playing,uiState.inProgress
                ) { launcher.open(Page.DETAILS) }
            }
            Page.DETAILS -> Unit
        }
    }

    if (showErrorDialog || customErrorMessage != null) {

        val initErrorMessage =
            (modelInitStatus as?
                Model.InitializationStatus.Failed)
                ?.error?.message ?: ""

        ErrorDialog(
            error =
                customErrorMessage ?: initErrorMessage,

            onDismiss = {

                if (customErrorMessage != null) {
                    customErrorMessage = null
                } else {
                    showErrorDialog = false
                }
            },
        )
    }

    if (showBenchmarkConfigsDialog) {

        BenchmarkConfigDialog(
            onDismissed = {
                showBenchmarkConfigsDialog = false
            },

            messageToBenchmark =
                benchmarkMessage.value,

            onBenchmarkClicked = {
                message,
                warmUpIterations,
                benchmarkIterations ->

                onBenchmarkClicked(
                    selectedModel,
                    message,
                    warmUpIterations,
                    benchmarkIterations
                )
            },
        )
    }
}

// ----------------------------------------------------
// CHAT MESSAGE DISPLAY
// ----------------------------------------------------

@Composable
private fun ChatMessages(
    messages: List<ChatMessage>,
    content: @Composable (
        index: Int,
        message: ChatMessage
    ) -> Unit,
) {
    messages.forEachIndexed { index, message ->
        content(index, message)
    }
}

// ----------------------------------------------------
// J.A.R.V.I.S. WELCOME SCREEN
// ----------------------------------------------------

@Composable
private fun JarvisConversationWelcome() {

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),

        contentAlignment = Alignment.Center,
    ) {

        Column(
            horizontalAlignment =
                Alignment.CenterHorizontally
        ) {

            Text(
                text = "How can I assist, Sir?",

                color = Color(0xFFE5F2FA),

                fontSize = 25.sp,

                fontWeight = FontWeight.Medium,

                textAlign = TextAlign.Center,
            )

            Spacer(
                modifier = Modifier.height(8.dp)
            )

            Text(
                text = "Type a message to begin.",

                color = Color(0xFF9CB6C9),

                fontSize = 14.sp,

                textAlign = TextAlign.Center,
            )
        }
    }
}

// ----------------------------------------------------
// DICTATION VISUAL EFFECT
// ----------------------------------------------------

@Composable
private fun DictationBottomFade(
    visible: Boolean,
    modifier: Modifier = Modifier
) {

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
    ) {

        val surfaceColor =
            MaterialTheme.colorScheme.surface

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            surfaceColor
                        )
                    )
                )
        )
    }
}

// ----------------------------------------------------
// CHAT SCROLLING
// ----------------------------------------------------

private suspend fun scrollToBottom(
    listState: ScrollState,
    animate: Boolean = false,
    animationDurationMs: Int = SCROLL_ANIMATION_DURATION_MS,
) {

    if (animate) {

        listState.animateScrollTo(
            listState.maxValue,

            animationSpec = tween(
                durationMillis = animationDurationMs,
                easing = FastOutSlowInEasing
            ),
        )

    } else {

        listState.scrollTo(
            listState.maxValue
        )
    }
}
