/*
 * Copyright 2025 Google LLC
 * Modified for J.A.R.V.I.S. Mark II.
 *
 * Licensed under the Apache License, Version 2.0
 * http://www.apache.org/licenses/LICENSE-2.0
 */

package com.google.ai.edge.gallery.ui.home

import com.google.ai.edge.gallery.ui.common.asr.chooseInitialVoice
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.tos.AppTosDialog
import com.google.ai.edge.gallery.ui.common.tos.TosViewModel
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.modelmanager.buildAudioTabUiState
import com.google.ai.edge.gallery.ui.modelmanager.stopActiveVoicePreview
import com.google.ai.edge.gallery.ui.modelmanager.createAudioTabActions
import com.google.ai.edge.gallery.ui.modelmanager.observeAudioTabUiState
import com.google.ai.edge.gallery.ui.common.AudioSettingsPanel

private val JarvisBackground = Color(0xFF030A14)
private val JarvisBlue = Color(0xFF35D5FF)
private val JarvisMuted = Color(0xFF8CAEC2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modelManagerViewModel: ModelManagerViewModel,
    tosViewModel: TosViewModel,
    navigateToTaskScreen: (Task) -> Unit,
    onModelsClicked: () -> Unit,
    onNotificationsClicked: () -> Unit,
    openApp: (Page) -> Unit,
    hosted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val uiState by modelManagerViewModel.uiState.collectAsState()
    val tasks = uiState.tasks

    var showSettingsDialog by remember {
        mutableStateOf(false)
    }

    var showTosDialog by remember {
        mutableStateOf(!tosViewModel.getIsTosAccepted())
    }

    var showAllTools by remember {
        mutableStateOf(false)
    }

    var launchHandled by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val chatTask = tasks.find { it.id == "llm_chat" }
    val audioTask = tasks.find { it.id == "llm_ask_audio" }
    val manual = if(!hosted && !showTosDialog) com.google.ai.edge.gallery.ui.workshop.rememberWorkshop() else null
    val canStart = !hosted && !launchHandled && !showSettingsDialog && manual?.visible!=true && chatTask!=null
    var voiceOptions by remember { mutableStateOf(false) }
    val setup = if (!showTosDialog && !uiState.loadingModelAllowlist) {
        JarvisModelSetup(modelManagerViewModel, uiState,canStart) {
            if (canStart) {
                launchHandled=true
                openApp(Page.HOME)
            }
        }
    } else null

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = JarvisBackground
    ) { innerPadding ->

        if (!showTosDialog) {

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF071725),
                                JarvisBackground,
                                Color(0xFF02060D)
                            )
                        )
                    ),
                contentAlignment = Alignment.TopCenter
            ) {

                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "J.A.R.V.I.S.",
                            color = JarvisBlue,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 3.sp
                        )

                        TextButton(
                            onClick = { showSettingsDialog = true }
                        ) {
                            Text("SETTINGS", color = JarvisBlue)
                        }
                    }

                    Spacer(Modifier.height(56.dp))
                    Text("APPLICATIONS",color=JarvisMuted,letterSpacing=3.sp,fontSize=12.sp,
                        modifier=Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    AppGrid { page ->
                        val ready=chatTask?.models?.any {
                            it.name.equals("Gemma-4-E2B-it",true) &&
                                uiState.modelDownloadStatus[it.name]?.status==
                                    com.google.ai.edge.gallery.data.ModelDownloadStatusType.SUCCEEDED
                        }==true
                        when {
                            page==Page.WORKSHOP && manual!=null && !ready -> {
                                manual.message="Manual design • Set up Chatbot in Settings for voice commands."
                                manual.visible=true
                            }
                            chatTask==null -> showSettingsDialog=true
                            else -> {
                                launchHandled=true
                                openApp(page)
                            }
                        }
                    }
                }
            }
        }
    }

    if(manual!=null) com.google.ai.edge.gallery.ui.workshop.Workshop(manual)

    if (showTosDialog) {
        val context = LocalContext.current
        AppTosDialog(
            onVoiceChoice = { context.chooseInitialVoice(it) },
            onTosAccepted = {
                context.queueFirstLaunchSetup()
                showTosDialog = false
                tosViewModel.acceptTos()
            }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            curThemeOverride =
                modelManagerViewModel.readThemeOverride(),
            curFirebaseAnalytics =
                modelManagerViewModel.readFirebaseAnalytics(),
            modelManagerViewModel = modelManagerViewModel,
            launcherTools = {
                val tabletContext=LocalContext.current
                Text("Tablet controls",style=MaterialTheme.typography.titleMedium)
                Text("Try “Go home”, “Scroll down”, “Tap Search” or focus a text field and say “Type hello”. Dictation does not press Send.",style=MaterialTheme.typography.bodySmall)
                Text("Say “Open YouTube” or “Volume down”. For Back, Home, scrolling, tapping and typing, enable JARVIS Tablet Controls in Android Accessibility settings.",style=MaterialTheme.typography.bodySmall)
                Text("This allows reading the active screen on command and acting in other apps. Screen text stays on your tablet. Nearby voices can control an unlocked tablet. Turn the service off in Accessibility to revoke access.",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={ tabletContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open Accessibility settings") }
                HorizontalDivider()
                Text("Models & audio",style=MaterialTheme.typography.titleMedium)
                if(uiState.loadingModelAllowlist) CircularProgressIndicator()
                setup?.invoke()
                if(chatTask!=null) TextButton(onClick={ voiceOptions=true }) { Text("Voice and microphone") }
                TextButton(onClick={showSettingsDialog=false; onModelsClicked()}) { Text("Manage models") }
                TextButton(enabled=audioTask!=null,onClick={
                    showSettingsDialog=false
                    audioTask?.let(navigateToTaskScreen)
                }) { Text("Audio analysis") }
                TextButton(onClick={showSettingsDialog=false; onNotificationsClicked()}) { Text("Notifications") }
                TextButton(onClick={showAllTools=!showAllTools}) {
                    Text(if(showAllTools) "Hide other tools" else "Vision and other tools")
                }
                if(showAllTools) tasks.filter { it!=chatTask && it!=audioTask }.forEach { task ->
                    TextButton(onClick={showSettingsDialog=false; navigateToTaskScreen(task)}) { Text(task.label) }
                }
                HorizontalDivider()
            },
            onDismissed = {
                showSettingsDialog = false
            }
        )
    }

    if (voiceOptions && showSettingsDialog && chatTask!=null) {
        val audio by remember(modelManagerViewModel,chatTask) {
            modelManagerViewModel.observeAudioTabUiState(chatTask)
        }.collectAsState(remember(modelManagerViewModel,chatTask) { modelManagerViewModel.buildAudioTabUiState(chatTask) })
        val actions=remember(modelManagerViewModel,chatTask) { modelManagerViewModel.createAudioTabActions(chatTask) }
        DisposableEffect(Unit) { onDispose { modelManagerViewModel.stopActiveVoicePreview() } }
        AlertDialog(onDismissRequest={ voiceOptions=false },
            title={ Text("Voice and microphone") },
            text={ AudioSettingsPanel(audio,actions,Modifier.heightIn(max=480.dp)) },
            confirmButton={ TextButton(onClick={ voiceOptions=false }) { Text("Done") } })
    }

    if (uiState.loadingModelAllowlistError.isNotEmpty()) {
        AlertDialog(
            title = {
                Text(uiState.loadingModelAllowlistError)
            },
            text = {
                Text("Unable to load the model list.")
            },
            onDismissRequest = {
                modelManagerViewModel.clearLoadModelAllowlistError()
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        modelManagerViewModel.loadModelAllowlist()
                    }
                ) {
                    Text("Retry")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        modelManagerViewModel.clearLoadModelAllowlistError()
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
