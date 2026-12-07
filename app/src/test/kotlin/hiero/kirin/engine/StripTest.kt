package hiero.kirin.engine

import org.junit.Assert.*
import org.junit.Test

class StripTest {
    private fun strip(vararg ids: Int) = Strip(1920, 1080, 56, 8).apply { ids.forEach { add(it) } }

    @Test fun twoHalvesFillTheScreen() {
        val s = strip(1, 2)
        assertEquals(Area(8, 56, 956, 1072), s.area(1))
        assertEquals(Area(964, 56, 1912, 1072), s.area(2))
        assertEquals(0, s.scroll)
    }

    @Test fun thirdColumnScrollsAndComesBack() {
        val s = strip(1, 2, 3)
        assertEquals(Area(8, 56, 956, 1072), s.area(2))
        assertEquals(964, s.area(3).left)
        assertTrue(s.focusBy(-1)); assertEquals(956, s.scroll) // already visible: no scroll
        assertTrue(s.focusBy(-1)); assertEquals(0, s.scroll)
        assertFalse(s.focusBy(-1))
    }

    @Test fun fullWidthAndMove() {
        val s = strip(1, 2)
        s.toggleWidth()
        assertEquals(Area(8, 56, 1912, 1072), s.area(2))
        s.moveBy(-1)
        assertEquals(listOf(2, 1), s.tasks)
        assertEquals(2, s.focusedTask)
        assertEquals(0, s.scroll)
    }

    @Test fun removing() {
        val s = strip(1, 2, 3)
        s.remove(1)
        assertEquals(3, s.focusedTask); assertEquals(0, s.scroll)
        s.remove(3)
        assertEquals(2, s.focusedTask)
        s.remove(2)
        assertNull(s.focusedTask)
        s.add(9)
        assertEquals(9, s.focusedTask)
    }

    @Test fun fullscreenApps() {
        val f = FullscreenApps({ it == "some.game" })
        assertTrue(f.contains("com.retroarch.aarch64")); assertTrue(f.contains("some.game")); assertTrue(f.contains(""))
        assertFalse(f.contains("org.mozilla.firefox")); assertFalse(f.contains("com.android.settings"))
    }

    @Test fun bottomScreenStartsFullWidth() {
        val s = Strip(1240, 1080, 8, 8, startFull = true)
        s.add(1); s.add(2)
        assertEquals(Area(8, 8, 1232, 1072), s.area(2))
        s.toggleWidth()
        assertEquals(608, s.area(2).right - s.area(2).left)
    }

    @Test fun restoresOrderWidthAndFocusWithoutClosedApps() {
        val s = Strip(1920, 1080, 56, 8)
        listOf(1, 2, 3).forEach(s::add)
        s.focusTask(2)
        s.toggleWidth()
        val area = s.area(2)
        val saved = s.save()
        listOf(1, 2, 3).forEach(s::remove)
        s.restore(saved) { true }
        assertEquals(listOf(1, 2, 3), s.tasks)
        assertEquals(2, s.focusedTask)
        assertEquals(area.right - area.left, s.area(2).right - s.area(2).left)
        s.restore(saved) { it != 2 }
        assertEquals(listOf(1, 3), s.tasks)
        assertEquals(1, s.focusedTask)
        s.restore(saved) { false }
        assertEquals(null, s.focusedTask)
    }
}
