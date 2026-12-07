package hiero.kirin.engine

import android.view.KeyEvent

/** A key of the on-screen keyboard. [shifted] is drawn while Shift is on, [fn] replaces the key while Fn is on. */
class Key(val label: String, val code: Int, val width: Float = 1f, val shifted: String = label, val fn: Key? = null) {
    val modifier get() = code in Keyboard.META
}

/**
 * Keyboard logic without drawing. Modifiers work both ways: hold one while pressing another key, or tap it for the next key
 * only, and tap it twice to keep it on. Keys go down and up with the finger, so games can tell a held key.
 */
class Keyboard(private val send: (code: Int, down: Boolean, repeat: Int, meta: Int) -> Unit) {
    enum class Mode { OFF, HELD, USED, ONCE, LOCKED }

    private val modes = HashMap<Int, Mode>()
    private val down = LinkedHashMap<Key, Int>() // to its repeat count
    var fn = false
        private set

    fun mode(code: Int) = modes[code] ?: Mode.OFF
    fun pressed(k: Key) = k in down || (k.modifier && mode(k.code) != Mode.OFF) || (k.code == FN && fn)
    val shift get() = mode(KeyEvent.KEYCODE_SHIFT_LEFT) != Mode.OFF

    private fun meta() = META.entries.filter { mode(it.key) != Mode.OFF }.fold(0) { m, e -> m or e.value }

    fun press(k: Key) {
        if (k.code == FN) { fn = !fn; return }
        if (k.modifier) {
            when (mode(k.code)) {
                Mode.ONCE -> modes[k.code] = Mode.LOCKED
                Mode.LOCKED -> modifierOff(k.code)
                else -> { modes[k.code] = Mode.HELD; send(k.code, true, 0, meta()) }
            }
            return
        }
        down[k] = 0
        send(k.code, true, 0, meta())
        for ((code, mode) in modes.toMap()) {
            if (mode == Mode.HELD) modes[code] = Mode.USED
            if (mode == Mode.ONCE) modifierOff(code)
        }
    }

    fun release(k: Key) {
        when {
            k.code == FN -> Unit
            k.modifier -> when (mode(k.code)) {
                Mode.HELD -> modes[k.code] = Mode.ONCE
                Mode.USED -> modifierOff(k.code)
                else -> Unit
            }
            down.remove(k) != null -> send(k.code, false, 0, meta())
        }
    }

    /** Called again and again while a key is held. */
    fun repeat(k: Key) {
        val n = (down[k] ?: return) + 1
        down[k] = n
        send(k.code, true, n, meta())
    }

    /** Lets go of everything, so nothing stays pressed in the app when the keyboard closes. */
    fun reset() {
        down.keys.toList().forEach(::release)
        modes.filter { it.value != Mode.OFF }.keys.toList().forEach(::modifierOff)
        fn = false
    }

    private fun modifierOff(code: Int) {
        modes[code] = Mode.OFF
        send(code, false, 0, meta())
    }

    companion object {
        const val FN = -1
        val META = mapOf(
            KeyEvent.KEYCODE_SHIFT_LEFT to (KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON),
            KeyEvent.KEYCODE_CTRL_LEFT to (KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON),
            KeyEvent.KEYCODE_ALT_LEFT to (KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON),
        )

        private fun letters(s: String) = s.map { Key(it.toString(), KeyEvent.KEYCODE_A + (it - 'a'), shifted = it.uppercase()) }
        private fun f(n: Int) = Key("F$n", KeyEvent.KEYCODE_F1 + n - 1)

        val ROWS: List<List<Key>> = listOf(
            listOf(Key("Esc", KeyEvent.KEYCODE_ESCAPE)) +
                "1234567890".mapIndexed { i, c -> Key(c.toString(), KeyEvent.KEYCODE_0 + (c - '0'), shifted = "!@#$%^&*()"[i].toString(), fn = f(i + 1)) } +
                Key("-", KeyEvent.KEYCODE_MINUS, shifted = "_", fn = f(11)) + Key("=", KeyEvent.KEYCODE_EQUALS, shifted = "+", fn = f(12)) +
                Key("⌫", KeyEvent.KEYCODE_DEL, 1.5f, fn = Key("Del", KeyEvent.KEYCODE_FORWARD_DEL, 1.5f)),
            listOf(Key("Tab", KeyEvent.KEYCODE_TAB, 1.5f)) + letters("qwertyuiop") +
                Key("[", KeyEvent.KEYCODE_LEFT_BRACKET, shifted = "{") + Key("]", KeyEvent.KEYCODE_RIGHT_BRACKET, shifted = "}") +
                Key("\\", KeyEvent.KEYCODE_BACKSLASH, shifted = "|"),
            listOf(Key("`", KeyEvent.KEYCODE_GRAVE, 1.5f, shifted = "~")) + letters("asdfghjkl") +
                Key(";", KeyEvent.KEYCODE_SEMICOLON, shifted = ":") + Key("'", KeyEvent.KEYCODE_APOSTROPHE, shifted = "\"") +
                Key("Enter", KeyEvent.KEYCODE_ENTER, 2f),
            listOf(Key("Shift", KeyEvent.KEYCODE_SHIFT_LEFT, 2f)) + letters("zxcvbnm") +
                Key(",", KeyEvent.KEYCODE_COMMA, shifted = "<") + Key(".", KeyEvent.KEYCODE_PERIOD, shifted = ">") +
                Key("/", KeyEvent.KEYCODE_SLASH, shifted = "?") + Key("▲", KeyEvent.KEYCODE_DPAD_UP, fn = Key("PgUp", KeyEvent.KEYCODE_PAGE_UP)) +
                Key("Fn", FN, 1.5f),
            listOf(Key("Ctrl", KeyEvent.KEYCODE_CTRL_LEFT, 1.5f), Key("Alt", KeyEvent.KEYCODE_ALT_LEFT, 1.5f), Key("", KeyEvent.KEYCODE_SPACE, 7f),
                Key("◀", KeyEvent.KEYCODE_DPAD_LEFT, 1.5f, fn = Key("Home", KeyEvent.KEYCODE_MOVE_HOME, 1.5f)),
                Key("▼", KeyEvent.KEYCODE_DPAD_DOWN, 1.5f, fn = Key("PgDn", KeyEvent.KEYCODE_PAGE_DOWN, 1.5f)),
                Key("▶", KeyEvent.KEYCODE_DPAD_RIGHT, 1.5f, fn = Key("End", KeyEvent.KEYCODE_MOVE_END, 1.5f))),
        )
    }
}
