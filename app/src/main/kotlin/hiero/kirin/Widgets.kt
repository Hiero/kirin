package hiero.kirin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import hiero.kirin.engine.Colors

/** One color to choose. [color] null is the wallpaper's, drawn as a small color wheel around what it gives now. */
@SuppressLint("ViewConstructor")
class Swatch(c: Context, private val color: Int?, private val shown: Int, private val chosen: Boolean, private val ring: Int, private val ink: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density

    init { isFocusable = true; isClickable = true; defaultFocusHighlightEnabled = false }

    override fun onFocusChanged(on: Boolean, direction: Int, from: android.graphics.Rect?) { super.onFocusChanged(on, direction, from); invalidate() }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f; val y = height / 2f; val r = minOf(x, y)
        if (isFocused || chosen) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = if (isFocused) ink else ring
            canvas.drawCircle(x, y, r - 1.5f * d, p)
            p.style = Paint.Style.FILL
        }
        if (color == null) {
            p.shader = SweepGradient(x, y, WHEEL, null)
            canvas.drawCircle(x, y, r - 5 * d, p)
            p.shader = null
        }
        p.color = shown
        canvas.drawCircle(x, y, r - (if (color == null) 10 else 5) * d, p)
        // Keeps colors as dark as the card visible.
        p.style = Paint.Style.STROKE; p.strokeWidth = d; p.color = 0x40FFFFFF
        canvas.drawCircle(x, y, r - 5 * d, p)
        if (chosen) {
            p.strokeWidth = 2.5f * d; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = Colors.inkOn(shown)
            canvas.drawPath(Path().apply { moveTo(x - 5 * d, y); lineTo(x - 1.5f * d, y + 4 * d); lineTo(x + 5.5f * d, y - 4 * d) }, p)
        }
        p.style = Paint.Style.FILL
    }

    private companion object {
        val WHEEL = intArrayOf(0xFFFF5C6C.toInt(), 0xFFFFD34D.toInt(), 0xFF7BE08A.toInt(), 0xFF35D0BA.toInt(), 0xFF4F7BFF.toInt(), 0xFFFF7AC6.toInt(), 0xFFFF5C6C.toInt())
    }
}

/** A colored track with a round handle, 0 to 1. D-pad left and right move it too. [changed] also says whether the finger is gone. */
@SuppressLint("ViewConstructor")
class ColorSlider(c: Context, private val ink: Int, private val steps: Int, private val changed: (Float, Boolean) -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val d = resources.displayMetrics.density
    private var track = intArrayOf(0, 0)
    private var value = 0f
    private var held = false

    init { isFocusable = true; defaultFocusHighlightEnabled = false }

    fun set(v: Float, colors: IntArray) { value = v.coerceIn(0f, 1f); track = colors; invalidate() }

    override fun onFocusChanged(on: Boolean, direction: Int, from: android.graphics.Rect?) { super.onFocusChanged(on, direction, from); invalidate() }

    override fun onDraw(canvas: Canvas) {
        val y = height / 2f; val r = 11 * d; val h = 7 * d
        p.shader = LinearGradient(r, 0f, width - r, 0f, track, null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r - h, y - h, width - r + h, y + h, h, h, p)
        p.shader = null
        val x = r + value * (width - 2 * r)
        p.color = if (isFocused) ink else 0xFFFFFFFF.toInt()
        canvas.drawCircle(x, y, if (isFocused) r else r - d, p)
        p.color = 0xFF202024.toInt()
        canvas.drawCircle(x, y, 4 * d, p)
    }

    private fun move(v: Float, done: Boolean) { value = v.coerceIn(0f, 1f); invalidate(); changed(value, done) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val r = 11 * d
        val v = (e.x - r) / (width - 2 * r)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { held = true; parent.requestDisallowInterceptTouchEvent(true); move(v, false) }
            MotionEvent.ACTION_MOVE -> move(v, false)
            // The end builds the page again, which removes this view and cancels its touch: that must not count as a second end.
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (held) { held = false; move(if (e.actionMasked == MotionEvent.ACTION_UP) v else value, true) }
        }
        return true
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val step = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> return super.onKeyDown(code, e) }
        move(value + step / steps.toFloat(), false)
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return super.onKeyUp(code, e)
        changed(value, true)
        return true
    }
}

/** A small picture of the top screen in window mode, in the colors being chosen. [rows] is how much of it fits: 4 is all of it. */
class Preview(c: Context, private val rows: Int) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val surface = c.getColor(android.R.color.system_neutral1_900)
    private val line = c.getColor(android.R.color.system_neutral1_700)
    private val box = RectF()
    private val tall = 76f + 26 * rows
    var colors = Colors()
        set(v) { field = v; invalidate() }

    override fun onMeasure(w: Int, h: Int) = MeasureSpec.getSize(w).let { setMeasuredDimension(it, (it * tall / 320).toInt()) }

    private fun rect(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, round: Float, color: Int) {
        p.color = color
        box.set(l, t, r, b)
        canvas.drawRoundRect(box, round, round, p)
    }

    override fun onDraw(canvas: Canvas) {
        // In units of a screen that is 320 wide.
        canvas.save()
        canvas.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), height.toFloat(), width / 24f, width / 24f, Path.Direction.CW) })
        canvas.scale(width / 320f, width / 320f)
        p.shader = RadialGradient(230f, 60f, 260f, intArrayOf(0xFFBFE6FF.toInt(), 0xFF5C93D6.toInt(), 0xFF1D2A55.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 320f, tall, p)
        p.shader = null

        val ink = colors.onBar(context); val raised = colors.barRaised(context); val highlight = colors.highlight(context)
        rect(canvas, 0f, 0f, 320f, 18f, 0f, colors.bar(context))
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        p.textSize = 7.5f
        rect(canvas, 5f, 3f, 62f, 15f, 6f, highlight)
        p.color = colors.onHighlight(context); canvas.drawText("Window mode", 10f, 11.8f, p)
        rect(canvas, 66f, 3f, 84f, 15f, 6f, raised)
        p.color = ink; canvas.drawRoundRect(71f, 6f, 79f, 12f, 1.5f, 1.5f, p)
        rect(canvas, 90f, 3f, 108f, 15f, 6f, highlight)
        p.color = 0xFF4F7BFF.toInt(); canvas.drawCircle(99f, 9f, 4.3f, p)
        p.color = 0xFFFF9A4D.toInt(); canvas.drawCircle(119f, 9f, 4.3f, p)
        p.color = ink; p.textAlign = Paint.Align.RIGHT; canvas.drawText("12:30", 314f, 11.8f, p); p.textAlign = Paint.Align.LEFT

        rect(canvas, 4f, 22f, 158f, tall - 4f, 0f, colors.border(context))
        rect(canvas, 6.5f, 24.5f, 155.5f, tall - 6.5f, 0f, surface)
        rect(canvas, 162f, 22f, 316f, tall - 4f, 0f, surface)
        for (x in listOf(16f, 172f)) {
            rect(canvas, x, 36f, x + 60, 44f, 4f, line)
            for (n in 0 until rows) rect(canvas, x, 58f + 26 * n, x + 130, 76f + 26 * n, 5f, (line and 0xFFFFFF) or (0x80 shl 24))
        }
        canvas.restore()
        // The bar often has the same color as the page.
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = line
        canvas.drawRoundRect(1f, 1f, width - 1f, height - 1f, width / 24f, width / 24f, p)
        p.style = Paint.Style.FILL
    }
}
