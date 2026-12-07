package hiero.kirin.engine

import android.content.Context
import java.io.File
import kotlin.math.abs
import kotlin.math.pow

/**
 * The user's colors, written by the app as "name=#RRGGBB" or "name=wallpaper" lines. Null means Android's color from the wallpaper.
 * [border] goes around the column in window mode, [bars] is the bars' background, [highlight] marks what is selected everywhere in Kirin.
 */
data class Colors(val border: Int? = BLUE, val bars: Int? = null, val highlight: Int? = null) {
    fun format() = "border=${name(border)}\nbars=${name(bars)}\nhighlight=${name(highlight)}"

    fun border(c: Context) = border ?: c.getColor(android.R.color.system_accent1_200)
    fun highlight(c: Context) = highlight ?: c.getColor(android.R.color.system_accent1_200)
    fun onHighlight(c: Context) = highlight?.let(::inkOn) ?: c.getColor(android.R.color.system_accent1_900)
    fun bar(c: Context) = bars ?: c.getColor(android.R.color.system_neutral1_900)
    fun onBar(c: Context) = bars?.let(::inkOn) ?: c.getColor(android.R.color.system_neutral1_50)
    /** Buttons on the bar. */
    fun barRaised(c: Context) = bars?.let { mix(it, inkOn(it), 0.14f) } ?: c.getColor(android.R.color.system_neutral1_800)

    companion object {
        val BLUE = 0xFF73BFFF.toInt()
        val RED = 0xFFFF4040.toInt()
        val WHITE = 0xFFF6F6F8.toInt()
        val BLACK = 0xFF101014.toInt()

        fun parse(text: String?): Colors {
            val v = text.orEmpty().lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            val d = Colors()
            fun color(name: String, default: Int?): Int? {
                val s = v[name] ?: return default
                if (s.equals("wallpaper", true)) return null
                return if (s.matches(Regex("#[0-9A-Fa-f]{6}"))) s.drop(1).toInt(16) or (0xFF shl 24) else default
            }
            return Colors(color("border", d.border), color("bars", d.bars), color("highlight", d.highlight))
        }

        fun read(f: File) = parse(if (f.canRead()) f.readText() else null)

        fun name(color: Int?) = if (color == null) "wallpaper" else "#%06X".format(color and 0xFFFFFF)

        private fun parts(c: Int) = listOf(c shr 16 and 255, c shr 8 and 255, c and 255)

        /** Black or white, whichever can be read better on [color]. */
        fun inkOn(color: Int): Int {
            val (r, g, b) = parts(color).map { (it / 255f).let { s -> if (s <= 0.04045f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f) } }
            return if (0.2126f * r + 0.7152f * g + 0.0722f * b > 0.179f) BLACK else WHITE
        }

        fun mix(a: Int, b: Int, part: Float) = parts(a).zip(parts(b)) { x, y -> (x + (y - x) * part).toInt() }.fold(0xFF) { all, x -> all shl 8 or x }

        /** The "press again to close" border: red, unless the normal border nearly is. */
        fun warning(border: Int) = if (parts(border).zip(parts(RED)) { x, y -> abs(x - y) }.sum() < 190) WHITE else RED
    }
}
