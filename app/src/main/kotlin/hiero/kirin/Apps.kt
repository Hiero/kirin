package hiero.kirin

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import java.util.concurrent.ConcurrentHashMap

enum class Category(val label: String) {
    GAMES("Games"), EMULATORS("Emulators"), FRONTENDS("Frontends"), MEDIA("Media"), INTERNET("Internet"), TOOLS("Tools"), SYSTEM("System");

    companion object {
        private val MEDIA_APPS = setOf("com.android.gallery3d", "com.android.music", "com.android.soundrecorder", "com.google.android.youtube", "com.katsukasa.thorwallhaven")
        private val INTERNET_APPS = setOf("com.android.chrome", "org.mozilla", "org.telegram", "com.tailscale", "org.kde.kdeconnect_tp", "com.android.vending")
        private val TOOL_APPS = setOf("com.android.calendar", "com.android.deskclock", "com.android.documentsui", "com.katsukasa", "hiero.kirin")
        private val GAME_ENGINES = listOf("com.unity3d.", "com.godot.", "com.epicgames.", "com.google.firebase.MessagingUnityPlayerActivity")

        /** First guess for an app; the user can change it. [declared] is ApplicationInfo.category. */
        fun guess(pkg: String, activity: String, declared: Int, isGame: Boolean, isSystem: Boolean): Category = when {
            KnownApps.matches(pkg, KnownApps.FRONTENDS) -> FRONTENDS
            KnownApps.matches(pkg, KnownApps.EMULATORS) -> EMULATORS
            KnownApps.matches(pkg, KnownApps.GAMES) -> GAMES
            KnownApps.matches(pkg, MEDIA_APPS) -> MEDIA
            KnownApps.matches(pkg, INTERNET_APPS) -> INTERNET
            KnownApps.matches(pkg, TOOL_APPS) -> TOOLS
            isGame || declared == ApplicationInfo.CATEGORY_GAME || GAME_ENGINES.any { activity.startsWith(it) } -> GAMES
            declared in listOf(ApplicationInfo.CATEGORY_AUDIO, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_IMAGE) -> MEDIA
            declared in listOf(ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_NEWS) -> INTERNET
            isSystem -> SYSTEM
            else -> TOOLS
        }
    }
}

/** One launcher icon. [key] is its activity, so an app with two icons has two entries. */
class App(val component: ComponentName, val label: String, val guess: Category) {
    val key: String = component.flattenToShortString()
}

/** Where the home screen shows the dock. */
enum class DockScreens(val label: String) {
    BOTH("Dock on both screens"), TOP("Dock on the top screen only"), BOTTOM("Dock on the bottom screen only"), NONE("No dock");

    fun shows(display: Int) = this == BOTH || this == (if (display == 0) TOP else BOTTOM)
}

/** Installed apps plus what the user chose for them: favorites (in the order added), moved categories and the dock. */
class Apps(private val ctx: Context) {
    val prefs = ctx.getSharedPreferences("launcher", Context.MODE_PRIVATE)

    fun load(): List<App> {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, PackageManager.ResolveInfoFlags.of(0)).map { r ->
            val a = r.activityInfo
            val i = a.applicationInfo
            @Suppress("DEPRECATION") val game = i.flags and ApplicationInfo.FLAG_IS_GAME != 0
            val system = i.flags and ApplicationInfo.FLAG_SYSTEM != 0
            App(ComponentName(a.packageName, a.name), r.loadLabel(pm).toString().trim(), Category.guess(a.packageName, a.name, i.category, game, system))
        }.distinctBy { it.key }.sortedBy { it.label.lowercase() }
    }

    fun category(a: App) = prefs.getString("category:${a.key}", null)?.let { n -> Category.entries.find { it.name == n } } ?: a.guess
    fun setCategory(a: App, c: Category) = prefs.edit().putString("category:${a.key}", c.name).apply()

    var favorites: List<String>
        get() = prefs.getString("favorites", "")!!.split("\n").filter { it.isNotEmpty() }
        private set(v) = prefs.edit().putString("favorites", v.joinToString("\n")).apply()

    fun toggleFavorite(a: App) { favorites = if (a.key in favorites) favorites - a.key else favorites + a.key }

    /** Apps in the home screen's dock, left to right. */
    var dock: List<String>
        get() = prefs.getString("dock", "")!!.split("\n").filter { it.isNotEmpty() }
        private set(v) = prefs.edit().putString("dock", v.joinToString("\n")).apply()

    fun toggleDock(a: App) { dock = if (a.key in dock) dock - a.key else dock + a.key }

    /** Swaps two docked apps. The list can also hold apps that are gone for now (SD card out), so positions on screen don't count. */
    fun moveInDock(a: App, b: App) { dock = swapped(dock, a.key, b.key) }

    var dockScreens: DockScreens
        get() = DockScreens.entries.find { it.name == prefs.getString("dockScreens", null) } ?: DockScreens.BOTH
        set(v) = prefs.edit().putString("dockScreens", v.name).apply()

    fun cachedIcon(a: App): Drawable? = icons[a.key]
    fun icon(a: App): Drawable = icons.getOrPut(a.key) {
        try { ctx.packageManager.getActivityIcon(a.component) } catch (e: Exception) { ctx.packageManager.defaultActivityIcon }
    }

    fun launchIntent(a: App): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.component)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    fun hidden(a: App) = prefs.getBoolean("hidden:${a.key}", false)
    fun setHidden(a: App, on: Boolean) = prefs.edit().apply { if (on) putBoolean("hidden:${a.key}", true) else remove("hidden:${a.key}") }.apply()

    /** Category shown last time. */
    var lastCategory: Category
        get() = Category.entries.find { it.name == prefs.getString("last", null) } ?: Category.GAMES
        set(v) = prefs.edit().putString("last", v.name).apply()

    companion object {
        private val icons = ConcurrentHashMap<String, Drawable>()
        fun swapped(list: List<String>, a: String, b: String) = list.map { when (it) { a -> b; b -> a; else -> it } }
    }
}
