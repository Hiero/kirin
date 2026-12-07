package hiero.kirin.engine

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class PanelTest {
    private val sent = ArrayList<String>()
    private val kb = Keyboard { code, down, repeat, meta -> sent += "${if (down) "+" else "-"}$code${if (repeat > 0) "x$repeat" else ""}${if (meta and KeyEvent.META_SHIFT_ON != 0) "S" else ""}" }
    private fun key(label: String) = Keyboard.ROWS.flatten().first { it.label == label }
    private val a = key("a")
    private val b = key("b")
    private val shift = key("Shift")
    private fun tap(k: Key) { kb.press(k); kb.release(k) }

    @Test fun tappedShiftIsForOneKey() {
        tap(shift); tap(a); tap(b)
        assertEquals(listOf("+59S", "+29S", "-59", "-29", "+30", "-30"), sent)
    }

    @Test fun heldShiftEndsWithTheFinger() {
        kb.press(shift); tap(a); tap(b); kb.release(shift)
        assertEquals(listOf("+59S", "+29S", "-29S", "+30S", "-30S", "-59"), sent)
        assertFalse(kb.shift)
    }

    @Test fun shiftTwiceStaysUntilTappedAgain() {
        tap(shift); tap(shift); tap(a); tap(a); assertTrue(kb.shift)
        tap(shift); assertFalse(kb.shift); assertEquals("-59", sent.last())
    }

    @Test fun resetLetsGoOfEverything() {
        tap(shift); tap(shift); kb.press(a); kb.repeat(a); sent.clear(); kb.reset()
        assertEquals(listOf("-29S", "-59"), sent)
        kb.repeat(a); assertEquals(2, sent.size)
    }

    @Test fun everyKeyExistsOnTheHardKeyboard() {
        val keys = Keyboard.ROWS.flatten().flatMap { listOfNotNull(it, it.fn) }.filter { it.code != Keyboard.FN }
        assertEquals(emptyList<String>(), keys.filter { HardKeyboard.usage(it.code) == null }.map { it.label })
        assertEquals(keys.size, keys.map { HardKeyboard.usage(it.code) }.toSet().size)
    }

    private val mouse = ArrayList<String>()
    private val pad = Touchpad(object : Pointer {
        override fun move(dx: Int, dy: Int) { mouse += "move" }
        override fun button(right: Boolean, down: Boolean) { mouse += (if (right) "R" else "L") + (if (down) "+" else "-") }
        override fun scroll(steps: Int) { mouse += "wheel$steps" }
    })

    @Test fun tapsClick() {
        pad.down(0, 100f, 100f, 0); pad.move(0, 103f, 101f); pad.up(0, 100)
        assertEquals(listOf("L+", "L-"), mouse); mouse.clear()
        pad.down(0, 100f, 100f, 1000); pad.down(1, 300f, 100f, 1020); pad.up(0, 1100); pad.up(1, 1110)
        assertEquals(listOf("R+", "R-"), mouse)
    }

    @Test fun movingIsNotATap() { pad.down(0, 0f, 0f, 0); pad.move(0, 50f, 0f); pad.up(0, 100); assertEquals(listOf("move"), mouse) }

    @Test fun tapThenHoldDrags() {
        pad.down(0, 0f, 0f, 0); pad.up(0, 50); mouse.clear()
        pad.down(0, 0f, 0f, 150); pad.move(0, 50f, 0f); pad.up(0, 900)
        assertEquals(listOf("L+", "move", "L-"), mouse)
    }

    @Test fun twoFingersScrollAndTheLastOneDoesNotMoveTheCursor() {
        pad.down(0, 0f, 0f, 0); pad.down(1, 200f, 0f, 0)
        pad.move(0, 0f, 80f); pad.move(1, 200f, 80f)
        pad.up(0, 500); pad.move(1, 300f, 80f); pad.up(1, 600)
        assertEquals(listOf("wheel1", "wheel1"), mouse)
    }
}
