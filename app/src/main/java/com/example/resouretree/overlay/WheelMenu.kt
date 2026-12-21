package com.example.resouretree.overlay

import com.example.resouretree.domain.model.WheelEntry
import kotlin.math.*

/** Local pixels. The x and y axes point into the chosen quadrant, away from the bubble. */
internal class WheelLayout(
    width: Float, height: Float, anchorX: Float, anchorY: Float, val density: Float, buttonRadius: Float
) {
    val hub = max(26 * density, buttonRadius + density)
    val x = anchorX.coerceIn(min(hub, width / 2), max(width - hub, width / 2))
    val y = anchorY.coerceIn(min(hub, height / 2), max(height - hub, height / 2))
    val side = if (x >= width / 2) -1 else 1
    private val horizontal = max(x, width - x)
    private val target = min(252 * density, horizontal - 8 * density)
    // Prefer the lower quadrant. Mirror vertically only when the fan would hit the bottom.
    val down = if (height - y >= target + 8 * density || y <= height / 2) 1 else -1
    private val vertical = if (down > 0) height - y else y
    private val captionBehind = height - vertical >= hub + 112 * density
    private val captionBeside = !captionBehind && horizontal - 180 * density > vertical - 112 * density
    val outer = minOf(target, horizontal - (if (captionBeside) 180 else 8) * density,
        vertical - (if (captionBeside || captionBehind) 8 else 112) * density).coerceAtLeast(1f)
    val inner = max(43 * density, hub + 8 * density)
    val usable = outer - inner >= 88 * density
    val middle = inner + (outer - inner) * .59f
    val enter = inner + (outer - inner) * .82f
    val swipe = (outer * .35f).coerceIn(52 * density, 90 * density)
    val captionWidth = if (captionBeside) min(370 * density, horizontal - outer - 20 * density)
        else min(440 * density, width - 20 * density)
    val captionX = if (!captionBeside) width / 2 else if (side > 0) width - captionWidth / 2 - 10 * density
        else captionWidth / 2 + 10 * density
    val captionY = if (captionBeside) height / 2 else if (captionBehind == (down > 0)) 56 * density else height - 56 * density

    fun inCaption(px: Float, py: Float) =
        abs(px - captionX) <= captionWidth / 2 && abs(py - captionY) <= 48 * density

    fun radius(px: Float, py: Float) = hypot(px - x, py - y)
    fun angle(offset: Float) = CENTER + side * down * offset * STEP
    fun pointX(a: Float, r: Float) = x + side * r * cos(a)
    fun pointY(a: Float, r: Float) = y + down * r * sin(a)

    /** Offsets are in collection order, so a counterclockwise swipe always advances. */
    fun hit(px: Float, py: Float): Int? {
        if (radius(px, py) !in inner..outer) return null
        val a = atan2((py - y) * down, (px - x) * side)
        if (a !in 0f..(2 * CENTER)) return null
        return when {
            a < CENTER / 2 -> -side * down
            a > CENTER * 1.5f -> side * down
            else -> 0
        }
    }

    companion object {
        const val CENTER = 0.7853982f // 45 degrees
        const val STEP = 0.5890486f // 33.75 degrees between centers
    }
}

internal sealed interface WheelChoice {
    data object Stay : WheelChoice
    data object Close : WheelChoice
    data class ListFolder(val id: String?, val focusId: String? = null) : WheelChoice
    data class Execute(val item: WheelEntry) : WheelChoice
}

/** One snapshot per opening. A level change consumes the rest of the stroke, including UP. */
internal class WheelMenu(
    val layout: WheelLayout,
    private val children: Map<String?, List<WheelEntry>>
) {
    private data class Level(val folder: WheelEntry?, var index: Int = 0)
    private val levels = mutableListOf(Level(null))
    private val level get() = levels.last()
    val folder get() = level.folder
    val childCount get() = children[center?.id]?.size ?: 0
    val atRoot get() = levels.size == 1
    val rows get() = children[folder?.id].orEmpty()
    private fun wrap(i: Int) = Math.floorMod(i, max(1, rows.size))
    private var travel = 0f
    val index get() = wrap(level.index + travel.roundToInt())
    val drag get() = travel - travel.roundToInt()
    val center get() = rows.getOrNull(index)
    fun item(offset: Int): WheelEntry? {
        // Never duplicate the same favorite to fill an empty preview.
        if (offset != 0 && (rows.size < 2 || rows.size == 2 && index + offset !in rows.indices)) return null
        return rows.getOrNull(wrap(index + offset))
    }

    private enum class Mode { REACH, TAP, RADIAL, SCROLL, LOCKED }
    private var mode = Mode.REACH
    private var startX = layout.x
    private var startY = layout.y
    private var target: Int? = null
    private var fromHub = true
    private var circular = false
    private var movingAtDown = false
    private val slop = 9 * layout.density
    var settleFrom = 0f
        private set

    private fun hit(x: Float, y: Float) = layout.hit(x, y)?.takeIf { item(it) != null }
    private fun anchor(x: Float, y: Float, offset: Int?) {
        startX = x
        startY = y
        target = offset
        mode = Mode.TAP
    }

    fun begin(x: Float, y: Float, moving: Boolean = false) {
        movingAtDown = moving
        fromHub = layout.radius(x, y) < layout.inner
        anchor(x, y, hit(x, y))
    }

    private fun enter() {
        val row = center ?: return
        if (!row.folder) return
        levels.add(Level(row))
        mode = Mode.LOCKED
    }

    private fun back() {
        if (!atRoot) levels.removeAt(levels.lastIndex)
        mode = Mode.LOCKED
    }

    fun move(x: Float, y: Float) {
        if (mode == Mode.LOCKED) return
        val dx = x - startX
        val dy = y - startY
        val distance = hypot(dx, dy)
        val radius = layout.radius(x, y)
        if (mode == Mode.TAP && distance <= slop) return
        if (mode == Mode.TAP && fromHub && target == null) mode = Mode.REACH
        if (mode == Mode.REACH) {
            val offset = hit(x, y) ?: return
            if (offset == 0 && radius >= layout.enter && center?.folder == true) enter()
            else anchor(x, y, offset)
            return
        }
        val first = layout.radius(startX, startY)
        if (mode == Mode.TAP) {
            if (target == null && !(rows.isEmpty() && layout.hit(startX, startY) == 0)) {
                mode = Mode.LOCKED
                return
            }
            val ux = (startX - layout.x) / first
            val uy = (startY - layout.y) / first
            val radial = ux * dx + uy * dy
            // Vertical scrolling takes priority over a nearly vertical push.
            val push = abs(radial) > distance * .895f && abs(dx) > abs(dy) * .32f
            mode = if (push && (fromHub || radial < 0 && !atRoot || radial > 0 && target == 0 && center?.folder == true))
                Mode.RADIAL else Mode.SCROLL
            circular = abs(dx) > abs(dy) * .27f && abs(ux * dy - uy * dx) > distance * .78f
        }
        if (mode == Mode.RADIAL) {
            val threshold = min(46 * layout.density, (layout.outer - layout.inner) * .24f)
            when {
                radius <= first - threshold && !atRoot -> back()
                target == 0 && (radius >= layout.enter && first < layout.enter || !fromHub && radius >= first + threshold) -> enter()
            }
        } else if (mode == Mode.SCROLL && rows.size > 1) {
            val straight = -layout.side * dy / layout.swipe
            val a = atan2(startY - layout.y, startX - layout.x) - atan2(y - layout.y, x - layout.x)
            val arc = atan2(sin(a), cos(a)) / WheelLayout.STEP
            if (!circular && abs(dx) > abs(dy) * .35f && abs(radius - first) < first * .16f && abs(arc) > .12f)
                circular = true
            if (abs(dy) > abs(dx) * 3.5f) circular = false
            if (!circular) travel = straight
            else if (radius >= layout.inner) travel = arc
        }
    }

    fun release(x: Float, y: Float): WheelChoice {
        move(x, y)
        settleFrom = 0f
        if (mode == Mode.SCROLL) {
            settleFrom = drag
            level.index = index
            travel = 0f
            return WheelChoice.Stay
        }
        if (mode != Mode.TAP && !(mode == Mode.RADIAL && fromHub)) return WheelChoice.Stay
        if (target == null) {
            if (fromHub) {
                if (atRoot) return WheelChoice.Close
                back()
                return WheelChoice.Stay
            }
            if (layout.inCaption(startX, startY) && layout.inCaption(x, y))
                return WheelChoice.ListFolder(folder?.id)
            if (rows.isEmpty() && layout.hit(x, y) == 0) return WheelChoice.ListFolder(folder?.id)
            return WheelChoice.Close
        }
        val offset = hit(x, y)
        if (offset == null || offset != target) return WheelChoice.Stay
        if (offset != 0) {
            level.index = wrap(index + offset)
            settleFrom = -offset.toFloat()
            return WheelChoice.Stay
        }
        if (movingAtDown) return WheelChoice.Stay
        val row = center ?: return WheelChoice.Stay
        if (row.folder) {
            enter()
            return WheelChoice.Stay
        }
        return WheelChoice.Execute(row)
    }
}
