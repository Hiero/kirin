package hiero.kirin.engine

import hiero.kirin.KnownApps
import java.io.File

/** Apps that are never tiled or moved: games, emulators, frontends, two-screen apps and system dialogs. */
class FullscreenApps(private val isGame: (String) -> Boolean, extra: File? = null) {
    private val listed = DEFAULT + (extra?.takeIf { it.canRead() }?.readLines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList())
    private val cache = HashMap<String, Boolean>()

    fun contains(pkg: String) = cache.getOrPut(pkg) { pkg.isEmpty() || KnownApps.matches(pkg, listed) || isGame(pkg) }

    companion object {
        val DEFAULT = KnownApps.FRONTENDS + KnownApps.EMULATORS + KnownApps.GAMES + setOf(
            "android", "com.android.systemui", "com.android.launcher3", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller", "com.odin", "com.katsukasa.thorscreens",
        )
    }
}
