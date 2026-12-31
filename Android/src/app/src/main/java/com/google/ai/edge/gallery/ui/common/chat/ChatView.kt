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

import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import com.google.ai.edge.gallery.ui.home.LocalLauncher
import com.google.ai.edge.gallery.ui.home.Page
import com.google.ai.edge.gallery.ui.home.parentPage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.ai.edge.gallery.GalleryEvent
import com.google.ai.edge.gallery.ui.theme.jarvisDarkScheme
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.firebaseAnalytics
import com.google.ai.edge.gallery.proto.ChatSessionProto
import com.google.ai.edge.gallery.proto.Skill
import com.google.ai.edge.gallery.ui.common.ModelPageAppBar
import com.google.ai.edge.gallery.ui.common.copyBitmapToClipboard
import com.google.ai.edge.gallery.ui.common.saveBitmapToMediaStore
import com.google.ai.edge.gallery.ui.common.shareBitmap
import com.google.ai.edge.gallery.ui.common.tts.rememberChatTtsController
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "AGChatView"

data class SendMessageTrigger(
    val model: Model,
    val messages: List<ChatMessage>
)

@Composable
fun ChatView(
    task: Task,
    viewModel: ChatViewModel,
    modelManagerViewModel: ModelManagerViewModel,
    onSendMessage: (Model, List<ChatMessage>) -> Unit,
    onRunAgainClicked: (Model, ChatMessage) -> Unit,
    onBenchmarkClicked: (Model, ChatMessage, Int, Int) -> Unit,
    navigateUp: () -> Unit,
    modifier: Modifier = Modifier,
    skillCount: Int = 0,
    mcpCount: Int = 0,
    onRestoreSessionClicked: (ChatSessionProto) -> Unit = {},
    onNewChatClicked: () -> Unit = {},
    onStreamImageMessage: (Model, ChatMessageImage) -> Unit = { _, _ -> },
    onStopButtonClicked: (Model) -> Unit = {},
    onSkillClicked: () -> Unit = {},
    onMcpClicked: () -> Unit = {},
    showStopButtonInInputWhenInProgress: Boolean = false,
    composableBelowMessageList: @Composable (Model) -> Unit = {},
    showImagePicker: Boolean = false,
    showAudioPicker: Boolean = false,
    showTextFilePicker: Boolean = false,
    emptyStateComposable: @Composable (Model) -> Unit = {},
    allowEditingSystemPrompt: Boolean = false,
    curSystemPrompt: String = "",
    defaultSystemPrompt: String = task.defaultSystemPrompt,
    onSystemPromptChanged: (String) -> Unit = {},
    sendMessageTrigger: SendMessageTrigger? = null,
    availableSkills: List<Skill> = emptyList(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
    val selectedModel = modelManagerUiState.selectedModel

    var selectedImageIndex by remember {
        mutableIntStateOf(-1)
    }

    var allImageViewerImages by remember {
        mutableStateOf<List<Bitmap>>(listOf())
    }

    var showImageViewer by remember {
        mutableStateOf(false)
    }

    var viewedFile by remember {
        mutableStateOf<ChatMessageFile?>(null)
    }

    val snackbarHostState = remember {
        SnackbarHostState()
    }

    val drawerState = rememberDrawerState(
        initialValue = DrawerValue.Closed
    )

    val allHistorySessions by viewModel.historySessions.collectAsState()

    val historySessions = remember(
        allHistorySessions,
        task.id
    ) {
        allHistorySessions.filter {
            it.taskId == task.id
        }
    }

    val context = LocalContext.current

    val ttsController = rememberChatTtsController(context)

    val scope = rememberCoroutineScope()

    var navigatingUp by remember {
        mutableStateOf(false)
    }

    val handleNavigateUp = {
        navigatingUp = true
        navigateUp()

        scope.launch(Dispatchers.Default) {
            for (model in task.models) {
                modelManagerViewModel.cleanupModel(
                    context = context,
                    task = task,
                    model = model
                )
            }
        }
    }

    val curDownloadStatus =
        modelManagerUiState.modelDownloadStatus[selectedModel.name]

    LaunchedEffect(
        curDownloadStatus,
        selectedModel.name
    ) {
        if (!navigatingUp) {
            if (
                curDownloadStatus?.status ==
                ModelDownloadStatusType.SUCCEEDED
            ) {
                Log.d(
                    TAG,
                    "Initializing model '${selectedModel.name}' from ChatView launched effect"
                )

                modelManagerViewModel.initializeModel(
                    context,
                    task = task,
                    model = selectedModel
                )
            }
        }
    }

    LaunchedEffect(sendMessageTrigger) {
        sendMessageTrigger?.let { trigger ->
            onSendMessage(
                trigger.model,
                trigger.messages
            )
        }
    }

    val launcher=LocalLauncher.current
    BackHandler {
        val isModelInitializing = selectedModel.initializing

        if (drawerState.isOpen) {
            scope.launch {
                drawerState.close()
            }
        } else if (launcher?.page==Page.HOME && curDownloadStatus?.status==ModelDownloadStatusType.SUCCEEDED && context is android.app.Activity) {
            // Keep the live wake session in Recents instead of popping to a second launcher.
            context.moveTaskToBack(true)
        } else if (launcher!=null && launcher.page!=Page.HOME) {
            launcher.open(launcher.page.parentPage())
        } else if (
            !isModelInitializing &&
            !uiState.inProgress
        ) {
            handleNavigateUp()
        }
    }

    val systemLayoutDirection = LocalLayoutDirection.current

    val jarvisChat =
        task.id == BuiltInTaskId.LLM_CHAT

    val chatColors = if (jarvisChat) jarvisDarkScheme else MaterialTheme.colorScheme

    MaterialTheme(colorScheme = chatColors) {

        CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl
        ) {

            ModalNavigationDrawer(
                drawerState = drawerState,

                drawerContent = {

                    CompositionLocalProvider(
                        LocalLayoutDirection provides systemLayoutDirection
                    ) {

                        ModalDrawerSheet {

                            ChatHistorySideSheetContent(
                                history = historySessions,

                                onHistoryItemClicked = { sessionId ->

                                    val session =
                                        historySessions.firstOrNull {
                                            it.sessionId == sessionId
                                        }

                                    if (session != null) {

                                        Log.d(
                                            TAG,
                                            "Analytics: chat_history, action=load_past_chat, capability_name=${task.id}, model_id=${selectedModel.name}, model_version=${selectedModel.downloadInfo.version}"
                                        )

                                        firebaseAnalytics?.logEvent(
                                            GalleryEvent.CHAT_HISTORY.id,
                                            Bundle().apply {
                                                putString(
                                                    "action",
                                                    "load_past_chat"
                                                )
                                                putString(
                                                    "capability_name",
                                                    task.id
                                                )
                                                putString(
                                                    "model_id",
                                                    selectedModel.name
                                                )
                                                putString(
                                                    "model_version",
                                                    selectedModel.downloadInfo.version
                                                )
                                            }
                                        )

                                        ttsController?.stop()

                                        onRestoreSessionClicked(session)
                                    }

                                    scope.launch {
                                        drawerState.close()
                                    }
                                },

                                onHistoryItemDeleted = { sessionId ->

                                    val wasActiveSession =
                                        sessionId == viewModel.currentSessionId

                                    viewModel.deleteSession(sessionId)

                                    if (wasActiveSession) {
                                        ttsController?.stop()
                                        onNewChatClicked()
                                    }
                                },

                                onHistoryItemsDeleteAll = {

                                    viewModel.clearAllSessions()

                                    ttsController?.stop()

                                    onNewChatClicked()

                                    scope.launch {
                                        drawerState.close()
                                    }
                                },

                                onNewChatClicked = {

                                    Log.d(
                                        TAG,
                                        "Analytics: chat_history, action=click_new_chat, capability_name=${task.id}, model_id=${selectedModel.name}, model_version=${selectedModel.downloadInfo.version}"
                                    )

                                    firebaseAnalytics?.logEvent(
                                        GalleryEvent.CHAT_HISTORY.id,
                                        Bundle().apply {
                                            putString(
                                                "action",
                                                "click_new_chat"
                                            )
                                            putString(
                                                "capability_name",
                                                task.id
                                            )
                                            putString(
                                                "model_id",
                                                selectedModel.name
                                            )
                                            putString(
                                                "model_version",
                                                selectedModel.downloadInfo.version
                                            )
                                        }
                                    )

                                    ttsController?.stop()

                                    onNewChatClicked()

                                    scope.launch {
                                        drawerState.close()
                                    }
                                },

                                onDismissed = {
                                    scope.launch {
                                        drawerState.close()
                                    }
                                }
                            )
                        }
                    }
                },

                gesturesEnabled = drawerState.isOpen,

            ) {

                CompositionLocalProvider(
                    LocalLayoutDirection provides systemLayoutDirection
                ) {

                    Scaffold(
                        modifier = modifier,

                        snackbarHost = {
                            SnackbarHost(snackbarHostState)
                        },

                        topBar = {

                            LaunchedEffect(task.id) {
                                viewModel.loadAutoCompact(task.id)
                            }

                            val isAutoCompactEnabled =
                                uiState.autoCompactByTask[task.id] ?: false

                            if(launcher==null || launcher.page==Page.DETAILS ||
                                modelManagerUiState.modelDownloadStatus[selectedModel.name]?.status != ModelDownloadStatusType.SUCCEEDED) Column(
                                modifier = Modifier.fillMaxWidth()
                            ) {

                                ModelPageAppBar(
                                    task = task,
                                    model = selectedModel,
                                    modelManagerViewModel = modelManagerViewModel,
                                    inProgress = uiState.inProgress,
                                    modelPreparing = uiState.preparing,
                                    actionsDisabled = drawerState.isOpen,
                                    shouldShowHistoryButton = true,
                                    isAutoCompactEnabled = isAutoCompactEnabled,

                                    onConfigChanged = { old, new ->

                                        val isContextCompactSupported =
                                            task.isContextCompactSupported(
                                                selectedModel
                                            )

                                        val filteredOld = old.toMutableMap()
                                        val filteredNew = new.toMutableMap()

                                        if (
                                            task.id !=
                                            BuiltInTaskId.LLM_TINY_GARDEN
                                        ) {

                                            filteredOld.remove(
                                                ConfigKeys.RESET_CONVERSATION_TURN_COUNT.label
                                            )

                                            filteredNew.remove(
                                                ConfigKeys.RESET_CONVERSATION_TURN_COUNT.label
                                            )
                                        }

                                        if (
                                            !task.isVisionEnabled(selectedModel)
                                        ) {

                                            filteredOld.remove(
                                                ConfigKeys.VISUAL_TOKEN_BUDGET.label
                                            )

                                            filteredNew.remove(
                                                ConfigKeys.VISUAL_TOKEN_BUDGET.label
                                            )
                                        }

                                        if (!isContextCompactSupported) {

                                            filteredOld.remove(
                                                ConfigKeys.ENABLE_AUTO_CONTEXT_COMPACT.label
                                            )

                                            filteredNew.remove(
                                                ConfigKeys.ENABLE_AUTO_CONTEXT_COMPACT.label
                                            )
                                        }

                                        viewModel.addConfigChangedMessage(
                                            oldConfigValues = filteredOld,
                                            newConfigValues = filteredNew,
                                            model = selectedModel,
                                        )

                                        if (isContextCompactSupported) {

                                            val oldAutoCompact =
                                                old[
                                                    ConfigKeys.ENABLE_AUTO_CONTEXT_COMPACT.label
                                                ] as? Boolean

                                            val newAutoCompact =
                                                new[
                                                    ConfigKeys.ENABLE_AUTO_CONTEXT_COMPACT.label
                                                ] as? Boolean

                                            if (
                                                newAutoCompact != null &&
                                                newAutoCompact != oldAutoCompact
                                            ) {

                                                viewModel.setAutoCompact(
                                                    taskId = task.id,
                                                    enabled = newAutoCompact,
                                                    model = selectedModel,
                                                    compactIfLimitReached = true,
                                                    source =
                                                        AutoCompactionEnableSource.SETTINGS,
                                                )
                                            }
                                        }
                                    },

                                    onBackClicked = {
                                        if(launcher!=null) launcher.open(Page.CHAT) else handleNavigateUp()
                                    },

                                    onModelSelected = { prevModel, curModel ->

                                        if (prevModel.name != curModel.name) {

                                            viewModel.resetStateForModelSwitch(
                                                prevModel = prevModel,
                                                curModel = curModel
                                            )

                                            modelManagerViewModel.cleanupModel(
                                                context = context,
                                                task = task,
                                                model = prevModel,
                                            )
                                        }

                                        modelManagerViewModel.selectModel(
                                            model = curModel
                                        )
                                    },

                                    allowEditingSystemPrompt =
                                        allowEditingSystemPrompt,

                                    curSystemPrompt = curSystemPrompt,

                                    defaultSystemPrompt = defaultSystemPrompt,

                                    onSystemPromptChanged =
                                        onSystemPromptChanged,

                                    onHistoryClicked = {

                                        Log.d(
                                            TAG,
                                            "Analytics: chat_history, action=click_history_tab, capability_name=${task.id}, model_id=${selectedModel.name}, model_version=${selectedModel.downloadInfo.version}"
                                        )

                                        firebaseAnalytics?.logEvent(
                                            GalleryEvent.CHAT_HISTORY.id,
                                            Bundle().apply {
                                                putString(
                                                    "action",
                                                    "click_history_tab"
                                                )
                                                putString(
                                                    "capability_name",
                                                    task.id
                                                )
                                                putString(
                                                    "model_id",
                                                    selectedModel.name
                                                )
                                                putString(
                                                    "model_version",
                                                    selectedModel.downloadInfo.version
                                                )
                                            }
                                        )

                                        scope.launch {
                                            drawerState.open()
                                        }
                                    },
                                )

                                // J.A.R.V.I.S. animated conversation core.

                                if (
                                    jarvisChat &&
                                    curDownloadStatus?.status ==
                                    ModelDownloadStatusType.SUCCEEDED
                                ) {

                                    JarvisConversationHeader(
                                        preparing =
                                            uiState.preparing ||
                                            selectedModel.initializing,

                                        inProgress = uiState.inProgress,
                                    )
                                }
                            }
                        },

                    ) { innerPadding ->

                        Box {

                            val curModelDownloadStatus =
                                modelManagerUiState.modelDownloadStatus[
                                    selectedModel.name
                                ]

                            composableBelowMessageList(selectedModel)

                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        MaterialTheme.colorScheme.surface
                                    )
                            ) {

                                AnimatedContent(
                                    targetState =
                                        curModelDownloadStatus?.status ==
                                        ModelDownloadStatusType.SUCCEEDED

                                ) { targetState ->

                                    when (targetState) {

                                        true ->

                                            ChatPanel(
                                                modelManagerViewModel =
                                                    modelManagerViewModel,

                                                task = task,

                                                selectedModel = selectedModel,

                                                viewModel = viewModel,

                                                innerPadding = innerPadding,

                                                skillCount = skillCount,

                                                mcpCount = mcpCount,

                                                navigateUp = navigateUp,

                                                onSendMessage = { model, messages ->
                                                    onSendMessage(
                                                        model,
                                                        messages
                                                    )
                                                },

                                                onRunAgainClicked =
                                                    onRunAgainClicked,

                                                onBenchmarkClicked =
                                                    onBenchmarkClicked,

                                                onStreamImageMessage =
                                                    onStreamImageMessage,

                                                onStreamEnd = { averageFps ->

                                                    viewModel.addMessage(
                                                        model = selectedModel,

                                                        message =
                                                            ChatMessageInfo(
                                                                content =
                                                                    "Live camera session ended. Average FPS: $averageFps"
                                                            ),
                                                    )
                                                },

                                                onStopButtonClicked = {
                                                    onStopButtonClicked(
                                                        selectedModel
                                                    )
                                                },

                                                onImageSelected = {
                                                    bitmaps,
                                                    selectedBitmapIndex ->

                                                    selectedImageIndex =
                                                        selectedBitmapIndex

                                                    allImageViewerImages =
                                                        bitmaps

                                                    showImageViewer = true
                                                },

                                                onFileSelected = { file ->
                                                    viewedFile = file
                                                },

                                                onSkillClicked = onSkillClicked,

                                                onMcpClicked = onMcpClicked,

                                                modifier = Modifier.weight(1f),

                                                showStopButtonInInputWhenInProgress =
                                                    showStopButtonInInputWhenInProgress,

                                                showImagePicker =
                                                    showImagePicker,

                                                showAudioPicker =
                                                    showAudioPicker,

                                                showTextFilePicker =
                                                    showTextFilePicker,

                                                emptyStateComposable =
                                                    emptyStateComposable,

                                                onNewChatClicked =
                                                    onNewChatClicked,

                                                ttsController = ttsController,

                                                availableSkills =
                                                    availableSkills,
                                            )

                                        false ->

                                            ModelDownloadStatusInfoPanel(
                                                model = selectedModel,
                                                task = task,
                                                modelManagerViewModel =
                                                    modelManagerViewModel,
                                            )
                                    }
                                }
                            }

                            viewedFile?.let { file ->

                                FileViewer(
                                    file = file,
                                    onDismissRequest = {
                                        viewedFile = null
                                    }
                                )
                            }

                            if (showImageViewer) {

                                Dialog(
                                    onDismissRequest = {
                                        showImageViewer = false
                                    },

                                    properties = DialogProperties(
                                        usePlatformDefaultWidth = false
                                    ),

                                ) {

                                    val dialogSnackbarHostState =
                                        remember {
                                            SnackbarHostState()
                                        }

                                    val pagerState =
                                        rememberPagerState(
                                            pageCount = {
                                                allImageViewerImages.size
                                            },

                                            initialPage = selectedImageIndex,
                                        )

                                    val scrollEnabled =
                                        remember {
                                            mutableStateOf(true)
                                        }

                                    Box(
                                        modifier = Modifier.fillMaxSize()
                                    ) {

                                        HorizontalPager(
                                            state = pagerState,

                                            userScrollEnabled =
                                                scrollEnabled.value,

                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Color.Black.copy(
                                                        alpha = 0.95f
                                                    )
                                                ),

                                        ) { page ->

                                            allImageViewerImages[page].let { image ->

                                                ZoomableImage(
                                                    bitmap =
                                                        image.asImageBitmap(),

                                                    pagerState = pagerState,

                                                    modifier =
                                                        Modifier.fillMaxSize(),
                                                )
                                            }
                                        }

                                        val curBitmap =
                                            allImageViewerImages.getOrNull(
                                                pagerState.currentPage
                                            )

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.TopCenter)
                                                .padding(16.dp),

                                            horizontalArrangement =
                                                Arrangement.SpaceBetween,
                                        ) {

                                            IconButton(
                                                onClick = {
                                                    showImageViewer = false
                                                }
                                            ) {

                                                Icon(
                                                    Icons.AutoMirrored.Rounded.ArrowBack,

                                                    contentDescription =
                                                        stringResource(
                                                            R.string.close
                                                        ),

                                                    tint = Color.White,
                                                )
                                            }
                                        }

                                        val copySuccessMsg =
                                            stringResource(
                                                R.string.snackbar_copy_to_clipboard_success
                                            )

                                        val saveSuccessMsg =
                                            stringResource(
                                                R.string.snackbar_save_to_album_success
                                            )

                                        val saveFailedMsg =
                                            stringResource(
                                                R.string.snackbar_save_to_album_failed
                                            )

                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.BottomCenter)
                                                .padding(bottom = 24.dp),

                                            horizontalArrangement =
                                                Arrangement.SpaceEvenly,
                                        ) {

                                            IconButton(
                                                onClick = {

                                                    curBitmap?.let { bitmap ->

                                                        scope.launch {
                                                            context.shareBitmap(
                                                                bitmap
                                                            )
                                                        }
                                                    }
                                                },

                                                modifier = Modifier.size(64.dp),
                                            ) {

                                                Column(
                                                    horizontalAlignment =
                                                        Alignment.CenterHorizontally
                                                ) {

                                                    Icon(
                                                        Icons.Rounded.Share,

                                                        contentDescription =
                                                            stringResource(
                                                                R.string.share
                                                            ),

                                                        tint = Color.White,
                                                    )

                                                    Spacer(
                                                        modifier =
                                                            Modifier.height(4.dp)
                                                    )

                                                    Text(
                                                        text =
                                                            stringResource(
                                                                R.string.share
                                                            ),

                                                        color = Color.White,

                                                        fontSize = 12.sp,

                                                        textAlign =
                                                            TextAlign.Center,
                                                    )
                                                }
                                            }

                                            IconButton(
                                                onClick = {

                                                    curBitmap?.let { bitmap ->

                                                        scope.launch {

                                                            context.copyBitmapToClipboard(
                                                                bitmap
                                                            )

                                                            dialogSnackbarHostState.showSnackbar(
                                                                copySuccessMsg
                                                            )
                                                        }
                                                    }
                                                },

                                                modifier = Modifier.size(64.dp),
                                            ) {

                                                Column(
                                                    horizontalAlignment =
                                                        Alignment.CenterHorizontally
                                                ) {

                                                    Icon(
                                                        Icons.Rounded.ContentCopy,

                                                        contentDescription =
                                                            stringResource(
                                                                R.string.copy
                                                            ),

                                                        tint = Color.White,
                                                    )

                                                    Spacer(
                                                        modifier =
                                                            Modifier.height(4.dp)
                                                    )

                                                    Text(
                                                        text =
                                                            stringResource(
                                                                R.string.copy
                                                            ),

                                                        color = Color.White,

                                                        fontSize = 12.sp,

                                                        textAlign =
                                                            TextAlign.Center,
                                                    )
                                                }
                                            }

                                            IconButton(
                                                onClick = {

                                                    curBitmap?.let { bitmap ->

                                                        scope.launch {

                                                            val success =
                                                                context.saveBitmapToMediaStore(
                                                                    bitmap,
                                                                    "chat_image_${System.currentTimeMillis()}.png",
                                                                )

                                                            if (success) {

                                                                dialogSnackbarHostState.showSnackbar(
                                                                    saveSuccessMsg
                                                                )

                                                            } else {

                                                                dialogSnackbarHostState.showSnackbar(
                                                                    saveFailedMsg
                                                                )
                                                            }
                                                        }
                                                    }
                                                },

                                                modifier = Modifier.size(64.dp),
                                            ) {

                                                Column(
                                                    horizontalAlignment =
                                                        Alignment.CenterHorizontally
                                                ) {

                                                    Icon(
                                                        Icons.Rounded.Download,

                                                        contentDescription =
                                                            stringResource(
                                                                R.string.save
                                                            ),

                                                        tint = Color.White,
                                                    )

                                                    Spacer(
                                                        modifier =
                                                            Modifier.height(4.dp)
                                                    )

                                                    Text(
                                                        text =
                                                            stringResource(
                                                                R.string.save
                                                            ),

                                                        color = Color.White,

                                                        fontSize = 12.sp,

                                                        textAlign =
                                                            TextAlign.Center,
                                                    )
                                                }
                                            }
                                        }

                                        SnackbarHost(
                                            hostState =
                                                dialogSnackbarHostState,

                                            modifier =
                                                Modifier.align(
                                                    Alignment.BottomCenter
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------
// J.A.R.V.I.S. MARK II ANIMATED CONVERSATION CORE
// ----------------------------------------------------

@Composable
private fun JarvisConversationHeader(
    preparing: Boolean,
    inProgress: Boolean,
) {

    val accent = Color(0xFF31D2F5)

    val ringColor =
        if (preparing || inProgress) {
            Color(0xFF55E9FF)
        } else {
            accent
        }

    val status = when {
        preparing -> "INITIALISING MODEL"
        inProgress -> "PROCESSING RESPONSE"
        else -> "STANDBY"
    }

    val rotation by rememberInfiniteTransition(
        label = "jarvisCore"
    ).animateFloat(
        initialValue = 0f,

        targetValue = 360f,

        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 5000,
                easing = LinearEasing
            ),

            repeatMode = RepeatMode.Restart,
        ),

        label = "jarvisRotation",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0A1A29))
            .padding(
                horizontal = 20.dp,
                vertical = 10.dp
            ),

        verticalAlignment = Alignment.CenterVertically,

        horizontalArrangement = Arrangement.spacedBy(16.dp),

    ) {

        Canvas(
            modifier = Modifier.size(80.dp)
        ) {

            val radius = size.minDimension / 2f

            // Central blue glow.

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = 0.48f),
                        Color.Transparent
                    ),

                    center = center,

                    radius = radius,
                ),

                radius = radius,
            )

            // Outer stationary ring.

            drawCircle(
                color = accent.copy(alpha = 0.3f),

                radius = radius * 0.94f,

                style = Stroke(
                    width = 1.dp.toPx()
                ),
            )

            // Inner stationary ring.

            drawCircle(
                color = accent.copy(alpha = 0.85f),

                radius = radius * 0.32f,

                style = Stroke(
                    width = 1.5.dp.toPx()
                ),
            )

            // Rotating outer and inner rings.

            for (i in 0..3) {

                val r = radius * 0.86f

                drawArc(
                    color = ringColor,

                    startAngle = rotation + i * 90f,

                    sweepAngle = 57f,

                    useCenter = false,

                    topLeft = Offset(
                        center.x - r,
                        center.y - r
                    ),

                    size = Size(
                        r * 2f,
                        r * 2f
                    ),

                    style = Stroke(
                        width = 2.dp.toPx()
                    ),
                )

                val inner = radius * 0.63f

                drawArc(
                    color = Color(0xFF258FFF),

                    startAngle = -rotation + i * 90f,

                    sweepAngle = 43f,

                    useCenter = false,

                    topLeft = Offset(
                        center.x - inner,
                        center.y - inner
                    ),

                    size = Size(
                        inner * 2f,
                        inner * 2f
                    ),

                    style = Stroke(
                        width = 2.dp.toPx()
                    ),
                )
            }

            // Central illuminated point.

            drawCircle(
                color = Color(0xFFD1FBFF),

                radius = radius * 0.13f
            )
        }

        Column(
            modifier = Modifier.weight(1f)
        ) {

            Text(
                text = "J.A.R.V.I.S.",

                color = accent,

                fontSize = 22.sp,

                fontWeight = FontWeight.SemiBold,

                letterSpacing = 3.sp,
            )

            Spacer(
                modifier = Modifier.height(6.dp)
            )

            Text(
                text = status,

                color = Color(0xFFB4D4E5),

                fontSize = 12.sp,

                letterSpacing = 1.2.sp,
            )
        }
    }
}

// ----------------------------------------------------
// CHAT HISTORY RESTORATION
// ----------------------------------------------------

private fun buildFirstMessageWithHistory(
    history: List<ChatMessage>,
    originalShortMessage: ChatMessageText,
): ChatMessageText? {

    val prefix =
        history
            .mapNotNull {

                when (it) {

                    is ChatMessageText ->

                        if (it.side == ChatSide.USER) {
                            "User:\n${it.content}"
                        } else {
                            "Model:\n${it.content}"
                        }

                    else -> null
                }
            }
            .joinToString("\n\n")

    if (prefix.isEmpty()) {
        return null
    }

    return ChatMessageText(
        content =
            "$prefix\n\nUser:\n${originalShortMessage.content}",

        side = originalShortMessage.side,

        latencyMs = originalShortMessage.latencyMs,

        isMarkdown = originalShortMessage.isMarkdown,

        llmBenchmarkResult =
            originalShortMessage.llmBenchmarkResult,

        accelerator = originalShortMessage.accelerator,

        hideSenderLabel = originalShortMessage.hideSenderLabel,

        data = originalShortMessage.data,
    )
}
