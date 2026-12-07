package hiero.kirin.engine

import android.app.ActivityManager.RunningTaskInfo
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Choreographer
import android.view.SurfaceControl
import android.window.TaskOrganizer
import android.window.WindowContainerTransaction
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

fun log(s: String) = println("${SystemClock.elapsedRealtime()} $s")

/**
 * Places other apps' windows. While registered, this organizer replaces SystemUI's for every app on both
 * screens, so each task must be shown here or it stays invisible. Tasks outside the strip are simply shown
 * where the system wants them. Everything below runs on [handler]'s thread.
 */
class Engine(private val fullscreen: FullscreenApps, private val focusLock: FocusLock? = null) : TaskOrganizer() {
    private class Task(var info: RunningTaskInfo, val leash: SurfaceControl) {
        var x = 0f
        var y = 0f
        /** 0 while it changes screens, so the half-done steps are never seen. */
        var alpha = 1f
        /** Sent to the other screen until then (uptime); the system may still report the old one. */
        var movingUntil = 0L
    }

    private val thread = HandlerThread("engine").apply { start() }
    private val handler = Handler(thread.looper)
    private val known = LinkedHashMap<Int, Task>()

    /** One physical screen with its own strip of columns. */
    private class Screen(val display: Int, val width: Int, val height: Int, val strip: Strip) {
        var animation = 0
        /** What Kirin's home screen was last told: columns are in front of it. */
        var columns: Boolean? = null
    }
    private val top = Screen(TOP_SCREEN, 1920, 1080, Strip(1920, 1080, STATUS_BAR + GAP, GAP))
    // Half of the bottom screen is only about 300 dp, so columns start at full width there.
    private val bottom = Screen(BOTTOM_SCREEN, 1240, 1080, Strip(1240, 1080, STATUS_BAR + GAP, GAP, startFull = true))
    private val screens = listOf(top, bottom)
    /** The screen window mode acts on. */
    private var active = top
    /** App whose close has been asked for once. */
    private var closing: Int? = null

    /** The launcher was asked for and has not been given the controller yet. */
    private var openingLauncher = false

    var bar: Bar? = null

    private var gameInFront = false

    private var stopped = false
    private var managing = false
    private val ring = Ring()

    fun setBorder(color: Int) = post { ring.color = color; updateRing() }

    /** Window mode makes sense now: columns or the home screen are in front, not a game. */
    @Volatile var canManage = false
        private set

    fun start() = onThread {
        registerOrganizer().forEach { appeared(it.taskInfo, it.leash) }
        log("registered, ${known.size} tasks")
        try { Hidden.listen(moves, true) } catch (e: Throwable) { log("no news about screen changes: $e") }
        settleSoon()
    }

    // Framework callbacks, on binder threads.
    override fun onTaskAppeared(info: RunningTaskInfo, leash: SurfaceControl) = post { appeared(info, leash); tileNow(info.taskId); focusLauncher(info); settleSoon() }
    override fun onTaskInfoChanged(info: RunningTaskInfo) = post { changed(info); if (Hidden.mode(info) == PINNED) unpin(info.taskId); if (Hidden.visible(info)) tileNow(info.taskId); focusLauncher(info); settleSoon() }
    override fun onTaskVanished(info: RunningTaskInfo) = post { vanished(info.taskId) }
    // SystemUI normally hands over the splash screen. Answer at once or the app waits for a timeout.
    override fun copySplashScreenView(taskId: Int) = Hidden.splashCopyFinished(taskId)

    /** A task that only changes screens (opened again from the other screen's dock, say) isn't reported to the organizer. */
    private val moves = object : android.app.TaskStackListener() {
        override fun onTaskDisplayChanged(taskId: Int, newDisplayId: Int) = post { movedTo(taskId, newDisplayId) }
    }

    private fun movedTo(id: Int, display: Int) {
        val t = known[id] ?: return
        Hidden.setDisplay(t.info, display)
        settleSoon()
        val s = screenOf(id) ?: return
        if (s.display == display || t.alpha == 0f || SystemClock.uptimeMillis() <= t.movingUntil) return
        log("moved by the system ${describe(t.info)}")
        s.strip.remove(id)
        layout(s)
        tileNow(id)
    }

    private fun post(block: () -> Unit) {
        handler.post { if (!stopped) try { block() } catch (e: Throwable) { log("error: ${e.stackTraceToString()}") } }
    }

    private fun appeared(info: RunningTaskInfo, leash: SurfaceControl) {
        val t = Task(info, leash)
        if (known.isEmpty()) bar?.hideLost() // the tasks came back
        known[info.taskId] = t
        log("appeared ${describe(info)}")
        if (screenOf(info.taskId) == null) passThrough(t)
    }

    private fun changed(info: RunningTaskInfo) {
        val t = known[info.taskId] ?: return
        t.info = info
        if (screenOf(info.taskId) == null) passThrough(t)
    }

    private fun vanished(id: Int) {
        log("vanished $id")
        val now = SystemClock.uptimeMillis()
        if (now - lastVanished > BURST_MS) before = screens.map { it.strip.save() }
        lastVanished = now
        if (known.remove(id) != null && known.isEmpty()) takenAway()
        settleSoon()
        val s = screenOf(id) ?: return
        s.strip.remove(id)
        layout(s)
        if (managing && s === active) focusActive()
    }

    // SystemUI crashed or was restarted: the new one takes every task, the home screens included, which otherwise never all go.

    private var lastVanished = 0L
    /** The strips before the first of several tasks that vanished together. */
    private var before = emptyList<Strip.Saved>()
    private val recoveries = ArrayDeque<Long>()

    private fun takenAway() {
        log("all tasks taken away, taking them back soon")
        closeRecents()
        val saved = before
        handler.postDelayed({ if (!stopped) tryTakeBack(saved) }, RECOVER_MS)
    }

    /** Called when the user chooses to stop Kirin in the message about the lost windows. */
    var stopAll: () -> Unit = {}

    private fun tryTakeBack(saved: List<Strip.Saved>) {
        try { takeBack(saved) } catch (e: Throwable) { log("recovery: ${e.stackTraceToString()}") }
        if (known.isEmpty()) bar?.showLost({ post { bar?.hideLost(); recoveries.clear(); tryTakeBack(saved) } }, { stopAll() })
    }

    /** For testing the message: the next time the tasks are taken away counts as once too often. */
    fun useUpRecoveries() = post { repeat(MAX_RECOVERIES) { recoveries += SystemClock.uptimeMillis() } }

    private fun takeBack(saved: List<Strip.Saved>) {
        if (known.isNotEmpty()) return
        val now = SystemClock.uptimeMillis()
        recoveries.removeAll { now - it > 60_000 }
        // Something keeps taking them: don't fight over the windows.
        if (recoveries.size >= MAX_RECOVERIES) return log("taken away too often, giving up")
        recoveries += now
        unregisterOrganizer()
        val tasks = registerOrganizer()
        val ids = tasks.map { it.taskInfo.taskId }
        screens.forEachIndexed { i, s -> s.strip.restore(saved[i]) { it in ids } }
        tasks.forEach { appeared(it.taskInfo, it.leash) }
        log("recovered, ${known.size} tasks")
        screens.forEach { layout(it, raise = inFront(it)) }
        settleSoon()
    }

    private fun screenOf(id: Int) = screens.firstOrNull { id in it.strip }
    private fun screenFor(i: RunningTaskInfo) = screens.firstOrNull { it.display == Hidden.display(i) }

    /** Tiles an app as it opens, before it is seen fullscreen. */
    private fun tileNow(id: Int) {
        val t = known[id] ?: return
        val s = screenFor(t.info) ?: return
        // Apps can ask for Android's split screen ("New window" in Files): take them out, they come back as ordinary apps.
        if (Hidden.inSplit(t.info) && Hidden.visible(t.info)) {
            log("out of split ${describe(t.info)}")
            val wct = WindowContainerTransaction()
            wct.reparent(Hidden.token(t.info), null, true)
            return applyTransaction(wct)
        }
        if (screenOf(id) != null || t.alpha == 0f || !tileable(t.info)) return
        log("tiling ${describe(t.info)}")
        s.strip.add(id)
        t.x = s.strip.area(id).left.toFloat()
        layout(s, raise = true)
    }

    /**
     * A column went to picture-in-picture (a video app does when you press Home). Android keeps that above everything, and the
     * small window is SystemUI's work, which the engine replaces. So it becomes a column again, behind what is in front now;
     * if other columns are still in front, settle brings it back with them.
     */
    private fun unpin(id: Int) {
        val t = known[id] ?: return
        val s = screenOf(id) ?: return
        log("out of picture-in-picture ${describe(t.info)}")
        // Android lays out none of the app's windows until the switch to picture-in-picture is finished, so finish it first.
        applyTransaction(WindowContainerTransaction().also { Hidden.setActivityMode(it, Hidden.token(t.info), UNDEFINED) })
        val wct = WindowContainerTransaction()
        place(wct, t, s.strip.area(id))
        wct.reorder(Hidden.token(t.info), false)
        applyTransaction(wct)
        animate(s)
    }

    /** Shows a task the way the system laid it out (what SystemUI does for fullscreen apps). */
    private fun passThrough(t: Task) {
        val b = Hidden.bounds(t.info)
        t.x = b.left.toFloat(); t.y = b.top.toFloat()
        SurfaceControl.Transaction().setCrop(t.leash, null).setPosition(t.leash, t.x, t.y)
            .setAlpha(t.leash, t.alpha).setVisibility(t.leash, true).apply()
    }

    private val settle = Runnable { if (!stopped) try { settle() } catch (e: Throwable) { log("settle: ${e.stackTraceToString()}") } }

    /** Waits for the system to finish a change (Home, app launch) before reacting to it. */
    private fun settleSoon() {
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, SETTLE_MS)
    }

    private fun settle() {
        // Something else (Thor Screens, the AYN menu) moved a tiled app to the other screen: it joins that strip.
        for (s in screens) for (id in s.strip.tasks) {
            val t = known[id] ?: continue
            if (t.alpha == 0f || SystemClock.uptimeMillis() <= t.movingUntil || Hidden.display(t.info) == s.display) continue
            Hidden.actualDisplay(id)?.let { Hidden.setDisplay(t.info, it) }
            if (Hidden.display(t.info) != s.display) { s.strip.remove(id); layout(s) }
        }
        known.values.toList().forEach { if (Hidden.visible(it.info)) tileNow(it.info.taskId) }
        for (s in screens) {
            var changed = false
            val tiled = s.strip.tasks.mapNotNull { known[it] }
            tiled.firstOrNull { Hidden.focused(it.info) }?.let {
                if (it.info.taskId != s.strip.focusedTask) { s.strip.focusTask(it.info.taskId); changed = true }
            }
            // One column brought to the front (from the launcher, say) brings the whole strip with it.
            if (changed || (tiled.any { Hidden.visible(it.info) } && tiled.any { !Hidden.visible(it.info) })) layout(s, raise = true)
        }
        // A game on the bottom screen only counts while it has the controller; on top it always does.
        canManage = !otherAppInFront(top) && !(otherAppInFront(bottom) && Hidden.focusedDisplay() == BOTTOM_SCREEN) &&
            screens.any { visibleOn(it).isNotEmpty() }
        // Games keep the user's choice of screen for the controller; columns and the launcher need it to follow focus.
        focusLock?.set(free = launcherOpen(top) || !otherAppInFront(top))
        // The Home swipe isn't a button: it changes what is behind Recents.
        if (overview != null && !homeBehind && Hidden.homeFocused()) closeRecents()
        refreshRecents()
        updateRing()
    }

    private fun tileable(i: RunningTaskInfo) = screenFor(i) != null && Hidden.standardRoot(i) && Hidden.allowsWindows(i) &&
        Hidden.mode(i) in listOf(FULLSCREEN, MULTI_WINDOW) && !fullscreen.contains(pkg(i)) && !isLauncher(i)

    private fun isLauncher(i: RunningTaskInfo) = i.baseIntent.component?.className == Hidden.LAUNCHER

    private fun visibleOn(s: Screen) = known.values.filter { Hidden.display(it.info) == s.display && Hidden.visible(it.info) }
    private fun inFront(s: Screen) = s.strip.tasks.any { id -> known[id]?.let { Hidden.visible(it.info) } == true }
    /** Opening an app on the other screen doesn't move the controller there by itself. */
    private fun focusLauncher(i: RunningTaskInfo) {
        if (!openingLauncher || !isLauncher(i) || !Hidden.visible(i)) return
        openingLauncher = false
        Hidden.focus(i.taskId)
    }

    private fun launcherOpen(s: Screen) = visibleOn(s).any { isLauncher(it.info) }
    private fun otherAppInFront(s: Screen) = launcherOpen(s) || !inFront(s) && visibleOn(s).any { Hidden.standardRoot(it.info) }

    private fun place(wct: WindowContainerTransaction, t: Task, a: Area) {
        wct.setWindowingMode(Hidden.token(t.info), MULTI_WINDOW)
        wct.setBounds(Hidden.token(t.info), Rect(a.left, a.top, a.right, a.bottom))
    }

    private fun layout(s: Screen, raise: Boolean = false) {
        val strip = s.strip
        val wct = WindowContainerTransaction()
        for (id in strip.tasks) known[id]?.let { place(wct, it, strip.area(id)) }
        if (raise) (strip.tasks.filter { it != strip.focusedTask } + listOfNotNull(strip.focusedTask))
            .forEach { id -> known[id]?.let { wct.reorder(Hidden.token(it.info), true) } }
        // The launcher stays above the columns whatever moves below it.
        if (raise) visibleOn(s).filter { isLauncher(it.info) }.forEach { wct.reorder(Hidden.token(it.info), true) }
        applyTransaction(wct)
        animate(s)
        updateRing()
    }

    private fun animate(s: Screen) {
        val strip = s.strip
        val run = ++s.animation
        val from = strip.tasks.associateWith { known[it]?.x ?: 0f }
        val start = System.nanoTime()
        fun frame() {
            if (run != s.animation || stopped) return
            val p = ((System.nanoTime() - start) / 1e6f / GLIDE_MS).coerceIn(0f, 1f)
            val eased = 1 - (1 - p) * (1 - p) * (1 - p)
            val tx = SurfaceControl.Transaction()
            for (id in strip.tasks) {
                val t = known[id] ?: continue
                val a = strip.area(id)
                val x0 = from[id] ?: a.left.toFloat()
                t.x = x0 + (a.left - x0) * eased
                t.y = a.top.toFloat()
                tx.setCrop(t.leash, Rect(0, 0, a.right - a.left, a.bottom - a.top))
                    .setPosition(t.leash, t.x, t.y).setAlpha(t.leash, t.alpha).setVisibility(t.leash, true)
            }
            tx.apply()
            if (p < 1f) Choreographer.getInstance().postFrameCallback { frame() }
        }
        frame()
    }

    fun act(a: Action) = post {
        log("action $a on ${active.display}")
        val strip = active.strip
        if (a != Action.CLOSE) closing = null
        when (a) {
            Action.SEND_DOWN -> transfer(top, bottom)
            Action.BRING_UP -> transfer(bottom, top)
            Action.SCREEN -> { active = if (active === top) bottom else top; focusActive() }
            Action.LAUNCHER -> launcher(active)
            Action.KEYBOARD -> toggleKeyboard()
            Action.RECENTS -> if (overview != null) closeRecents() else openRecents(if (managing) active else focusedScreen())
            Action.GO_LEFT -> recents { it.move(-1, 0); null }
            Action.GO_RIGHT -> recents { it.move(1, 0); null }
            Action.GO_UP -> recents { it.move(0, -1); null }
            Action.GO_DOWN -> recents { it.move(0, 1); null }
            Action.GO_OPEN -> recents { it.press(SystemClock.uptimeMillis()) }
            Action.GO_CLOSE -> recents { it.close(SystemClock.uptimeMillis()) }
            Action.GO_SEND -> recents { it.send() }
            Action.GO_EXIT -> closeRecents()
            Action.STOP -> Unit // handled by Main, which must work even if this thread hangs
            else -> if (inFront(active)) when (a) {
                Action.FOCUS_LEFT -> if (strip.focusBy(-1)) focusChanged()
                Action.FOCUS_RIGHT -> if (strip.focusBy(1)) focusChanged()
                Action.MOVE_LEFT -> if (strip.moveBy(-1)) layout(active)
                Action.MOVE_RIGHT -> if (strip.moveBy(1)) layout(active)
                Action.WIDTH -> { strip.toggleWidth(); layout(active) }
                Action.CLOSE -> close()
                else -> Unit
            }
        }
        updateRing()
    }

    // Recents: the engine keeps its state and does what is chosen, the bar's thread draws it.

    private var overview: Overview? = null
    private var recentsOn = top
    /** Recents was opened over the home screen, or apps were closed or moved from it, so seeing the home screen behind it is normal. */
    private var homeBehind = false
    /** Read by the controller thread, which keeps the buttons from the apps meanwhile. */
    @Volatile var recentsOpen = false
        private set
    var recentsChanged: () -> Unit = {}

    val recentsTouch = object : RecentsTouch {
        override fun press(row: Int, col: Int) = post { recents { it.press(SystemClock.uptimeMillis(), row, col) } }
        override fun close(id: Int) = post { recents { Choice.Close(listOf(id)) } }
        override fun exit() = post { closeRecents() }
    }

    /** From the bar. */
    fun openRecents(display: Int) = post { if (overview != null) closeRecents() else screens.find { it.display == display }?.let(::openRecents) }

    private fun focusedScreen() = screens.find { it.display == Hidden.focusedDisplay() } ?: top

    /** The apps that aren't columns: games and others that stay fullscreen. */
    private fun others(s: Screen) = known.values.filter { Hidden.display(it.info) == s.display && Hidden.standardRoot(it.info) && !isLauncher(it.info) &&
        it.info.taskId !in s.strip && pkg(it.info).isNotEmpty() }

    private fun cards() = screens.map { s ->
        (s.strip.tasks.mapNotNull { known[it] } + others(s)).map { t ->
            val id = t.info.taskId
            val aspect = if (id in s.strip) s.strip.area(id).let { (it.right - it.left) / (it.bottom - it.top).toFloat() } else s.width / s.height.toFloat()
            Card(id, pkg(t.info), aspect, Hidden.visible(t.info))
        }
    }

    private fun openRecents(s: Screen) {
        if (keyboard && s === bottom) toggleKeyboard()
        recentsOn = s
        homeBehind = Hidden.homeFocused()
        val current = if (inFront(s)) s.strip.focusedTask else others(s).find { Hidden.visible(it.info) }?.info?.taskId
        overview = Overview(cards(), current ?: s.strip.focusedTask, screens.indexOf(s))
        recentsOpen = true
        showRecents()
        recentsChanged()
        updateRing()
    }

    private fun closeRecents() {
        if (overview == null) return
        overview = null
        recentsOpen = false
        bar?.setRecents(null)
        recentsChanged()
        updateRing()
    }

    private fun showRecents() = overview?.let { o -> bar?.setRecents(RecentsState(recentsOn.display, o.rows, o.row, o.col, o.armed(SystemClock.uptimeMillis()))) ?: closeRecents() }

    private fun recents(choose: (Overview) -> Choice?) {
        when (val c = choose(overview ?: return)) {
            null -> showRecents()
            is Choice.Open -> { closeRecents(); bringUp(c.id) }
            is Choice.Close -> { homeBehind = true; log("closing ${c.ids}"); c.ids.forEach { Hidden.remove(it) } } // updated when they are gone
            is Choice.Send -> { homeBehind = true; send(c.id); refreshRecents() }
        }
    }

    private fun refreshRecents() {
        val o = overview ?: return
        val was = o.rows
        o.update(cards())
        if (o.empty && was.any { it.isNotEmpty() }) return closeRecents()
        if (was != o.rows) showRecents()
    }

    private fun bringUp(id: Int) {
        val t = known[id] ?: return
        if (screenOf(id) != null) return showColumn(id)
        active = screenFor(t.info) ?: active
        applyTransaction(WindowContainerTransaction().also { it.reorder(Hidden.token(t.info), true) })
        Hidden.focus(id)
    }

    /** To the other screen, as a column or fullscreen as it is. */
    private fun send(id: Int) {
        val t = known[id] ?: return
        val from = screenOf(id)
        if (from != null) return transfer(t, from, if (from === top) bottom else top)
        val to = if (Hidden.display(t.info) == TOP_SCREEN) bottom else top
        Hidden.moveToDisplay(id, to.display)
        Hidden.setDisplay(t.info, to.display)
        settleSoon()
    }

    private fun launcher(s: Screen) {
        openingLauncher = true
        focusLock?.set(free = true)
        Hidden.openLauncher(s.display)
    }

    /** Keyboard and touchpad over the bottom screen. They control the top one, so that gets the controller too. */
    private var keyboard = false

    private fun toggleKeyboard() {
        keyboard = !keyboard
        bar?.setKeyboard(keyboard)
        if (keyboard) { active = top; focusActive() }
        updateRing()
    }

    /** From the bar or the keyboard itself (which can also close after an error). */
    fun keyboard(on: Boolean?) = post { if (on != keyboard) toggleKeyboard() }

    /** From the bar: the launcher on that screen. */
    fun openLauncher(display: Int) = post { screens.find { it.display == display }?.let(::launcher) }

    /** From the bar: go to a column, also when the home screen covers them. */
    fun showColumn(id: Int) = post {
        val s = screenOf(id) ?: return@post
        active = s
        closing = null
        s.strip.focusTask(id)
        layout(s, raise = true)
        Hidden.focus(id)
    }

    private fun focusChanged() {
        layout(active)
        focusActive()
    }

    /** Gives the keys to the focused column of the active screen. */
    private fun focusActive() {
        if (inFront(active)) active.strip.focusedTask?.let { Hidden.focus(it) }
        updateRing()
    }

    /** First press marks the app (red border), a second one soon after closes it. */
    private fun close() {
        val id = active.strip.focusedTask ?: return
        if (closing == id) {
            closing = null
            log("closing $id")
            return Hidden.remove(id)
        }
        closing = id
        handler.removeCallbacks(forgetClose)
        handler.postDelayed(forgetClose, CLOSE_MS)
    }

    private val forgetClose = Runnable { closing = null; if (!stopped) updateRing() }

    /** Moves the focused column of one screen to the other. */
    private fun transfer(from: Screen, to: Screen) {
        if (inFront(from)) from.strip.focusedTask?.let { known[it] }?.let { transfer(it, from, to) }
    }

    private fun transfer(t: Task, from: Screen, to: Screen) {
        val id = t.info.taskId
        if (t.alpha == 0f) return // still arriving
        hide(t)
        t.movingUntil = SystemClock.uptimeMillis() + MOVE_MS
        handler.postDelayed({ settleSoon() }, MOVE_MS)
        from.strip.remove(id)
        to.strip.add(id)
        val area = to.strip.area(id)
        t.x = area.left.toFloat()
        // Window shape first: a fullscreen app arriving would black out the other columns.
        val wct = WindowContainerTransaction()
        place(wct, t, area)
        applyTransaction(wct)
        Hidden.moveToDisplay(id, to.display)
        Hidden.setDisplay(t.info, to.display)
        layout(from)
        layout(to, raise = true)
        if (from.strip.tasks.isEmpty()) active = to
        (if (active === to) id else active.strip.focusedTask)?.let { Hidden.focus(it) }
        revealSoon(t)
    }

    private fun hide(t: Task) {
        t.alpha = 0f
        SurfaceControl.Transaction().setAlpha(t.leash, 0f).apply()
    }

    /** Gives the app time to redraw at its new size, then shows it. */
    private fun revealSoon(t: Task) {
        handler.postDelayed({
            t.alpha = 1f
            if (!stopped && known[t.info.taskId] === t) SurfaceControl.Transaction().setAlpha(t.leash, 1f).apply()
        }, REVEAL_MS)
    }

    fun setManaging(on: Boolean) = post {
        managing = on
        closing = null
        if (on) {
            active = if (Hidden.focusedDisplay() == BOTTOM_SCREEN) bottom else top
            if (!inFront(active)) active = screens.firstOrNull { inFront(it) } ?: top
        }
        updateRing()
    }

    /** The border that shows window mode is on: around the focused column, or the screen if it has none. */
    private fun updateRing() {
        // A game on top can fill the bottom screen with its own second picture, which isn't an app window.
        val game = otherAppInFront(top) && !launcherOpen(top)
        if (game != gameInFront) { gameInFront = game; bar?.setGame(game) }
        for (s in screens) if (s.columns != inFront(s)) { s.columns = inFront(s); Hidden.tellHome(s.display, inFront(s)) }
        bar?.update(screens.map { s ->
            BarState(s.display, (s === bottom && keyboard) || (s === recentsOn && overview != null) || !game && (launcherOpen(s) || !otherAppInFront(s)),
                s.strip.tasks.mapNotNull { id -> known[id]?.let { id to pkg(it.info) } },
                s.strip.focusedTask.takeIf { inFront(s) }, managing && s === active)
        })
        if (!managing) return ring.hide()
        val id = active.strip.focusedTask
        val t = known[id]
        if (id != null && t != null && inFront(active)) {
            val a = active.strip.area(id)
            ring.show(t.leash, a.right - a.left, a.bottom - a.top, warn = closing == id)
        } else {
            visibleOn(active).firstOrNull()?.let { ring.show(it.leash, active.width, active.height, warn = false) }
        }
    }

    private fun toFullscreen(tasks: List<Task>) {
        val wct = WindowContainerTransaction()
        tasks.forEach { wct.setWindowingMode(Hidden.token(it.info), UNDEFINED).setBounds(Hidden.token(it.info), Rect()) }
        applyTransaction(wct)
        val tx = SurfaceControl.Transaction()
        tasks.forEach {
            it.x = 0f; it.y = 0f
            tx.setCrop(it.leash, null).setPosition(it.leash, 0f, 0f).setAlpha(it.leash, it.alpha).setVisibility(it.leash, true)
        }
        tx.apply()
    }

    /** Makes every app fullscreen again, then gives control back to SystemUI. */
    fun stop() = onThread {
        stopped = true
        try {
            ring.hide()
            closeRecents()
            known.values.forEach { it.alpha = 1f }
            toFullscreen(known.values.filter { Hidden.standardRoot(it.info) && Hidden.mode(it.info) == MULTI_WINDOW || screenOf(it.info.taskId) != null })
        } finally {
            unregisterOrganizer()
            try { Hidden.listen(moves, false) } catch (e: Throwable) { log("listener: $e") }
        }
        log("released")
        // Without the tasks nothing could be made fullscreen. Failing here makes kirind.sh run "restore", which takes them first.
        check(known.isNotEmpty()) { "the tasks were taken away" }
    }

    fun state(): String {
        var s = ""
        onThread {
            s = screens.joinToString("") { "strip=${it.strip.tasks} display=${it.display} focus=${it.strip.focusedTask} scroll=${it.strip.scroll}\n" } +
                "active=${active.display} managing=$managing canManage=$canManage\n" +
                known.values.joinToString("\n") { describe(it.info) + " drawn=${it.x.toInt()},${it.y.toInt()}" }
        }
        return s
    }

    private fun onThread(block: () -> Unit) {
        val done = CountDownLatch(1)
        var error: Throwable? = null
        handler.post { try { block() } catch (e: Throwable) { error = e } finally { done.countDown() } }
        check(done.await(3, TimeUnit.SECONDS)) { "engine thread is stuck" }
        error?.let { throw it }
    }

    private fun pkg(i: RunningTaskInfo) = (i.baseActivity ?: i.baseIntent.component)?.packageName ?: ""
    private fun describe(i: RunningTaskInfo) = "${i.taskId} ${pkg(i)} display=${Hidden.display(i)} mode=${Hidden.mode(i)} " +
        "visible=${Hidden.visible(i)} focused=${Hidden.focused(i)} bounds=${Hidden.bounds(i).toShortString()}"

    companion object {
        const val TOP_SCREEN = 0
        const val BOTTOM_SCREEN = 4
        const val UNDEFINED = 0
        const val FULLSCREEN = 1
        const val PINNED = 2
        const val MULTI_WINDOW = 6
        const val STATUS_BAR = 48
        const val GAP = 8
        const val GLIDE_MS = 250f
        const val SETTLE_MS = 250L
        const val BURST_MS = 1000L
        const val RECOVER_MS = 2500L
        const val MAX_RECOVERIES = 5
        const val REVEAL_MS = 200L
        const val MOVE_MS = 1500L
        const val CLOSE_MS = 2000L
    }
}
