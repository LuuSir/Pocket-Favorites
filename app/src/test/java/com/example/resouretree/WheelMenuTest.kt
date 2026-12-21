package com.example.resouretree

import com.example.resouretree.domain.model.*
import com.example.resouretree.overlay.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class WheelMenuTest {
    private val screen = WheelLayout(390f, 844f, 346f, 454f, 1f, 28f)

    private fun entry(id: String, parent: String? = null, folder: Boolean = true) =
        WheelEntry(id, parent, if (folder) NodeType.FOLDER else NodeType.ITEM, "same prefix $id", ActionType.COPY, 0)

    private fun WheelMenu.slide(slot: Int, radius: Float = layout.middle): Boolean {
        val a = angle(slot)
        return move(layout.x + layout.side * cos(a) * radius, layout.y + sin(a) * radius)
    }

    private fun WheelMenu.push(slot: Int) {
        slide(slot)
        assertTrue(slide(slot, layout.enter + 5))
        assertNull(choice())
    }

    // Drive the same clockwise screen rotation on both sides, independently of the menu's hit test.
    private fun WheelMenu.rotateOnScreen(radians: Float, radius: Float = trackRadius): Boolean {
        val center = layout.start + layout.span / 2
        val angle = atan2(sin(center), layout.side * cos(center)) + radians
        return move(layout.x + radius * cos(angle), layout.y + radius * sin(angle))
    }

    @Test fun smallBubbleKeepsTheDefaultTargetsAndAllSizesCanTurnAndSelect() {
        val entries = mapOf<String?, List<WheelEntry>>(null to List(13) { entry("$it", folder = false) })
        for (density in listOf(1f, 2.625f, 3.5f)) {
            val width = 360 * density
            val height = 740 * density
            for (dp in FloatingEntrySettings.MIN_SIZE..FloatingEntrySettings.MAX_SIZE step 4) {
                val radius = (dp * density).roundToInt() / 2f
                for (x in listOf(radius, width - radius)) for (y in listOf(radius, height / 2, height - radius)) {
                    val g = WheelLayout(width, height, x, y, density, radius)
                    val menu = WheelMenu(g, entries)
                    assertTrue(g.usable)
                    if (dp <= FloatingEntrySettings.DEFAULT_SIZE) {
                        val normal = WheelLayout(width, height, x, y, density, 28 * density)
                        assertEquals(normal.inner, g.inner, .01f)
                        assertEquals(normal.middle, g.middle, .01f)
                        assertEquals(WheelMenu(normal, entries).trackRadius, menu.trackRadius, .01f)
                    }
                    val arc = menu.turnAngle + .02f
                    menu.rotateOnScreen(0f)
                    assertTrue(menu.rotateOnScreen(arc))
                    assertEquals(1, menu.page)
                    repeat(menu.slots - 1) { i ->
                        menu.slide(i)
                        assertEquals(WheelChoice.Execute(menu.rows[g.pageSize + i]), menu.choice())
                    }
                    menu.rotateOnScreen(arc)
                    assertTrue(menu.rotateOnScreen(0f))
                    assertEquals(0, menu.page)
                    assertNull(menu.choice())
                    menu.slide(0)
                    assertEquals(WheelChoice.Execute(menu.rows.first()), menu.choice())
                }
            }
        }
    }

    @Test fun clockwiseAdvancesCounterclockwiseReversesOnBothEdgesAndInCorners() {
        for (x in listOf(28f, 362f)) for (y in listOf(28f, 422f, 816f)) {
            val g = WheelLayout(390f, 844f, x, y, 1f, 28f)
            for (count in listOf(g.pageSize + 1, 13, 1025)) {
                val menu = WheelMenu(g, mapOf(null to List(count) { entry("f$it") }))
                val arc = menu.turnAngle + .025f
                assertFalse(menu.rotateOnScreen(0f))
                assertTrue(menu.onTrack)
                assertFalse(menu.rotateOnScreen(arc * .5f))
                assertTrue(menu.drag in 0.1f..0.5f)
                assertTrue(menu.rotateOnScreen(arc))
                assertEquals(1, menu.page)
                assertEquals(1, menu.pageTurn)
                repeat(3) { assertFalse(menu.rotateOnScreen(arc)) }
                assertNull(menu.choice())
                assertFalse(menu.rotateOnScreen(arc * .5f))
                assertTrue(menu.drag < 0f)
                assertTrue(menu.rotateOnScreen(0f))
                assertEquals(0, menu.page)
                assertEquals(-1, menu.pageTurn)
                assertTrue(menu.rotateOnScreen(-arc))
                assertEquals(menu.pageCount - 1, menu.page)
                assertEquals(-1, menu.pageTurn)
                assertEquals("f${count - 1}", menu.item(menu.slots - 2)?.id)
                assertTrue(menu.rotateOnScreen(0f))
                assertEquals(0, menu.page)
                assertEquals(1, menu.pageTurn)
                assertNull(menu.choice())
            }
        }
    }

    @Test fun sameGestureCanAdvanceTwiceReverseAndSlideOutToChoose() {
        val menu = WheelMenu(screen, mapOf(null to List(13) { entry("$it", folder = false) }))
        val angle = menu.turnAngle + .05f
        menu.rotateOnScreen(-angle)
        assertTrue(menu.rotateOnScreen(0f))
        assertTrue(menu.rotateOnScreen(angle))
        assertEquals(2, menu.page)
        assertTrue(menu.rotateOnScreen(0f))
        assertEquals(1, menu.page)
        menu.slide(2)
        assertEquals("6", (menu.choice() as WheelChoice.Execute).item.id)
        menu.move(screen.x, screen.y)
        assertNull(menu.choice())
    }

    @Test fun selectionJitterAndAnAbandonedPartialSwipeDoNotPage() {
        val menu = WheelMenu(screen, mapOf(null to List(13) { entry("$it") }))
        for (i in 0 until menu.slots) {
            assertFalse(menu.slide(i))
            assertEquals(i, menu.selected)
        }
        menu.rotateOnScreen(0f)
        repeat(4) {
            menu.rotateOnScreen(.035f)
            menu.rotateOnScreen(-.035f)
        }
        assertEquals(0f, menu.drag)
        menu.rotateOnScreen(.5f)
        assertNull(menu.choice())
        menu.move(screen.x, screen.y)
        assertEquals(0f, menu.drag)
        assertFalse(menu.onTrack)
        menu.rotateOnScreen(-.55f)
        assertEquals(0, menu.page)
        assertNull(menu.choice())
        val single = WheelMenu(screen, mapOf(null to listOf(entry("only"))))
        single.rotateOnScreen(-.6f)
        single.rotateOnScreen(.6f)
        assertFalse(single.onTrack)
        assertEquals(0, single.page)
        assertEquals(0f, single.drag)
    }

    @Test fun childHasItsOwnSwipeAndReturningRestoresParentPage() {
        val items = List(13) { entry("f$it") } + List(9) { entry("s$it", "f12") }
        val menu = WheelMenu(screen, items.groupBy { it.parentId })
        menu.rotateOnScreen(0f)
        menu.rotateOnScreen(-.9f)
        menu.push(0)
        assertEquals("f12", menu.folder?.id)
        assertEquals(0, menu.page)
        menu.rotateOnScreen(0f)
        assertTrue(menu.rotateOnScreen(-.9f))
        assertEquals(2, menu.page)
        assertEquals("s8", menu.item(0)?.id)
        assertTrue(menu.rotateOnScreen(-.9f, (screen.inner + screen.back) / 2))
        assertTrue(menu.atRoot)
        assertEquals(3, menu.page)
        assertFalse(menu.onTrack)
        assertNull(menu.choice())
    }

    @Test fun allSiblingCountsIncludeEveryIdExactlyOnceAndCycleToPageOne() {
        for (count in listOf(0, 1, 4, 5, 10, 11, 13, 101, 1025)) {
            val entries = List(count) { entry(it.toString()) }
            for (geometry in listOf(screen, WheelLayout(320f, 480f, 22f, 22f, 1f, 18f))) {
                val wheel = WheelMenu(geometry, mapOf(null to entries))
                val ids = mutableListOf<String>()
                repeat(wheel.pageCount) { page ->
                    assertEquals(page, wheel.page)
                    assertTrue(wheel.slots in 1..5)
                    for (slot in 0 until wheel.slots - 1) {
                        wheel.slide(slot)
                        ids.add((wheel.choice() as WheelChoice.ListFolder).id!!)
                    }
                    wheel.slide(wheel.slots - 1)
                    assertEquals(WheelChoice.ListFolder(null), wheel.choice())
                    if (wheel.pageCount > 1) wheel.push(wheel.slots - 1)
                }
                assertEquals(0, wheel.page)
                assertEquals(entries.map { it.id }, ids)
            }
        }
    }

    @Test fun returningRestoresParentPageAndHoldingDoesNotJumpOrExecute() {
        val menu = WheelMenu(screen, (List(13) { entry("f$it") } +
            listOf(entry("sub", "f12"), entry("target", "sub", false))).groupBy { it.parentId })
        assertEquals(4, menu.layout.pageSize)
        repeat(3) { menu.push(menu.slots - 1) }
        assertEquals(3, menu.page)
        menu.push(0)
        assertEquals("f12", menu.folder?.id)
        repeat(20) { menu.slide(0, screen.enter + 3) }
        assertNull(menu.choice())
        menu.push(0)
        menu.slide(0)
        assertEquals("target", (menu.choice() as WheelChoice.Execute).item.id)
        assertFalse(menu.slide(0, screen.outer))
        assertTrue(menu.slide(0, screen.back - 3))
        repeat(10) { menu.slide(0, screen.back - 4) }
        assertEquals("f12", menu.folder?.id)
        assertNull(menu.choice())
        menu.slide(0)
        assertTrue(menu.slide(0, screen.back - 3))
        assertTrue(menu.atRoot)
        assertEquals(3, menu.page)
        assertNull(menu.choice())
        menu.move(screen.x, screen.y)
        assertNull(menu.choice())
    }

    @Test fun folderChangesRequireOutwardMotionAndEmptyFolderCanBeLeft() {
        val menu = WheelMenu(screen, mapOf(null to listOf(entry("A"), entry("B"))))
        menu.slide(0)
        repeat(10) { menu.slide(0, screen.enter - 2) }
        assertEquals(WheelChoice.ListFolder("A"), menu.choice())
        assertFalse(menu.slide(1, screen.enter + 3))
        assertTrue(menu.atRoot)
        menu.push(1)
        assertEquals(1, menu.slots)
        assertEquals("B", menu.folder?.id)
        menu.slide(0)
        assertTrue(menu.slide(0, screen.back - 1))
        assertTrue(menu.atRoot)
        assertNull(menu.choice())
    }

    @Test fun edgeGeometryAndMirroredHitsStayInsideTheWindow() {
        for ((w, h) in listOf(320f to 480f, 412f to 915f, 780f to 360f, 1080f to 2400f)) {
            val density = if (h > 1000) 3f else 1f
            for (r in listOf(18f * density, 48f * density)) {
                for (x in listOf(r, w / 2, w - r)) for (y in listOf(r, h / 2, h - r)) {
                    val g = WheelLayout(w, h, x, y, density, r)
                    assertTrue(g.usable)
                    val m = WheelMenu(g, mapOf(null to List(18) { entry("node$it") }))
                    for (i in 0..100) {
                        val angle = g.start + g.span * i / 100
                        assertTrue(x + cos(angle) * g.outer * g.side in 0f..w)
                        assertTrue(y + sin(angle) * g.outer in 0f..h)
                    }
                    repeat(m.slots) { m.slide(it); assertEquals(it, m.selected) }
                    m.slide(0)
                    assertTrue(m.slide(0, g.outer))
                    assertEquals("node0", m.folder?.id)
                }
            }
        }
    }

    @Test fun releaseOutsideAndChangedDataDoNotSelectByIndex() {
        val a = entry("id", folder = false)
        val b = a.copy(id = "id2")
        val menu = WheelMenu(screen, mapOf(null to listOf(a, b)))
        menu.slide(1)
        assertEquals(WheelChoice.Execute(b), menu.choice())
        menu.slide(1, screen.outer * 2)
        assertNull(menu.choice())
        val original = ResourceNode(a.id, a.parentId, a.type, a.name, updatedAt = 0, action = ResourceAction(ActionType.COPY))
        assertTrue(a.matches(original))
        assertFalse(b.matches(original))
        assertFalse(a.matches(original.copy(updatedAt = 1)))
        assertFalse(a.matches(original.copy(parentId = "another")))
    }
}
