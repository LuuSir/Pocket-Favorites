package com.example.resouretree

import android.app.Activity
import android.graphics.*
import android.os.Looper
import android.view.*
import android.widget.FrameLayout
import com.example.resouretree.domain.model.*
import com.example.resouretree.overlay.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import kotlin.math.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w390dp-h844dp-mdpi")
class WheelOverlayTest {
    @Test fun oneGestureCannotBothMoveAndActivateAndCancellationRemovesTheTimer() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val button = View(host.get())
            host.get().setContentView(button)
            val log = mutableListOf<String>()
            button.setOnClickListener { log += "tap" }
            button.setOnTouchListener(FloatingEntryTouchListener(button, {}, { _, _ -> log += "move" },
                { log += "moved" }, object : WheelGesture {
                    override fun open(): Boolean { log += "open"; return true }
                    override fun move(x: Float, y: Float) { log += "choose" }
                    override fun release(x: Float, y: Float) { log += "release" }
                    override fun cancel() { log += "cancel" }
                }))
            fun touch(action: Int, x: Float = 15f) {
                val time = android.os.SystemClock.uptimeMillis()
                MotionEvent.obtain(time, time, action, x, 15f, 0).also { button.dispatchTouchEvent(it); it.recycle() }
            }
            fun hold() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 20L))
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_MOVE, 100f)
            hold()
            touch(MotionEvent.ACTION_UP, 100f)
            touch(MotionEvent.ACTION_DOWN)
            hold()
            touch(MotionEvent.ACTION_MOVE, 100f)
            touch(MotionEvent.ACTION_UP, 100f)
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_CANCEL)
            hold()
            touch(MotionEvent.ACTION_DOWN)
            hold()
            touch(MotionEvent.ACTION_POINTER_DOWN)
            touch(MotionEvent.ACTION_UP)
            assertEquals(listOf("tap","move","moved","open","choose","release","open","cancel"), log)
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun minimumBubbleKeepsTouchOutsideItsBoundsThroughPagingAndRelease() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val root = FrameLayout(host.get())
            host.get().setContentView(root)
            val button = View(host.get())
            val size = FloatingEntrySettings.MIN_SIZE
            root.addView(button, FrameLayout.LayoutParams(size, size).apply { leftMargin = 390 - size; topMargin = 400 })
            val wheel = WheelView(host.get(), button)
            root.addView(wheel, FrameLayout.LayoutParams(390, 844))
            val rows = List(13) { WheelEntry("$it", null, NodeType.ITEM, "收藏 $it", ActionType.COPY, 0L) }
            var result: WheelChoice? = null
            button.setOnTouchListener(FloatingEntryTouchListener(button, {}, { _, _ -> fail("dragged") },
                { fail("moved") }, object : WheelGesture {
                    override fun open(): Boolean { wheel.show(mapOf(null to rows)); return true }
                    override fun move(x: Float, y: Float) = wheel.move(x, y)
                    override fun release(x: Float, y: Float) { result = wheel.release(x, y) }
                    override fun cancel() = fail("cancelled")
                }))
            fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
            root.measure(exact(390), exact(844))
            root.layout(0, 0, 390, 844)
            val origin = IntArray(2)
            root.getLocationOnScreen(origin)
            val canvas = Canvas(Bitmap.createBitmap(390, 844, Bitmap.Config.ARGB_8888))
            val down = android.os.SystemClock.uptimeMillis()
            fun touch(action: Int, dx: Float, dy: Float) {
                val x = 390 - size / 2f + dx
                val y = 400 + size / 2f + dy
                val e = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(),
                    action, origin[0] + x, origin[1] + y, 0)
                e.setLocation(x, y)
                try { assertTrue(root.dispatchTouchEvent(e)) } finally { e.recycle() }
            }
            val main = shadowOf(Looper.getMainLooper())
            touch(MotionEvent.ACTION_DOWN, 0f, 0f)
            main.idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 20L))
            wheel.draw(canvas)
            touch(MotionEvent.ACTION_MOVE, -110f, 105f)
            touch(MotionEvent.ACTION_MOVE, -110f, 193f)
            wheel.draw(canvas)
            touch(MotionEvent.ACTION_UP, -110f, 193f)
            assertEquals(WheelChoice.Stay, result)
            main.idleFor(Duration.ofMillis(350))
            wheel.draw(canvas)
            val x = origin[0] + 390 - size / 2f - 110
            val y = origin[1] + 400 + size / 2f + 105
            wheel.begin(x, y)
            assertEquals(WheelChoice.Execute(rows[1]), wheel.release(x, y))
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun measuredPreviewKeepsTheEndOfUnicodeNames() {
        val paint = Paint().apply { textSize = 18f }
        val title = "同名开头".repeat(20) + " 🧭 终章"
        val lines = wheelTitle(title, paint, 155f)
        assertTrue(lines.clipped)
        assertTrue(lines.first.startsWith("同名"))
        assertTrue(lines.second.endsWith("终章"))
        assertTrue(lines.second.startsWith("…"))
        for (s in listOf(lines.first, lines.second)) {
            assertTrue(paint.measureText(s) <= 156f)
            assertEquals(s, String(s.toByteArray()))
        }
        assertFalse(wheelTitle("短标题", paint, 155f).clipped)
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun renderedRowMustMatchReleaseAndLongTitleOpensFocusedList() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val activity = host.get()
            val root = FrameLayout(activity)
            activity.setContentView(root)
            val button = View(activity)
            root.addView(button, FrameLayout.LayoutParams(56, 56).apply { leftMargin = 318; topMargin = 414 })
            val wheel = WheelView(activity, button)
            root.addView(wheel, FrameLayout.LayoutParams(390, 844))
            val names = listOf("嵌入式开发实战笔记 · 从零开始用 IIC 驱动 OLED 显示屏，分析电路接线、初始化时序与常见故障排查（第 13 讲）", "抖音短片", "稍后看", "旅行计划")
            val data = List(13) {
                WheelEntry(it.toString(), null, if (it < 2) NodeType.ITEM else NodeType.FOLDER,
                    names.getOrElse(it) { "目录 $it" }, ActionType.COPY, 0L)
            }
            wheel.show(mapOf(null to data))
            fun exact(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
            root.measure(exact(390), exact(844))
            root.layout(0, 0, 390, 844)
            val screen = IntArray(2)
            wheel.getLocationOnScreen(screen)
            val image = Bitmap.createBitmap(780, 1688, Bitmap.Config.ARGB_8888)
            fun render() {
                image.eraseColor(Color.rgb(140, 170, 164))
                val canvas = Canvas(image)
                canvas.scale(2f, 2f)
                wheel.draw(canvas)
            }
            val g = WheelLayout(390f, 844f, 346f, 442f, 1f, 28f)
            fun x(i: Int) = screen[0] + g.pointX(g.angle(i.toFloat()), g.middle)
            fun y(i: Int) = screen[1] + g.pointY(g.angle(i.toFloat()), g.middle)
            fun tap(i: Int): WheelChoice {
                wheel.begin(x(i), y(i))
                return wheel.release(x(i), y(i))
            }
            fun settle() {
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
                render()
            }
            render()
            assertEquals(WheelChoice.ListFolder(null, "0"), tap(0))
            render()
            assertEquals(WheelChoice.Stay, tap(1))
            // The next favorite must be drawn and at rest before it can be executed.
            assertEquals(WheelChoice.Stay, tap(0))
            settle()
            assertEquals(WheelChoice.Execute(data[1]), tap(0))
            render()
            wheel.begin(x(0), y(0))
            assertEquals(WheelChoice.Stay, wheel.release(x(-1), y(-1)))
            settle()
            wheel.begin(50f, 200f)
            assertEquals(WheelChoice.Close, wheel.release(50f, 200f))
        }
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun centerIsHighlightedAndTapAfterEnteringDoesNotLeakThrough() {
        Robolectric.buildActivity(Activity::class.java).setup().use { host ->
            val root = FrameLayout(host.get())
            host.get().setContentView(root)
            val button = View(host.get())
            root.addView(button, FrameLayout.LayoutParams(56, 56).apply { leftMargin = 318; topMargin = 276 })
            val wheel = WheelView(host.get(), button)
            root.addView(wheel, FrameLayout.LayoutParams(390, 844))
            val rows = List(3) { WheelEntry("$it", null, NodeType.FOLDER, "测试目录 $it", ActionType.COPY, 0L) }
            val child = WheelEntry("child", "0", NodeType.ITEM, "测试条目", ActionType.COPY, 0L)
            wheel.show(mapOf(null to rows, "0" to listOf(child)))
            fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
            root.measure(exact(390), exact(844))
            root.layout(0, 0, 390, 844)
            val screen = IntArray(2)
            wheel.getLocationOnScreen(screen)
            val image = Bitmap.createBitmap(390, 844, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(image)
            image.eraseColor(Color.rgb(128, 128, 128))
            wheel.draw(canvas)
            val g = WheelLayout(390f, 844f, 346f, 304f, 1f, 28f)
            fun color(i: Int) = image.getPixel(g.pointX(g.angle(i.toFloat()), 90f).roundToInt(),
                g.pointY(g.angle(i.toFloat()), 90f).roundToInt())
            assertTrue(Color.red(color(0)) > 225)
            assertTrue(Color.red(color(1)) < 165)
            assertTrue(Color.red(color(-1)) < 165)
            val x = screen[0] + g.x
            val y = screen[1] + g.y
            wheel.begin(x - 95, y + 95)
            wheel.move(x - 155, y + 155)
            wheel.draw(canvas)
            assertEquals(WheelChoice.Stay, wheel.release(x - 155, y + 155))
            wheel.draw(canvas)
            wheel.begin(x - 110, y + 110)
            assertEquals(WheelChoice.Execute(child), wheel.release(x - 110, y + 110))
            wheel.begin(x - 280, y)
            assertEquals(WheelChoice.Close, wheel.release(x - 280, y))
        }
    }
}
