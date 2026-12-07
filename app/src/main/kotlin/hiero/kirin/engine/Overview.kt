package hiero.kirin.engine

/** One open app in Recents. [aspect] is its window's width / height, [visible] means its preview must be taken fresh. */
data class Card(val id: Int, val pkg: String, val aspect: Float, val visible: Boolean)

sealed interface Choice {
    data class Open(val id: Int) : Choice
    data class Close(val ids: List<Int>) : Choice
    data class Send(val id: Int) : Choice
}

/**
 * Cursor of the Recents view, without any drawing: a row of apps for each screen, then a row of buttons. Closing needs the
 * same press twice within [CONFIRM] ms, so it can't happen by accident.
 */
class Overview(rows: List<List<Card>>, selected: Int?, screen: Int) {
    var rows = rows
        private set
    var row = screen
        private set
    var col = 0
        private set
    private var armed: Any? = null
    private var armedAt = 0L

    init {
        rows.forEachIndexed { r, cards -> cards.indexOfFirst { it.id == selected }.let { if (it >= 0) { row = r; col = it } } }
        fix()
    }

    val card get() = rows.getOrNull(row)?.getOrNull(col)
    val empty get() = rows.all { it.isEmpty() }
    private val widths get() = rows.map { it.size } + BUTTONS.size

    /** What the next press of the same button would close: a task id, a button index + [BUTTON], or null. */
    fun armed(now: Long): Any? = armed.takeIf { now - armedAt <= CONFIRM }

    fun move(dx: Int, dy: Int) {
        armed = null
        col = (col + dx).coerceIn(0, maxOf(0, widths[row] - 1))
        var r = row + dy
        while (r in widths.indices && widths[r] == 0) r += dy
        if (dy != 0 && r in widths.indices) { row = r; col = col.coerceAtMost(widths[r] - 1) }
    }

    /** Apps were closed, opened or moved: the cursor follows its app, or stays in its place if that is gone. */
    fun update(new: List<List<Card>>) {
        val id = card?.id
        rows = new
        new.forEachIndexed { r, cards -> cards.indexOfFirst { it.id == id }.let { if (id != null && it >= 0) { row = r; col = it } } }
        fix()
    }

    private fun fix() {
        if (widths[row] == 0) row = rows.indexOfFirst { it.isNotEmpty() }.takeIf { it >= 0 } ?: BUTTON_ROW
        col = col.coerceIn(0, widths[row] - 1)
    }

    /** A, or a tap on what is at [r], [c]. */
    fun press(now: Long, r: Int = row, c: Int = col): Choice? {
        if (r !in widths.indices || c !in 0 until widths[r]) return null
        row = r; col = c
        if (r != BUTTON_ROW) return card?.let { Choice.Open(it.id) }
        val ids = (if (c < rows.size) rows[c] else rows.flatten()).map { it.id }
        return if (ids.isEmpty()) null else confirm(BUTTON + c, now) { Choice.Close(ids) }
    }

    fun close(now: Long): Choice? = card?.let { confirm(it.id, now) { Choice.Close(listOf(it.id)) } }
    fun send(): Choice? { armed = null; return card?.let { Choice.Send(it.id) } }

    private fun confirm(what: Any, now: Long, then: () -> Choice): Choice? {
        if (armed(now) == what) { armed = null; return then() }
        armed = what; armedAt = now
        return null
    }

    companion object {
        val BUTTONS = listOf("Close all on top", "Close all on the bottom", "Close everything")
        const val BUTTON_ROW = 2
        /** Keeps buttons apart from task ids. */
        const val BUTTON = -100
        const val CONFIRM = 2000L
    }
}
