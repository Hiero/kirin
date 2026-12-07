package hiero.kirin.engine

import kotlin.math.abs

interface Pointer {
    fun move(dx: Int, dy: Int)
    fun button(right: Boolean, down: Boolean)
    /** Wheel steps, positive is up. */
    fun scroll(steps: Int)
}

/**
 * Touchpad gestures without drawing: move, tap to click, two fingers to scroll or right click, tap and then hold to drag.
 * [x] and [y] are pixels, [t] milliseconds.
 */
class Touchpad(private val out: Pointer) {
    private class Finger(var x: Float, var y: Float)

    private val fingers = LinkedHashMap<Int, Finger>()
    private var most = 0
    private var moved = false
    private var startAt = 0L
    private var travel = 0f
    private var lastTap = -10_000L
    private var dragging = false
    private var restX = 0f
    private var restY = 0f
    private var wheel = 0f

    fun down(id: Int, x: Float, y: Float, t: Long) {
        if (fingers.isEmpty()) {
            most = 0; moved = false; travel = 0f; startAt = t; wheel = 0f; restX = 0f; restY = 0f
            if (t - lastTap < DRAG_MS) { dragging = true; out.button(right = false, down = true) }
        }
        fingers[id] = Finger(x, y)
        most = maxOf(most, fingers.size)
    }

    fun move(id: Int, x: Float, y: Float) {
        val f = fingers[id] ?: return
        val dx = x - f.x
        val dy = y - f.y
        f.x = x; f.y = y
        travel += abs(dx) + abs(dy)
        // A finger is never still: small movements before this are part of a tap.
        if (!moved && travel < SLOP) return
        moved = true
        if (fingers.size >= 2) {
            wheel += dy / fingers.size
            val steps = (wheel / WHEEL_PX).toInt()
            if (steps != 0) { wheel -= steps * WHEEL_PX; out.scroll(steps) }
        } else if (most == 1) { // not the finger left over after scrolling
            restX += dx * SPEED; restY += dy * SPEED
            val mx = restX.toInt()
            val my = restY.toInt()
            restX -= mx; restY -= my
            if (mx != 0 || my != 0) out.move(mx, my)
        }
    }

    fun up(id: Int, t: Long) {
        if (fingers.remove(id) == null || fingers.isNotEmpty()) return
        val tap = !moved && t - startAt < TAP_MS
        if (dragging) {
            dragging = false
            out.button(right = false, down = false)
            lastTap = if (tap) t else -10_000L
        } else if (tap) {
            out.button(right = most > 1, down = true)
            out.button(right = most > 1, down = false)
            if (most == 1) lastTap = t
        }
    }

    fun reset() {
        fingers.clear()
        if (dragging) { dragging = false; out.button(right = false, down = false) }
    }

    companion object {
        const val TAP_MS = 220L
        const val DRAG_MS = 250L
        const val SLOP = 14f
        const val WHEEL_PX = 36f
        const val SPEED = 1.3f
    }
}
