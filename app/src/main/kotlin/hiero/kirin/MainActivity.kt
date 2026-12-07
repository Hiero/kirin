package hiero.kirin

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.widget.CompoundButton
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import hiero.kirin.engine.ButtonOptions
import hiero.kirin.engine.ButtonOptions.Press
import hiero.kirin.engine.Colors
import java.util.concurrent.Executors

/** Kirin's own screen: start and stop, colors, buttons and help. The engine runs outside the app as root. */
class MainActivity : Activity() {
    private enum class Tab(val label: String) { KIRIN("Kirin"), COLORS("Colors"), BUTTONS("Buttons"), HELP("Help") }

    private enum class Target(val label: String, val note: String, val presets: List<Int>) {
        BORDER("Border", "Around the app you control in window mode.", BRIGHT),
        BARS("Bars", "Behind the bar of both screens. The text turns black or white by itself.", DARK),
        HIGHLIGHT("Highlights", "What is selected: on the bars, in the launcher, Recents, the dock and here.", BRIGHT);

        fun get(c: Colors) = when (this) { BORDER -> c.border; BARS -> c.bars; HIGHLIGHT -> c.highlight }
        fun set(c: Colors, v: Int?) = when (this) { BORDER -> c.copy(border = v); BARS -> c.copy(bars = v); HIGHLIGHT -> c.copy(highlight = v) }
    }

    private val surface by lazy { getColor(android.R.color.system_neutral1_900) }
    private val raised by lazy { getColor(android.R.color.system_neutral1_800) }
    private val chip by lazy { getColor(android.R.color.system_neutral1_700) }
    private val ink by lazy { getColor(android.R.color.system_neutral1_50) }
    private val dim by lazy { getColor(android.R.color.system_neutral2_300) }
    private val accent get() = colors.highlight(this)
    private val onAccent get() = colors.onHighlight(this)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var colors: Colors
    private var tab = Tab.KIRIN
    private var target = Target.BORDER
    private lateinit var tabs: LinearLayout
    private lateinit var page: FrameLayout
    /** Height of the gesture strip: the pages scroll through under it. */
    private var bottomEdge = 0

    /** Null until it has been asked. */
    private var running: Boolean? = null
    private var lineHidden: Boolean? = null
    private var busy: String? = null
    private var error: String? = null

    /** kirind.sh changes this setting when the engine starts and stops, a moment before it answers. */
    private val onEngine = object : ContentObserver(handler) {
        override fun onChange(self: Boolean) { handler.removeCallbacks(check); handler.postDelayed(check, 1500) }
    }
    private val check = Runnable { status() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    /** [color] with an outline while the controller is on it. */
    private fun selectable(color: Int, radius: Int) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), round(color, radius).apply { setStroke(dp(2), accent) })
        addState(intArrayOf(android.R.attr.state_pressed), round(chip, radius))
        addState(intArrayOf(), round(color, radius))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        colors = EngineControl.colors(this)
        state?.let {
            tab = Tab.entries[it.getInt("tab")]
            target = Target.entries[it.getInt("target")]
        }
        window.setDecorFitsSystemWindows(false)
        tabs = LinearLayout(this).apply { setPadding(dp(16), dp(14), dp(16), dp(10)) }
        page = FrameLayout(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(surface)
            addView(tabs)
            addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
            setOnApplyWindowInsetsListener { v, i ->
                val b = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(b.left, b.top, b.right, 0)
                if (bottomEdge != b.bottom) { bottomEdge = b.bottom; show() }
                i
            }
        })
        contentResolver.registerContentObserver(Settings.Global.getUriFor("transition_animation_scale"), false, onEngine)
        show()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("tab", tab.ordinal)
        out.putInt("target", target.ordinal)
    }

    override fun onResume() {
        super.onResume()
        status()
    }

    /** A color chosen a moment ago is saved now. */
    override fun onPause() {
        super.onPause()
        if (handler.hasCallbacks(save)) { handler.removeCallbacks(save); save.run() }
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(onEngine)
        handler.removeCallbacksAndMessages(null)
        worker.shutdown() // what was chosen is still saved
        super.onDestroy()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val step = when (e.keyCode) { KeyEvent.KEYCODE_BUTTON_L1 -> -1; KeyEvent.KEYCODE_BUTTON_R1 -> 1; else -> return super.dispatchKeyEvent(e) }
        if (e.action == KeyEvent.ACTION_DOWN) Tab.entries.getOrNull(tab.ordinal + step)?.let { tab = it; show() }
        return true
    }

    /** Runs [block] off the main thread; what goes wrong is shown on the first page. */
    private fun work(what: String? = null, block: () -> Unit) {
        if (what != null) { busy = what; error = null; refresh() }
        if (worker.isShutdown) return
        worker.execute {
            val e = try { block(); null } catch (e: Exception) { Log.w("Kirin", "settings", e); e.message ?: e.toString() }
            runOnUiThread {
                if (what != null) busy = null
                if (e != null) { error = e; tab = Tab.KIRIN; show() } else if (what != null) refresh()
            }
        }
    }

    private fun status() = work {
        val on = EngineControl.answers(this)
        val hidden = EngineControl.lineHidden(this)
        runOnUiThread { if (on != running || hidden != lineHidden) { running = on; lineHidden = hidden; refresh() } }
    }

    private fun refresh() { if (tab == Tab.KIRIN) show() }

    // Pages are built again when something on them changes; the scroll position and the controller's place stay.

    private var shown: Tab? = null

    private fun show() {
        tabs.removeAllViews()
        Tab.entries.forEach { t ->
            tabs.addView(label(t.label, 15f, if (t == tab) onAccent else dim).apply {
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = if (t == tab) round(accent, 18) else null
                setOnClickListener { tab = t; show() }
                isFocusable = false // L1 and R1
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
        }
        val same = shown == tab
        val scroll = if (same) page.getChildAt(0)?.scrollY ?: 0 else 0
        val focused = if (same) page.findFocus()?.tag else null
        shown = tab
        page.removeAllViews()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(4), dp(16), dp(16) + bottomEdge) }
        when (tab) {
            Tab.KIRIN -> kirin(column)
            Tab.COLORS -> colors(column)
            Tab.BUTTONS -> buttons(column)
            Tab.HELP -> help(column)
        }
        val view = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isFocusable = tab == Tab.HELP // nothing to choose there: the D-pad scrolls
            defaultFocusHighlightEnabled = false
            addView(column)
        }
        page.addView(view)
        if (focused != null) view.findViewWithTag<View>(focused)?.requestFocus()
        view.post { view.scrollTo(0, scroll) }
    }

    private val wide get() = resources.configuration.screenWidthDp >= 700

    private fun label(s: String, size: Float, color: Int) = TextView(this).apply { text = s; textSize = size; setTextColor(color); typeface = medium }
    private fun note(s: String) = TextView(this).apply { text = s; textSize = 13.5f; setTextColor(dim) }

    private fun card(parent: LinearLayout, title: String? = null, fill: LinearLayout.() -> Unit) {
        parent.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(raised, 22)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            if (title != null) addView(label(title, 16f, ink), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) })
            fill()
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun button(s: String, strong: Boolean, click: () -> Unit) = label(s, 15f, if (strong) onAccent else ink).apply {
        tag = s
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(11), dp(20), dp(11))
        // On a strong button the highlight can't also be the outline.
        background = if (!strong) selectable(chip, 22) else StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), round(accent, 22).apply { setStroke(dp(2), ink) })
            addState(intArrayOf(), round(accent, 22))
        }
        isFocusable = true
        defaultFocusHighlightEnabled = false
        setOnClickListener { click() }
    }

    /** A line that can be chosen: the whole line reacts, [mark] (a switch or radio button) only shows the state. */
    private fun row(title: String, about: String?, mark: CompoundButton, on: Boolean, click: () -> Unit) = LinearLayout(this).apply {
        tag = title
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), dp(9), dp(10), dp(9))
        background = selectable(Color.TRANSPARENT, 14)
        isFocusable = true
        defaultFocusHighlightEnabled = false
        mark.apply {
            isChecked = on
            isClickable = false
            isFocusable = false
            isSaveEnabled = false
            background = null
        }
        val words = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(label(title, 15f, ink))
            if (about != null) addView(note(about))
        }
        if (mark is RadioButton) { addView(mark); addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) }) }
        else { addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) }); addView(mark) }
        setOnClickListener { click() }
    }

    private fun tint(off: Int) = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(accent, off))

    private fun kirin(box: LinearLayout) {
        card(box) {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(ImageView(context).apply { setImageResource(R.mipmap.icon) }, LinearLayout.LayoutParams(dp(92), dp(92)).apply { topMargin = dp(6) })
            addView(label("Kirin", 26f, ink), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })
            val state = busy ?: when (running) { null -> "Checking…"; true -> "Running on both screens"; false -> "Stopped" }
            addView(label("●  $state", 14f, if (busy == null && running == true) GREEN else dim), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2); bottomMargin = dp(14) })
            if (running != null && busy == null) addView(
                if (running == true) button("Stop Kirin", false) { engine("Stopping…") { EngineControl.stop(this@MainActivity) } }
                else button("Start Kirin", true) { engine("Starting…") { EngineControl.start(this@MainActivity) } }, LinearLayout.LayoutParams(dp(220), -2))
            error?.let { addView(label("That didn't work: $it", 14f, RED), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(10) }) }
            addView(note("Emergency stop, any time: hold L3 + R3 for 2 seconds"), LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
        }
        card(box, "Screens") {
            lineHidden?.let { on ->
                addView(row("Hide the line at the bottom edge", "The swipes keep working. The screens reload for a few seconds.",
                    Switch(context).apply { thumbTintList = tint(dim); trackTintList = tint(chip) }, on) {
                    if (busy == null) work("Changing the line…") {
                        EngineControl.hidePill(this@MainActivity, !on)
                        val now = EngineControl.lineHidden(this@MainActivity)
                        runOnUiThread { lineHidden = now }
                    }
                })
            }
            addView(note("Kirin can also be the Thor's home screen, with a wallpaper and a dock."), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(10), dp(8), dp(10), dp(10)) })
            addView(button("Choose the home screen", false) { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
        }
    }

    private fun engine(what: String, change: () -> Unit) = work(what) {
        change()
        val on = EngineControl.answers(this)
        runOnUiThread { running = on }
    }

    // Colors

    private var preview: Preview? = null
    /** Hue (0 to 360), saturation and brightness on the sliders. Kept apart from the color: gray has no hue of its own. */
    private val hsv = FloatArray(3)
    private val save = Runnable { colors.let { c -> work { EngineControl.setColors(this, c) } } }

    private fun current() = when (target) { Target.BORDER -> colors.border(this); Target.BARS -> colors.bar(this); Target.HIGHLIGHT -> colors.highlight(this) }

    private fun setColor(c: Int?) {
        colors = target.set(colors, c)
        apply()
        show()
    }

    /** Shortly after the last change, because each one starts a process. */
    private fun apply() {
        handler.removeCallbacks(save)
        handler.postDelayed(save, 250)
    }

    private fun colors(box: LinearLayout) {
        val first: LinearLayout
        val second: LinearLayout
        if (wide) {
            first = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            second = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            box.addView(LinearLayout(this).apply {
                addView(first, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(12) })
                addView(second, LinearLayout.LayoutParams(0, -2, 1f))
            })
        } else { first = box; second = box }

        first.addView(Preview(this, if (wide) 4 else 1).also { preview = it; it.colors = colors }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        first.addView(LinearLayout(this).apply {
            background = round(raised, 20)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            Target.entries.forEach { t ->
                addView(label(t.label, 14.5f, if (t == target) onAccent else ink).apply {
                    tag = t
                    gravity = Gravity.CENTER
                    setPadding(0, dp(9), 0, dp(9))
                    background = StateListDrawable().apply {
                        val back = if (t == target) accent else Color.TRANSPARENT
                        addState(intArrayOf(android.R.attr.state_focused), round(back, 16).apply { setStroke(dp(2), if (t == target) ink else accent) })
                        addState(intArrayOf(), round(back, 16))
                    }
                    isFocusable = true
                    defaultFocusHighlightEnabled = false
                    setOnClickListener { target = t; show() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        card(second) {
            addView(note(target.note), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(8) })
            val chosen = target.get(colors)
            val own = chosen != null && chosen !in target.presets
            val choices = listOf<Int?>(null) + target.presets + (if (own) listOf(chosen) else emptyList())
            choices.chunked(PER_ROW).forEach { part ->
                addView(LinearLayout(context).apply {
                    part.forEach { c ->
                        val shown = c ?: target.set(colors, null).let { w -> when (target) {
                            Target.BORDER -> w.border(context); Target.BARS -> w.bar(context); Target.HIGHLIGHT -> w.highlight(context) } }
                        addView(Swatch(context, c, shown, c == chosen, accent, ink).apply {
                            tag = "swatch ${Colors.name(c)}"
                            contentDescription = Colors.name(c)
                            setOnClickListener { setColor(c) }
                        }, LinearLayout.LayoutParams(0, dp(48), 1f))
                    }
                    repeat(PER_ROW - part.size) { addView(View(context), LinearLayout.LayoutParams(0, dp(48), 1f)) }
                })
            }
            val name = label("", 14f, dim)
            fun nameIt() { name.text = if (target.get(colors) == null) "From the wallpaper (${Colors.name(current())})" else Colors.name(current()) }
            nameIt()
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(44)
                addView(name, LinearLayout.LayoutParams(0, -2, 1f))
                val original = target.get(Colors())
                if (chosen != original) addView(button("Reset ${target.label.lowercase()}", false) { setColor(original) }.apply { setPadding(dp(14), dp(7), dp(14), dp(7)) })
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })

            if (Color.HSVToColor(hsv) != current()) Color.colorToHSV(current(), hsv)
            val sliders = ArrayList<ColorSlider>()
            fun tracks() {
                sliders[0].set(hsv[0] / 360, IntArray(13) { Color.HSVToColor(floatArrayOf(it * 30f % 360, 1f, 1f)) })
                sliders[1].set(hsv[1], intArrayOf(Color.HSVToColor(floatArrayOf(hsv[0], 0f, hsv[2])), Color.HSVToColor(floatArrayOf(hsv[0], 1f, hsv[2]))))
                sliders[2].set(hsv[2], intArrayOf(Color.BLACK, Color.HSVToColor(floatArrayOf(hsv[0], hsv[1], 1f))))
            }
            listOf("Hue" to 60, "Strength" to 25, "Brightness" to 25).forEachIndexed { i, (title, steps) ->
                val s = ColorSlider(context, accent, steps) { v, done ->
                    hsv[i] = if (i == 0) v * 359.9f else v
                    if (done) setColor(Color.HSVToColor(hsv)) else {
                        colors = target.set(colors, Color.HSVToColor(hsv))
                        preview?.colors = colors
                        tracks()
                        nameIt()
                    }
                }.apply { tag = title; contentDescription = title }
                sliders += s
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(note(title), LinearLayout.LayoutParams(dp(78), -2))
                    addView(s, LinearLayout.LayoutParams(0, dp(42), 1f))
                })
            }
            tracks()
        }
        if (colors != Colors()) second.addView(button("Reset all colors", false) { colors = Colors(); apply(); show() }, LinearLayout.LayoutParams(-2, -2))
    }

    // Buttons

    private fun buttons(box: LinearLayout) {
        choice(box, "Window mode", "Moves and resizes your apps.", { it.select }, { o, v -> o.copy(select = v) },
            Triple(Press.DOUBLE, "Press Select twice", null), Triple(Press.HOLD, "Hold Select", null))
        choice(box, "Recents", "Every open app on both screens.", { it.back }, { o, v -> o.copy(back = v) },
            Triple(Press.HOLD, "Hold Back", "A normal Back stays instant."),
            Triple(Press.DOUBLE, "Press Back twice", "A single Back waits 0.3 seconds. Turns on an accessibility service."),
            Triple(Press.OFF, "Only the button on the bar", null))
    }

    private fun choice(box: LinearLayout, title: String, about: String, get: (ButtonOptions) -> Press, set: (ButtonOptions, Press) -> ButtonOptions,
                       vararg items: Triple<Press, String, String?>) = card(box, title) {
        addView(note(about), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) })
        val marks = ArrayList<RadioButton>()
        val now = get(EngineControl.options(context))
        items.forEachIndexed { i, (press, label, more) ->
            val mark = RadioButton(context).apply { buttonTintList = tint(dim) }
            marks += mark
            addView(row(label, more, mark, press == now) {
                marks.forEachIndexed { n, m -> m.isChecked = n == i }
                work { EngineControl.changeOptions(this@MainActivity) { set(it, press) } }
            })
        }
    }

    // Help

    private fun help(box: LinearLayout) {
        val o = EngineControl.options(this)
        val select = if (o.select == Press.HOLD) "Hold Select" else "Select twice"
        val back = when (o.back) { Press.HOLD -> "Hold Back"; Press.DOUBLE -> "Back twice"; Press.OFF -> null }
        keys(box, "Window mode", "A border shows that it is on. Apps get no buttons until you turn it off.",
            select to "Turn it on or off",
            "D-pad ◀ ▶|L1|R1" to "Previous or next column",
            "L2|R2" to "Move the column",
            "X" to "Half or full width",
            "D-pad ▼ ▲" to "Send the app to the bottom or top screen",
            "A" to "Control the other screen",
            "Y twice" to "Close the app. The border changes color after the first press",
            "Start" to "App launcher on this screen",
            "B" to "Keyboard and touchpad on the bottom screen, for the top one")
        keys(box, "Recents", null,
            (if (back != null) "$back|Bar button" else "Bar button") to "Open it",
            "D-pad" to "Choose an app, or a button below to close everything",
            "A" to "Open", "X" to "Send to the other screen", "Y twice" to "Close", "B" to "Leave")
        keys(box, "App launcher", null,
            "L1|R1" to "Category", "A" to "Open", "X" to "Favorites, dock, hide or move an app", "Y" to "Search", "B" to "Close")
        keys(box, "Home screen", null,
            "Start" to "App launcher",
            "D-pad ◀ ▶" to "Choose a dock icon",
            "A" to "Open it. With nothing selected: app launcher",
            "X" to "Move or remove it. With nothing selected: where the dock is shown",
            "Long press" to "On the wallpaper: where the dock is shown")
        keys(box, "Bar", null,
            "Tap" to "Apps opens the launcher, an icon goes to that app",
            "Pull down" to "Notifications on the left half, quick settings on the right")
        keys(box, "If something goes wrong", null, "L3 + R3" to "Hold for 2 seconds to stop Kirin")
    }

    private fun keys(box: LinearLayout, title: String, about: String?, vararg lines: Pair<String, String>) = card(box, title) {
        if (about != null) addView(note(about), LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(6) })
        lines.forEach { (keys, what) ->
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(5), 0, dp(5))
                addView(LinearLayout(context).apply {
                    keys.split("|").forEach { k ->
                        addView(label(k, 13f, ink).apply { background = round(chip, 9); setPadding(dp(9), dp(4), dp(9), dp(4)); maxLines = 1 },
                            LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(5) })
                    }
                }, LinearLayout.LayoutParams(dp(178), -2))
                addView(label(what, 14f, dim), LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
    }

    private companion object {
        const val PER_ROW = 7
        val GREEN = 0xFF7BE08A.toInt()
        val RED = 0xFFFF8A8A.toInt()
        val BRIGHT = listOf(0x73BFFF, 0x4F7BFF, 0x9C7BFF, 0xFF7AC6, 0xFF5C6C, 0xFF9A4D, 0xFFD34D, 0x7BE08A, 0x35D0BA, 0xFFFFFF, 0x8A8F98, 0x101014).map { it or (0xFF shl 24) }
        val DARK = listOf(0x000000, 0x2A2D34, 0x16213A, 0x1E1B33, 0x2B1730, 0x33161C, 0x2E2213, 0x14291D, 0x10292B, 0x1F4E79, 0x73BFFF, 0xF2F2F5).map { it or (0xFF shl 24) }
    }
}
