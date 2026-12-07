package hiero.kirin.engine

/** What each bar shows, left to right. A name that isn't built in (see Bar) is a plugin: a script whose first line is shown. */
class BarConfig(text: String?) {
    private val rows = HashMap(DEFAULT).apply {
        text?.lines()?.map { it.substringBefore('#') }?.filter { '=' in it }
            ?.forEach { put(it.substringBefore('=').trim(), it.substringAfter('=').trim().split(Regex("\\s+")).filter(String::isNotEmpty)) }
    }

    /** [screen] is top or bottom, [place] is left, center or right. */
    fun items(screen: String, place: String) = rows["$screen.$place"] ?: emptyList()
    val plugins get() = rows.values.flatten().toSet() - BUILT_IN

    companion object {
        val BUILT_IN = setOf("launcher", "columns", "clock", "wifi", "battery", "keyboard", "recents")
        private val DEFAULT = mapOf(
            "top.left" to listOf("launcher", "recents", "columns"), "top.center" to listOf("clock"),
            "top.right" to listOf("notifications", "cpu", "memory", "wifi", "battery"),
            "bottom.left" to listOf("launcher", "recents", "columns"), "bottom.right" to listOf("keyboard", "clock"),
        )
    }
}

/** A plugin script. "# every: 10" in it sets the seconds between runs. */
class Plugin(val name: String, val script: String) {
    val seconds = Regex("^#\\s*every:\\s*(\\d+)", RegexOption.MULTILINE).find(script)?.groupValues?.get(1)?.toIntOrNull()?.coerceAtLeast(2) ?: 30
}
