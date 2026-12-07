package hiero.kirin.engine

import java.io.File

/** The user's choices for the controller, written by the app as "name=value" lines. */
data class ButtonOptions(val select: Press = Press.DOUBLE, val back: Press = Press.HOLD) {
    enum class Press { DOUBLE, HOLD, OFF }

    companion object {
        fun parse(text: String?): ButtonOptions {
            val v = text.orEmpty().lines().filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            fun press(name: String) = Press.entries.find { it.name.equals(v[name], true) }
            val d = ButtonOptions()
            // Window mode can't be switched off: there would be no way in.
            return ButtonOptions(press("select")?.takeIf { it != Press.OFF } ?: d.select, press("back") ?: d.back)
        }

        fun read(f: File) = parse(if (f.canRead()) f.readText() else null)
    }
}
