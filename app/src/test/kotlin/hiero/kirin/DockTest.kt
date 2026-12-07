package hiero.kirin

import org.junit.Assert.assertEquals
import org.junit.Test

class DockTest {
    @Test fun movingSkipsAppsThatAreNotShown() =
        assertEquals(listOf("c", "gone", "a"), Apps.swapped(listOf("a", "gone", "c"), "a", "c"))

    @Test fun screens() = assertEquals(
        listOf("BOTH true true", "TOP true false", "BOTTOM false true", "NONE false false"),
        DockScreens.entries.map { "$it ${it.shows(0)} ${it.shows(4)}" },
    )
}
