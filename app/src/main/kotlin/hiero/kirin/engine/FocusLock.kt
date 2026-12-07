package hiero.kirin.engine

import java.io.File
import java.util.concurrent.Executors

/**
 * AYN's "Focus Mode" (system setting screen_focus_lock: 0 follows focus, 1 top, 2 bottom) can pin the controller to one
 * screen, which makes the launcher and the columns on the other one deaf. It is lifted while those are in front and put
 * back for games. kirind.sh saves the user's value in [saved] before the engine starts and restores it afterwards.
 */
class FocusLock(private val saved: File) {
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "focus-lock").apply { isDaemon = true } }
    private var free: Boolean? = null
    private var written: String? = null

    fun set(free: Boolean) {
        if (free == this.free || !saved.canRead()) return
        this.free = free
        worker.execute {
            try {
                // Changed from the AYN menu since the last write: that is the user's new value.
                val now = settings("get")
                if (written != null && now != written) saved.writeText(now + "\n")
                val user = saved.readText().trim().toIntOrNull()?.toString() ?: return@execute
                val want = if (free) "0" else user
                if (want != now) settings("put", want)
                written = want
            } catch (e: Exception) {
                log("focus lock: $e")
            }
        }
    }

    private fun settings(verb: String, vararg value: String): String {
        val p = ProcessBuilder("cmd", "settings", verb, "system", "screen_focus_lock", *value).redirectErrorStream(true).start()
        return p.inputStream.bufferedReader().readText().trim().also { p.waitFor() }
    }
}
