package com.example.resouretree.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.icu.text.BreakIterator
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.withRotation
import androidx.core.graphics.withScale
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
    private val blue = Color.rgb(34, 91, 137)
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

    // The drag follows the finger. Only the remaining travel after a turn or a cancelled drag is timed.
    private var settling = 0f
    private val animator = ValueAnimator().apply {
        duration = 175L
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            settling = it.animatedValue as Float
            invalidate()
        }
    }

    private fun settle(from: Float) {
        animator.cancel()
        settling = if (ValueAnimator.areAnimatorsEnabled()) from.coerceIn(-1f, 1f) else 0f
        if (settling != 0f) {
            animator.setFloatValues(settling, 0f)
            animator.start()
        }
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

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
        val wasOnTrack = current.onTrack
        val drag = current.drag
        val changed = current.move(rawX - origin[0], rawY - origin[1])
        when {
            current.pageTurn != 0 -> settle(settling + drag - current.pageTurn)
            changed -> settle(0f)
            wasOnTrack && !current.onTrack && drag != 0f -> settle(settling + drag)
        }
        if (changed) button.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        if (changed || before != current.selected || wasOnTrack != current.onTrack || drag != current.drag) {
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
        val offset = (settling + m.drag).coerceIn(-1f, 1f)
        drawn = if (offset == 0f) m.choice() else null
        result = drawn
        canvas.withTranslation(g.x, g.y) {
            scale(g.side.toFloat(), 1f)
            drawRings(this, m)
            if (offset != 0f) {
                // Clip both pages to the same fan, including the short final page with wider sectors.
                path.rewind()
                path.moveTo(0f, 0f)
                oval.set(-g.outer, -g.outer, g.outer, g.outer)
                path.arcTo(oval, g.start * 180f / PI.toFloat(), g.span * 180f / PI.toFloat())
                path.close()
                clipPath(path)
                val direction = sign(offset).toInt()
                drawPage(this, m, (m.page + direction + m.pageCount) % m.pageCount, offset - direction)
            }
            drawPage(this, m, m.page, offset)
        }
        if (m.pageCount > 1) {
            val angle = g.start + g.span / 2
            val room = min(62 * scale, m.trackRadius * g.span - 39 * scale)
            if (room > 16 * scale) label(canvas, "${m.page + 1}/${m.pageCount}",
                g.x + g.side * cos(angle) * m.trackRadius, g.y + sin(angle) * m.trackRadius,
                room, min(12f, (m.trackEnd - m.trackStart) * .63f / font), Color.WHITE)
        }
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

    private fun arrow(canvas: Canvas, angle: Float, radius: Float, direction: Float) {
        canvas.withRotation(Math.toDegrees(angle.toDouble()).toFloat()) {
            translate(radius, 0f)
            rotate(direction)
            path.rewind()
            path.moveTo(-2 * scale, -5 * scale)
            path.lineTo(2 * scale, 0f)
            path.lineTo(-2 * scale, 5 * scale)
            drawPath(path, line)
        }
    }

    private fun drawRings(canvas: Canvas, m: WheelMenu) {
        val g = m.layout
        if (!m.atRoot) {
            band(canvas, g.inner, g.back, g.start, g.span, teal)
            line.color = cream
            val marks = min(g.pageSize, m.rows.size) + 1
            repeat(marks) { arrow(canvas, g.start + g.span * (it + .5f) / marks, (g.inner + g.back) / 2, 180f) }
        }
        if (m.pageCount <= 1) return
        val radius = m.trackRadius
        band(canvas, m.trackStart + 1.5f * scale, m.trackEnd, g.start, g.span,
            if (m.onTrack) 0xff1479bb.toInt() else blue)
        line.color = Color.WHITE
        for (end in 0..1) {
            val direction = if (end == 0) -1 else 1
            val a = g.start + g.span * end - direction * 10 * scale / radius
            arrow(canvas, a, radius, direction * 90f)
        }
        if (m.drag != 0f) {
            val length = m.drag * g.span * g.side
            band(canvas, m.trackEnd - 3 * scale, m.trackEnd,
                g.start + g.span / 2 + min(length, 0f), abs(length), 0xff91e7ff.toInt())
        }
    }

    private fun drawPage(canvas: Canvas, m: WheelMenu, page: Int, position: Float) {
        val g = m.layout
        val slots = m.slotsOn(page)
        val step = g.span / slots
        val start = g.start + position * g.span * g.side
        val offset = page * g.pageSize
        val lo = (if (m.pageCount > 1) m.trackEnd else m.trackStart) + 1.5f * scale
        val textStart = max(g.back, lo)
        val middle = (g.enter + textStart) / 2
        val cell = min((g.enter - textStart) * .86f, 2 * middle * sin(step / 2) * .82f)
        for (i in 0 until slots) {
            val angle = start + step * (i + .5f)
            val a = angle - step / 2 + .014f
            val sweep = step - .028f
            val active = position == 0f && page == m.page && i == m.selected
            val row = if (i == slots - 1) null else m.rows[offset + i]
            band(canvas, lo, g.outer, a, sweep, if (active) orange else cream)
            if (row?.folder ?: (m.pageCount > 1)) {
                band(canvas, g.enter, g.outer, a, sweep, if (active) 0xff91310f.toInt() else 0xffffdfb9.toInt())
                line.color = if (active) cream else orange
                arrow(canvas, angle, (g.outer + g.enter) / 2, 0f)
            }
            // Undo only the mirror for type. The text follows its sector but stays upright.
            canvas.withScale(g.side.toFloat(), 1f) {
                val x = g.side * cos(angle) * middle
                val y = sin(angle) * middle
                val color = if (active) Color.WHITE else ink
                val heading = if (row == null) "☰" else (offset + i + 1).toString()
                val title = row?.name?.replace('\n', ' ') ?: AppText.get(R.string.wheel_list)
                label(this, heading, x, y - 9 * scale, cell, 11f, color)
                label(this, title, x, y + 8 * scale, cell, 12f, color)
            }
        }
    }

    private fun label(canvas: Canvas, value: String, x: Float, y: Float, width: Float, size: Float, color: Int) {
        text.color = color
        text.textSize = size * font
        val short = TextUtils.ellipsize(value, text, width, TextUtils.TruncateAt.MIDDLE).toString()
        canvas.drawText(short, x, y - (text.ascent() + text.descent()) / 2, text)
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
            m.onList -> AppText.get(R.string.wheel_list)
            m.onTrack || (m.atRoot && m.pageCount > 1) -> {
                if (m.slots == 2) AppText.get(R.string.wheel_page_single, m.offset + 1)
                else AppText.get(R.string.wheel_page_range, m.offset + 1, m.offset + m.slots - 1)
            }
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
            m.pageCount > 1 -> AppText.get(R.string.wheel_rotate_hint)
            else -> AppText.get(if (m.atRoot) R.string.wheel_root_hint else R.string.wheel_sub_hint)
        }
        label(canvas, hint, x, y + 34 * scale, room, 12f, 0xffffd5a7.toInt())
    }
}
