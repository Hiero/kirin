package hiero.kirin.engine

import android.app.ActivityManager.RunningTaskInfo
import android.app.TaskInfo
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.window.WindowContainerToken

/** Hidden framework fields and calls (Android 13). Only works in the engine's app_process, not in the app. */
object Hidden {
    private fun field(name: String) = TaskInfo::class.java.getField(name)
    private val displayId = field("displayId")
    private val isVisible = field("isVisible")
    private val isFocused = field("isFocused")
    private val parentTaskId = field("parentTaskId")
    private val supportsMultiWindow = field("supportsMultiWindow")
    private val token = field("token")
    private val configuration = field("configuration")
    private val winConfig = Configuration::class.java.getField("windowConfiguration")
    private val getBounds = winConfig.type.getMethod("getBounds")
    private val getMode = winConfig.type.getMethod("getWindowingMode")
    private val getType = winConfig.type.getMethod("getActivityType")

    private val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)!!
    private val iatm = Class.forName("android.app.IActivityTaskManager")
    private val pm by lazy { Class.forName("android.app.ActivityThread").getMethod("getPackageManager").invoke(null)!! }

    private fun config(i: RunningTaskInfo) = winConfig.get(configuration.get(i))!!
    fun display(i: RunningTaskInfo) = displayId.getInt(i)
    fun visible(i: RunningTaskInfo) = isVisible.getBoolean(i)
    fun focused(i: RunningTaskInfo) = isFocused.getBoolean(i)
    fun token(i: RunningTaskInfo) = token.get(i) as WindowContainerToken
    fun bounds(i: RunningTaskInfo) = getBounds.invoke(config(i)) as Rect
    fun mode(i: RunningTaskInfo) = getMode.invoke(config(i)) as Int

    /** An ordinary app's own task: not home, recents or half of a split. */
    fun standardRoot(i: RunningTaskInfo) = parentTaskId.getInt(i) == -1 && getType.invoke(config(i)) == 1

    /** False for apps that refuse to be resized: the system keeps them fullscreen whatever it is asked. */
    fun allowsWindows(i: RunningTaskInfo) = supportsMultiWindow.getBoolean(i)

    /** An app inside Android's own split screen. */
    fun inSplit(i: RunningTaskInfo) = parentTaskId.getInt(i) != -1 && getType.invoke(config(i)) == 1

    /** Windowing mode of the activities inside a task, which can differ from the task's own. */
    fun setActivityMode(wct: android.window.WindowContainerTransaction, token: android.window.WindowContainerToken, mode: Int) {
        wct.javaClass.getMethod("setActivityWindowingMode", android.window.WindowContainerToken::class.java, Int::class.java).invoke(wct, token, mode)
    }

    fun focus(task: Int) { iatm.getMethod("setFocusedTask", Int::class.java).invoke(atm, task) }
    /** Closes an app the way swiping it out of Recents does. */
    fun remove(task: Int) { iatm.getMethod("removeTask", Int::class.java).invoke(atm, task) }

    const val LAUNCHER = "hiero.kirin.LauncherActivity"

    /**
     * Opens Kirin's app launcher on a screen: new task, no animation, and no "user is leaving" for the app in front, which
     * would make video apps go to picture-in-picture.
     */
    fun openLauncher(display: Int) {
        ProcessBuilder("cmd", "activity", "start-activity", "--display", "$display", "-f", "0x10050000", "-n", "hiero.kirin/$LAUNCHER")
            .redirectErrorStream(true).redirectOutput(java.io.File("/dev/null")).start()
    }

    private val news = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "home news").apply { isDaemon = true } }

    /** Tells Kirin's home screen whether columns cover it on a screen (HomeState). One at a time, so the last one arrives last. */
    fun tellHome(display: Int, columns: Boolean) = news.execute {
        ProcessBuilder("cmd", "activity", "broadcast", "-f", "0x10000000", "-n", "hiero.kirin/.HomeState", "--ei", "display", "$display", "--ez", "columns", "$columns")
            .redirectErrorStream(true).redirectOutput(java.io.File("/dev/null")).start().waitFor()
    }

    /** Apps inherit the fonts from zygote; a process started by app_process has none until it loads them. */
    fun loadFonts() { android.graphics.Typeface::class.java.getDeclaredMethod("loadPreinstalledSystemFontMap").apply { isAccessible = true }.invoke(null) }

    /**
     * AYN's framework makes every window listen to a setting, which the system refuses to a process that isn't an app.
     * Listening to settings is made to do nothing in this process.
     */
    fun ignoreSettingObservers() {
        val resolver = android.content.ContentResolver::class.java
        val real = resolver.getMethod("getContentService").invoke(null)!!
        val type = Class.forName("android.content.IContentService")
        val proxy = java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, args ->
            if (m.name == "registerContentObserver" || m.name == "unregisterContentObserver") null
            else try { m.invoke(real, *(args ?: emptyArray())) } catch (e: java.lang.reflect.InvocationTargetException) { throw e.targetException }
        }
        resolver.getDeclaredField("sContentService").apply { isAccessible = true }.set(null, proxy)
    }

    /** A context for a process that isn't an app. Call it on the thread that owns the main looper. */
    fun systemContext(): android.content.Context {
        val thread = Class.forName("android.app.ActivityThread")
        return thread.getMethod("getSystemContext").invoke(thread.getMethod("systemMain").invoke(null)) as android.content.Context
    }

    /** Screen that gets the keys right now. */
    fun focusedDisplay(): Int = iatm.getMethod("getFocusedRootTaskInfo").invoke(atm)?.let { displayId.getInt(it) } ?: 0

    fun moveToDisplay(task: Int, display: Int) {
        iatm.getMethod("moveRootTaskToDisplay", Int::class.java, Int::class.java).invoke(atm, task, display)
    }

    /** The system doesn't always report a screen change, so after a move the known info is corrected by hand. */
    fun setDisplay(i: RunningTaskInfo, display: Int) = displayId.setInt(i, display)

    /** Where a task really is now, or null if it is gone. */
    fun actualDisplay(task: Int): Int? = (iatm.getMethod("getAllRootTaskInfos").invoke(atm) as List<*>)
        .map { it as TaskInfo }.find { it.taskId == task }?.let { displayId.getInt(it) }

    /** The system's news about tasks that a TaskOrganizer doesn't get. */
    fun listen(l: android.app.TaskStackListener, on: Boolean) {
        iatm.getMethod(if (on) "registerTaskStackListener" else "unregisterTaskStackListener", Class.forName("android.app.ITaskStackListener")).invoke(atm, l)
    }

    private val snapshot by lazy { Class.forName("android.window.TaskSnapshot") }

    /** Picture of an app's window, [height] pixels high. Apps that forbid screenshots give an empty one; null if there is none. */
    fun preview(task: Int, fresh: Boolean, height: Int): android.graphics.Bitmap? {
        val s = (if (fresh) iatm.getMethod("takeTaskSnapshot", Int::class.java).invoke(atm, task) else null)
            ?: iatm.methods.first { it.name == "getTaskSnapshot" && it.parameterCount == 3 }.invoke(atm, task, false, false) ?: return null
        val buffer = snapshot.getMethod("getHardwareBuffer").invoke(s) as android.hardware.HardwareBuffer? ?: return null
        val full = buffer.use { b -> android.graphics.Bitmap.wrapHardwareBuffer(b, snapshot.getMethod("getColorSpace").invoke(s) as android.graphics.ColorSpace?)?.let { w ->
            w.copy(android.graphics.Bitmap.Config.ARGB_8888, false).also { w.recycle() }
        } } ?: return null
        return android.graphics.Bitmap.createScaledBitmap(full, maxOf(1, full.width * height / full.height), height, true)
    }

    /** The home screen is what has the focus. */
    fun homeFocused(): Boolean = (iatm.getMethod("getFocusedRootTaskInfo").invoke(atm) as TaskInfo?)?.let { getType.invoke(winConfig.get(configuration.get(it))) == 2 } ?: false

    fun splashCopyFinished(task: Int) {
        try {
            iatm.methods.first { it.name == "onSplashScreenViewCopyFinished" }.invoke(atm, task, null)
        } catch (e: Exception) {
            log("splash copy: $e")
        }
    }

    /** True if the app calls itself a game. */
    fun isGame(pkg: String): Boolean = try {
        val info = Class.forName("android.content.pm.IPackageManager")
            .getMethod("getApplicationInfo", String::class.java, Long::class.java, Int::class.java)
            .invoke(pm, pkg, 0L, 0) as ApplicationInfo?
        @Suppress("DEPRECATION")
        info != null && (info.category == ApplicationInfo.CATEGORY_GAME || info.flags and ApplicationInfo.FLAG_IS_GAME != 0)
    } catch (e: Exception) {
        log("isGame $pkg: $e")
        false
    }

    /** EVIOCGRAB: only this file gets the device's events until it is closed. */
    fun grabInput(fd: java.io.FileDescriptor) {
        android.system.Os::class.java.getMethod("ioctlInt", java.io.FileDescriptor::class.java, Int::class.java).invoke(null, fd, 0x40044590)
    }

    private val input by lazy { Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)!! }
    private val inject by lazy { input.javaClass.getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.java) }

    fun injectKey(key: Int, value: Int) {
        if (value > 1) return
        val t = android.os.SystemClock.uptimeMillis()
        val action = if (value == 1) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP
        inject.invoke(input, android.view.KeyEvent(t, t, action, key, 0), 0)
    }

    private val setEventDisplay by lazy { android.view.InputEvent::class.java.getMethod("setDisplayId", Int::class.java) }
    private val downAt = HashMap<Int, Long>()

    /** Sends a key to whatever has focus on that screen, also when the other screen is the focused one. */
    fun injectKeyOn(display: Int, code: Int, down: Boolean, repeat: Int, meta: Int) {
        val t = android.os.SystemClock.uptimeMillis()
        if (down && repeat == 0) downAt[code] = t
        val e = android.view.KeyEvent(downAt[code] ?: t, t, if (down) android.view.KeyEvent.ACTION_DOWN else android.view.KeyEvent.ACTION_UP, code, repeat, meta,
            android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD)
        setEventDisplay.invoke(e, display)
        inject.invoke(input, e, 0)
    }

    private val builder = android.view.SurfaceControl.Builder::class.java
    private val tx = android.view.SurfaceControl.Transaction::class.java
    private val setColor by lazy { tx.getMethod("setColor", android.view.SurfaceControl::class.java, FloatArray::class.java) }

    fun colorLayer(name: String): android.view.SurfaceControl {
        val b = android.view.SurfaceControl.Builder().setName(name)
        builder.getMethod("setColorLayer").invoke(b)
        return b.build()
    }

    fun setColor(t: android.view.SurfaceControl.Transaction, layer: android.view.SurfaceControl, color: FloatArray) {
        setColor.invoke(t, layer, color)
    }
}
