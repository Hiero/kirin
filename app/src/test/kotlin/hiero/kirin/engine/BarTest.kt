package hiero.kirin.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class BarTest {
    @Test fun configReplacesOnlyTheRowsItNames() {
        val c = BarConfig("# mine\ntop.right = weather  battery # comment\nbottom.left=\n")
        assertEquals(listOf("weather", "battery"), c.items("top", "right"))
        assertEquals(emptyList<String>(), c.items("bottom", "left"))
        assertEquals(listOf("clock"), c.items("top", "center"))
        assertEquals(setOf("weather"), c.plugins)
    }

    @Test fun pluginInterval() {
        assertEquals(5, Plugin("a", "# every: 5\necho").seconds)
        assertEquals(2, Plugin("a", "#every: 0").seconds)
        assertEquals(30, Plugin("a", "echo every: 5").seconds)
    }

    @Test fun wifi() {
        assertEquals("3", Bar.wifiLevel("Wifi is connected to \"x\"\nWifiInfo: RSSI: -29, Link"))
        assertEquals("1", Bar.wifiLevel("Wifi is connected to \"x\"\nWifiInfo: RSSI: -80, Link"))
        assertEquals("", Bar.wifiLevel("Wifi is disabled"))
    }
}
