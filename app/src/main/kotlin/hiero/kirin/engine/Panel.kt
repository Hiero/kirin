package hiero.kirin.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager

/**
 * Keyboard and touchpad on the bottom screen that control the top one. It never takes focus and, except over
 * games, names the top screen in every key it sends, so touching it can't move the typing elsewhere. Lives on the bar's thread; any error closes it.
 */
class Panel(private val c: Context, colors: Colors, private val close: () -> Unit) {
    private class Target(val area: RectF, val key: Key? = null, val right: Boolean? = null, val close: Boolean = false)

    private val wm = c.getSystemService(WindowManager::class.java)
    private val accent = colors.highlight(c)
    private val onAccent = colors.onHighlight(c)
    private val surface = c.getColor(android.R.color.system_neutral1_900)
    private val raised = c.getColor(android.R.color.system_neutral1_800)
    private val ink = c.getColor(android.R.color.system_neutral1_50)
    private val dim = c.getColor(android.R.color.system_neutral2_400)

    private val pad = RectF(GAP, GAP, WIDTH - GAP, 392f)
    private val targets = layout()
    private var hard: HardKeyboard? = null
    private val keyboard = Keyboard { code, down, repeat, meta ->
        val h = hard
        if (h == null) Hidden.injectKeyOn(Engine.TOP_SCREEN, code, down, repeat, meta)
        else if (repeat == 0) h.key(code, down) // Android repeats the keys of a real keyboard itself
    }
    private val mouse = Mouse()
    private val touchpad = Touchpad(mouse)
    /** What each finger went down on: a target, the key it sends (Fn can change in between), or the touchpad. */
    private val held = HashMap<Int, Pair<Target, Key?>>()
    private var closed = false

    private val view = object : View(c) {
        override fun onDraw(canvas: Canvas) = guarded { paintAll(canvas) }
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            guarded { touch(e) }
            return true
        }
    }

    init {
        @SuppressLint("WrongConstant")
        val p = WindowManager.LayoutParams(WIDTH.toInt(), HEIGHT.toInt(), Bar.STATUS_BAR_ADDITIONAL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.OPAQUE)
        p.gravity = Gravity.TOP
        p.y = Engine.STATUS_BAR
        p.fitInsetsTypes = 0
        p.title = "Kirin keyboard"
        try { wm.addView(view, p) } catch (e: Throwable) { mouse.close(); throw e }
    }

    /** Over a game the keys come from a virtual keyboard device. */
    fun setGame(on: Boolean) {
        if (closed || on == (hard != null)) return
        keyboard.reset()
        hard?.close()
        hard = if (on) HardKeyboard() else null
        view.invalidate()
    }

    fun remove() {
        if (closed) return
        closed = true
        try { keyboard.reset(); touchpad.reset() } finally {
            hard?.close()
            mouse.close()
            wm.removeViewImmediate(view)
        }
    }

    private fun guarded(block: () -> Unit) {
        try { block() } catch (t: Throwable) { log("panel: ${t.stackTraceToString()}"); close() }
    }

    private fun layout(): List<Target> {
        val list = ArrayList<Target>()
        val half = (WIDTH - CLOSE_WIDTH - 4 * GAP) / 2
        list += Target(RectF(GAP, 400f, GAP + half, 464f), right = false)
        list += Target(RectF(2 * GAP + half, 400f, 2 * GAP + 2 * half, 464f), right = true)
        list += Target(RectF(WIDTH - GAP - CLOSE_WIDTH, 400f, WIDTH - GAP, 464f), close = true)
        val top = 476f
        val row = (HEIGHT - GAP - top) / Keyboard.ROWS.size
        Keyboard.ROWS.forEachIndexed { i, keys ->
            val unit = (WIDTH - GAP) / keys.map { it.width }.sum()
            var x = GAP
            keys.forEach { k ->
                list += Target(RectF(x, top + i * row, x + k.width * unit - GAP, top + (i + 1) * row - GAP), key = k)
                x += k.width * unit
            }
        }
        return list
    }

    private fun keyOf(t: Target) = t.key?.let { if (keyboard.fn) it.fn ?: it else it }

    private fun touch(e: MotionEvent) {
        if (closed) return
        val i = e.actionIndex
        val id = e.getPointerId(i)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> down(id, e.getX(i), e.getY(i), e.eventTime)
            MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) touchpad.move(e.getPointerId(n), e.getX(n), e.getY(n))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { touchpad.up(id, e.eventTime); up(id) }
            MotionEvent.ACTION_CANCEL -> { touchpad.reset(); held.keys.toList().forEach(::up) }
        }
        if (e.actionMasked != MotionEvent.ACTION_MOVE) view.invalidate()
    }

    private fun down(id: Int, x: Float, y: Float, t: Long) {
        if (y < pad.bottom) return touchpad.down(id, x, y, t)
        // The gaps between keys belong to the nearest key.
        val target = targets.find { x >= it.area.left - GAP / 2 && x < it.area.right + GAP / 2 && y >= it.area.top - GAP / 2 && y < it.area.bottom + GAP / 2 } ?: return
        val key = keyOf(target)
        held[id] = target to key
        target.right?.let { mouse.button(it, true) }
        if (key != null) {
            keyboard.press(key)
            if (!key.modifier && key.code != Keyboard.FN) view.postDelayed(Repeat(id, key), REPEAT_DELAY)
        }
    }

    private fun up(id: Int) {
        val (target, key) = held.remove(id) ?: return
        target.right?.let { mouse.button(it, false) }
        key?.let(keyboard::release)
        if (target.close) close()
    }

    private inner class Repeat(val id: Int, val key: Key) : Runnable {
        override fun run() {
            if (closed || held[id]?.second !== key) return
            try { keyboard.repeat(key) } catch (t: Throwable) { log("panel: $t"); return close() }
            view.postDelayed(this, REPEAT_EVERY)
        }
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }

    private fun paintAll(canvas: Canvas) {
        canvas.drawColor(surface)
        paint.color = raised
        canvas.drawRoundRect(pad, 24f, 24f, paint)
        text(canvas, pad, "Touchpad for the top screen", 24f, dim, -20f)
        text(canvas, pad, "Tap: click    Two fingers: scroll or right click    Tap, then hold: drag", 20f, dim, 20f)
        for (t in targets) {
            val key = keyOf(t)
            val locked = key != null && key.modifier && keyboard.mode(key.code) == Keyboard.Mode.LOCKED
            val on = held.values.any { it.first === t } || (t.key != null && keyboard.pressed(t.key))
            paint.color = if (on) accent else raised
            canvas.drawRoundRect(t.area, 14f, 14f, paint)
            val label = when {
                key != null -> if (keyboard.shift) key.shifted else key.label
                t.close -> "Close"
                else -> if (t.right == true) "Right button" else "Left button"
            }
            text(canvas, t.area, label, if (label.length == 1) 34f else 24f, if (on) onAccent else ink)
            if (locked) { paint.color = onAccent; canvas.drawRect(t.area.left + 24, t.area.bottom - 14, t.area.right - 24, t.area.bottom - 10, paint) }
        }
    }

    private fun text(canvas: Canvas, r: RectF, s: String, size: Float, color: Int, dy: Float = 0f) {
        paint.color = color
        paint.textSize = size
        canvas.drawText(s, r.centerX(), r.centerY() + dy - (paint.ascent() + paint.descent()) / 2, paint)
    }

    private companion object {
        const val WIDTH = 1240f
        const val HEIGHT = 1080f - Engine.STATUS_BAR
        const val GAP = 8f
        const val CLOSE_WIDTH = 160f
        const val REPEAT_DELAY = 400L
        const val REPEAT_EVERY = 45L
    }
}
