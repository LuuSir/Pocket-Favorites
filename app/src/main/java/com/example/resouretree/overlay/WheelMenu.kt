package com.example.resouretree.overlay

import com.example.resouretree.domain.model.WheelEntry
import kotlin.math.*

/** All coordinates are local to the wheel window, in pixels. Angles increase from top to bottom. */
internal class WheelLayout(
    private val width: Float, height: Float, val x: Float, val y: Float, private val density: Float, buttonRadius: Float
) {
    val side = if (x >= width / 2) -1 else 1
    private val horizontal = max(x, width - x)
    private val vertical = max(y, height - y)
    val captionBeside = vertical < 282 * density && horizontal - 158 * density > vertical - 112 * density
    private val available = if (captionBeside) horizontal - 158 * density else vertical - 112 * density
    val outer = minOf(178 * density, horizontal - 9 * density, height / 2 - 9 * density, available).coerceAtLeast(1f)
    val inner = max(38 * density, buttonRadius + 6 * density)
    val usable = outer - inner >= 72 * density
    val back = inner + (outer - inner) * .18f
    val enter = outer - (outer - inner) * .15f
    val middle = (enter + back) / 2
    val margin = (enter - back) * .24f
    private fun reach(distance: Float) = asin(((distance - 8 * density) / outer).coerceIn(0f, 1f))
    private fun angleLimit(distance: Float) = if (distance < outer + 8 * density) reach(distance)
        else (PI / 2).toFloat() + reach(minOf(x, width - x))
    private val up = angleLimit(y)
    val span = minOf(2.86f, up + angleLimit(height - y))
    val start = (-span / 2).coerceIn(-up, (angleLimit(height - y) - span).coerceAtLeast(-up))
    // Keep the list slot at the end, shrinking the page near corners rather than shrinking hit targets.
    val pageSize = ((span * middle / (48 * density)).toInt() - 1).coerceIn(1, 4)
}

internal sealed interface WheelChoice {
    data class ListFolder(val id: String?, val focusId: String? = null) : WheelChoice
    data class Execute(val item: WheelEntry) : WheelChoice
}

/** One immutable snapshot per press. Only the blue arc interprets a circular swipe as paging. */
internal class WheelMenu(
    val layout: WheelLayout,
    private val children: Map<String?, List<WheelEntry>>
) {
    private data class Level(val folder: WheelEntry?, var page: Int = 0)
    private val levels = mutableListOf(Level(null))
    private val current get() = levels.last()
    val folder get() = current.folder
    val atRoot get() = levels.size == 1
    val page get() = current.page
    val pageCount get() = max(1, (rows.size + layout.pageSize - 1) / layout.pageSize)
    val rows get() = children[folder?.id].orEmpty()
    val offset get() = page * layout.pageSize
    fun slotsOn(index: Int) = min(layout.pageSize, rows.size - index * layout.pageSize) + 1
    val slots get() = slotsOn(page)
    val step get() = layout.span / slots
    var selected = -1
        private set
    val onList get() = selected == slots - 1
    fun item(slot: Int): WheelEntry? = if (slot in 0 until slots - 1) rows[offset + slot] else null
    fun angle(slot: Int) = layout.start + step * (slot + .5f)

    fun choice(): WheelChoice? {
        if (onList) return WheelChoice.ListFolder(folder?.id)
        val row = item(selected) ?: return null
        return if (row.folder) WheelChoice.ListFolder(row.id) else WheelChoice.Execute(row)
    }

    // Separate the paging arc from both the green return band and the item labels.
    val trackStart get() = if (atRoot) layout.inner else layout.back
    val trackEnd get() = layout.back + (layout.enter - layout.back) * (if (atRoot) .14f else .29f)
    val trackRadius get() = (trackStart + trackEnd) / 2
    val turnAngle = min(.8f, layout.span * .4f)
    private var originAngle: Float? = null
    val onTrack get() = originAngle != null
    var drag = 0f
        private set
    // Keep the physical direction even across page 1 and when there are exactly two pages.
    var pageTurn = 0
        private set

    private fun leaveTrack() {
        drag = 0f
        originAngle = null
    }

    private fun turn(direction: Int) {
        pageTurn = direction
        current.page = (page + direction + pageCount) % pageCount
    }

    private fun rotate(angle: Float): Boolean {
        selected = -1
        armed = -1
        val origin = originAngle
        if (origin == null) {
            originAngle = angle
            return false
        }
        // Screen Y increases downwards. Undo the fan's mirror for clockwise motion on the right.
        val sweep = (angle - origin) * layout.side
        val slop = .09f
        if (abs(sweep) < turnAngle) {
            drag = if (abs(sweep) <= slop) 0f else sign(sweep) * .5f * (abs(sweep) - slop) / (turnAngle - slop)
            return false
        }
        turn(if (sweep > 0) 1 else -1)
        originAngle = angle
        drag = 0f
        return true
    }

    private var lastRadius = 0f
    private var armed = -1
    private var canReturn = false
    private var enteredAt: Float? = null
    private var returning = false

    private fun pick(angle: Float): Int {
        if (angle < layout.start || angle > layout.start + layout.span) return -1
        if (selected >= 0 && abs(angle - this.angle(selected)) < step / 2 + .04f) return selected
        return ((angle - layout.start) / step).toInt().coerceAtMost(slots - 1)
    }

    /** True only on a level/page change, for haptics. No timers run inside the menu. */
    fun move(x: Float, y: Float): Boolean {
        pageTurn = 0
        val dx = (x - layout.x) * layout.side
        val dy = y - layout.y
        val radius = hypot(dx, dy)
        val angle = atan2(dy, dx)
        // Android can coalesce a quick stroke into a single MOVE across the whole band.
        if (lastRadius <= layout.inner && radius >= layout.enter && radius <= layout.outer + layout.margin) {
            update(layout.middle, angle)
        }
        return update(radius, angle)
    }

    private fun update(radius: Float, angle: Float): Boolean {
        val previous = lastRadius
        lastRadius = radius
        val slot = pick(angle)
        // A little radial hysteresis lets a thumb follow the arc without repeatedly losing its grip.
        val tolerance = if (onTrack) layout.margin * .24f else 0f
        if (pageCount > 1 && slot >= 0 && radius > layout.inner &&
            radius > trackStart - tolerance && radius <= trackEnd + tolerance) {
            enteredAt = null
            returning = false
            canReturn = !atRoot
            return rotate(angle)
        }
        val wasOnTrack = onTrack
        leaveTrack()
        if (!atRoot && canReturn && (previous > layout.back || wasOnTrack) && radius <= layout.back &&
            (slot >= 0 || radius <= layout.inner)) {
            levels.removeAt(levels.lastIndex)
            resetSelection(null)
            return true
        }
        if (radius <= layout.inner || slot < 0 || radius > layout.outer + layout.margin) {
            selected = -1
            armed = -1
            return false
        }
        // After switching, an unmoving finger must not select the entry that just appeared under it.
        enteredAt?.let {
            if (radius > layout.enter - layout.margin && abs(angle - it) < .20f) return false
            enteredAt = null
        }
        if (returning && radius < layout.back + layout.margin) return false
        returning = false
        if (!atRoot && radius <= layout.back) {
            selected = -1
            return false
        }
        if (radius >= layout.back + layout.margin) canReturn = !atRoot
        if (armed != slot) armed = -1
        val row = item(slot)
        val canPush = row?.folder == true || (row == null && pageCount > 1)
        if (canPush && radius >= layout.enter && previous < layout.enter && armed == slot) {
            if (row == null) turn(1)
            else levels.add(Level(row))
            resetSelection(angle)
            return true
        }
        if (canPush && radius in layout.back..(layout.enter - layout.margin)) armed = slot
        selected = slot
        return false
    }

    private fun resetSelection(outwardAngle: Float?) {
        enteredAt = outwardAngle
        returning = outwardAngle == null
        selected = -1
        armed = -1
        canReturn = !atRoot && !returning
    }
}
