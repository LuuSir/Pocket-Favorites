package com.example.resouretree.overlay

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

internal interface WheelGesture {
    fun open(): Boolean
    fun move(x: Float, y: Float)
    fun release(x: Float, y: Float)
    fun cancel()
}

/** The first committed gesture owns the entire pointer stream, including pauses and reversals. */
internal class FloatingEntryTouchListener(
    private val view: View,
    private val onDown: () -> Unit,
    private val onDrag: (Float, Float) -> Unit,
    private val onDragEnd: () -> Unit,
    private val wheel: WheelGesture
) : View.OnTouchListener {
    private enum class Mode { IDLE, PENDING, DRAG, WHEEL }
    private val slop = ViewConfiguration.get(view.context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var mode = Mode.IDLE
    private val hold = Runnable {
        if (mode == Mode.PENDING && wheel.open()) mode = Mode.WHEEL
    }

    fun cancel() {
        view.removeCallbacks(hold)
        if (mode == Mode.WHEEL) wheel.cancel()
        mode = Mode.IDLE
    }

    override fun onTouch(v: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancel()
                downX = event.rawX
                downY = event.rawY
                mode = Mode.PENDING
                onDown()
                view.postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (mode == Mode.PENDING && (abs(dx) > slop || abs(dy) > slop)) {
                    view.removeCallbacks(hold)
                    mode = Mode.DRAG
                }
                when (mode) {
                    Mode.DRAG -> onDrag(dx, dy)
                    Mode.WHEEL -> wheel.move(event.rawX, event.rawY)
                    else -> Unit
                }
            }
            MotionEvent.ACTION_UP -> {
                view.removeCallbacks(hold)
                val finished = mode
                mode = Mode.IDLE
                when (finished) {
                    Mode.DRAG -> onDragEnd()
                    Mode.WHEEL -> wheel.release(event.rawX, event.rawY)
                    Mode.PENDING -> if (event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
                        && abs(event.rawX - downX) <= slop && abs(event.rawY - downY) <= slop && view.isClickable
                    ) view.performClick()
                    Mode.IDLE -> Unit
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_OUTSIDE -> cancel()
        }
        return true
    }
}
