package com.example.resouretree.overlay

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.example.resouretree.R
import com.example.resouretree.ResourceTreeApplication
import com.example.resouretree.localization.AppText
import kotlinx.coroutines.*

/** The button remains the sole touch owner. The second window only draws during a hold. */
internal class WheelController(
    private val service: FloatingEntryService,
    private val button: View,
    private val settings: FloatingEntrySettings
) : WheelGesture {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val app get() = service.application as ResourceTreeApplication
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var view: WheelView? = null
    private var loading: Job? = null

    private fun allowed() = settings.wheelEnabled && Settings.canDrawOverlays(service) &&
        !service.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    override fun open(): Boolean {
        if (!allowed()) return false
        val overlay = WheelView(service, button)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT
        )
        try {
            windows.addView(overlay, params)
        } catch (_: Exception) {
            message(R.string.overlay_failed)
            return false
        }
        view = overlay
        button.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        loading = scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) { app.repository.wheelEntries().groupBy { it.parentId } }
                if (view === overlay) overlay.show(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message(R.string.database_read_failed)
                cancel()
            }
        }
        return true
    }

    override fun move(x: Float, y: Float) { view?.move(x, y) }

    override fun release(x: Float, y: Float) {
        val selection = view?.release(x, y)
        cancel()
        if (selection == null || !allowed()) return
        when (selection) {
            is WheelChoice.Execute -> scope.launch { app.executeFavorite(selection.item) }
            is WheelChoice.ListFolder -> try {
                service.startActivity(Intent(service, WheelListActivity::class.java)
                    .putExtra(WheelListActivity.FOLDER, selection.id)
                    .putExtra(WheelListActivity.FOCUS, selection.focusId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { message(R.string.overlay_failed) }
        }
    }

    private fun message(id: Int) = Toast.makeText(service, AppText.get(id), Toast.LENGTH_SHORT).show()

    override fun cancel() {
        loading?.cancel()
        loading = null
        view?.let { runCatching { windows.removeViewImmediate(it) } }
        view = null
    }

    fun destroy() {
        cancel()
        scope.cancel()
    }
}
