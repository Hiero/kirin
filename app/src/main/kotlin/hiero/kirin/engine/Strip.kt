package hiero.kirin.engine

/** Screen area of a column, in pixels. */
data class Area(val left: Int, val top: Int, val right: Int, val bottom: Int)

/**
 * niri-style strip of columns, one app each, on one screen. Pure layout: no Android types.
 * The view scrolls only as far as needed to show the focused column completely.
 */
class Strip(private val width: Int, private val height: Int, private val top: Int, private val gap: Int, private val startFull: Boolean = false) {
    private class Column(val task: Int, var full: Boolean)

    private val columns = mutableListOf<Column>()
    var focus = -1
        private set
    var scroll = 0
        private set

    val tasks get() = columns.map { it.task }
    val focusedTask get() = columns.getOrNull(focus)?.task

    operator fun contains(task: Int) = columns.any { it.task == task }

    /** The columns as they are now, to [restore] them later. */
    class Saved internal constructor(internal val columns: List<Pair<Int, Boolean>>, internal val focused: Int?)
    fun save() = Saved(columns.map { it.task to it.full }, focusedTask)

    /** Puts the saved columns back, without the apps that are gone. */
    fun restore(saved: Saved, alive: (Int) -> Boolean) {
        columns.clear()
        saved.columns.filter { alive(it.first) }.forEach { (task, full) -> columns += Column(task, full) }
        focus = columns.indexOfFirst { it.task == saved.focused }.let { if (it < 0 && columns.isNotEmpty()) 0 else it }
        scroll = 0
        reveal()
    }

    /** Adds [task] right of the focused column and focuses it. */
    fun add(task: Int) {
        if (task in this) return focusTask(task)
        columns.add(focus + 1, Column(task, startFull))
        focus++
        reveal()
    }

    fun remove(task: Int) {
        val i = columns.indexOfFirst { it.task == task }
        if (i < 0) return
        columns.removeAt(i)
        if (i < focus || focus > columns.lastIndex) focus--
        if (focus < 0 && columns.isNotEmpty()) focus = 0
        reveal()
    }

    fun focusTask(task: Int) {
        val i = columns.indexOfFirst { it.task == task }
        if (i >= 0) focus = i
        reveal()
    }

    fun focusBy(step: Int): Boolean {
        val to = focus + step
        if (to !in columns.indices) return false
        focus = to
        reveal()
        return true
    }

    fun moveBy(step: Int): Boolean {
        val to = focus + step
        if (focus !in columns.indices || to !in columns.indices) return false
        columns.add(to, columns.removeAt(focus))
        focus = to
        reveal()
        return true
    }

    /** Switches the focused column between half and full width. */
    fun toggleWidth() {
        columns.getOrNull(focus)?.let { it.full = !it.full }
        reveal()
    }

    /** Where [task] sits on screen once the strip is at rest. */
    fun area(task: Int): Area {
        val i = columns.indexOfFirst { it.task == task }
        val left = left(i) - scroll
        return Area(left, top, left + widthOf(columns[i]), height - gap)
    }

    private fun widthOf(c: Column) = if (c.full) width - 2 * gap else (width - 3 * gap) / 2
    private fun left(i: Int) = gap + columns.take(i).sumOf { widthOf(it) + gap }

    private fun reveal() {
        if (focus !in columns.indices) { scroll = 0; return }
        val l = left(focus) - gap
        val r = left(focus) + widthOf(columns[focus]) + gap
        if (l < scroll) scroll = l
        if (r > scroll + width) scroll = r - width
        // No empty space on the right when columns on the left could fill it.
        scroll = scroll.coerceIn(0, maxOf(0, left(columns.size) - width))
    }
}
