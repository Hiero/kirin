package hiero.kirin

import android.app.Activity
import android.app.ActivityOptions
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** Every app by category, over the columns. Closes itself as soon as another window takes the controller. */
class LauncherActivity : Activity() {
    private val apps by lazy { Apps(this) }
    private var all = emptyList<App>()
    private lateinit var category: Category
    /** Showing the apps the user hid, until another category is chosen. */
    private var showHidden = false
    private val worker = Executors.newSingleThreadExecutor()

    private lateinit var panel: LinearLayout
    private lateinit var tabs: LinearLayout
    private lateinit var tabScroll: HorizontalScrollView
    private lateinit var search: EditText
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView

    private val accent by lazy { EngineControl.colors(this).highlight(this) }
    private val onAccent by lazy { EngineControl.colors(this).onHighlight(this) }
    private val surface by lazy { getColor(android.R.color.system_neutral1_900) }
    private val raised by lazy { getColor(android.R.color.system_neutral1_800) }
    private val text by lazy { getColor(android.R.color.system_neutral1_50) }
    private val dim by lazy { getColor(android.R.color.system_neutral2_300) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        category = apps.lastCategory
        build()
        worker.execute {
            val list = apps.load()
            runOnUiThread { all = list; show() }
        }
    }

    /** Opened again while it was still up: start fresh. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        search.setText("")
    }

    override fun onTopResumedActivityChanged(top: Boolean) {
        if (!top && !isChangingConfigurations) finish()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }

    private fun build() {
        tabs = LinearLayout(this)
        Category.entries.forEach { c ->
            tabs.addView(TextView(this).apply {
                text = c.label
                textSize = 14f
                setPadding(dp(14), dp(7), dp(14), dp(7))
                setOnClickListener { select(c) }
                isFocusable = false
            })
        }
        tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFocusable = false; addView(tabs) }
        search = EditText(this).apply {
            hint = "Search (Y)"
            textSize = 14f
            setTextColor(this@LauncherActivity.text)
            setHintTextColor(dim)
            background = round(raised, 18)
            setPadding(dp(16), dp(7), dp(16), dp(7))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, _, _ -> hideKeyboard(); focusFirst(); true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) = show(focus = false)
            })
        }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll = ScrollView(this).apply { isFocusable = false; addView(content) }
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(surface, 24)
            isClickable = true // taps between icons don't close it
            setPadding(dp(16), dp(14), dp(16), dp(10))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(tabScroll, LinearLayout.LayoutParams(0, -2, 1f))
                addView(search, LinearLayout.LayoutParams(dp(130), -2).apply { marginStart = dp(10) })
            })
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
            addView(TextView(context).apply {
                text = "L1 / R1  category      A  open      X  options      Y  search      B  close"
                textSize = 11f
                setTextColor(dim)
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, 0)
            })
        }
        setContentView(LinearLayout(this).apply {
            setBackgroundColor(0x99000000.toInt())
            setPadding(dp(28), dp(34), dp(28), dp(28))
            setOnClickListener { finish() }
            isFocusable = false
            addView(panel, LinearLayout.LayoutParams(-1, -1))
        })
    }

    /** Categories with something to show. */
    private fun filled() = all.filter { !apps.hidden(it) }.map { apps.category(it) }.toSet().let { used -> Category.entries.filter { it in used } }

    private fun select(c: Category) {
        showHidden = false
        category = c
        apps.lastCategory = c
        if (search.text.isNotEmpty()) search.setText("")
        scroll.scrollTo(0, 0)
        show()
    }

    /** Rebuilds the icons: favorites and the chosen category, or the search results. [focusKey] keeps the cursor on an app. */
    private fun show(focus: Boolean = true, focusKey: String? = null) {
        val query = search.text.toString().trim()
        val shown = all.filter { !apps.hidden(it) }
        val filled = filled()
        if (showHidden && all.none { apps.hidden(it) }) showHidden = false
        // The last app of the open category was moved or hidden: go to a neighbour.
        if (filled.isNotEmpty() && category !in filled) category = filled.firstOrNull { it > category } ?: filled.last()
        Category.entries.forEachIndexed { i, c ->
            val on = c == category && query.isEmpty() && !showHidden
            (tabs.getChildAt(i) as TextView).apply {
                visibility = if (all.isEmpty() || c in filled) View.VISIBLE else View.GONE
                background = if (on) round(accent, 18) else null
                setTextColor(if (on) onAccent else dim)
                if (on) post { tabScroll.smoothScrollTo(left - dp(40), 0) }
            }
        }
        content.removeAllViews()
        if (query.isNotEmpty()) {
            section("Results", shown.filter { it.label.contains(query, true) }, "Nothing found")
        } else if (showHidden) {
            section("Hidden apps", all.filter { apps.hidden(it) }, "")
        } else {
            val byKey = shown.associateBy { it.key }
            val favorites = apps.favorites.mapNotNull { byKey[it] }
            if (favorites.isNotEmpty()) section("Favorites", favorites, "")
            section(category.label, shown.filter { apps.category(it) == category }, if (all.isEmpty()) "" else "No apps here")
        }
        if (focus) focusFirst(focusKey)
    }

    private fun section(title: String, list: List<App>, empty: String) {
        content.addView(TextView(this).apply {
            text = if (list.isEmpty() && empty.isNotEmpty()) empty else title
            textSize = 12f
            setTextColor(dim)
            setPadding(dp(6), dp(6), 0, dp(4))
        })
        val inner = resources.displayMetrics.widthPixels - dp(2 * 28 + 2 * 16)
        val columns = inner / dp(98)
        val grid = GridLayout(this).apply { columnCount = columns; tag = title }
        list.forEach { grid.addView(cell(it), GridLayout.LayoutParams().apply { width = inner / columns; height = dp(92) }) }
        content.addView(grid)
    }

    private fun cell(app: App) = LinearLayout(this).apply {
        tag = app
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isFocusable = true
        setPadding(dp(6), dp(6), dp(6), dp(6))
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), round(accent, 16))
            addState(intArrayOf(android.R.attr.state_pressed), round(raised, 16))
        }
        val icon = ImageView(context)
        addView(icon, LinearLayout.LayoutParams(dp(46), dp(46)))
        addView(TextView(context).apply {
            text = app.label
            textSize = 11f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
            isDuplicateParentStateEnabled = true
            setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(onAccent, this@LauncherActivity.text)))
        })
        setOnClickListener { open(app) }
        setOnLongClickListener { options(app); true }
        loadIcon(app, icon)
    }

    private fun loadIcon(app: App, into: ImageView) {
        apps.cachedIcon(app)?.let { return into.setImageDrawable(it) }
        if (worker.isShutdown) return
        worker.execute {
            val d = apps.icon(app)
            runOnUiThread { into.setImageDrawable(d) }
        }
    }

    private fun cells() = (0 until content.childCount).mapNotNull { content.getChildAt(it) as? GridLayout }

    /** The cursor starts in the category (or results), not in the favorites above it. */
    private fun focusFirst(key: String? = null) {
        val grid = cells().lastOrNull() ?: return
        val target = key?.let { k -> cells().flatMap { g -> (0 until g.childCount).map { g.getChildAt(it) } }.lastOrNull { (it.tag as App).key == k } }
            ?: grid.getChildAt(0) ?: cells().first().getChildAt(0) ?: return
        target.post { target.requestFocusFromTouch() }
    }

    private fun open(app: App) = start(apps.launchIntent(app))

    private fun start(intent: Intent) {
        try {
            startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(display!!.displayId).toBundle())
            finish()
        } catch (e: Exception) {
            Log.w("Kirin", "open $intent", e)
            Toast.makeText(this, "Could not open it: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /** [app] is null when there is no icon under the cursor: hidden apps can still be reached. */
    private fun options(app: App?) {
        val items = mutableListOf<Pair<String, () -> Unit>>()
        val hidden = all.count { apps.hidden(it) }
        if (app != null) appOptions(app, items)
        if (hidden > 0 && !showHidden) items += "Show hidden apps ($hidden)" to { showHidden = true; search.setText("") }
        if (items.isEmpty()) return
        AlertDialog.Builder(this).setTitle(app?.label ?: "Launcher")
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second(); if (!isFinishing) show(focusKey = app?.key) }
            .show()
    }

    private fun appOptions(app: App, items: MutableList<Pair<String, () -> Unit>>) {
        val now = apps.category(app)
        items += (if (app.key in apps.favorites) "Remove from favorites" else "Add to favorites") to { apps.toggleFavorite(app) }
        items += (if (app.key in apps.dock) "Remove from the dock" else "Add to the dock") to { apps.toggleDock(app) }
        items += (if (apps.hidden(app)) "Show in the launcher again" else "Hide from the launcher") to { apps.setHidden(app, !apps.hidden(app)) }
        Category.entries.filter { it != now }.forEach { c -> items += "Move to ${c.label}" to { apps.setCategory(app, c) } }
        items += "App info" to {
            start(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.component.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun hideKeyboard() = getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(search.windowToken, 0)

    private fun press(code: Int) {
        val app = currentFocus?.tag as? App
        when (code) {
            KeyEvent.KEYCODE_BUTTON_A -> if (app != null) open(app) else { hideKeyboard(); focusFirst() }
            KeyEvent.KEYCODE_BUTTON_B -> when {
                search.text.isNotEmpty() -> { hideKeyboard(); search.setText(""); focusFirst() }
                showHidden -> { showHidden = false; show() }
                else -> finish()
            }
            KeyEvent.KEYCODE_BUTTON_X -> options(app)
            KeyEvent.KEYCODE_BUTTON_Y -> {
                search.requestFocusFromTouch()
                getSystemService(InputMethodManager::class.java).showSoftInput(search, 0)
            }
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> {
                val list = filled()
                if (list.isNotEmpty()) select(list[(list.indexOf(category) + (if (code == KeyEvent.KEYCODE_BUTTON_R1) 1 else list.size - 1)).mod(list.size)])
            }
            KeyEvent.KEYCODE_BUTTON_START -> finish()
        }
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode !in BUTTONS) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) press(e.keyCode)
        return true
    }

    private companion object {
        val BUTTONS = setOf(
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_START,
        )
    }
}
