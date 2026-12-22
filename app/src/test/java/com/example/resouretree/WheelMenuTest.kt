package com.example.resouretree

import com.example.resouretree.domain.model.*
import com.example.resouretree.overlay.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class WheelMenuTest {
    private val screen = WheelLayout(390f, 844f, 346f, 354f, 1f, 28f)

    private fun entry(id: String, parent: String? = null, folder: Boolean = true) =
        WheelEntry(id, parent, if (folder) NodeType.FOLDER else NodeType.ITEM, "same prefix $id", ActionType.COPY, 0)

    private fun wheel(count: Int = 13, geometry: WheelLayout = screen) =
        WheelMenu(geometry, mapOf(null to List(count) { entry("$it", folder = false) }))

    private fun WheelMenu.tap(offset: Int = 0): WheelChoice {
        val a = layout.angle(offset.toFloat())
        val x = layout.pointX(a, layout.middle)
        val y = layout.pointY(a, layout.middle)
        begin(x, y)
        return release(x, y)
    }

    private fun WheelMenu.swipe(amount: Float) {
        val x = layout.pointX(WheelLayout.CENTER, layout.middle)
        val y = layout.pointY(WheelLayout.CENTER, layout.middle)
        begin(x, y)
        val end = y - layout.side * amount * layout.swipe
        move(x, end)
        assertEquals(WheelChoice.Stay, release(x, end))
    }

    @Test fun threeSectorsExactlyFillTheQuarterAndMirrorIntoAvailableSpace() {
        for ((w, h) in listOf(320f to 480f, 412f to 915f, 780f to 360f, 1080f to 2400f)) {
            val density = if (h > 1000) 3f else 1f
            for (r in listOf(18f * density, 48f * density)) {
                for (x in listOf(r, w / 2, w - r)) for (y in listOf(r, h / 2, h - r)) {
                    val g = WheelLayout(w, h, x, y, density, r)
                    assertTrue(g.usable)
                    for (degree in 0..90) {
                        val a = Math.toRadians(degree.toDouble()).toFloat()
                        assertTrue(g.pointX(a, g.outer) in 0f..w)
                        assertTrue(g.pointY(a, g.outer) in 0f..h)
                        val slot = when (degree) {
                            in 0..22 -> -g.side * g.down
                            in 23..67 -> 0
                            else -> g.side * g.down
                        }
                        assertEquals(slot, g.hit(g.pointX(a, g.middle), g.pointY(a, g.middle)))
                    }
                    assertNull(g.hit(g.captionX, g.captionY))
                    assertNull(g.hit(g.x, g.y))
                    assertNull(g.hit(g.pointX(-.1f, g.middle), g.pointY(-.1f, g.middle)))
                }
            }
        }
    }

    @Test fun smallBubbleKeepsTargetsAndAllSizesCanTurnAndSelect() {
        for (density in listOf(1f, 2.625f, 3.5f)) {
            val width = 360 * density
            val height = 740 * density
            for (dp in FloatingEntrySettings.MIN_SIZE..FloatingEntrySettings.MAX_SIZE step 4) {
                val radius = (dp * density).roundToInt() / 2f
                for (x in listOf(radius, width - radius)) for (y in listOf(radius, height / 2, height - radius)) {
                    val g = WheelLayout(width, height, x, y, density, radius)
                    assertTrue(g.usable)
                    if (dp <= FloatingEntrySettings.DEFAULT_SIZE) {
                        val normal = WheelLayout(width, height, x, y, density, 28 * density)
                        assertEquals(normal.inner, g.inner, .01f)
                        assertEquals(normal.middle, g.middle, .01f)
                        assertEquals(normal.swipe, g.swipe, .01f)
                    }
                    val m = wheel(geometry = g)
                    m.swipe(1f)
                    assertEquals(1, m.index)
                    assertEquals(WheelChoice.Execute(m.rows[1]), m.tap())
                    m.swipe(-1f)
                    assertEquals(0, m.index)
                }
            }
        }
    }

    @Test fun counterclockwiseAdvancesAndClockwiseReversesOnAllCorners() {
        for (x in listOf(28f, 362f)) for (y in listOf(28f, 422f, 816f)) {
            val g = WheelLayout(390f, 844f, x, y, 1f, 28f)
            val m = wheel(geometry = g)
            val a = atan2(g.down.toFloat(), g.side.toFloat())
            fun turn(sign: Int) {
                m.begin(g.x + g.middle * cos(a), g.y + g.middle * sin(a))
                for (i in 1..10) {
                    val turn = a - .059f * i * sign
                    m.move(g.x + g.middle * cos(turn), g.y + g.middle * sin(turn))
                }
                assertEquals(WheelChoice.Stay, m.release(
                    g.x + g.middle * cos(a - .59f * sign), g.y + g.middle * sin(a - .59f * sign)))
            }
            turn(1)
            assertEquals(1, m.index)
            turn(-1)
            assertEquals(0, m.index)
            turn(-1)
            assertEquals(12, m.index)
        }
    }

    @Test fun everySiblingCanBeCenteredAndThereAreNoRepeatedPreviews() {
        for (count in listOf(0, 1, 2, 3, 4, 5, 10, 11, 13, 101, 1025)) {
            val menu = wheel(count)
            val seen = mutableListOf<String>()
            repeat(count) {
                val ids = (-1..1).mapNotNull { menu.item(it)?.id }
                assertEquals(count.coerceAtMost(3), ids.distinct().size)
                assertEquals(ids.distinct(), ids)
                seen.add(menu.center!!.id)
                menu.swipe(1f)
            }
            assertEquals(0, menu.index)
            assertEquals(menu.rows.map { it.id }, seen)
        }
    }

    @Test fun tappingPreviewOnlyCentersAndCaptionOpensSearch() {
        val m = wheel()
        assertEquals(WheelChoice.Stay, m.tap(1))
        assertEquals(1, m.index)
        assertEquals(-1f, m.settleFrom)
        assertEquals(WheelChoice.Execute(m.rows[1]), m.tap())
        assertEquals(WheelChoice.Stay, m.tap(-1))
        assertEquals(0, m.index)
        m.begin(screen.captionX, screen.captionY)
        assertEquals(WheelChoice.ListFolder(null), m.release(screen.captionX, screen.captionY))
    }

    @Test fun animatedTransitionCanBeInterruptedByScrollingOrClosingButNotByExecuting() {
        val m = wheel()
        val x = screen.x - 112f
        val y = screen.y + 112f
        m.begin(x, y, moving = true)
        assertEquals(WheelChoice.Stay, m.release(x, y))
        m.begin(x, y, moving = true)
        assertEquals(WheelChoice.Stay, m.release(x, y + screen.swipe))
        assertEquals(1, m.index)
        m.begin(20f, 200f, moving = true)
        assertEquals(WheelChoice.Close, m.release(20f, 200f))
    }

    @Test fun scrollingReversesInOneStrokeAndNeverRunsAnAction() {
        val m = wheel()
        val x = screen.x - 112f
        val y = screen.y + 112f
        m.begin(x, y)
        m.move(x, y + screen.swipe * 2)
        assertEquals(2, m.index)
        m.move(x, y - screen.swipe * .25f)
        assertEquals(0, m.index)
        assertEquals(-.25f, m.drag, .001f)
        assertEquals(WheelChoice.Stay, m.release(x, y))
        assertEquals(0, m.index)
        m.swipe(.26f)
        assertEquals(0, m.index)
        assertEquals(.26f, m.settleFrom, .001f)
    }

    @Test fun enteringLocksTheStrokeAndRestoresParentPositionOnReturn() {
        val entries = List(13) { entry("f$it") } + List(9) { entry("s$it", "f12") } +
            entry("target", "s8", false)
        val m = WheelMenu(screen, entries.groupBy { it.parentId })
        m.swipe(-1f)
        val x = screen.x
        val y = screen.y
        m.begin(x - 90, y + 90)
        m.move(x - 160, y + 160)
        repeat(10) { m.move(x - 164, y + 164) }
        assertEquals("f12", m.folder?.id)
        assertEquals(WheelChoice.Stay, m.release(x - 164, y + 164))
        assertEquals("s0", m.center?.id)
        m.swipe(-1f)
        assertEquals(WheelChoice.Stay, m.tap())
        assertEquals("target", m.center?.id)
        m.begin(x - 120, y + 120)
        m.move(x - 60, y + 60)
        assertEquals(WheelChoice.Stay, m.release(x, y))
        assertEquals("f12", m.folder?.id)
        assertEquals(8, m.index)
        m.begin(x, y)
        assertEquals(WheelChoice.Stay, m.release(x, y))
        assertEquals(12, m.index)
        assertTrue(m.atRoot)
    }

    @Test fun initialHoldAndCoalescedPushStayOpenUntilAnOutsideTap() {
        val m = WheelMenu(screen, mapOf(null to listOf(entry("empty"))))
        val x = screen.x
        val y = screen.y
        assertEquals(WheelChoice.Stay, m.release(x, y))
        m.begin(x, y)
        assertEquals(WheelChoice.Stay, m.release(x - 165, y + 165))
        assertEquals("empty", m.folder?.id)
        assertNull(m.center)
        m.begin(40f, 200f)
        assertEquals(WheelChoice.Close, m.release(40f, 200f))
    }

    @Test fun longPressCanReachAnItemAndReleasingOutsideNeverExecutes() {
        val m = wheel()
        val x = screen.x
        val y = screen.y
        for (i in 1..110) m.move(x - i, y + i)
        assertEquals(WheelChoice.Execute(m.rows.first()), m.release(x - 110, y + 110))
        m.begin(x - 100, y + 100)
        assertEquals(WheelChoice.Stay, m.release(x - 205, y + 205))
        val a = m.rows.first()
        val original = ResourceNode(a.id, a.parentId, a.type, a.name, updatedAt = 0, action = ResourceAction(ActionType.COPY))
        assertTrue(a.matches(original))
        assertFalse(m.rows[1].matches(original))
        assertFalse(a.matches(original.copy(updatedAt = 1)))
        assertFalse(a.matches(original.copy(parentId = "another")))
    }
}
