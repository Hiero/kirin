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

/** "Kirin lost control of the windows", with a button to restart it and one to stop it. Lives on the bar's thread. */
class Notice(c: Context, colors: Colors, private val restart: () -> Unit, private val stop: () -> Unit) {
    private val wm = c.getSystemService(WindowManager::class.java)
    private val accent = colors.highlight(c)
    private val onAccent = colors.onHighlight(c)
    private val surface = c.getColor(android.R.color.system_neutral1_900)
    private val raised = c.getColor(android.R.color.system_neutral1_800)
    private val ink = c.getColor(android.R.color.system_neutral1_50)
    private val dim = c.getColor(android.R.color.system_neutral2_400)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stopBox = RectF(40f, 196f, 390f, 272f)
    private val restartBox = RectF(410f, 196f, 760f, 272f)
    private var chosen = false

    private val view = object : View(c) {
        override fun onDraw(canvas: Canvas) = paintAll(canvas)
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP && !chosen) {
                val choice = if (restartBox.contains(e.x, e.y)) restart else if (stopBox.contains(e.x, e.y)) stop else null
                if (choice != null) { chosen = true; choice() }
            }
            return true
        }
    }

    init {
        @SuppressLint("WrongConstant")
        val p = WindowManager.LayoutParams(WIDTH, HEIGHT, Bar.STATUS_BAR_ADDITIONAL,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        p.y = Engine.STATUS_BAR + 24
        p.fitInsetsTypes = 0
        p.title = "Kirin notice"
        wm.addView(view, p)
    }

    fun remove() = wm.removeViewImmediate(view)

    private fun paintAll(canvas: Canvas) {
        paint.color = surface
        canvas.drawRoundRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), 36f, 36f, paint)
        text(canvas, "Kirin lost control of the windows", 40f, 70f, 34f, ink)
        text(canvas, "Android's system interface restarted too many times.", 40f, 116f, 26f, dim)
        text(canvas, "Restart Kirin to get your columns back.", 40f, 152f, 26f, dim)
        button(canvas, stopBox, "Stop Kirin", raised, ink)
        button(canvas, restartBox, "Restart Kirin", accent, onAccent)
    }

    private fun button(canvas: Canvas, b: RectF, label: String, back: Int, color: Int) {
        paint.color = back
        canvas.drawRoundRect(b, 24f, 24f, paint)
        paint.textAlign = Paint.Align.CENTER
        text(canvas, label, b.centerX(), b.centerY() + 10f, 28f, color)
        paint.textAlign = Paint.Align.LEFT
    }

    private fun text(canvas: Canvas, s: String, x: Float, y: Float, size: Float, color: Int) {
        paint.typeface = FONT
        paint.textSize = size
        paint.color = color
        canvas.drawText(s, x, y, paint)
    }

    private companion object {
        const val WIDTH = 800
        const val HEIGHT = 304
        val FONT: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}
