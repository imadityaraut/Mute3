package com.aditya.mutebutton

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "com.aditya.mutebutton.STOP"
        private const val CHANNEL_ID = "mute_button"
        private const val NOTIF_ID = 1
        private const val HIDE_DELAY_MS = 4000L
        private const val STREAM = AudioManager.STREAM_MUSIC
    }

    private lateinit var wm: WindowManager
    private lateinit var audio: AudioManager
    private lateinit var root: FrameLayout
    private lateinit var icon: ImageView
    private lateinit var params: WindowManager.LayoutParams
    private val handler = Handler(Looper.getMainLooper())
    private var attached = false
    private val sizePx by lazy { dp(56) }

    private val hideRunnable = Runnable { hide() }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            handlePlayback(configs)
        }
    }

    // Keeps the icon in sync when the volume is changed with the hardware keys
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (attached) updateAppearance(false)
        }
    }

    override fun onCreate() {
        super.onCreate()
        startAsForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        buildButton()
        audio.registerAudioPlaybackCallback(playbackCallback, handler)
        ContextCompat.registerReceiver(
            this, volumeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        handlePlayback(audio.activePlaybackConfigurations)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs.setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::audio.isInitialized) {
            audio.unregisterAudioPlaybackCallback(playbackCallback)
            try { unregisterReceiver(volumeReceiver) } catch (_: Exception) {}
            hide()
        }
        super.onDestroy()
    }

    // ---------- Playback detection ----------

    private fun handlePlayback(configs: List<AudioPlaybackConfiguration>) {
        val mediaPlaying = configs.any {
            val usage = it.audioAttributes.usage
            usage == AudioAttributes.USAGE_MEDIA || usage == AudioAttributes.USAGE_GAME
        }
        if (mediaPlaying) {
            show()
        } else {
            handler.removeCallbacks(hideRunnable)
            handler.postDelayed(hideRunnable, HIDE_DELAY_MS)
        }
    }

    private fun show() {
        handler.removeCallbacks(hideRunnable)
        if (!attached) {
            updateAppearance(false)
            wm.addView(root, params)
            attached = true
        }
    }

    private fun hide() {
        if (attached) {
            try { wm.removeView(root) } catch (_: Exception) {}
            attached = false
        }
    }

    // ---------- Volume logic (always based on the real current volume) ----------

    private fun maxVolume() = audio.getStreamMaxVolume(STREAM)
    private fun currentVolume() = audio.getStreamVolume(STREAM)

    private fun targetVolume(): Int =
        if (Prefs.mode(this) == Prefs.MODE_MUTE) 0
        else (Prefs.level(this) / 100f * maxVolume()).roundToInt()

    private fun isLowered() = currentVolume() <= targetVolume()

    private fun toggleMute() {
        val target = targetVolume()
        val cur = currentVolume()
        if (cur > target) {
            Prefs.setRestoreVolume(this, cur)
            applyVolume(target)
        } else {
            var back = Prefs.restoreVolume(this)
            if (back <= target) back = (maxVolume() * 0.6f).roundToInt().coerceAtLeast(1)
            applyVolume(back.coerceIn(0, maxVolume()))
        }
        updateAppearance(true)
    }

    private fun applyVolume(target: Int) {
        // 1) Direct set (shows the system volume bar as visual confirmation)
        audio.setStreamVolume(STREAM, target, AudioManager.FLAG_SHOW_UI)

        // 2) If Android ignored it, step the volume with the same call the hardware keys use
        var guard = 0
        while (currentVolume() != target && guard < 40) {
            val before = currentVolume()
            audio.adjustStreamVolume(
                STREAM,
                if (before > target) AudioManager.ADJUST_LOWER else AudioManager.ADJUST_RAISE,
                0
            )
            if (currentVolume() == before) break
            guard++
        }

        // 3) Last resort for full mute
        if (target == 0 && currentVolume() != 0) {
            audio.adjustStreamVolume(STREAM, AudioManager.ADJUST_MUTE, 0)
        }

        if (currentVolume() != target && target != 0) {
            Toast.makeText(this, "Android did not allow the volume change", Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- Button UI ----------

    private fun buildButton() {
        root = FrameLayout(this)
        icon = ImageView(this)
        root.addView(icon, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.CENTER))

        val bounds = wm.currentWindowMetrics.bounds
        params = WindowManager.LayoutParams(
            sizePx, sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        val sx = Prefs.posX(this)
        val sy = Prefs.posY(this)
        params.x = if (sx >= 0) sx else bounds.width() - sizePx - dp(24)
        params.y = if (sy >= 0) sy else bounds.height() / 2

        attachTouch()
        updateAppearance(false)
    }

    private fun glass(lowered: Boolean): LayerDrawable {
        val base = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (lowered) Color.argb(150, 37, 99, 235) else Color.argb(70, 15, 27, 61))
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(110, 255, 255, 255), Color.argb(20, 255, 255, 255))
        ).apply {
            shape = GradientDrawable.OVAL
            setStroke(dp(1), Color.argb(170, 255, 255, 255))
        }
        return LayerDrawable(arrayOf(base, sheen))
    }

    private fun updateAppearance(animate: Boolean) {
        val lowered = isLowered()
        icon.setImageResource(if (lowered) R.drawable.ic_volume_off else R.drawable.ic_volume_up)
        icon.setColorFilter(Color.WHITE)
        root.background = glass(lowered)
        if (animate) {
            icon.scaleX = 0.5f
            icon.scaleY = 0.5f
            icon.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(OvershootInterpolator(3f)).start()
        }
    }

    private fun attachTouch() {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false

        root.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = params.x; startY = params.y
                    dragging = false
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(80).start()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!dragging && (abs(dx) > slop || abs(dy) > slop)) dragging = true
                    if (dragging) {
                        val b = wm.currentWindowMetrics.bounds
                        params.x = (startX + dx).toInt().coerceIn(0, max(0, b.width() - sizePx))
                        params.y = (startY + dy).toInt().coerceIn(0, max(0, b.height() - sizePx))
                        wm.updateViewLayout(root, params)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    if (dragging) Prefs.setPos(this, params.x, params.y) else toggleMute()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    true
                }
                else -> false
            }
        }
    }

    // ---------- Notification ----------

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Mute button", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_volume_off)
            .setContentTitle("Mute button is active")
            .setContentText("Appears while media is playing")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this, NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()
}
