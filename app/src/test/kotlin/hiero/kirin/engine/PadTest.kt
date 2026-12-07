package hiero.kirin.engine

import org.junit.Assert.*
import org.junit.Test

class PadTest {
    private var can = true
    private var options = ButtonOptions(ButtonOptions.Press.HOLD, ButtonOptions.Press.HOLD)
    private var recents = false
    private val pad = Pad({ options }, { recents }) { can }
    private fun press(code: Int, at: Long) = pad.event(1, code, 1, at)
    private fun release(code: Int, at: Long) = pad.event(1, code, 0, at)
    private fun holdSelect(at: Long) { press(Pad.SELECT, at); pad.tick(at + 500); release(Pad.SELECT, at + 600) }

    @Test fun holdTogglesMode() {
        assertNull(press(Pad.R1, 0)); release(Pad.R1, 10)
        holdSelect(100); assertTrue(pad.managing)
        assertEquals(Action.FOCUS_RIGHT, press(Pad.R1, 1000)); release(Pad.R1, 1010)
        holdSelect(2000); assertFalse(pad.managing)
    }

    @Test fun shortPressAndCombosDoNot() {
        press(Pad.SELECT, 0); release(Pad.SELECT, 200); pad.tick(600); assertFalse(pad.managing)
        press(Pad.SELECT, 1000); press(Pad.START, 1100); pad.tick(2000); assertFalse(pad.managing)
        release(Pad.START, 2100); pad.tick(3000); assertFalse(pad.managing)
    }

    @Test fun notOverGamesAndLeavesWhenOneStarts() {
        can = false; holdSelect(0); assertFalse(pad.managing)
        can = true; holdSelect(1000); assertTrue(pad.managing)
        can = false; pad.tick(2000); assertFalse(pad.managing)
    }

    @Test fun dpadAsKeyAndHatCountsOnce() {
        holdSelect(0)
        assertEquals(Action.SEND_DOWN, press(Pad.DPAD_DOWN, 1000))
        assertNull(pad.event(3, Pad.HAT_Y, 1, 1001))
        assertFalse(pad.neutral)
        release(Pad.DPAD_DOWN, 1100); pad.event(3, Pad.HAT_Y, 0, 1100)
        assertTrue(pad.neutral)
    }

    @Test fun homeLeavesTheMode() { holdSelect(0); press(102, 1000); release(102, 1100); assertFalse(pad.managing) }

    @Test fun startOpensTheLauncherAndLeavesTheMode() {
        assertNull(press(Pad.START, 0)); release(Pad.START, 10)
        holdSelect(100)
        assertEquals(Action.LAUNCHER, press(Pad.START, 1000)); assertFalse(pad.managing); assertFalse(pad.neutral)
        release(Pad.START, 1100); assertTrue(pad.neutral)
    }

    @Test fun keyboardLeavesTheMode() { holdSelect(0); assertEquals(Action.KEYBOARD, press(Pad.B, 1000)); assertFalse(pad.managing) }

    @Test fun emergencyStop() {
        press(Pad.L3, 0); press(Pad.R3, 100)
        assertNull(pad.tick(2000)); assertEquals(Action.STOP, pad.tick(2100))
    }

    private fun tap(code: Int, at: Long) = press(code, at).also { release(code, at + 50) }

    @Test fun selectTwice() {
        options = ButtonOptions()
        tap(Pad.SELECT, 0); tap(Pad.SELECT, 400); assertFalse(pad.managing)
        tap(Pad.SELECT, 600); assertTrue(pad.managing)
        tap(Pad.SELECT, 800); assertTrue("a third press is a new first one", pad.managing)
        tap(Pad.SELECT, 1000); assertFalse(pad.managing)
        tap(Pad.SELECT, 2000); tap(Pad.A, 2100); tap(Pad.SELECT, 2200); assertFalse(pad.managing)
        press(Pad.SELECT, 3000); assertNull(pad.tick(4000)); assertFalse("holding does nothing", pad.managing)
    }

    @Test fun backHeldOpensRecentsAlsoOverGames() {
        can = false
        assertNull(tap(Pad.BACK, 0)); assertNull(pad.tick(1000))
        press(Pad.BACK, 2000); assertNull(pad.tick(2300)); assertEquals(Action.RECENTS, pad.tick(2400)); assertNull(pad.tick(2500))
    }

    @Test fun backTwice() {
        options = ButtonOptions(back = ButtonOptions.Press.DOUBLE)
        assertNull(tap(Pad.BACK, 0)); assertEquals(Action.RECENTS, tap(Pad.BACK, 250))
        assertNull(tap(Pad.BACK, 2000)); assertNull(tap(Pad.BACK, 2400))
        press(Pad.BACK, 5000); assertNull(pad.tick(6000))
    }

    @Test fun recentsTakesTheButtons() {
        recents = true
        assertEquals(Action.GO_RIGHT, press(Pad.DPAD_RIGHT, 0)); assertNull(pad.event(3, Pad.HAT_X, 1, 5))
        release(Pad.DPAD_RIGHT, 100); pad.event(3, Pad.HAT_X, 0, 100)
        assertEquals(Action.GO_EXIT, tap(Pad.BACK, 1000)); assertNull(pad.tick(2000))
        press(102, 3000); assertEquals(Action.GO_EXIT, release(102, 3050))
    }

    @Test fun optionsFile() {
        assertEquals(ButtonOptions(), ButtonOptions.parse(null))
        assertEquals(ButtonOptions(ButtonOptions.Press.HOLD, ButtonOptions.Press.DOUBLE), ButtonOptions.parse("select=hold\nback=double\n"))
        assertEquals(ButtonOptions.Press.DOUBLE, ButtonOptions.parse("select=off").select)
    }
}
