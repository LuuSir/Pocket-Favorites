package com.example.resouretree.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.icu.text.BreakIterator
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import com.example.resouretree.R
import com.example.resouretree.domain.model.WheelEntry
import com.example.resouretree.localization.AppText
import com.example.resouretree.ui.screens.label
import kotlin.math.*

internal data class WheelTitle(val first: String, val second: String = "", val clipped: Boolean = false)

/** Fit two measured lines. Preserve the distinguishing suffix and never split a character cluster. */
internal fun wheelTitle(text: String, paint: Paint, width: Float): WheelTitle {
    val title = text.replace('\n', ' ').replace('\r', ' ')
    val count = paint.breakText(title, true, width, null)
    if (count == title.length) return WheelTitle(title)
    val breaks = BreakIterator.getCharacterInstance().apply { setText(title) }
    val end = if (breaks.isBoundary(count)) count else breaks.preceding(count)
    val rest = title.substring(end)
    if (paint.measureText(rest) <= width) return WheelTitle(title.take(end), rest)
    val tail = title.length - paint.breakText(title, false, (width - paint.measureText("…")).coerceAtLeast(0f), null)
    val start = if (breaks.isBoundary(tail)) tail else breaks.following(tail)
    return WheelTitle(title.take(end), "…" + title.substring(start), true)
}

// The service must provide the live bubble anchor. This view is never inflated from XML.
@SuppressLint("ViewConstructor")
internal class WheelView(context: Context, private val button: View) : View(context) {
    private val scale = resources.displayMetrics.density
    private val font = scale * resources.configuration.fontScale.coerceIn(1f, 1.25f)
    private val origin = IntArray(2)
    private val anchor = IntArray(2)
    private val ink = Color.rgb(26, 53, 48)
    private val orange = Color.rgb(193, 66, 25)
    private val teal = Color.rgb(33, 92, 80)
    private val cream = Color.rgb(255, 252, 243)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * scale
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val path = Path()
    private val oval = RectF()
    private var entries: Map<String?, List<WheelEntry>>? = null
    private var menu: WheelMenu? = null
    private var drawn: WheelChoice? = null
    private var result: WheelChoice? = null
    private val rootList = WheelChoice.ListFolder(null)

    fun show(snapshot: Map<String?, List<WheelEntry>>) {
        entries = snapshot
        invalidate()
    }

    private fun createMenu(snapshot: Map<String?, List<WheelEntry>>): WheelMenu {
        button.getLocationOnScreen(anchor)
        getLocationOnScreen(origin)
        val radius = button.width / 2f
        return WheelMenu(WheelLayout(width.toFloat(), height.toFloat(), anchor[0] - origin[0] + radius,
            anchor[1] - origin[1] + radius, scale, radius), snapshot)
    }

    fun move(rawX: Float, rawY: Float) {
        val current = menu ?: return
        if (!current.layout.usable) return
        val before = current.selected
        val changed = current.move(rawX - origin[0], rawY - origin[1])
        if (changed) button.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (changed || before != current.selected) {
            drawn = null
            result = null
            invalidate()
        }
    }

    fun release(rawX: Float, rawY: Float): WheelChoice? {
        val current = menu ?: return null
        if (!current.layout.usable) return result
        // Never execute an unseen entry when the final UP crosses a sector or page boundary.
        move(rawX, rawY)
        return result.takeIf { drawn != null && current.choice() == drawn }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0x7a0a211f)
        val data = entries
        if (data == null) {
            label(canvas, AppText.get(R.string.wheel_busy), width / 2f, height / 2f, width * .9f, 16f, Color.WHITE)
            return
        }
        val m = menu ?: createMenu(data).also { menu = it }
        val g = m.layout
        if (!g.usable) {
            label(canvas, AppText.get(R.string.wheel_open_list), width / 2f, height / 2f, width * .96f, 14f, Color.WHITE)
            result = rootList
            return
        }
        drawn = m.choice()
        result = drawn
        canvas.withTranslation(g.x, g.y) {
            scale(g.side.toFloat(), 1f)
            drawSlices(this, m)
        }
        drawLabels(canvas, m)
        drawCaption(canvas, m)
        fill.color = cream
        canvas.drawCircle(g.x, g.y, g.inner - 6 * scale, fill)
        val size = 6 * scale
        line.color = ink
        canvas.drawLine(g.x - size, g.y - size, g.x + size, g.y + size, line)
        canvas.drawLine(g.x - size, g.y + size, g.x + size, g.y - size, line)
    }

    private fun band(canvas: Canvas, lo: Float, hi: Float, a: Float, sweep: Float, color: Int) {
        val start = Math.toDegrees(a.toDouble()).toFloat()
        val degrees = Math.toDegrees(sweep.toDouble()).toFloat()
        path.rewind()
        oval.set(-hi, -hi, hi, hi)
        path.arcTo(oval, start, degrees)
        oval.set(-lo, -lo, lo, lo)
        path.arcTo(oval, start + degrees, -degrees)
        path.close()
        fill.color = color
        canvas.drawPath(path, fill)
    }

    private fun arrow(canvas: Canvas, angle: Float, radius: Float, inward: Boolean) {
        canvas.withRotation(Math.toDegrees(angle.toDouble()).toFloat()) {
            translate(radius, 0f)
            if (inward) rotate(180f)
            path.rewind()
            path.moveTo(-2 * scale, -5 * scale)
            path.lineTo(2 * scale, 0f)
            path.lineTo(-2 * scale, 5 * scale)
            drawPath(path, line)
        }
    }

    private fun drawSlices(canvas: Canvas, m: WheelMenu) {
        val g = m.layout
        if (!m.atRoot) band(canvas, g.inner, g.back, g.start, g.span, teal)
        for (i in 0 until m.slots) {
            val angle = m.angle(i)
            val a = angle - m.step / 2 + .014f
            val sweep = m.step - .028f
            val active = i == m.selected
            val lo = if (m.atRoot) g.inner else g.back + 1.5f * scale
            band(canvas, lo, g.outer, a, sweep, if (active) orange else cream)
            if (m.item(i)?.folder ?: (m.pageCount > 1)) {
                band(canvas, g.enter, g.outer, a, sweep, if (active) 0xff91310f.toInt() else 0xffffdfb9.toInt())
                line.color = if (active) cream else orange
                arrow(canvas, angle, (g.outer + g.enter) / 2, false)
            }
            if (!m.atRoot) {
                line.color = cream
                arrow(canvas, angle, (g.inner + g.back) / 2, true)
            }
        }
    }

    private fun label(canvas: Canvas, value: String, x: Float, y: Float, width: Float, size: Float, color: Int) {
        text.color = color
        text.textSize = size * font
        val short = TextUtils.ellipsize(value, text, width, TextUtils.TruncateAt.MIDDLE).toString()
        canvas.drawText(short, x, y - (text.ascent() + text.descent()) / 2, text)
    }

    private fun drawLabels(canvas: Canvas, m: WheelMenu) {
        val g = m.layout
        val cell = min((g.enter - g.back) * .84f, 2 * g.middle * sin(m.step / 2) * .82f)
        for (i in 0 until m.slots) {
            val row = m.item(i)
            val x = g.x + g.side * cos(m.angle(i)) * g.middle
            val y = g.y + sin(m.angle(i)) * g.middle
            val color = if (i == m.selected) Color.WHITE else ink
            val heading = when {
                row != null -> (m.offset + i + 1).toString()
                m.pageCount > 1 -> "${m.page + 1}/${m.pageCount}"
                else -> "☰"
            }
            val title = row?.name?.replace('\n', ' ') ?: AppText.get(
                if (m.pageCount > 1) R.string.wheel_next else R.string.wheel_list)
            label(canvas, heading, x, y - 9 * scale, cell, 11f, color)
            label(canvas, title, x, y + 8 * scale, cell, 12f, color)
        }
    }

    private fun drawCaption(canvas: Canvas, m: WheelMenu) {
        val g = m.layout
        val boxWidth = if (g.captionBeside) min(370 * scale, max(g.x, width - g.x) - g.outer - 20 * scale)
            else min(440 * scale, width - 20 * scale)
        val x = if (!g.captionBeside) width / 2f else if (g.side > 0) width - boxWidth / 2 - 10 * scale
            else boxWidth / 2 + 10 * scale
        val y = if (g.captionBeside) height / 2f else if (g.y >= height / 2f) 57 * scale else height - 57 * scale
        fill.color = 0xf21b3430.toInt()
        canvas.drawRoundRect(x - boxWidth / 2, y - 49 * scale, x + boxWidth / 2, y + 49 * scale,
            18 * scale, 18 * scale, fill)
        val room = boxWidth - 18 * scale
        val parent = m.folder?.name ?: AppText.get(R.string.home)
        val row = m.item(m.selected)
        val status = AppText.get(R.string.wheel_status, parent.replace('\n', ' '), m.page + 1, m.pageCount, m.rows.size)
        label(canvas, status, x, y - 34 * scale, room, 12f, 0xffb4dacf.toInt())
        val title = row?.name ?: when {
            m.rows.isEmpty() -> AppText.get(R.string.wheel_empty)
            m.onList -> AppText.get(if (m.pageCount > 1) R.string.wheel_next else R.string.wheel_list)
            else -> parent
        }
        text.textSize = 16 * font
        val preview = wheelTitle(title, text, room)
        label(canvas, preview.first, x, if (preview.second.isEmpty()) y else y - 11 * scale, room, 16f, cream)
        if (preview.second.isNotEmpty()) label(canvas, preview.second, x, y + 11 * scale, room, 16f, cream)
        val hint = when {
            row != null && preview.clipped -> {
                result = WheelChoice.ListFolder(row.parentId, row.id)
                AppText.get(R.string.wheel_title_long)
            }
            row?.folder == true -> AppText.get(R.string.wheel_folder_hint)
            row != null -> AppText.get(R.string.wheel_action, m.offset + m.selected + 1, row.actionType.label())
            m.onList && m.pageCount == 1 -> AppText.get(R.string.wheel_list_hint)
            m.onList -> AppText.get(if (m.page + 1 == m.pageCount) R.string.wheel_wrap_hint else R.string.wheel_next_hint)
            else -> AppText.get(if (m.atRoot) R.string.wheel_root_hint else R.string.wheel_sub_hint)
        }
        label(canvas, hint, x, y + 34 * scale, room, 12f, 0xffffd5a7.toInt())
    }
}
