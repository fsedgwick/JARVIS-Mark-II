/*
 * Copyright 2025 Google LLC
 * Modified for J.A.R.V.I.S. Mark II.
 *
 * Licensed under the Apache License, Version 2.0
 * http://www.apache.org/licenses/LICENSE-2.0
 */

package com.google.ai.edge.gallery.ui.home

import com.google.ai.edge.gallery.ui.common.asr.chooseInitialVoice
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.tos.AppTosDialog
import com.google.ai.edge.gallery.ui.common.tos.TosViewModel
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

private val JarvisBackground = Color(0xFF030A14)
private val JarvisBlue = Color(0xFF35D5FF)
private val JarvisPanel = Color(0xFF0A1929)
private val JarvisText = Color(0xFFD7F3FF)
private val JarvisMuted = Color(0xFF8CAEC2)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    modelManagerViewModel: ModelManagerViewModel,
    tosViewModel: TosViewModel,
    navigateToTaskScreen: (Task) -> Unit,
    onModelsClicked: () -> Unit,
    onNotificationsClicked: () -> Unit,
    enableAnimation: Boolean,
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

    // This flag belongs to the Home back stack entry. Back from chat must still
    // reach Settings, even after a configuration change or a model refresh.
    var launchHandled by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val chatTask = tasks.find { it.id == "llm_chat" }
    val visionTask = tasks.find { it.id == "llm_ask_image" }
    val audioTask = tasks.find { it.id == "llm_ask_audio" }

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

                    Spacer(Modifier.height(24.dp))

                    JarvisCore(enableAnimation)

                    Spacer(Modifier.height(24.dp))

                    Text(
                        text = "MARK II",
                        color = JarvisBlue,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 8.sp
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = if (uiState.loadingModelAllowlist)
                            "Loading models..."
                        else if (chatTask != null)
                            "Ready to assist"
                        else
                            "Conversation unavailable",
                        color = JarvisMuted,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(28.dp))

                    if (uiState.loadingModelAllowlist) {
                        CircularProgressIndicator(
                            color = JarvisBlue
                        )
                    } else {
                        JarvisModelSetup(modelManagerViewModel, uiState) {
                            if (!launchHandled && !showSettingsDialog && !showAllTools && chatTask != null) {
                                launchHandled = true
                                navigateToTaskScreen(chatTask)
                            }
                        }

                        Button(
                            onClick = {
                                launchHandled = true
                                chatTask?.let(navigateToTaskScreen)
                            },
                            enabled = chatTask != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = JarvisBlue,
                                contentColor = JarvisBackground
                            )
                        ) {
                            Text(
                                "START CONVERSATION",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp)
                        ) {

                            JarvisControl(
                                title = "VISION",
                                description = "Camera and images",
                                enabled = visionTask != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    visionTask?.let(navigateToTaskScreen)
                                }
                            )

                            JarvisControl(
                                title = "AUDIO",
                                description = "Audio analysis",
                                enabled = audioTask != null,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    audioTask?.let(navigateToTaskScreen)
                                }
                            )
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp)
                        ) {
                            JarvisControl(
                                title = "MODELS",
                                description = "Manage AI components",
                                modifier = Modifier.weight(1f),
                                onClick = onModelsClicked
                            )

                            JarvisControl(
                                title = "NOTIFICATIONS",
                                description = "App updates",
                                modifier = Modifier.weight(1f),
                                onClick = onNotificationsClicked
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        TextButton(
                            onClick = {
                                showAllTools = !showAllTools
                            }
                        ) {
                            Text(
                                if (showAllTools)
                                    "HIDE ADDITIONAL TOOLS"
                                else
                                    "VIEW ADDITIONAL TOOLS",
                                color = JarvisBlue
                            )
                        }

                        if (showAllTools) {
                            tasks.forEach { task ->
                                Spacer(Modifier.height(10.dp))

                                JarvisControl(
                                    title = task.label,
                                    description = task.shortDescription,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        navigateToTaskScreen(task)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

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
            onDismissed = {
                showSettingsDialog = false
            }
        )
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

@Composable
private fun JarvisCore(enableAnimation: Boolean) {

    val transition = rememberInfiniteTransition(
        label = "JarvisCore"
    )

    val animatedRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 10000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "CoreRotation"
    )

    val rotation = if (enableAnimation)
        animatedRotation
    else
        0f

    Canvas(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .fillMaxWidth()
            .aspectRatio(1f)
    ) {

        val radius = size.minDimension / 2f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF46DCFF),
                    Color(0xFF155A83),
                    Color.Transparent
                ),
                center = center,
                radius = radius * 0.70f
            ),
            radius = radius * 0.70f
        )

        drawCircle(
            color = JarvisBlue.copy(alpha = 0.2f),
            radius = radius * 0.94f,
            style = Stroke(width = 1.dp.toPx())
        )

        drawCircle(
            color = JarvisBlue.copy(alpha = 0.5f),
            radius = radius * 0.78f,
            style = Stroke(width = 2.dp.toPx())
        )

        for (i in 0 until 6) {
            val arcRadius = radius * 0.87f

            drawArc(
                color = JarvisBlue,
                startAngle = rotation + i * 60f,
                sweepAngle = 38f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(
                    center.x - arcRadius,
                    center.y - arcRadius
                ),
                size = androidx.compose.ui.geometry.Size(
                    arcRadius * 2,
                    arcRadius * 2
                ),
                style = Stroke(width = 3.dp.toPx())
            )
        }

        for (i in 0 until 4) {
            val arcRadius = radius * 0.65f

            drawArc(
                color = Color(0xFF188EFC),
                startAngle = -rotation + i * 90f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(
                    center.x - arcRadius,
                    center.y - arcRadius
                ),
                size = androidx.compose.ui.geometry.Size(
                    arcRadius * 2,
                    arcRadius * 2
                ),
                style = Stroke(width = 4.dp.toPx())
            )
        }

        drawCircle(
            color = JarvisBlue,
            radius = radius * 0.36f,
            style = Stroke(width = 3.dp.toPx())
        )

        drawCircle(
            color = Color(0xFFC4F8FF),
            radius = radius * 0.11f
        )
    }
}

@Composable
private fun JarvisControl(
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .border(
                1.dp,
                JarvisBlue.copy(alpha = 0.35f),
                RoundedCornerShape(16.dp)
            )
            .background(
                JarvisPanel,
                RoundedCornerShape(16.dp)
            )
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(18.dp)
    ) {
        Text(
            text = title,
            color = if (enabled) JarvisBlue else JarvisMuted,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = if (enabled) description else "Unavailable",
            color = JarvisText,
            fontSize = 12.sp
        )
    }
}
