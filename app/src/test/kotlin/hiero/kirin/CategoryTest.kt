package hiero.kirin

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryTest {
    private fun guess(pkg: String, activity: String = "a.Main", declared: Int = -1, game: Boolean = false, system: Boolean = false) =
        Category.guess(pkg, activity, declared, game, system)

    @Test fun knownAppsWinOverWhatTheyDeclare() {
        assertEquals(Category.EMULATORS, guess("com.retroarch.aarch64", declared = 0))
        assertEquals(Category.FRONTENDS, guess("com.katsukasa.thorshelf"))
        assertEquals(Category.INTERNET, guess("com.android.chrome", system = true))
    }

    @Test fun gamesByFlagCategoryOrEngine() {
        assertEquals(Category.GAMES, guess("x.y", declared = 0))
        assertEquals(Category.GAMES, guess("x.y", game = true))
        assertEquals(Category.GAMES, guess("x.y", "com.unity3d.player.UnityPlayerActivity"))
    }

    @Test fun theRest() {
        assertEquals(Category.MEDIA, guess("x.y", declared = 2))
        assertEquals(Category.SYSTEM, guess("com.android.settings", system = true))
        assertEquals(Category.TOOLS, guess("x.y"))
    }
}
