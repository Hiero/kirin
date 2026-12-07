package hiero.kirin

/** Packages whose kind can't be read from the app itself. An entry also covers packages that start with it plus a dot. */
object KnownApps {
    val FRONTENDS = setOf(
        "com.katsukasa.thorshelf", "rip.moth.cocoonshell", "com.neogamelab.neostation", "org.es_de.frontend", "com.esde.companion",
        "com.iisulauncher", "com.droiddeck.launcher", "com.quiverlauncher.app", "com.unbrokensoftware.launchbox", "xyz.blacksheep.mjolnir",
        "com.thorpathfinder.app",
    )
    val EMULATORS = setOf(
        "dev.igawa6.edenduo", "com.github.stenzek.duckstation", "me.magnum.melondualds", "com.armsx2", "com.armsx3", "com.retroarch",
        "org.vita3kplus.emulator", "com.flycast.emulator", "org.mupen64plusae", "org.azahar_emu.azahar", "info.cemu.cemu", "org.ppsspp",
        "org.dolphinemu.dolphinemu", "cyou.joiplay", "app.gamenative", "org.nxnative.android", "xendroid.compose",
        "com.rfandango.haku_x",
    )
    /** Ports and fan games that don't call themselves games. */
    val GAMES = setOf(
        "org.projectholon", "io.github.mamesj.pokemonds", "com.gosrecomp.android", "com.birabittoh.dq9recompiled", "org.theoraclesproject",
    )

    fun matches(pkg: String, list: Set<String>) = list.any { pkg == it || pkg.startsWith("$it.") }
}
