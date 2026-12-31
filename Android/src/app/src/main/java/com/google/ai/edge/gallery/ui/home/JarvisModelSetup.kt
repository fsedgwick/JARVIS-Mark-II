package com.google.ai.edge.gallery.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.text.format.Formatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatus
import com.google.ai.edge.gallery.data.ModelDownloadStatusType as Status
import com.google.ai.edge.gallery.services.tts.TtsModelIdentifier
import com.google.ai.edge.gallery.ui.common.ModelDownloadGatesHost
import com.google.ai.edge.gallery.ui.common.rememberModelDownloadGates
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerUiState
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

private const val KOKORO = TtsModelIdentifier.MEDIAPIPE_KOKORO_82M

private const val PENDING = "pending_models"
private fun Context.setupPreferences() = getSharedPreferences("jarvis_setup", Context.MODE_PRIVATE)

// Only the first-run terms acceptance schedules setup. An upgrade or deletion must not trigger it.
internal fun Context.queueFirstLaunchSetup() {
  setupPreferences().edit().putBoolean(PENDING, true).apply()
}

internal fun initialSetupQueue(pending: Boolean, models: Map<String, Status?>): List<String> =
  if (pending) models.filterValues { it == Status.NOT_DOWNLOADED }.keys.toList() else emptyList()

internal fun needsJarvisDownload(status: Status?) =
  status == Status.NOT_DOWNLOADED || status == Status.PARTIALLY_DOWNLOADED || status == Status.FAILED

// Re-evaluate after Wi-Fi or access prompts. Never expand the list the user approved.
internal fun approvedSetupDownloads(approved: List<String>, statuses: Map<String, ModelDownloadStatus>) =
  approved.distinct().filter { needsJarvisDownload(statuses[it]?.status) }

private fun Context.onSetupWifi(): Boolean {
  val manager = getSystemService(ConnectivityManager::class.java) ?: return false
  val network = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
  return network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
    network.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
    network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

internal fun setupComplete(chat: Status?, voice: Status?) =
  chat == Status.SUCCEEDED && voice == Status.SUCCEEDED

@Composable
internal fun JarvisModelSetup(
  manager: ModelManagerViewModel,
  state: ModelManagerUiState,
  canStart: Boolean,
  onReady: () -> Unit,
): (@Composable () -> Unit)? {
  if (state.loadingModelAllowlistError.isNotEmpty()) return null
  val checked by manager.speechDownloadsChecked.collectAsState()
  if (!checked) return null
  val context = LocalContext.current
  val task = state.tasks.firstOrNull { it.id == "llm_chat" }
  val gemma = task?.models?.firstOrNull { it.name.equals("Gemma-4-E2B-it", ignoreCase = true) }
  val kokoro = state.supplementaryModels.firstOrNull { it.ttsProfile?.engineModelId == KOKORO }
  val models = listOfNotNull(gemma, kokoro)
  val statuses = state.modelDownloadStatus
  val prefs = remember(context) { context.setupPreferences() }
  var queued by remember {
    mutableStateOf(initialSetupQueue(
      prefs.getBoolean(PENDING, false), models.associate { it.name to statuses[it.name]?.status }
    ))
  }
  fun clearQueue() {
    queued = emptyList()
    prefs.edit().remove(PENDING).apply()
  }
  if (setupComplete(gemma?.let { statuses[it.name]?.status }, kokoro?.let { statuses[it.name]?.status })) {
    val latestReady by rememberUpdatedState(onReady)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle,canStart) {
      clearQueue()
      lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { latestReady() }
    }
    return null
  }
  val missing = models.filter { needsJarvisDownload(statuses[it.name]?.status) }
  val gates = rememberModelDownloadGates(manager)
  ModelDownloadGatesHost(gates)
  var checking by remember { mutableStateOf(false) }
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  LaunchedEffect(queued, lifecycle, missing.map { it.name }) {
    if (queued.isEmpty()) {
      prefs.edit().remove(PENDING).apply()
      return@LaunchedEffect
    }
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      val requested = missing.filter { it.name in queued }
      if (requested.isEmpty()) {
        clearQueue()
        return@repeatOnLifecycle
      }
      while (!context.onSetupWifi()) delay(2000)
      clearQueue()
      checking = true
      fun abort() {
        requested.forEach(manager::forgetUserStartedDownload)
        checking = false
      }
      gates.runAll(
        memoryCheckModel = requested.maxByOrNull { it.minDeviceMemoryInGb ?: 0 },
        modelsToDownload = requested,
        onAborted = ::abort,
        onPassed = {
          if (!context.onSetupWifi()) {
            abort()
            queued = requested.map { it.name }
          } else {
            val allowed = approvedSetupDownloads(
              requested.map { it.name }, manager.uiState.value.modelDownloadStatus
            )
            for (model in requested) {
              if (model.name !in allowed) continue
              if (model === kokoro) {
                manager.downloadModel(null, model.copy().apply { fromOfflineSetup = true })
              } else {
                manager.downloadModel(task, model)
              }
            }
            checking = false
          }
        },
      )
    }
  }

  return {
    Card(modifier = Modifier.fillMaxWidth()) {
      Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("JARVIS • Offline setup", style = MaterialTheme.typography.titleMedium)
        if (gemma == null) Text("Gemma 4 E2B is missing from this device’s catalogue.")
        if (kokoro == null) Text("Kokoro is missing from this device’s catalogue.")
        for (model in models) SetupProgress(model, statuses[model.name])
        if (missing.isNotEmpty()) {
          val size = Formatter.formatFileSize(context, missing.sumOf { it.downloadInfo.totalBytes })
          Text("Start on unmetered Wi-Fi. Stay connected until both downloads finish.")
          if (kokoro in missing && !manager.ttsSettingsRepository.hasUserExplicitTtsSelection()) {
            Text("Enable spoken replies with a British male voice when available.")
          }
          if (queued.isNotEmpty()) {
            Text("Waiting for unmetered Wi-Fi. Keep this screen open.")
            TextButton(onClick = { clearQueue() }) { Text("Cancel setup") }
          } else {
            Button(
              enabled = !checking,
              onClick = { queued = missing.map { it.name } },
            ) {
              Text(if (checking) "Checking access…" else "Download missing models ($size)")
            }
          }
        }
      }
    }
    Spacer(Modifier.height(16.dp))
  }
}

@Composable
private fun SetupProgress(model: Model, download: ModelDownloadStatus?) {
  val label = when (download?.status) {
    Status.SUCCEEDED -> "Ready"
    Status.IN_PROGRESS -> "Downloading"
    Status.UNZIPPING -> "Installing"
    Status.FAILED ->
      if (download.authError != null) "Retry to sign in or review model terms."
      else download.errorMessage.ifBlank { "Download failed. Try again." }
    Status.PARTIALLY_DOWNLOADED -> "Paused"
    Status.UNAVAILABLE -> "Unavailable on this device"
    Status.NOT_DOWNLOADED -> "Needed"
    null -> "Checking…"
  }
  Text("${model.name} • $label")
  if (download?.status == Status.IN_PROGRESS) {
    if (download.totalBytes > 0) {
      LinearProgressIndicator(
        progress = { (download.receivedBytes.toFloat() / download.totalBytes).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
      )
    } else {
      LinearProgressIndicator(Modifier.fillMaxWidth())
    }
  }
}
