package hiero.kirin

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.database.ContentObserver
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Kirin's home screen: the wallpaper and, if the user put apps in it, a dock. The bars belong to the engine. It also works
 * without the engine, then it offers to start it.
 */
open class HomeActivity : Activity() {
    private val apps by lazy { Apps(this) }
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var docked = emptyList<App>()
    /** Dock icon under the controller's cursor, -1 for none. */
    private var selected = -1
    private var stopped = false

    private lateinit var dock: LinearLayout
    private lateinit var dockScroll: HorizontalScrollView
    private lateinit var start: TextView

    private val accent get() = EngineControl.colors(this).highlight(this)
    private val onAccent get() = EngineControl.colors(this).onHighlight(this)
    private val surface by lazy { getColor(android.R.color.system_neutral1_900) }

    private val onChoice = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "dock" || key == "dockScreens") loadDock() }
    private val onCovered: () -> Unit = { showDock() }
    /** kirind.sh changes this setting when the engine starts and puts it back when it ends, however it ends. */
    private val onEngine = object : ContentObserver(main) {
        override fun onChange(self: Boolean) { main.postDelayed({ checkEngine() }, 500) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private val screen get() = display!!.displayId

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.setDecorFitsSystemWindows(false)
        dock = LinearLayout(this).apply { setPadding(dp(6), dp(6), dp(6), dp(6)) }
        dockScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFocusable = false
            background = round((surface and 0xFFFFFF) or (0xD9 shl 24), 22)
            clipToOutline = true
            addView(dock)
        }
        start = TextView(this).apply {
            text = "Kirin is stopped. Tap here or press Y to start it."
            textSize = 14f
            setTextColor(onAccent)
            background = round(accent, 20)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            visibility = View.GONE
            setOnClickListener { startEngine() }
        }
        setContentView(FrameLayout(this).apply {
            isFocusable = false
            setOnLongClickListener { homeOptions(); true }
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(start, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(12) })
                addView(dockScroll, LinearLayout.LayoutParams(-2, -2))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(dp(12), 0, dp(12), dp(6)) })
            setOnApplyWindowInsetsListener { v, i -> v.setPadding(0, 0, 0, if (lineHidden()) 0 else i.getInsets(WindowInsets.Type.navigationBars()).bottom); i }
        })
        apps.prefs.registerOnSharedPreferenceChangeListener(onChoice)
        HomeState.listeners += onCovered
        contentResolver.registerContentObserver(Settings.Global.getUriFor("transition_animation_scale"), false, onEngine)
    }

    override fun onResume() {
        super.onResume()
        window.decorView.requestApplyInsets() // the line may have been hidden or shown
        loadDock() // apps may have been installed or removed
        start.background = round(accent, 20)
        start.setTextColor(onAccent)
        checkEngine()
    }

    /** Nothing is drawn at the bottom edge, so the dock can use that space. */
    private fun lineHidden() = try {
        val r = packageManager.getResourcesForApplication("com.android.systemui")
        r.getDimension(r.getIdentifier("navigation_handle_radius", "dimen", "com.android.systemui")) == 0f
    } catch (e: Exception) { Log.w("Kirin", "gesture line", e); false }

    /** Home pressed while already here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        select(-1)
    }

    override fun onDestroy() {
        apps.prefs.unregisterOnSharedPreferenceChangeListener(onChoice)
        HomeState.listeners -= onCovered
        contentResolver.unregisterContentObserver(onEngine)
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun work(block: () -> Unit) { if (!worker.isShutdown) worker.execute(block) }

    private fun checkEngine() = work {
        val on = try { EngineControl.running(this) } catch (e: Exception) { Log.w("Kirin", "engine check", e); return@work }
        runOnUiThread {
            stopped = !on
            if (stopped) HomeState.covered.clear()
            start.visibility = if (stopped) View.VISIBLE else View.GONE
            showDock()
        }
    }

    private fun startEngine() {
        start.visibility = View.GONE
        work {
            try { EngineControl.start(this) } catch (e: Exception) {
                Log.w("Kirin", "start", e)
                runOnUiThread { Toast.makeText(this, "Could not start Kirin: ${e.message}", Toast.LENGTH_LONG).show() }
            }
            checkEngine()
        }
    }

    private fun loadDock() = work {
        val byKey = if (apps.dock.isEmpty()) emptyMap() else apps.load().associateBy { it.key }
        val list = apps.dock.mapNotNull { byKey[it] }
        val icons = list.map { apps.icon(it) }
        runOnUiThread {
            val key = docked.getOrNull(selected)?.key
            docked = list
            dock.removeAllViews()
            list.forEachIndexed { i, app ->
                dock.addView(ImageView(this).apply {
                    setImageDrawable(icons[i])
                    contentDescription = app.label
                    setPadding(dp(7), dp(7), dp(7), dp(7))
                    setOnClickListener { open(app) }
                    setOnLongClickListener { dockOptions(app); true }
                    isFocusable = false
                }, LinearLayout.LayoutParams(dp(60), dp(60)))
            }
            select(list.indexOfFirst { it.key == key })
            showDock()
        }
    }

    private fun showDock() {
        val on = docked.isNotEmpty() && screen !in HomeState.covered && apps.dockScreens.shows(screen)
        dockScroll.visibility = if (on) View.VISIBLE else View.GONE
        if (!on) select(-1)
    }

    private fun select(i: Int) {
        selected = i
        for (n in 0 until dock.childCount) dock.getChildAt(n).background = if (n == i) round(accent, 16) else null
        dock.getChildAt(i)?.let { v -> v.post { dockScroll.smoothScrollTo(v.left - (dockScroll.width - v.width) / 2, 0) } }
    }

    private fun open(app: App) {
        select(-1)
        go(apps.launchIntent(app))
    }

    private fun go(intent: Intent) {
        try {
            startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(screen).toBundle())
        } catch (e: Exception) {
            Log.w("Kirin", "open $intent", e)
            Toast.makeText(this, "Could not open it: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openLauncher() {
        select(-1)
        go(Intent(this, LauncherActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    private fun menu(title: String, items: List<Pair<String, () -> Unit>>) =
        AlertDialog.Builder(this).setTitle(title).setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }.show()

    private fun dockOptions(app: App) {
        val i = docked.indexOfFirst { it.key == app.key }
        menu(app.label, listOfNotNull(
            if (i > 0) "Move left" to { apps.moveInDock(app, docked[i - 1]) } else null,
            if (i in 0 until docked.lastIndex) "Move right" to { apps.moveInDock(app, docked[i + 1]) } else null,
            "Remove from the dock" to { apps.toggleDock(app) },
        ))
    }

    private fun homeOptions() {
        val now = apps.dockScreens
        menu("Home screen", listOf("All apps" to { openLauncher() }) +
            DockScreens.entries.filter { it != now }.map { d -> d.label to { apps.dockScreens = d } } +
            listOf("Kirin: start, stop and help" to { go(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }))
    }

    private fun press(code: Int) {
        val shown = if (dockScroll.visibility == View.VISIBLE) docked.size else 0
        val app = docked.getOrNull(selected)
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (shown > 0) select(if (selected < 0) shown - 1 else maxOf(0, selected - 1))
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (shown > 0) select(minOf(shown - 1, selected + 1))
            KeyEvent.KEYCODE_DPAD_DOWN -> if (shown > 0 && selected < 0) select(0)
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_BUTTON_B -> select(-1)
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (app != null) open(app) else openLauncher()
            KeyEvent.KEYCODE_BUTTON_START -> openLauncher()
            KeyEvent.KEYCODE_BUTTON_X -> if (app != null) dockOptions(app) else homeOptions()
            KeyEvent.KEYCODE_BUTTON_Y -> if (start.visibility == View.VISIBLE) startEngine()
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_BACK) return true // nowhere to go back to
        if (e.keyCode !in BUTTONS) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) press(e.keyCode)
        return true
    }

    private companion object {
        val BUTTONS = setOf(
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_START,
        )
    }
}

/** The bottom screen's home. Android only accepts one there that can exist twice, which the main home (singleTask) can't. */
class SecondHomeActivity : HomeActivity()
