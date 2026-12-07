package hiero.kirin.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorsTest {
    @Test fun readsWhatItWrites() {
        val c = Colors(border = 0xFF123456.toInt(), bars = null, highlight = 0xFFFFFFFF.toInt())
        assertEquals(c, Colors.parse(c.format()))
    }

    @Test fun badOrMissingValuesKeepTheDefaults() {
        assertEquals(Colors(), Colors.parse(null))
        assertEquals(Colors(), Colors.parse("border=blue\nbars=#12\nother=#123456"))
        assertEquals(Colors(border = null), Colors.parse("border=wallpaper"))
    }

    @Test fun textStaysReadable() {
        assertEquals(Colors.WHITE, Colors.inkOn(0xFF16213A.toInt()))
        assertEquals(Colors.BLACK, Colors.inkOn(0xFFFFD34D.toInt()))
        assertEquals(Colors.BLACK, Colors.inkOn(Colors.BLUE))
    }

    @Test fun closingIsVisibleOnARedBorder() {
        assertEquals(Colors.RED, Colors.warning(Colors.BLUE))
        assertEquals(Colors.WHITE, Colors.warning(0xFFFF5C6C.toInt()))
    }

    @Test fun mixes() {
        assertEquals(0xFF000000.toInt(), Colors.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0f))
        assertEquals(0xFFFFFFFF.toInt(), Colors.mix(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 1f))
    }
}
