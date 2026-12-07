package hiero.kirin.engine

import android.net.LocalServerSocket
import android.net.LocalSocket
import android.net.LocalSocketAddress
import java.io.File
import kotlin.system.exitProcess

/**
 * Entry point for app_process (root or the adb shell user):
 *   run            take over window placement until stopped
 *   restore        make leftover tiled apps fullscreen again (after a crash)
 *   cmd <command>  talk to the running engine: state, stop, options or colors (read the file again), test-lost, or an Action name
 */
object Main {
    private const val SOCKET = "hiero.kirin.engine"

    @JvmStatic
    fun main(args: Array<String>) {
        when (args.firstOrNull()) {
            "run" -> run()
            "restore" -> restore()
            "cmd" -> cmd(args.drop(1).joinToString(" "))
            else -> { println("usage: run | restore | cmd <command>"); exitProcess(2) }
        }
        exitProcess(0)
    }

    private fun run() {
        // The socket doubles as the lock: a second engine fails here, before touching any window.
        val server = try { LocalServerSocket(SOCKET) } catch (e: Exception) { println("already running"); exitProcess(0) }
        val engine = Engine(FullscreenApps(Hidden::isGame, File("/data/local/tmp/kirin/fullscreen.txt")),
            FocusLock(File("/data/local/tmp/kirin/screen_focus_lock")))
        val colors = File("/data/local/tmp/kirin/colors.conf")
        val bar = Bar(File("/data/local/tmp/kirin"), engine::openLauncher, engine::showColumn, engine::keyboard, engine::openRecents, engine.recentsTouch,
            Colors.read(colors), engine::setBorder)
        engine.bar = bar
        bar.start()
        fun stop(): Nothing {
            // Exit code 1 makes kirind.sh run "restore".
            Thread { Thread.sleep(4000); Runtime.getRuntime().halt(1) }.start()
            try { engine.stop() } catch (e: Throwable) { log("stop failed: $e"); Runtime.getRuntime().halt(1) }
            exitProcess(0)
        }
        engine.stopAll = { Thread { log("stopped from the message"); stop() }.start() }
        try { engine.start() } catch (e: Throwable) { log("start failed: ${e.stackTraceToString()}"); Runtime.getRuntime().halt(1) }
        val file = File("/data/local/tmp/kirin/buttons.conf")
        var options = ButtonOptions.read(file)
        log("$options")
        val buttons = Buttons({ engine.canManage }, { options }, { engine.recentsOpen }, engine::setManaging) { if (it == Action.STOP) { log("emergency stop"); stop() } else engine.act(it) }
        engine.recentsChanged = buttons::wake
        buttons.start()
        while (true) {
            val s = server.accept()
            try {
                if (s.peerCredentials.uid !in listOf(0, 2000)) continue
                s.soTimeout = 2000
                val line = s.inputStream.bufferedReader().readLine() ?: continue
                val reply = when (line) {
                    "state" -> engine.state()
                    "stop" -> "stopping"
                    "colors" -> { bar.recolor(Colors.read(colors)); "ok" }
                    "test-lost" -> { engine.useUpRecoveries(); "ok" }
                    "options" -> { options = ButtonOptions.read(file); log("$options"); "ok" }
                    else -> Action.entries.find { it.name == line && it != Action.STOP }?.let { engine.act(it); "ok" } ?: "unknown: $line"
                }
                s.outputStream.write((reply + "\n").toByteArray())
                if (line == "stop") { s.close(); stop() }
            } catch (e: Exception) {
                log("command: $e")
            } finally {
                s.close()
            }
        }
    }

    private fun restore() {
        val engine = Engine(FullscreenApps({ true }))
        engine.start()
        engine.stop()
    }

    private fun cmd(line: String) {
        try {
            LocalSocket().use { s ->
                s.connect(LocalSocketAddress(SOCKET))
                s.outputStream.write((line + "\n").toByteArray())
                print(s.inputStream.bufferedReader().readText())
            }
        } catch (e: Exception) {
            println("not running")
        }
    }
}
