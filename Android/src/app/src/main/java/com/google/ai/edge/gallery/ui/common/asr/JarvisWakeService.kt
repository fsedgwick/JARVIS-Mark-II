package com.google.ai.edge.gallery.ui.common.asr

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.ai.edge.gallery.R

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

    fun start(context: Context, ended: () -> Unit) {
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
      running = false
      listening = false
      background = false
      instance?.apply { updateLogo(); stopSelf() }
      callback?.invoke()
    }

    fun setBackground(value: Boolean) {
      background = value
      instance?.updateLogo()
    }

    fun showListening(value: Boolean) {
      if (listening == value) return
      listening = value
      instance?.updateLogo()
    }
  }

  private var logo: ImageView? = null
  private var lock: PowerManager.WakeLock? = null

  override fun onBind(intent: Intent?) = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    instance = this
    if (intent?.action == STOP || onEnd == null ||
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

  private fun updateLogo() {
    val windows = getSystemService(WindowManager::class.java)
    val visible = shouldShowWakeLogo(running, background, listening, Settings.canDrawOverlays(this))
    if (!visible) {
      logo?.let { runCatching { windows.removeViewImmediate(it) } }
      logo = null
    } else if (logo == null) {
      val density = resources.displayMetrics.density
      val size = (60 * density).toInt()
      val image = ImageView(this).apply {
        setImageResource(R.drawable.jarvis_themed)
        setColorFilter(Color.CYAN)
        contentDescription = "JARVIS listening"
        background = GradientDrawable().apply {
          shape = GradientDrawable.OVAL
          setColor(Color.rgb(5, 18, 35))
          setStroke((2 * density).toInt(), Color.CYAN)
        }
      }
      val params = WindowManager.LayoutParams(size, size,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT).apply {
          gravity = Gravity.BOTTOM or Gravity.END
          x = (18 * density).toInt()
          y = (28 * density).toInt()
          alpha = 0.78f
        }
      runCatching { windows.addView(image, params) }.onSuccess { logo = image }
    }
  }

  override fun onDestroy() {
    if (instance === this) {
      instance = null
      stop()
    }
    logo?.let { runCatching { getSystemService(WindowManager::class.java).removeViewImmediate(it) } }
    lock?.let { if (it.isHeld) it.release() }
    super.onDestroy()
  }
}

internal fun shouldShowWakeLogo(active: Boolean, background: Boolean, listening: Boolean, allowed: Boolean) =
  active && background && listening && allowed

@Composable
internal fun BackgroundVoiceControl(onStart: () -> Unit) {
  val context = LocalContext.current
  var confirm by remember { mutableStateOf(false) }
  var warning by remember { mutableStateOf("") }
  val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    if (it) onStart() else warning = "Allow notifications for the Stop control."
  }
  var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
  val overlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
    canOverlay = Settings.canDrawOverlays(context)
  }
  TextButton(onClick = {
    if (JarvisWakeService.running) JarvisWakeService.stop() else confirm = true
  }) { Text(if (JarvisWakeService.running) "STOP BACKGROUND VOICE" else "BACKGROUND VOICE") }
  if (JarvisWakeService.running && !canOverlay) {
    TextButton(onClick = {
      runCatching {
        overlay.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
      }.onFailure { warning = "Overlay settings unavailable. Voice can still work." }
    }) { Text("ALLOW FLOATING LOGO") }
  }
  if (warning.isNotBlank()) Text(warning)
  if (confirm) AlertDialog(
    onDismissRequest = { confirm = false },
    title = { Text("Listen while locked or in other apps?") },
    text = { Text("The microphone stays active and uses extra battery. Anyone nearby can ask questions and hear replies from this chat, even while locked. Eligible questions go to Bing and Wikipedia. Stop from the notification. Keep this chat open in Recents.") },
    dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    confirmButton = {
      TextButton(onClick = {
        confirm = false
        warning = ""
        if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else onStart()
      }) { Text("Start listening") }
    }
  )
}
