package hiero.kirin.engine

import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

enum class Action { FOCUS_LEFT, FOCUS_RIGHT, MOVE_LEFT, MOVE_RIGHT, WIDTH, SEND_DOWN, BRING_UP, SCREEN, CLOSE, LAUNCHER, KEYBOARD, STOP,
    /** Opens or closes Recents. The GO actions are what the buttons do while it is open. */
    RECENTS, GO_LEFT, GO_RIGHT, GO_UP, GO_DOWN, GO_OPEN, GO_CLOSE, GO_SEND, GO_EXIT }

/**
 * Pure controller logic. Select pressed twice (or held, [options]) turns window mode on or off; inside it the buttons are
 * window actions. Back held (or pressed twice) opens Recents, also over games. L3 + R3 held is the emergency stop, always.
 */
class Pad(private val options: () -> ButtonOptions = { ButtonOptions() }, private val recentsOpen: () -> Boolean = { false }, private val canManage: () -> Boolean) {
    private val down = mutableSetOf<Int>()
    private val axes = HashMap<Int, Int>()
    private var modeAt: Long? = null
    private var stopAt: Long? = null
    private var recentsAt: Long? = null
    /** Last press of Select or Back on its own, for the double press. */
    private var first = 0
    private var firstAt = 0L
    private var last: Action? = null
    private var lastAt = 0L
    var managing = false
        private set

    /** Nothing is pressed: the controller can change hands without leaving a button stuck in the app. */
    val neutral get() = down.isEmpty() && axes.all { (code, v) -> if (code == HAT_X || code == HAT_Y) v == 0 else abs(v) < STICK_REST }

    /** Next moment [tick] has something to do, or null. */
    val deadline get() = listOfNotNull(modeAt, stopAt, recentsAt).minOrNull()

    fun event(type: Int, code: Int, value: Int, now: Long): Action? {
        if (type == EV_ABS) {
            if (code in STICKS || code == HAT_X || code == HAT_Y) axes[code] = value
            if (value == 0) return null
            val key = when (code) { HAT_X -> if (value < 0) DPAD_LEFT else DPAD_RIGHT; HAT_Y -> if (value < 0) DPAD_UP else DPAD_DOWN; else -> return null }
            return once((if (recentsOpen()) RECENTS_KEYS else if (managing) WINDOW_KEYS else emptyMap())[key], now)
        }
        if (type != EV_KEY || value > 1) return null
        if (value == 1) down += code else down -= code
        // Select + anything else (Select + Start, emulator hotkeys) is not Select on its own.
        val alone = value == 1 && down.size == 1
        val twice = alone && code == first && now - firstAt <= DOUBLE
        if (value == 1) { first = if (alone && !twice) code else 0; firstAt = now }
        modeAt = if (alone && code == SELECT && options().select == ButtonOptions.Press.HOLD) now + MODE_HOLD else null
        recentsAt = if (alone && code == BACK && options().back == ButtonOptions.Press.HOLD && !recentsOpen()) now + BACK_HOLD else null
        stopAt = if (L3 in down && R3 in down) stopAt ?: (now + STOP_HOLD) else null
        if (value == 0) {
            if (code in HOME_KEYS) { managing = false; if (recentsOpen()) return Action.GO_EXIT }
            return null
        }
        if (recentsOpen()) return once(RECENTS_KEYS[code], now)
        if (twice && code == SELECT && options().select == ButtonOptions.Press.DOUBLE) { toggleMode(); return null }
        if (twice && code == BACK && options().back == ButtonOptions.Press.DOUBLE) { managing = false; return Action.RECENTS }
        // The launcher needs the controller like any app, and the keyboard is for the app in front: both end window mode.
        return (if (managing) once(WINDOW_KEYS[code], now) else null)?.also { if (it == Action.LAUNCHER || it == Action.KEYBOARD) managing = false }
    }

    fun tick(now: Long): Action? {
        modeAt?.let { if (now >= it) { modeAt = null; toggleMode() } }
        if (managing && !canManage()) managing = false
        stopAt?.let { if (now >= it) { stopAt = null; return Action.STOP } }
        recentsAt?.let { if (now >= it) { recentsAt = null; managing = false; return Action.RECENTS } }
        return null
    }

    private fun toggleMode() { managing = !managing && canManage() }

    /** The D-pad can report one press as both a key and a hat: count it once. */
    private fun once(a: Action?, now: Long): Action? {
        if (a == null || (a == last && now - lastAt < 60)) return null
        last = a; lastAt = now
        return a
    }

    companion object {
        const val EV_KEY = 1
        const val EV_ABS = 3
        const val HAT_X = 16
        const val HAT_Y = 17
        val STICKS = setOf(0, 1, 2, 5)
        const val STICK_REST = 8000
        const val A = 304
        const val B = 305
        const val X = 307
        const val Y = 308
        const val L1 = 310
        const val R1 = 311
        const val SELECT = 314
        const val START = 315
        const val L3 = 317
        const val R3 = 318
        const val DPAD_UP = 544
        const val DPAD_DOWN = 545
        const val DPAD_LEFT = 546
        const val DPAD_RIGHT = 547
        const val BACK = 158
        val HOME_KEYS = setOf(102, 172)
        val WINDOW_KEYS = mapOf(
            L1 to Action.FOCUS_LEFT, R1 to Action.FOCUS_RIGHT, DPAD_LEFT to Action.FOCUS_LEFT, DPAD_RIGHT to Action.FOCUS_RIGHT,
            312 to Action.MOVE_LEFT, 313 to Action.MOVE_RIGHT, X to Action.WIDTH, A to Action.SCREEN, Y to Action.CLOSE,
            START to Action.LAUNCHER, B to Action.KEYBOARD,
            DPAD_UP to Action.BRING_UP, DPAD_DOWN to Action.SEND_DOWN,
        )
        val RECENTS_KEYS = mapOf(
            DPAD_LEFT to Action.GO_LEFT, DPAD_RIGHT to Action.GO_RIGHT, DPAD_UP to Action.GO_UP, DPAD_DOWN to Action.GO_DOWN,
            L1 to Action.GO_LEFT, R1 to Action.GO_RIGHT, A to Action.GO_OPEN, Y to Action.GO_CLOSE, X to Action.GO_SEND,
            B to Action.GO_EXIT, BACK to Action.GO_EXIT,
        )
        /** Linux key to Android key: system buttons that share the controller's device and must keep working. */
        val SYSTEM_KEYS = mapOf(102 to 3, 172 to 3, BACK to 4, 114 to 25, 115 to 24, 580 to 187)
        const val MODE_HOLD = 500L
        const val STOP_HOLD = 2000L
        const val BACK_HOLD = 400L
        /** From the first press to the second. BackService waits this long too. */
        const val DOUBLE = 300L
    }
}

/**
 * Reads the built-in controller. Normally it only listens. In window mode and in Recents it grabs the device, so
 * apps get nothing; the kernel drops the grab when the file is closed, so a crash can't keep the controller.
 */
class Buttons(
    private val canManage: () -> Boolean, private val options: () -> ButtonOptions, private val recentsOpen: () -> Boolean,
    private val modeChanged: (Boolean) -> Unit, private val act: (Action) -> Unit,
) : Thread("buttons") {
    private val wakeUp = Os.pipe()

    /** Recents was opened or closed by touch: look again without waiting for a button. */
    fun wake() { Os.write(wakeUp[1], ByteArray(1), 0, 1) }

    override fun run() {
        while (true) {
            try {
                val dev = find()
                if (dev != null) read(dev) else log("no controller found")
            } catch (e: Exception) {
                log("controller: $e")
            }
            modeChanged(false)
            sleep(2000)
        }
    }

    private fun find(): String? {
        val p = ProcessBuilder("getevent", "-pl").redirectErrorStream(true).start()
        var dev: String? = null
        var found: String? = null
        p.inputStream.bufferedReader().forEachLine {
            if (it.startsWith("add device")) dev = it.substringAfter(": ").trim()
            if ("name:" in it && "\"Odin Controller\"" in it) found = dev
        }
        return found
    }

    private fun open(dev: String, grab: Boolean): FileDescriptor {
        val fd = Os.open(dev, OsConstants.O_RDONLY or OsConstants.O_NONBLOCK, 0)
        try {
            if (grab) Hidden.grabInput(fd)
        } catch (e: Throwable) {
            Os.close(fd)
            throw e
        }
        return fd
    }

    private fun now() = System.nanoTime() / 1_000_000

    private fun read(dev: String) {
        log("listening on $dev")
        val pad = Pad(options, recentsOpen, canManage)
        val injected = HashSet<Int>()
        var grabbed = false
        var shown = false
        var fd = open(dev, false)
        val raw = ByteArray(24 * 32) // struct input_event is 24 bytes on a 64-bit kernel
        try {
            while (true) {
                val wait = pad.deadline?.let { (it - now()).coerceIn(0, 1000).toInt() } ?: if (pad.managing || grabbed) 100 else -1
                val p = StructPollfd().apply { this.fd = fd; events = OsConstants.POLLIN.toShort() }
                val w = StructPollfd().apply { this.fd = wakeUp[0]; events = OsConstants.POLLIN.toShort() }
                Os.poll(arrayOf(p, w), wait)
                if (w.revents.toInt() != 0) Os.read(wakeUp[0], ByteArray(16), 0, 16)
                if (p.revents.toInt() != 0) {
                    val n = Os.read(fd, raw, 0, raw.size)
                    val b = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                    for (at in 0 until n / 24 * 24 step 24) {
                        val type = b.getShort(at + 16).toInt()
                        val code = b.getShort(at + 18).toInt()
                        val value = b.getInt(at + 20)
                        if (grabbed && type == Pad.EV_KEY) Pad.SYSTEM_KEYS[code]?.let {
                            // In Recents, Back only closes it.
                            if (value == 1 && !(code == Pad.BACK && recentsOpen())) injected += code
                            if (code in injected) Hidden.injectKey(it, value)
                            if (value == 0) injected -= code
                        }
                        pad.event(type, code, value, now())?.let(act)
                    }
                }
                pad.tick(now())?.let(act)
                if (pad.managing != shown) { shown = pad.managing; log("window mode $shown"); modeChanged(shown) }
                val grab = pad.managing || recentsOpen()
                if (grab != grabbed && pad.neutral) {
                    Os.close(fd)
                    grabbed = grab
                    fd = open(dev, grabbed)
                }
            }
        } finally {
            try { Os.close(fd) } catch (e: Exception) { }
        }
    }
}
