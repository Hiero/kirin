package hiero.kirin

import android.content.Context
import android.util.Log
import hiero.kirin.engine.ButtonOptions
import hiero.kirin.engine.ButtonOptions.Press
import hiero.kirin.engine.Colors
import java.io.File

/** Starts, stops and checks the engine, which runs outside the app as root. Everything blocks: call from a worker thread. */
object EngineControl {
    private const val DIR = "/data/local/tmp/kirin"
    private fun main(ctx: Context) = "CLASSPATH=${Root.quote(ctx.packageCodePath)} app_process / hiero.kirin.engine.Main"

    fun start(ctx: Context) {
        val script = File(ctx.cacheDir, "kirind.sh")
        ctx.assets.open("kirind.sh").use { i -> script.outputStream().use { i.copyTo(it) } }
        Root.runOk(ctx, "mkdir -p $DIR && cp ${Root.quote(script.path)} $DIR/kirind.sh && chmod 755 $DIR/kirind.sh", "Install")
        if (lineHidden(ctx) && !pillHidden(ctx)) try { // Android forgets the overlay when it restarts
            applyPill(ctx, true)
            // SystemUI takes all windows when it comes up, so the engine starts after it.
            for (i in 1..20) { Thread.sleep(500); if (Root.run(ctx, "pidof com.android.systemui || echo none") != "none") break }
            Thread.sleep(3000)
        } catch (e: Exception) { Log.w("Kirin", "gesture line", e) }
        Root.run(ctx, "setsid sh $DIR/kirind.sh ${Root.quote(ctx.packageCodePath)} </dev/null >/dev/null 2>&1 & echo started")
        Thread.sleep(1500)
    }

    fun stop(ctx: Context) {
        Root.capture(ctx, "${main(ctx)} cmd stop")
        Thread.sleep(1000)
    }

    /** The engine answers. Starts a process, so not for frequent use. */
    fun answers(ctx: Context) = Root.capture(ctx, "${main(ctx)} cmd state").startsWith("strip=")

    /** The engine's process exists: cheap. */
    fun running(ctx: Context) = Root.run(ctx, "pgrep -f '[e]ngine.Main run' >/dev/null && echo yes || echo no") == "yes"

    private const val PILL = "com.android.shell:KirinNoPill"

    private fun linePrefs(ctx: Context) = ctx.getSharedPreferences("line", Context.MODE_PRIVATE)

    /** The user wants the line for the Home swipe hidden. After a reboot it is back until Kirin starts. */
    fun lineHidden(ctx: Context) = linePrefs(ctx).getBoolean("hidden", false)

    /** The line is hidden now: an overlay for SystemUI makes it 0 thick. The swipes don't depend on it. */
    private fun pillHidden(ctx: Context) = Root.capture(ctx, "cmd overlay list --user 0 com.android.systemui").lines().any { PILL in it && it.startsWith("[x]") }

    /** Belongs to Android, not to the engine: it stays when Kirin stops. */
    fun hidePill(ctx: Context, on: Boolean) {
        if (pillHidden(ctx) != on) applyPill(ctx, on)
        linePrefs(ctx).edit().putBoolean("hidden", on).apply()
    }

    private fun applyPill(ctx: Context, on: Boolean) {
        if (on) Root.runOk(ctx, "cmd overlay fabricate --target com.android.systemui --name ${PILL.substringAfter(':')} com.android.systemui:dimen/navigation_handle_radius 0x05 0x0", "Overlay")
        Root.runOk(ctx, "cmd overlay ${if (on) "enable" else "disable"} --user 0 $PILL", "Overlay")
        check(pillHidden(ctx) == on) { "Android did not accept the change" }
        // SystemUI reads the size only when it builds the strip. A font scale change rebuilds it too, but crashes the stock launcher.
        // The engine notices the new SystemUI and recovers by itself.
        Root.run(ctx, "kill $(pidof com.android.systemui)")
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("buttons", Context.MODE_PRIVATE)
    fun options(ctx: Context) = ButtonOptions.parse(prefs(ctx).getString("options", null))

    /** Saves the choices and gives them to the engine, also if it is running. */
    @Synchronized
    fun changeOptions(ctx: Context, change: (ButtonOptions) -> ButtonOptions) {
        val o = change(options(ctx))
        val text = "select=${o.select.name.lowercase()}\nback=${o.back.name.lowercase()}"
        Root.runOk(ctx, "mkdir -p $DIR && printf '${text.replace("\n", "\\n")}\\n' > $DIR/buttons.conf && chmod 644 $DIR/buttons.conf", "Saving")
        setBackService(ctx, o.back == Press.DOUBLE)
        prefs(ctx).edit().putString("options", text).apply()
        Root.capture(ctx, "${main(ctx)} cmd options")
    }

    fun colors(ctx: Context) = Colors.parse(ctx.getSharedPreferences("colors", Context.MODE_PRIVATE).getString("colors", null))

    /** Saves the colors and shows them at once if the engine runs. */
    @Synchronized
    fun setColors(ctx: Context, c: Colors) {
        ctx.getSharedPreferences("colors", Context.MODE_PRIVATE).edit().putString("colors", c.format()).apply()
        Root.runOk(ctx, "mkdir -p $DIR && echo ${Root.quote(c.format())} > $DIR/colors.conf && chmod 644 $DIR/colors.conf", "Saving")
        Root.capture(ctx, "${main(ctx)} cmd colors")
    }

    /** Adds BackService to the accessibility services the user has on, or takes only that one out. */
    private fun setBackService(ctx: Context, on: Boolean) {
        val name = "${ctx.packageName}/.BackService"
        val full = "${ctx.packageName}/${ctx.packageName}.BackService"
        val now = Root.run(ctx, "settings get secure enabled_accessibility_services").takeIf { it != "null" }.orEmpty().split(":").filter { it.isNotEmpty() }
        val new = (now - name - full) + (if (on) listOf(name) else emptyList())
        if (new == now) return
        Root.runOk(ctx, if (new.isEmpty()) "settings delete secure enabled_accessibility_services"
            else "settings put secure enabled_accessibility_services ${Root.quote(new.joinToString(":"))}", "Accessibility setting")
        if (on) Root.runOk(ctx, "settings put secure accessibility_enabled 1", "Accessibility setting")
    }
}
