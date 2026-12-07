package hiero.kirin.engine

import org.junit.Assert.*
import org.junit.Test

class OverviewTest {
    private fun cards(vararg ids: Int) = ids.map { Card(it, "p$it", 1f, false) }

    @Test fun movesBetweenRowsAndSkipsEmptyOnes() {
        val o = Overview(listOf(cards(1, 2, 3), cards(4)), 3, 0)
        o.move(0, 1); assertEquals(4, o.card?.id)
        o.move(0, -1); o.move(1, 0); assertEquals(2, o.card?.id)
        o.update(listOf(cards(1, 2, 3), cards())); o.move(0, 1); assertEquals(Overview.BUTTON_ROW, o.row)
        o.move(0, 1); o.move(0, -1); assertEquals(0, o.row)
    }

    @Test fun closingNeedsTwoPressesSoon() {
        val o = Overview(listOf(cards(1, 2), cards()), 1, 0)
        assertNull(o.close(0)); assertNull("too late", o.close(3000))
        o.move(1, 0); assertNull("another app", o.close(3100))
        assertEquals(Choice.Close(listOf(2)), o.close(3200))
        o.update(listOf(cards(1), cards())); assertEquals(1, o.card?.id)
    }

    @Test fun closeAllStaysOnItsScreen() {
        val o = Overview(listOf(cards(1, 2), cards(3)), 1, 0)
        assertNull(o.press(0, Overview.BUTTON_ROW, 1)); assertEquals(Choice.Close(listOf(3)), o.press(100, Overview.BUTTON_ROW, 1))
        assertNull(o.press(200, Overview.BUTTON_ROW, 2)); assertEquals(Choice.Close(listOf(1, 2, 3)), o.press(300, Overview.BUTTON_ROW, 2))
    }

    @Test fun cursorFollowsAnAppSentOver() {
        val o = Overview(listOf(cards(1, 2), cards(3)), 2, 0)
        assertEquals(Choice.Send(2), o.send())
        o.update(listOf(cards(1), cards(3, 2))); assertEquals(1 to 1, o.row to o.col)
    }

    @Test fun nothingOpen() {
        val o = Overview(listOf(cards(), cards()), null, 1)
        assertTrue(o.empty); assertNull(o.card); assertNull(o.press(0)); assertNull(o.close(0))
    }
}
