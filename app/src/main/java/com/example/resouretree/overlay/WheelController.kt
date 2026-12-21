package com.example.resouretree.overlay

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.example.resouretree.R
import com.example.resouretree.ResourceTreeApplication
import com.example.resouretree.localization.AppText
import kotlinx.coroutines.*

/** The button owns the initial hold. Only after UP can the secure window receive a new gesture. */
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
        cancel()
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
        val overlay = view ?: return
        if (!allowed()) return cancel()
        val selection = overlay.release(x, y)
        if (selection != WheelChoice.Stay) cancel()
        when (selection) {
            WheelChoice.Stay -> pin(overlay)
            WheelChoice.Close -> Unit
            is WheelChoice.Execute -> scope.launch { app.executeFavorite(selection.item) }
            is WheelChoice.ListFolder -> try {
                service.startActivity(Intent(service, WheelListActivity::class.java)
                    .putExtra(WheelListActivity.FOLDER, selection.id)
                    .putExtra(WheelListActivity.FOCUS, selection.focusId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) { message(R.string.overlay_failed) }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pin(overlay: WheelView) {
        val params = overlay.layoutParams as WindowManager.LayoutParams
        val flag = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        if (params.flags and flag == 0) return
        params.flags = params.flags and flag.inv()
        overlay.setOnTouchListener { _, event ->
            if (view !== overlay) return@setOnTouchListener true
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (allowed()) overlay.begin(event.rawX, event.rawY) else cancel()
                MotionEvent.ACTION_MOVE -> move(event.rawX, event.rawY)
                MotionEvent.ACTION_UP -> release(event.rawX, event.rawY)
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_OUTSIDE -> cancel()
            }
            true
        }
        try {
            windows.updateViewLayout(overlay, params)
        } catch (_: Exception) {
            cancel()
            message(R.string.overlay_failed)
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
