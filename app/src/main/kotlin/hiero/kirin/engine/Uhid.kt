package hiero.kirin.engine

import android.system.Os
import android.system.OsConstants
import android.view.KeyEvent
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A virtual input device through /dev/uhid: to Android and the apps it is real hardware. The kernel removes it when the file is
 * closed, also when the process dies, and lets go of whatever was pressed on it.
 */
open class Uhid(name: String, descriptor: ByteArray) : Closeable {
    private val fd = Os.open("/dev/uhid", OsConstants.O_RDWR or OsConstants.O_CLOEXEC, 0)

    init {
        // struct uhid_event with uhid_create2_req: type, name[128], phys[64], uniq[64], size, bus, vendor, product, version, country, descriptor
        val b = ByteBuffer.allocate(280 + descriptor.size).order(ByteOrder.nativeOrder())
        b.putInt(UHID_CREATE2).put(name.toByteArray())
        b.position(4 + 128 + 64 + 64)
        b.putShort(descriptor.size.toShort()).putShort(BUS_VIRTUAL).putInt(0).putInt(0).putInt(0).putInt(0).put(descriptor)
        try { write(b) } catch (e: Throwable) { Os.close(fd); throw e }
    }

    private fun write(b: ByteBuffer) { b.flip(); Os.write(fd, b) }

    protected fun report(data: ByteArray) =
        write(ByteBuffer.allocate(6 + data.size).order(ByteOrder.nativeOrder()).putInt(UHID_INPUT2).putShort(data.size.toShort()).put(data))

    override fun close() = Os.close(fd)

    protected companion object {
        const val UHID_CREATE2 = 11
        const val UHID_INPUT2 = 12
        const val BUS_VIRTUAL: Short = 6
        fun bytes(vararg v: Int) = v.map { it.toByte() }.toByteArray()
    }
}

/** Android shows its own cursor for this, on the top screen. A mouse doesn't change the device configuration, so apps don't reload. */
class Mouse : Uhid("Kirin mouse", DESCRIPTOR), Pointer {
    private var buttons = 0

    private fun send(dx: Int, dy: Int, wheel: Int) = report(bytes(buttons, dx, dy, wheel))

    override fun move(dx: Int, dy: Int) {
        var x = dx
        var y = dy
        while (x != 0 || y != 0) { // one report holds at most 127 either way
            val sx = x.coerceIn(-127, 127)
            val sy = y.coerceIn(-127, 127)
            send(sx, sy, 0)
            x -= sx; y -= sy
        }
    }

    override fun button(right: Boolean, down: Boolean) {
        val bit = if (right) 2 else 1
        buttons = if (down) buttons or bit else buttons and bit.inv()
        send(0, 0, 0)
    }

    override fun scroll(steps: Int) = send(0, 0, steps.coerceIn(-127, 127))

    private companion object {
        val DESCRIPTOR = bytes(
            0x05, 0x01, 0x09, 0x02, 0xA1, 0x01, 0x09, 0x01, 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03, 0x15, 0x00, 0x25, 0x01, 0x95, 0x03, 0x75, 0x01, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x05, 0x81, 0x01,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31, 0x09, 0x38, 0x15, 0x81, 0x25, 0x7F, 0x75, 0x08, 0x95, 0x03, 0x81, 0x06,
            0xC0, 0xC0,
        )
    }
}

/**
 * A keyboard that emulators accept: they ignore keys sent by software. Connecting one changes the device configuration, which can
 * make an app reload, so it is only used over games and emulators.
 */
class HardKeyboard : Uhid("Kirin keyboard", DESCRIPTOR) {
    private val down = LinkedHashSet<Int>()

    fun key(code: Int, pressed: Boolean) {
        val usage = usage(code) ?: return
        if (pressed) down += usage else down -= usage
        val modifiers = down.filter { it >= CTRL }.fold(0) { m, u -> m or (1 shl (u - CTRL)) }
        val keys = down.filter { it < CTRL }.takeLast(6)
        report(bytes(modifiers, 0, *IntArray(6) { keys.getOrElse(it) { 0 } }))
    }

    companion object {
        private const val CTRL = 0xE0
        private val OTHER = mapOf(
            KeyEvent.KEYCODE_0 to 39, KeyEvent.KEYCODE_ENTER to 40, KeyEvent.KEYCODE_ESCAPE to 41, KeyEvent.KEYCODE_DEL to 42, KeyEvent.KEYCODE_TAB to 43,
            KeyEvent.KEYCODE_SPACE to 44, KeyEvent.KEYCODE_MINUS to 45, KeyEvent.KEYCODE_EQUALS to 46, KeyEvent.KEYCODE_LEFT_BRACKET to 47,
            KeyEvent.KEYCODE_RIGHT_BRACKET to 48, KeyEvent.KEYCODE_BACKSLASH to 49, KeyEvent.KEYCODE_SEMICOLON to 51, KeyEvent.KEYCODE_APOSTROPHE to 52,
            KeyEvent.KEYCODE_GRAVE to 53, KeyEvent.KEYCODE_COMMA to 54, KeyEvent.KEYCODE_PERIOD to 55, KeyEvent.KEYCODE_SLASH to 56,
            KeyEvent.KEYCODE_MOVE_HOME to 74, KeyEvent.KEYCODE_PAGE_UP to 75, KeyEvent.KEYCODE_FORWARD_DEL to 76, KeyEvent.KEYCODE_MOVE_END to 77,
            KeyEvent.KEYCODE_PAGE_DOWN to 78, KeyEvent.KEYCODE_DPAD_RIGHT to 79, KeyEvent.KEYCODE_DPAD_LEFT to 80, KeyEvent.KEYCODE_DPAD_DOWN to 81,
            KeyEvent.KEYCODE_DPAD_UP to 82, KeyEvent.KEYCODE_CTRL_LEFT to CTRL, KeyEvent.KEYCODE_SHIFT_LEFT to CTRL + 1, KeyEvent.KEYCODE_ALT_LEFT to CTRL + 2,
        )

        /** Android key code to USB HID usage. */
        fun usage(code: Int): Int? = when (code) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> 4 + code - KeyEvent.KEYCODE_A
            in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> 30 + code - KeyEvent.KEYCODE_1
            in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> 58 + code - KeyEvent.KEYCODE_F1
            else -> OTHER[code]
        }

        /** HID report: 8 modifier bits, an unused byte, then up to 6 pressed keys. */
        private val DESCRIPTOR = bytes(
            0x05, 0x01, 0x09, 0x06, 0xA1, 0x01,
            0x05, 0x07, 0x19, 0xE0, 0x29, 0xE7, 0x15, 0x00, 0x25, 0x01, 0x75, 0x01, 0x95, 0x08, 0x81, 0x02,
            0x95, 0x01, 0x75, 0x08, 0x81, 0x01,
            0x19, 0x00, 0x29, 0x65, 0x15, 0x00, 0x25, 0x65, 0x95, 0x06, 0x75, 0x08, 0x81, 0x00,
            0xC0,
        )
    }
}
