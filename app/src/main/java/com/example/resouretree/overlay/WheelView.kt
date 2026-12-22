package com.example.resouretree.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.icu.text.BreakIterator
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import com.example.resouretree.R
import com.example.resouretree.domain.model.ActionType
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
    private val ink = Color.rgb(50, 32, 54)
    private val cream = Color.rgb(255, 249, 245)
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
    private val oval = RectF()
    private val icon = Path()
    private val sectors = Array(3) { Path() }
    private val corners = CornerPathEffect(11 * scale)
    private var glow: Shader? = null
    private var entries: Map<String?, List<WheelEntry>>? = null
    private var menu: WheelMenu? = null
    private var drawn: WheelEntry? = null
    private var clipped = false
    private var pressedWhileLoading = false
    private var settling = 0f
    private val animator = ValueAnimator().apply {
        duration = 235L
        interpolator = DecelerateInterpolator()
        addUpdateListener {
            settling = it.animatedValue as Float
            invalidate()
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
        val g = WheelLayout(width.toFloat(), height.toFloat(), anchor[0] - origin[0] + radius,
            anchor[1] - origin[1] + radius, scale, radius)
        glow = LinearGradient(0f, 0f, g.outer, g.outer, 0xffffedd2.toInt(), 0xffffae87.toInt(), Shader.TileMode.CLAMP)
        // Exact sector boundaries. A small gap on the painted edges separates the three items.
        val edges = floatArrayOf(0f, 22.5f, 67.5f, 90f)
        for (i in sectors.indices) {
            val start = edges[i]
            val sweep = edges[i + 1] - start
            val gap = .65f
            val path = sectors[i]
            path.rewind()
            oval.set(-g.outer, -g.outer, g.outer, g.outer)
            path.arcTo(oval, start + gap, sweep - gap * 2)
            oval.set(-g.inner, -g.inner, g.inner, g.inner)
            path.arcTo(oval, start + sweep - 2f, 4f - sweep)
            path.close()
        }
        return WheelMenu(g, snapshot)
    }

    fun begin(rawX: Float, rawY: Float) {
        val m = menu
        pressedWhileLoading = m == null
        val moving = settling != 0f
        if (moving) {
            // Let the next swipe or outside tap interrupt the animation, but do not
            // activate a center item that was still moving under the finger.
            animator.cancel()
            settling = 0f
            invalidate()
        }
        m?.begin(rawX - origin[0], rawY - origin[1], moving)
    }

    fun move(rawX: Float, rawY: Float) {
        val m = menu ?: return
        if (pressedWhileLoading || !m.layout.usable) return
        val before = m.center
        m.move(rawX - origin[0], rawY - origin[1])
        if (before != m.center || m.drag != 0f) drawn = null
        invalidate()
    }

    fun release(rawX: Float, rawY: Float): WheelChoice {
        if (pressedWhileLoading) {
            pressedWhileLoading = false
            return WheelChoice.Close
        }
        val m = menu ?: return WheelChoice.Stay
        if (!m.layout.usable) return WheelChoice.ListFolder(null)
        val result = m.release(rawX - origin[0], rawY - origin[1])
        if (result is WheelChoice.Execute) {
            // An UP event alone must never run a newly highlighted or not-yet-drawn favorite.
            if (result.item != drawn) return WheelChoice.Stay
            if (clipped) return WheelChoice.ListFolder(result.item.parentId, result.item.id)
        }
        drawn = null
        if (m.settleFrom != 0f && ValueAnimator.areAnimatorsEnabled()) {
            settling = m.settleFrom
            animator.setFloatValues(settling, 0f)
            animator.start()
        }
        invalidate()
        return result
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0x74110d2b)
        val data = entries
        if (data == null) {
            label(canvas, AppText.get(R.string.wheel_busy), width / 2f, height / 2f, width * .9f, 16f, Color.WHITE)
            return
        }
        val m = menu ?: createMenu(data).also { menu = it }
        val g = m.layout
        if (!g.usable) {
            label(canvas, AppText.get(R.string.wheel_open_list), width / 2f, height / 2f, width * .96f, 14f, Color.WHITE)
            return
        }
        val offset = m.drag + settling
        drawn = if (offset == 0f) m.center else null
        canvas.withTranslation(g.x, g.y) {
            scale(g.side.toFloat(), g.down.toFloat())
            for (i in sectors.indices) {
                val relative = (i - 1) * g.side * g.down
                if (relative != 0 && m.item(relative) == null) continue
                fill.color = if (i == 1) cream else 0xb4322b50.toInt()
                if (i == 1) fill.shader = glow
                fill.pathEffect = corners
                drawPath(sectors[i], fill)
                fill.shader = null
                fill.pathEffect = null
                line.color = if (i == 1) 0xffffeddc.toInt() else 0x80fff4f7.toInt()
                line.strokeWidth = scale
                line.pathEffect = corners
                drawPath(sectors[i], line)
                line.pathEffect = null
            }
            if (m.center?.folder == true) withRotation(45f) {
                translate(g.outer - 17 * scale, 0f)
                line.strokeWidth = 2 * scale
                line.color = ink
                drawLine(-4 * scale, -5 * scale, 0f, 0f, line)
                drawLine(-4 * scale, 5 * scale, 0f, 0f, line)
            }
        }
        // Interpolate between adjacent centers; keep glyphs upright on all four corners.
        for (relative in -1..1) {
            val row = m.item(relative)
            if (row == null && relative != 0) continue
            drawRow(canvas, m, relative - offset, row)
        }
        drawCaption(canvas, m)
        fill.color = 0xffffc69d.toInt()
        canvas.drawCircle(g.x, g.y, g.hub, fill)
        line.color = ink
        line.strokeWidth = 2.4f * scale
        canvas.withTranslation(g.x, g.y) {
            val s = 7 * scale
            if (m.atRoot) {
                drawLine(-s, -s, s, s, line)
                drawLine(s, -s, -s, s, line)
            } else {
                drawLine(-s, -2 * scale, s, -2 * scale, line)
                drawLine(s, -2 * scale, s, s, line)
                drawLine(-s, -2 * scale, -2 * scale, -s, line)
                drawLine(-s, -2 * scale, -2 * scale, 3 * scale, line)
            }
        }
    }

    private fun drawRow(canvas: Canvas, m: WheelMenu, delta: Float, row: WheelEntry?) {
        val g = m.layout
        val depth = abs(delta)
        if (depth >= 1.32f) return
        val strength = (1 - depth).coerceAtLeast(0f)
        val fade = ((1.32f - depth) / .32f).coerceIn(0f, 1f)
        val angle = g.angle(delta)
        val radius = g.middle + (g.outer * .76f - g.middle) * (1 - strength)
        val x = g.pointX(angle, radius)
        val y = g.pointY(angle, radius)
        val color = if (depth < .66f) ink else cream
        val alpha = ((.79f + .21f * strength) * fade * 255).roundToInt()
        val tint = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        val factor = min(1f, g.outer / (239 * scale))
        val unit = factor * scale
        val room = min((g.outer - g.inner) * .72f, (56 + 42 * strength) * unit)
        drawIcon(canvas, row, x, y - (10 + 12 * strength) * unit, (19 + 7 * strength) * unit, tint)
        label(canvas, row?.name ?: AppText.get(R.string.wheel_empty), x, y + (12 - 5 * strength) * unit,
            room, (13 + 4 * strength) * factor, tint)
        if (strength > .6f && row != null) {
            val detail = if (row.folder) AppText.get(R.string.wheel_count, m.childCount) else row.actionType.label()
            label(canvas, detail, x, y + 29 * unit, room * .82f, 11 * factor,
                Color.argb((165 * strength).toInt(), 50, 32, 54))
        }
    }

    private fun drawIcon(canvas: Canvas, row: WheelEntry?, x: Float, y: Float, size: Float, tint: Int) {
        line.color = tint
        line.strokeWidth = 1.8f
        canvas.withTranslation(x - size / 2, y - size / 2) {
            scale(size / 24, size / 24)
            when {
                row == null || row.folder -> {
                    icon.rewind()
                    icon.moveTo(2f, 8f)
                    icon.quadTo(2f, 4f, 5f, 4f)
                    icon.lineTo(9f, 4f)
                    icon.lineTo(12f, 7f)
                    icon.lineTo(19f, 7f)
                    icon.quadTo(22f, 7f, 22f, 10f)
                    icon.lineTo(22f, 17f)
                    icon.quadTo(22f, 20f, 19f, 20f)
                    icon.lineTo(5f, 20f)
                    icon.quadTo(2f, 20f, 2f, 17f)
                    icon.close()
                    drawPath(icon, line)
                    drawLine(2f, 10f, 22f, 10f, line)
                }
                row.actionType == ActionType.OPEN_BILIBILI -> {
                    drawRoundRect(2f, 5f, 22f, 19f, 3f, 3f, line)
                    icon.rewind()
                    icon.moveTo(10f, 9f)
                    icon.lineTo(15f, 12f)
                    icon.lineTo(10f, 15f)
                    icon.close()
                    drawPath(icon, line)
                }
                row.actionType == ActionType.OPEN_WEBVIEW -> {
                    drawCircle(12f, 12f, 9f, line)
                    drawOval(8f, 3f, 16f, 21f, line)
                    drawLine(3f, 12f, 21f, 12f, line)
                }
                else -> {
                    drawRoundRect(4f, 3f, 20f, 21f, 3f, 3f, line)
                    drawLine(8f, 9f, 16f, 9f, line)
                    drawLine(8f, 14f, 14f, 14f, line)
                }
            }
        }
    }

    private fun label(canvas: Canvas, value: String, x: Float, y: Float, width: Float, size: Float, color: Int) {
        text.color = color
        text.textSize = size * font
        val short = TextUtils.ellipsize(value.replace('\n', ' '), text, width, TextUtils.TruncateAt.MIDDLE).toString()
        canvas.drawText(short, x, y - (text.ascent() + text.descent()) / 2, text)
    }

    private fun drawCaption(canvas: Canvas, m: WheelMenu) {
        val g = m.layout
        val x = g.captionX
        val y = g.captionY
        val room = g.captionWidth - 22 * scale
        fill.color = 0xed27223e.toInt()
        canvas.drawRoundRect(x - g.captionWidth / 2, y - 48 * scale, x + g.captionWidth / 2, y + 48 * scale,
            18 * scale, 18 * scale, fill)
        val parent = m.folder?.name ?: AppText.get(R.string.home)
        val status = AppText.get(R.string.wheel_status, parent, if (m.rows.isEmpty()) 0 else m.index + 1, m.rows.size)
        label(canvas, status, x, y - 33 * scale, room, 12f, 0xffedd9ff.toInt())
        val row = m.center
        text.textSize = 16 * font
        val preview = wheelTitle(row?.name ?: AppText.get(R.string.wheel_empty), text, room)
        clipped = preview.clipped
        label(canvas, preview.first, x, if (preview.second.isEmpty()) y else y - 11 * scale, room, 16f, cream)
        if (preview.second.isNotEmpty()) label(canvas, preview.second, x, y + 11 * scale, room, 16f, cream)
        val hint = when {
            row != null && clipped && !row.folder -> R.string.wheel_title_long
            !m.atRoot -> R.string.wheel_sub_hint
            row == null -> R.string.wheel_list_hint
            g.side < 0 -> R.string.wheel_root_hint
            else -> R.string.wheel_left_hint
        }
        label(canvas, AppText.get(hint), x, y + 33 * scale, room, 12f, 0xffffd5a7.toInt())
    }
}
