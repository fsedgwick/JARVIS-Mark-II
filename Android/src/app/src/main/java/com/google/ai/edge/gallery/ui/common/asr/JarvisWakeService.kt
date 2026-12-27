package com.google.ai.edge.gallery.ui.common.asr

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.ai.edge.gallery.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState

private const val VOICE_SETTING = "auto_start"
private fun Context.voiceSettings() = getSharedPreferences("jarvis_voice", Context.MODE_PRIVATE)

private const val INITIAL_VOICE = "initial_voice"

internal fun Context.chooseInitialVoice(enabled: Boolean) {
  val prefs = voiceSettings()
  if (!prefs.contains(VOICE_SETTING)) {
    prefs.edit().putBoolean(INITIAL_VOICE, enabled).putBoolean(VOICE_SETTING, enabled).apply()
  }
}

internal fun Context.disableBackgroundVoice() {
  voiceSettings().edit().remove(INITIAL_VOICE).putBoolean(VOICE_SETTING, false).apply()
  JarvisWakeService.stop()
}

internal enum class WakeSetup { ASK, REQUEST, START, NONE }

internal fun wakeSetup(saved: Boolean?, ready: Boolean, resumed: Boolean, permitted: Boolean, initial: Boolean = false): WakeSetup =
  when {
    !ready || !resumed || saved == false -> WakeSetup.NONE
    saved == true && initial -> WakeSetup.REQUEST
    saved == null || !permitted -> WakeSetup.ASK
    else -> WakeSetup.START
  }

// The existing chat owns the model and microphone. This service only extends that
// live session. Never recreate a listener from a boot broadcast or a sticky restart.
class JarvisWakeService : Service() {
  companion object {
    private const val CHANNEL = "jarvis_background_voice"
    private const val STOP = "com.jarvis.markii.STOP_VOICE"
    private var instance: JarvisWakeService? = null
    var running by mutableStateOf(false)
      private set
    private var onEnd: (() -> Unit)? = null
    private var background = false
    private var listening = false

    private var history: (() -> List<BubbleLine>)? = null

    internal fun start(context: Context, messages: () -> List<BubbleLine>, ended: () -> Unit) {
      history = messages
      if (onEnd != null) return
      onEnd = ended
      try {
        context.startForegroundService(Intent(context, JarvisWakeService::class.java))
      } catch (_: RuntimeException) {
        stop()
      }
    }

    fun stop() {
      val callback = onEnd
      onEnd = null
      history = null
      running = false
      listening = false
      background = false
      instance?.apply { hide(); stopSelf() }
      callback?.invoke()
    }

    fun setBackground(value: Boolean) {
      background = value
      if (!value) instance?.hide()
    }

    fun showListening(value: Boolean, draft: String = "") {
      val opening = value && !listening
      listening = value
      val service = instance ?: return
      if (opening) service.dismissed = false
      if (!value || !background || service.dismissed) return
      val text = draft.ifBlank { "Listening…" }
      if (opening || service.live != text) {
        service.live = text
        service.render(true)
      }
    }

    fun chatChanged() {
      instance?.let { if (it.bubble != null) it.render(false) }
    }

    fun discardDraft() {
      instance?.apply { if (live.isNotEmpty()) hide() }
    }

    fun submitted() {
      instance?.apply {
        live = ""
        if (!dismissed) render(true)
      }
    }
  }

  private var bubble: JarvisBubble? = null
  private var dismissed = false
  private var live = ""
  private val screenOff = object : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { hide() }
  }

  override fun onCreate() {
    super.onCreate()
    registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF))
  }

  private var lock: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?) = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    instance = this
    if (intent?.action == STOP) {
      disableBackgroundVoice()
      return START_NOT_STICKY
    }
    if (onEnd == null ||
      checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
    ) {
      stop()
      return START_NOT_STICKY
    }
    try {
      val manager = getSystemService(NotificationManager::class.java)
      manager.createNotificationChannel(NotificationChannel(CHANNEL, "JARVIS voice", NotificationManager.IMPORTANCE_LOW))
      check(manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE)
      val stopIntent = PendingIntent.getService(this, 0,
        Intent(this, JarvisWakeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
      val notification = Notification.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.jarvis_monochrome)
        .setContentTitle("JARVIS • Background voice")
        .setContentText("Microphone active • Say Hey Jarvis")
        .setOngoing(true)
        .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        .addAction(Notification.Action.Builder(null, "Stop listening", stopIntent).build())
        .setDeleteIntent(stopIntent)
        .build()
      startForeground(7381, notification)
      if (lock == null) {
        lock = getSystemService(PowerManager::class.java)
          .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JARVIS:VoiceSession")
        lock?.acquire()
      }
      running = true
    } catch (_: RuntimeException) {
      stop()
    }
    return START_NOT_STICKY
  }

  private fun hide() {
    bubble?.close()
    bubble = null
    live = ""
  }

  private fun render(open: Boolean) {
    if (!shouldShowWakeLogo(running, background, open || bubble != null, Settings.canDrawOverlays(this)) ||
      !getSystemService(PowerManager::class.java).isInteractive ||
      getSystemService(KeyguardManager::class.java).isKeyguardLocked
    ) {
      hide()
      return
    }
    if (bubble == null) {
      val display = getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) ?: return
      val overlay = createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
      val window = JarvisBubble(overlay) {
        dismissed = true
        hide()
      }
      if (!window.show()) return
      bubble = window
    }
    bubble?.update(history?.invoke().orEmpty(), live)
  }

  override fun onDestroy() {
    if (instance === this) {
      instance = null
      stop()
    }
    unregisterReceiver(screenOff)
    hide()
    lock?.let { if (it.isHeld) it.release() }
    super.onDestroy()
  }
}

internal fun shouldShowWakeLogo(active: Boolean, background: Boolean, listening: Boolean, allowed: Boolean) =
  active && background && listening && allowed

@Composable
internal fun BackgroundVoiceControl(ready: Boolean, enableSpeech: () -> Unit, onStart: () -> Unit) {
  val context = LocalContext.current
  val prefs = remember(context) { context.voiceSettings() }
  val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
  val resumed = lifecycle == Lifecycle.State.RESUMED
  var handled by remember { mutableStateOf(false) }
  var pending by remember { mutableStateOf(false) }
  var confirm by remember { mutableStateOf(false) }
  var warning by remember { mutableStateOf("") }
  val permissions = remember {
    if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    else arrayOf(Manifest.permission.RECORD_AUDIO)
  }
  fun permitted() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
  val grants = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
    if (permitted()) {
      enableSpeech()
      pending = true
    } else {
      prefs.edit().remove(INITIAL_VOICE).putBoolean(VOICE_SETTING, false).apply()
      warning = "Microphone and notification access are needed for background voice."
    }
  }

  // Start only from a visible, ready chat. Permission dialogs may temporarily pause it.
  LaunchedEffect(ready, resumed, pending) {
    if (pending && ready && resumed) {
      pending = false
      if (permitted()) {
        prefs.edit().putBoolean(VOICE_SETTING, true).apply()
        onStart()
      }
    } else if (!handled && ready && resumed) {
      handled = true
      val saved = if (prefs.contains(VOICE_SETTING)) prefs.getBoolean(VOICE_SETTING, false) else null
      when (wakeSetup(saved, ready, resumed, permitted(), prefs.getBoolean(INITIAL_VOICE, false))) {
        WakeSetup.REQUEST -> {
          prefs.edit().remove(INITIAL_VOICE).apply()
          grants.launch(permissions)
        }
        WakeSetup.ASK -> confirm = true
        WakeSetup.START -> onStart()
        WakeSetup.NONE -> Unit
      }
    }
  }
  fun decline() {
    confirm = false
    prefs.edit().remove(INITIAL_VOICE).putBoolean(VOICE_SETTING, false).apply()
  }
  val power = remember(context) { context.getSystemService(PowerManager::class.java) }
  var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
  var unrestricted by remember { mutableStateOf(power.isIgnoringBatteryOptimizations(context.packageName)) }
  var showGuide by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
  val running = JarvisWakeService.running
  fun refresh() {
    canOverlay = Settings.canDrawOverlays(context)
    unrestricted = power.isIgnoringBatteryOptimizations(context.packageName)
  }
  LaunchedEffect(running, resumed) {
    if (!resumed) return@LaunchedEffect
    refresh()
  }
  val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    refresh()
  }
  fun openSettings(action: String) {
    val uri = Uri.fromParts("package", context.packageName, null)
    runCatching { settings.launch(Intent(action, uri)) }
      .onFailure { warning = "Open JARVIS in Android Settings to adjust these options." }
  }
  fun finishGuide() {
    showGuide = false
  }

  androidx.compose.foundation.layout.Row {
    TextButton(enabled = ready || running, onClick = {
      if (running) context.disableBackgroundVoice() else confirm = true
    }) { Text(if (running) "STOP BACKGROUND VOICE" else "BACKGROUND VOICE") }
    if (running) TextButton(onClick = { showGuide = true }) { Text("SETUP") }
  }
  if (running && showGuide) AlertDialog(
    onDismissRequest = { finishGuide() },
    title = { Text("Hey Jarvis is ready") },
    text = {
      androidx.compose.foundation.layout.Column {
        Text("You can now leave chat open in Recents and lock your screen. These Android options are optional.")
        if (canOverlay) Text("Conversation bubble allowed")
        else {
          Text("Show your question and reply over other apps. Tap to view this chat.")
          TextButton(onClick = { openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }) {
            Text("Allow conversation bubble")
          }
        }
        if (unrestricted) Text("Battery optimisation already disabled")
        else {
          Text("If listening stops when locked, choose Battery → Unrestricted in app settings. This uses extra power.")
          TextButton(onClick = { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }) {
            Text("Review battery settings")
          }
        }
        if (warning.isNotBlank()) Text(warning)
      }
    },
    confirmButton = { TextButton(onClick = { finishGuide() }) { Text("Done") } }
  )
  if (warning.isNotBlank()) Text(warning)
  if (confirm) AlertDialog(
    onDismissRequest = { decline() },
    title = { Text("Automatically listen for “Hey Jarvis”?") },
    text = { Text("Hands-free and spoken replies will turn on. Listening starts whenever this chat is ready and continues while locked or in other apps. The microphone stays active and uses extra battery. Anyone nearby can ask questions and hear replies from this chat, even while locked. Eligible questions go to Bing and Wikipedia. Stop from the notification to turn off automatic listening. Keep this chat open in Recents.") },
    dismissButton = { TextButton(onClick = { decline() }) { Text("Not now") } },
    confirmButton = {
      TextButton(onClick = {
        confirm = false
        warning = ""
        grants.launch(permissions)
      }) { Text("Enable automatically") }
    }
  )
}
