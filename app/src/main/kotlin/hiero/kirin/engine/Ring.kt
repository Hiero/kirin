package hiero.kirin.engine

import android.graphics.Rect
import android.view.SurfaceControl

/** A border drawn inside a window, as four colored layers attached to the window's own surface. */
class Ring {
    private val bars by lazy { List(4) { Hidden.colorLayer("kirin-ring-$it") } }
    private var visible = false
    var color = Colors.BLUE

    fun show(parent: SurfaceControl, w: Int, h: Int, warn: Boolean) {
        val areas = listOf(Rect(0, 0, w, SIZE), Rect(0, h - SIZE, w, h), Rect(0, 0, SIZE, h), Rect(w - SIZE, 0, w, h))
        val c = if (warn) Colors.warning(color) else color
        val parts = floatArrayOf((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
        val t = SurfaceControl.Transaction()
        bars.forEachIndexed { i, bar ->
            Hidden.setColor(t, bar, parts)
            t.reparent(bar, parent).setLayer(bar, Int.MAX_VALUE).setCrop(bar, areas[i]).setVisibility(bar, true)
        }
        t.apply()
        visible = true
    }

    fun hide() {
        if (!visible) return
        val t = SurfaceControl.Transaction()
        bars.forEach { t.setVisibility(it, false).reparent(it, null) }
        t.apply()
        visible = false
    }

    private companion object {
        const val SIZE = 6
    }
}
