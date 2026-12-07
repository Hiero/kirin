package hiero.kirin.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import java.util.concurrent.Executors
import kotlin.math.abs

/** What Recents shows; a copy of [Overview], which belongs to the engine's thread. */
class RecentsState(val screen: Int, val rows: List<List<Card>>, val row: Int, val col: Int, val armed: Any?)

/** Taps on it, for the engine. */
interface RecentsTouch {
    fun press(row: Int, col: Int)
    fun close(id: Int)
    fun exit()
}

/**
 * The open apps of both screens as previews, over one screen and under its bar. It takes the focus, so Android cancels the Back
 * that opened it instead of giving it to the app. Buttons arrive through the engine. Lives on the bar's thread; any error closes it.
 */
class Recents(private val c: Context, colors: Colors, first: RecentsState, private val touch: RecentsTouch, private val icon: (String) -> Drawable, private val name: (String) -> String) {
    private val wm = c.getSystemService(WindowManager::class.java)
    private val accent = colors.highlight(c)
    private val onAccent = colors.onHighlight(c)
    private val surface = c.getColor(android.R.color.system_neutral1_900)
    private val raised = c.getColor(android.R.color.system_neutral1_800)
    private val ink = c.getColor(android.R.color.system_neutral1_50)
    private val dim = c.getColor(android.R.color.system_neutral2_400)

    private val width = if (first.screen == Engine.TOP_SCREEN) 1920f else 1240f
    private var state = first
    private val scroll = FloatArray(2)
    private val previews = HashMap<Int, Bitmap>()
    private val asked = HashSet<Int>()
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "previews").apply { isDaemon = true } }
    private var closed = false

    private val view = object : View(c) {
        override fun onDraw(canvas: Canvas) = guarded { paintAll(canvas) }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean { guarded { touched(e) }; return true }
        override fun dispatchKeyEvent(e: KeyEvent) = true
    }

    init {
        @SuppressLint("WrongConstant")
        val p = WindowManager.LayoutParams(width.toInt(), HEIGHT.toInt(), Bar.STATUS_BAR_ADDITIONAL,
            WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE)
        p.gravity = Gravity.TOP
        p.y = Engine.STATUS_BAR
        p.fitInsetsTypes = 0
        p.title = "Kirin recents"
        wm.addView(view, p)
        update(first)
    }

    fun update(s: RecentsState): Unit = guarded {
        state = s
        for (r in 0..1) {
            val all = boxes(r)
            val room = maxOf(0f, (all.lastOrNull()?.right ?: 0f) + scroll[r] + SIDE - width)
            all.getOrNull(s.col)?.takeIf { s.row == r }?.let { b ->
                if (b.left < SIDE) scroll[r] -= SIDE - b.left
                if (b.right > width - SIDE) scroll[r] += b.right - width + SIDE
            }
            scroll[r] = scroll[r].coerceIn(0f, room)
        }
        s.rows.flatten().filter { asked.add(it.id) }.forEach(::load)
        view.invalidate()
        // The red "press again" mark goes away by itself.
        if (s.armed != null) view.postDelayed({ if (!closed && state === s) { state = RecentsState(s.screen, s.rows, s.row, s.col, null); view.invalidate() } }, Overview.CONFIRM)
    }

    private fun load(card: Card): Unit = worker.execute {
        val b = try { Hidden.preview(card.id, card.visible, CARD.toInt()) } catch (e: Throwable) { log("preview ${card.pkg}: $e"); null }
        if (b != null) view.post { if (!closed) { previews[card.id] = b; update(state) } }
    }

    fun remove() {
        if (closed) return
        closed = true
        worker.shutdownNow()
        wm.removeViewImmediate(view)
    }

    private fun guarded(block: () -> Unit) {
        try { block() } catch (t: Throwable) { log("recents: ${t.stackTraceToString()}"); touch.exit() }
    }

    private fun top(row: Int) = 16f + row * BLOCK + LABEL
    private fun boxes(row: Int): List<RectF> {
        var x = SIDE - scroll[row]
        return state.rows[row].map { c -> (CARD * (previews[c.id]?.let { it.width / it.height.toFloat() } ?: c.aspect)).coerceIn(140f, 620f).let { w -> RectF(x, top(row), x + w, top(row) + CARD).also { x += w + 28f } } }
    }
    private fun buttons(): List<RectF> {
        val w = (width - 2 * SIDE - 2 * 20f) / 3
        return List(3) { RectF(SIDE + it * (w + 20f), BUTTONS_Y, SIDE + it * (w + 20f) + w, BUTTONS_Y + 64f) }
    }

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false

    private fun touched(e: MotionEvent) {
        if (closed) return
        val row = (0..1).find { downY >= top(it) - LABEL && downY < top(it) + CARD + TITLE }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastX = e.x; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > 24) dragging = true
                if (dragging && row != null) {
                    val end = (boxes(row).lastOrNull()?.right ?: 0f) + scroll[row] + SIDE - width
                    scroll[row] = (scroll[row] + lastX - e.x).coerceIn(0f, maxOf(0f, end))
                    view.invalidate()
                }
                lastX = e.x
            }
            MotionEvent.ACTION_UP -> if (!dragging && abs(e.y - downY) < 40) tap(e.x, e.y)
        }
    }

    private fun tap(x: Float, y: Float) {
        for (r in 0..1) boxes(r).forEachIndexed { i, b ->
            if (x >= b.left && x < b.right && y >= b.top && y < b.bottom + TITLE)
                return if (x > b.right - CROSS && y < b.top + CROSS) touch.close(state.rows[r][i].id) else touch.press(r, i)
        }
        val b = buttons().indexOfFirst { it.contains(x, y) }
        if (b >= 0) touch.press(Overview.BUTTON_ROW, b) else touch.exit()
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }

    private fun paintAll(canvas: Canvas) {
        canvas.drawColor(surface)
        for (r in 0..1) {
            val label = if (r == 0) "Top screen" else "Bottom screen"
            text(canvas, if (state.rows[r].isEmpty()) "$label: nothing open" else label, SIDE, top(r) - 14f, 24f, dim, width)
            boxes(r).forEachIndexed { i, b -> if (b.right > 0 && b.left < width) card(canvas, state.rows[r][i], b, state.row == r && state.col == i) }
        }
        buttons().forEachIndexed { i, b ->
            val on = state.row == Overview.BUTTON_ROW && state.col == i
            val red = state.armed == Overview.BUTTON + i
            paint.color = if (red) RED else if (on) accent else raised
            canvas.drawRoundRect(b, 20f, 20f, paint)
            type.textAlign = Paint.Align.CENTER
            text(canvas, if (red) "Again to close" else Overview.BUTTONS[i], b.centerX(), b.centerY() + 9f, 24f, if (red || !on) ink else onAccent, b.width() - 20f)
            type.textAlign = Paint.Align.LEFT
        }
        type.textAlign = Paint.Align.CENTER
        text(canvas, "A  open      X  other screen      Y twice  close      B  back", width / 2, BUTTONS_Y + 108f, 22f, dim, width)
        type.textAlign = Paint.Align.LEFT
    }

    private fun card(canvas: Canvas, card: Card, b: RectF, on: Boolean) {
        val red = state.armed == card.id
        if (on || red) {
            paint.color = if (red) RED else accent
            canvas.drawRoundRect(b.left - 7, b.top - 7, b.right + 7, b.bottom + 7, 23f, 23f, paint)
        }
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(b, 16f, 16f, Path.Direction.CW) })
        canvas.drawColor(raised)
        val p = previews[card.id]
        if (p != null) canvas.drawBitmap(p, null, b, paint) else draw(canvas, icon(card.pkg), b.centerX() - 48, b.centerY() - 48, 96)
        canvas.restore()
        paint.color = 0xB0000000.toInt()
        val x = b.right - 30; val y = b.top + 30
        canvas.drawCircle(x, y, 20f, paint)
        paint.color = 0xFFFFFFFF.toInt(); paint.strokeWidth = 3f
        canvas.drawLine(x - 7, y - 7, x + 7, y + 7, paint); canvas.drawLine(x - 7, y + 7, x + 7, y - 7, paint)
        draw(canvas, icon(card.pkg), b.left, b.bottom + 11, 32)
        text(canvas, if (red) "Again to close" else name(card.pkg), b.left + 42, b.bottom + 35, 23f, if (on) ink else dim, b.width() - 42)
    }

    private fun draw(canvas: Canvas, d: Drawable, x: Float, y: Float, size: Int) {
        d.setBounds(x.toInt(), y.toInt(), x.toInt() + size, y.toInt() + size)
        d.draw(canvas)
    }

    private fun text(canvas: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, room: Float) {
        type.color = color
        type.textSize = size
        canvas.drawText(TextUtils.ellipsize(s, type, room, TextUtils.TruncateAt.END).toString(), x, y, type)
    }

    private companion object {
        const val HEIGHT = 1080f - Engine.STATUS_BAR
        const val SIDE = 40f
        const val LABEL = 46f
        const val CARD = 310f
        const val TITLE = 56f
        const val BLOCK = LABEL + CARD + TITLE
        const val BUTTONS_Y = 16f + 2 * BLOCK + 12f
        const val CROSS = 68f
        val RED = 0xFFD63C3C.toInt()
    }
}
