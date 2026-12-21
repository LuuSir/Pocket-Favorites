package com.example.resouretree.overlay

import com.example.resouretree.R
import com.example.resouretree.localization.AppText
import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.example.resouretree.localization.AppLanguages
import com.example.resouretree.MainActivity
import com.example.resouretree.ClipboardCaptureActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/** User-enabled overlay; clipboard access happens only in a focused capture window after a tap. */
class FloatingEntryService : Service() {
    companion object {
        const val ACTION_HOME = "com.example.resouretree.RETURN_HOME"
        const val ACTION_STOP = "com.example.resouretree.STOP_FLOATING_ENTRY"
        private const val CHANNEL = "floating-entry"
        private const val NOTIFICATION = 4201
        private val state = MutableStateFlow(false)
        val running = state.asStateFlow()
        val error = MutableStateFlow<String?>(null)

        fun homeIntent(context: Context) = Intent(context, MainActivity::class.java).setAction(ACTION_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun captureIntent(context: Context) = Intent(context, ClipboardCaptureActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private val windows by lazy { getSystemService(WindowManager::class.java) }
    private val prefs by lazy { getSharedPreferences("floating-entry", MODE_PRIVATE) }
    private val settings by lazy { FloatingEntrySettings(this) }
    private val sizeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == FloatingEntrySettings.KEY_SIZE || key == FloatingEntrySettings.KEY_WHEEL) {
            cancelGesture()
            if (key == FloatingEntrySettings.KEY_SIZE) resizeBubble()
            bubble?.contentDescription = buttonDescription()
        }
    }
    private var bubble: ImageView? = null
    private var layout: WindowManager.LayoutParams? = null
    private var wheel: WheelController? = null
    private var touch: FloatingEntryTouchListener? = null
    private val overlayReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            cancelGesture()
            if (intent.action == AppLanguages.ACTION_CHANGED) refreshLanguage()
        }
    }
    // A pinned wheel can outlive the button's touch stream.
    private fun cancelGesture() {
        touch?.cancel()
        wheel?.cancel()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs.registerOnSharedPreferenceChangeListener(sizeListener)
        ContextCompat.registerReceiver(this, overlayReceiver, IntentFilter(AppLanguages.ACTION_CHANGED).apply { addAction(Intent.ACTION_SCREEN_OFF) }, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || !Settings.canDrawOverlays(this)) {
            cancelGesture()
            stopSelf(); return START_NOT_STICKY
        }
        if (bubble != null) return START_NOT_STICKY
        try {
            val notification = notification()
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(NOTIFICATION, notification)
            showBubble()
            error.value = null
            state.value = true
        } catch (_: Exception) {
            error.value = AppText.get(R.string.overlay_failed)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, AppText.get(R.string.floating_button), NotificationManager.IMPORTANCE_LOW))
        val home = PendingIntent.getActivity(this, 0, homeIntent(this), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, FloatingEntryService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_floating_entry).setContentTitle(AppText.get(R.string.overlay_notification_title))
            .setContentText(AppText.get(R.string.overlay_notification_body))
            .setContentIntent(home).addAction(0, AppText.get(R.string.disable_overlay), stop).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    private fun buttonDescription() =
        AppText.get(if (settings.wheelEnabled) R.string.wheel_button else R.string.read_clipboard)

    private fun refreshLanguage() {
        bubble?.contentDescription = buttonDescription()
        if (bubble != null) getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification())
    }

    private fun showBubble() {
        val params = WindowManager.LayoutParams(dp(settings.sizeDp), dp(settings.sizeDp), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            val initialX = if (settings.wheelEnabled) resources.displayMetrics.widthPixels - width - dp(12) else dp(12)
            x = prefs.getInt("x", initialX)
            y = prefs.getInt("y", dp(180))
        }
        clamp(params)
        val view = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
            isClickable = true
            contentDescription = buttonDescription()
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.rgb(255, 225, 195)) }
            elevation = dp(6).toFloat()
            setOnClickListener {
                try { startActivity(captureIntent(this@FloatingEntryService)) }
                catch (_: Exception) { Toast.makeText(this@FloatingEntryService, AppText.get(R.string.capture_failed), Toast.LENGTH_LONG).show() }
            }
        }
        var startX = 0; var startY = 0
        val controller = WheelController(this, view, settings)
        wheel = controller
        touch = FloatingEntryTouchListener(view, wheel = controller,
            onDown = { startX = params.x; startY = params.y },
            onDrag = { dx, dy ->
                params.x = startX + dx.roundToInt(); params.y = startY + dy.roundToInt(); clamp(params)
                runCatching { windows.updateViewLayout(view, params) }
            },
            onDragEnd = { prefs.edit { putInt("x", params.x).putInt("y", params.y) } }
        ).also(view::setOnTouchListener)
        windows.addView(view, params)
        bubble = view; layout = params
    }

    private fun resizeBubble() {
        val view = bubble ?: return
        layout?.let { params ->
            params.width = dp(settings.sizeDp); params.height = dp(settings.sizeDp)
            clamp(params)
            runCatching { windows.updateViewLayout(view, params) }
        }
    }

    private fun clamp(params: WindowManager.LayoutParams) {
        val metrics = resources.displayMetrics
        params.x = params.x.coerceIn(0, (metrics.widthPixels - params.width).coerceAtLeast(0))
        params.y = params.y.coerceIn(0, (metrics.heightPixels - params.height - dp(48)).coerceAtLeast(0))
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        cancelGesture()
        refreshLanguage()
        val view = bubble ?: return
        layout?.let { clamp(it); runCatching { windows.updateViewLayout(view, it) } }
    }

    override fun onDestroy() {
        cancelGesture(); touch = null
        wheel?.destroy(); wheel = null
        prefs.unregisterOnSharedPreferenceChangeListener(sizeListener)
        unregisterReceiver(overlayReceiver)
        bubble?.let { runCatching { windows.removeView(it) } }
        bubble = null; layout = null; state.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
