package hiero.kirin.engine

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

/** What the engine tells one screen's bar. [columns] are task id and package, left to right. */
data class BarState(val display: Int, val visible: Boolean, val columns: List<Pair<Int, String>>, val focused: Int?, val managing: Boolean)

/**
 * The bars, one per screen. They are windows of the engine's process that cover Android's status bar but not the
 * notification shade; when the process ends they are gone and the stock status bar is there again. Everything runs on
 * its own threads: if the bar fails it disappears and the window engine goes on.
 */
class Bar(private val dir: File, private val openLauncher: (Int) -> Unit, private val showColumn: (Int) -> Unit, private val keyboard: (Boolean?) -> Unit,
          private val openRecents: (Int) -> Unit, private val recentsTouch: RecentsTouch,
          private var colors: Colors, private val borderColor: (Int) -> Unit) {
    private var handler: Handler? = null
    @Volatile private var dead = false
    @Volatile private var states = emptyList<BarState>()
    private val values = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val screens = ArrayList<ScreenBar>()
    @Volatile private var privacy = Privacy.State(microphone = false, camera = false)
    private val config = BarConfig(File(dir, "bar.conf").takeIf { it.canRead() }?.readText())
    private var panel: Panel? = null
    private var recents: Recents? = null
    private val contexts = HashMap<Int, Context>()
    private lateinit var ctx: Context
    private lateinit var look: Context
    private var below: Context? = null

    fun start() {
        thread("bar") {
            @Suppress("DEPRECATION") Looper.prepareMainLooper()
            Hidden.loadFonts()
            Hidden.ignoreSettingObservers()
            ctx = Hidden.systemContext()
            // The wallpaper colors only reach resources loaded for an installed app.
            look = ctx.createPackageContext("hiero.kirin", 0)
            val displays = ctx.getSystemService(DisplayManager::class.java)
            displays.getDisplay(Engine.BOTTOM_SCREEN)?.let { below = NoAutofill(look.createDisplayContext(it)) }
            for ((id, name) in listOf(Engine.TOP_SCREEN to "top", Engine.BOTTOM_SCREEN to "bottom")) {
                displays.getDisplay(id)?.let { d -> screens += ScreenBar(id, name, NoAutofill(look.createDisplayContext(d)).also { contexts[id] = it }) }
            }
            borderColor(colors.border(look))
            handler = Handler(Looper.myLooper()!!)
            refresh()
            thread("bar-data") { poll() }
            Privacy(ctx) { privacy = it; refresh() }.start()
            Looper.loop()
        }
    }

    /** Draws the bars again in other colors. What is open on the bar's thread keeps the old ones until it is opened again. */
    fun recolor(new: Colors) { handler?.post {
        if (dead || new == colors) return@post
        colors = new
        borderColor(new.border(look))
        val old = screens.toList()
        screens.clear()
        old.forEach { screens += ScreenBar(it.screen, it.name, contexts[it.screen]!!) }
        refresh()
        // The stock status bar is behind them: the new ones have to be there first.
        handler?.postDelayed({ old.forEach { try { it.remove() } catch (e: Throwable) { log("bar removal: $e") } } }, 300)
    } }

    private fun thread(name: String, block: () -> Unit) = Thread({ block() }, name).apply {
        isDaemon = true
        setUncaughtExceptionHandler { _, e -> log("bar failed: ${e.stackTraceToString()}"); fail() }
        start()
    }

    private fun fail() {
        dead = true
        try { panel?.remove() } catch (e: Throwable) { log("panel removal: $e") }
        try { recents?.remove() } catch (e: Throwable) { log("recents removal: $e") }
        recentsTouch.exit()
        screens.forEach { try { it.remove() } catch (e: Throwable) { log("bar removal: $e") } }
    }

    /** Opens or closes the keyboard and touchpad. Tells the engine if it could not be opened. */
    fun setKeyboard(on: Boolean) {
        val h = handler
        if (h == null || dead) { if (on) keyboard(false); return }
        h.post {
            try {
                panel?.remove()
                panel = null
                if (on) panel = Panel(below!!, colors) { keyboard(false) }.also { it.setGame(game) }
            } catch (e: Throwable) {
                log("panel: ${e.stackTraceToString()}")
                if (on) keyboard(false)
            }
            refresh()
        }
    }

    /** Opens, updates or (null) closes Recents. Tells the engine if it can't be shown, because the engine holds the controller meanwhile. */
    fun setRecents(s: RecentsState?) {
        val h = handler
        if (h == null || dead) { if (s != null) recentsTouch.exit(); return }
        h.post {
            try {
                val r = recents
                when {
                    s == null -> { recents = null; r?.remove() }
                    r != null -> r.update(s)
                    else -> recents = Recents(contexts[s.screen]!!, colors, s, recentsTouch, ::icon, ::appName)
                }
            } catch (e: Throwable) {
                log("recents: ${e.stackTraceToString()}")
                if (s != null) recentsTouch.exit()
            }
        }
    }

    private var notices = emptyList<Notice>()

    /** Shows on both screens that Kirin lost the windows. */
    fun showLost(restart: () -> Unit, stop: () -> Unit) { handler?.post {
        if (dead || notices.isNotEmpty()) return@post
        notices = contexts.values.mapNotNull { try { Notice(it, colors, restart, stop) } catch (e: Throwable) { log("notice: ${e.stackTraceToString()}"); null } }
    } }

    fun hideLost() { handler?.post {
        notices.forEach { try { it.remove() } catch (e: Throwable) { log("notice removal: $e") } }
        notices = emptyList()
    } }

    private val names = HashMap<String, String>()
    private fun appName(pkg: String) = names.getOrPut(pkg) {
        try { ctx.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)).toString() } } catch (e: Exception) { pkg }
    }

    private var game = false

    /** A game or other fullscreen app is in front on the top screen. */
    fun setGame(on: Boolean) {
        handler?.post {
            game = on
            try { panel?.setGame(on) } catch (e: Throwable) { log("panel: ${e.stackTraceToString()}"); keyboard(false) }
        }
    }

    fun update(s: List<BarState>) {
        if (s == states) return
        states = s
        refresh()
    }

    private fun refresh() {
        handler?.post { if (!dead) screens.forEach { b -> states.find { it.display == b.screen }?.let(b::show) } }
    }

    // Data: one thread, only while a bar can be seen.

    private fun poll() {
        val plugins = config.plugins.mapNotNull(::loadPlugin)
        log("bar plugins: ${plugins.map { it.name }}")
        val due = HashMap<String, Long>()
        val power = ctx.getSystemService(PowerManager::class.java)
        fun every(name: String, seconds: Int, read: () -> String) {
            val now = System.nanoTime() / 1_000_000_000
            if (now < (due[name] ?: now)) return
            due[name] = now + seconds
            values[name] = try { read() } catch (e: Exception) { log("bar $name: $e"); "" }
        }
        while (!dead) {
            if (states.any { it.visible } && power.isInteractive) {
                val before = HashMap(values)
                every("24h", 300) { run(listOf("cmd", "settings", "get", "system", "time_12_24")) }
                values["clock"] = SimpleDateFormat(if (values["24h"] == "24") "EEE d MMM   HH:mm" else "EEE d MMM   h:mm a", Locale.ENGLISH).format(Date())
                every("battery", 10) { File("/sys/class/power_supply/battery/capacity").readText().trim() + " " + File("/sys/class/power_supply/battery/status").readText().trim() }
                every("wifi", 30) { wifiLevel(run(listOf("cmd", "wifi", "status"))) }
                plugins.forEach { p -> every(p.name, p.seconds) { run(listOf("sh", "-c", p.script)).lineSequence().first().take(40) } }
                if (before != values) refresh()
            }
            Thread.sleep(1000)
        }
    }

    /** The user's own script in plugins/ wins over the one that comes with the app. */
    private fun loadPlugin(name: String): Plugin? {
        if (!name.matches(Regex("[A-Za-z0-9_-]+"))) return null
        val own = File(dir, "plugins/$name.sh")
        val text = if (own.canRead()) own.readText() else ZipFile(System.getProperty("java.class.path")!!).use { z ->
            z.getEntry("assets/plugins/$name.sh")?.let { e -> z.getInputStream(e).bufferedReader().readText() }
        }
        if (text == null) log("bar: no plugin called $name")
        return text?.let { Plugin(name, it) }
    }

    /** Output goes through a file, so a script that hangs or prints a lot can't block the bar. */
    private fun run(cmd: List<String>): String {
        val out = File(dir, "bar.out")
        val p = ProcessBuilder(cmd).redirectError(File("/dev/null")).redirectOutput(out).start()
        if (!p.waitFor(5, TimeUnit.SECONDS)) { p.destroyForcibly(); log("bar: ${cmd.take(2)} took too long"); return "" }
        return out.inputStream().use { i -> ByteArray(8192).let { b -> String(b, 0, i.read(b).coerceAtLeast(0)) } }.trim()
    }

    private fun label(view: Context, size: Float) = TextView(view).apply {
        // Pixels, like the bar's height: the font scale setting only reaches this process some time after the start.
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size * 2)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private val icons = HashMap<String, Drawable>()
    private fun icon(pkg: String) = icons.getOrPut(pkg) {
        try { ctx.packageManager.getApplicationIcon(pkg) } catch (e: Exception) { ctx.packageManager.defaultActivityIcon }
    }

    private inner class ScreenBar(val screen: Int, val name: String, private val c: Context) {
        private val wm = c.getSystemService(WindowManager::class.java)
        private val accent = colors.highlight(c)
        private val onAccent = colors.onHighlight(c)
        private val surface = colors.bar(c)
        private val raised = colors.barRaised(c)
        private val ink = colors.onBar(c)
        private val updates = ArrayList<(BarState) -> Unit>()
        private val taps = ArrayList<Pair<View, () -> Unit>>()
        private val root = object : FrameLayout(c) {
            private var y0 = 0f
            // Touches are handled here because Android's own click handling needs services this process can't use.
            // The bar also covers the edge Android watches for the pull-down gesture, so it passes that on.
            override fun dispatchTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> y0 = e.rawY
                    MotionEvent.ACTION_MOVE -> if (e.rawY - y0 > PULL) {
                        y0 = Float.MAX_VALUE
                        if (screen == Engine.TOP_SCREEN) ProcessBuilder("cmd", "statusbar", if (e.x > width / 2) "expand-settings" else "expand-notifications").start()
                    }
                    MotionEvent.ACTION_UP -> if (y0 != Float.MAX_VALUE) {
                        val at = IntArray(2)
                        taps.lastOrNull { (v, _) -> v.getLocationInWindow(at); v.isAttachedToWindow && e.x >= at[0] && e.x < at[0] + v.width }?.second?.invoke()
                    }
                }
                return true
            }
        }.apply { setBackgroundColor(surface); visibility = View.GONE }

        init {
            for ((place, gravity) in listOf("left" to Gravity.START, "center" to Gravity.CENTER_HORIZONTAL, "right" to Gravity.END)) {
                val row = LinearLayout(c).apply { this.gravity = Gravity.CENTER_VERTICAL; setPadding(10, 0, 10, 0) }
                config.items(name, place).forEach { add(row, it) }
                // Not part of the configuration, so a custom layout can't leave it out.
                if (place == "right") addPrivacy(row)
                root.addView(row, FrameLayout.LayoutParams(-2, -1, gravity))
            }
            // MATCH_PARENT would measure the bottom bar as wide as the top screen.
            val width = if (screen == Engine.TOP_SCREEN) 1920 else 1240
            @SuppressLint("WrongConstant")
            val p = WindowManager.LayoutParams(width, Engine.STATUS_BAR, STATUS_BAR_ADDITIONAL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.OPAQUE)
            p.gravity = Gravity.TOP
            p.fitInsetsTypes = 0
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            p.title = "Kirin bar"
            wm.addView(root, p)
        }

        fun remove() = wm.removeViewImmediate(root)

        fun show(s: BarState) {
            root.visibility = if (s.visible) View.VISIBLE else View.GONE
            if (s.visible) updates.forEach { it(s) }
        }

        private fun pill(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = 18f }
        private fun space(margin: Int) = LinearLayout.LayoutParams(-2, -2).apply { marginStart = margin; marginEnd = margin }

        private fun add(row: LinearLayout, item: String) {
            when (item) {
                "launcher" -> {
                    val v = label(c, 11f).apply { setPadding(16, 6, 16, 6) }
                    taps += v to { openLauncher(screen) }
                    row.addView(v, space(4))
                    updates += { s ->
                        v.text = if (s.managing) "Window mode" else "Apps"
                        v.background = pill(if (s.managing) accent else raised)
                        v.setTextColor(if (s.managing) onAccent else ink)
                    }
                }
                "columns" -> {
                    val box = LinearLayout(c)
                    row.addView(box, space(8))
                    var shown: Any? = null
                    updates += { s ->
                        if (shown != s.columns to s.focused) {
                            shown = s.columns to s.focused
                            taps.removeAll { it.first.parent === box }
                            box.removeAllViews()
                            s.columns.forEach { (id, pkg) ->
                                box.addView(ImageView(c).apply {
                                    setImageDrawable(icon(pkg).constantState?.newDrawable(c.resources) ?: icon(pkg))
                                    setPadding(12, 4, 12, 4)
                                    background = if (id == s.focused) pill(accent) else null
                                    taps += this to { showColumn(id) }
                                }, LinearLayout.LayoutParams(56, 40).apply { marginEnd = 4 })
                            }
                        }
                    }
                }
                "keyboard" -> {
                    val g = Glyph(c, ::drawKeyboard)
                    val box = FrameLayout(c).apply { addView(g, FrameLayout.LayoutParams(40, 28, Gravity.CENTER)) }
                    row.addView(box, LinearLayout.LayoutParams(72, 40).apply { marginEnd = 4 })
                    taps += box to { keyboard(null) }
                    updates += { box.background = pill(if (panel != null) accent else raised); g.invalidate() }
                }
                "recents" -> {
                    val g = Glyph(c, ::drawRecents)
                    val box = FrameLayout(c).apply { background = pill(raised); addView(g, FrameLayout.LayoutParams(40, 28, Gravity.CENTER)) }
                    row.addView(box, LinearLayout.LayoutParams(64, 34).apply { marginStart = 4 })
                    taps += box to { openRecents(screen) }
                }
                "wifi" -> {
                    val v = Glyph(c) { canvas, p -> drawWifi(canvas, p, values["wifi"]?.toIntOrNull()) }
                    row.addView(v, LinearLayout.LayoutParams(32, 28).apply { marginStart = 12; marginEnd = 4 })
                    updates += { v.invalidate() }
                }
                "battery" -> {
                    val g = Glyph(c) { canvas, p -> drawBattery(canvas, p) }
                    val v = label(c, 11f).apply { setTextColor(ink) }
                    row.addView(g, LinearLayout.LayoutParams(40, 22).apply { marginStart = 12 })
                    row.addView(v, space(8))
                    updates += { v.text = values["battery"]?.substringBefore(' ')?.let { "$it%" } ?: ""; g.invalidate() }
                }
                else -> { // the clock and every plugin: plain text
                    val v = label(c, if (item == "clock") 12f else 11f).apply { setTextColor(ink) }
                    row.addView(v, space(12))
                    updates += { v.text = values[item].orEmpty(); v.visibility = if (v.text.isEmpty()) View.GONE else View.VISIBLE }
                }
            }
        }

        /** Android's green indicator, which this bar covers: a microphone, a camera or both. */
        private fun addPrivacy(row: LinearLayout) {
            val box = LinearLayout(c).apply { gravity = Gravity.CENTER; setPadding(10, 0, 10, 0); background = pill(GREEN) }
            val microphone = Glyph(c, ::drawMicrophone)
            val camera = Glyph(c, ::drawCamera)
            val unknown = label(c, 10f).apply { text = "mic / camera ?"; setTextColor(BLACK) }
            listOf(microphone, camera).forEach { box.addView(it, LinearLayout.LayoutParams(28, 28).apply { marginStart = 2; marginEnd = 2 }) }
            box.addView(unknown)
            row.addView(box, LinearLayout.LayoutParams(-2, 34).apply { marginStart = 8 })
            updates += {
                val p = privacy
                fun show(v: View, on: Boolean) { v.visibility = if (on) View.VISIBLE else View.GONE }
                show(microphone, p.microphone); show(camera, p.camera); show(unknown, !p.known)
                show(box, p.microphone || p.camera || !p.known)
            }
        }

        private fun drawKeyboard(canvas: Canvas, p: Paint) {
            p.color = if (panel != null) onAccent else ink
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
            canvas.drawRoundRect(2f, 3f, 38f, 25f, 5f, 5f, p)
            p.style = Paint.Style.FILL
            for (x in 0..4) for (y in 0..1) canvas.drawCircle(8f + 6f * x, 9f + 5f * y, 1.7f, p)
            canvas.drawRoundRect(12f, 18f, 28f, 21f, 1.5f, 1.5f, p)
        }

        private fun drawRecents(canvas: Canvas, p: Paint) {
            p.color = ink; p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f
            canvas.drawRoundRect(12f, 3f, 34f, 18f, 4f, 4f, p)
            p.style = Paint.Style.FILL
            canvas.drawRoundRect(6f, 9f, 28f, 25f, 4f, 4f, p)
        }

        private fun drawMicrophone(canvas: Canvas, p: Paint) {
            p.color = BLACK
            canvas.drawRoundRect(10f, 3f, 18f, 17f, 4f, 4f, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f; p.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(6f, 6f, 22f, 21f, 0f, 180f, false, p)
            canvas.drawLine(14f, 21f, 14f, 25f, p)
        }

        private fun drawCamera(canvas: Canvas, p: Paint) {
            p.color = BLACK
            canvas.drawRoundRect(3f, 7f, 18f, 21f, 3f, 3f, p)
            canvas.drawPath(Path().apply { moveTo(19f, 13f); lineTo(25f, 8f); lineTo(25f, 20f); lineTo(19f, 15f); close() }, p)
        }

        private fun drawBattery(canvas: Canvas, p: Paint) {
            val parts = (values["battery"] ?: return).split(" ", limit = 2)
            val level = parts[0].toIntOrNull() ?: return
            val charging = parts.getOrNull(1) in listOf("Charging", "Full")
            p.color = ink; p.style = Paint.Style.STROKE; p.strokeWidth = 2f
            canvas.drawRoundRect(1f, 1f, 34f, 21f, 5f, 5f, p)
            p.style = Paint.Style.FILL
            canvas.drawRoundRect(35f, 7f, 39f, 15f, 2f, 2f, p)
            p.color = if (charging) accent else if (level <= 15) 0xFFFF5555.toInt() else ink
            canvas.drawRoundRect(4f, 4f, 4f + 27f * level / 100, 18f, 3f, 3f, p)
        }

        private fun drawWifi(canvas: Canvas, p: Paint, level: Int?) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 3.5f; p.strokeCap = Paint.Cap.ROUND
            for (i in 1..3) {
                p.color = ink; p.alpha = if (level != null && level >= i) 255 else 70
                val r = 8f * i - 2f
                canvas.drawArc(16f - r, 25f - r, 16f + r, 25f + r, 225f, 90f, false, p)
            }
            p.style = Paint.Style.FILL; p.alpha = if (level != null) 255 else 70
            canvas.drawCircle(16f, 25f, 2.5f, p)
        }
    }

    /** Android asks for autofill on every touch, and creating that service reads settings this process may not. */
    private class NoAutofill(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? = if (name == "autofill") null else super.getSystemService(name)
    }

    private class Glyph(c: Context, private val paint: (Canvas, Paint) -> Unit) : View(c) {
        override fun onDraw(canvas: Canvas) = paint(canvas, Paint(Paint.ANTI_ALIAS_FLAG))
    }

    companion object {
        /** Hidden window type: above the status bar, below the notification shade and the lock screen. */
        const val STATUS_BAR_ADDITIONAL = 2041
        const val PULL = 24f
        val GREEN = 0xFF34D15C.toInt()
        val BLACK = 0xFF101010.toInt()

        /** 0 to 3 bars from "cmd wifi status", or nothing when not connected. */
        fun wifiLevel(status: String): String {
            if ("Wifi is connected to" !in status) return ""
            val rssi = Regex("RSSI: (-?\\d+)").find(status)?.groupValues?.get(1)?.toInt() ?: return ""
            return (if (rssi >= -60) 3 else if (rssi >= -72) 2 else if (rssi >= -82) 1 else 0).toString()
        }
    }
}
