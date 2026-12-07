package hiero.kirin.engine

import android.app.AppOpsManager
import android.content.Context
import java.util.concurrent.Executors

/** Tells when an app starts or stops using the microphone or camera, from the same source as Android's own indicator. */
class Privacy(ctx: Context, private val changed: (State) -> Unit) {
    /** [known] is false when the system could not be asked: the bar must not look as if nothing were in use. */
    data class State(val microphone: Boolean, val camera: Boolean, val known: Boolean = true)

    private val ops = ctx.getSystemService(AppOpsManager::class.java)
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "bar-privacy").apply { isDaemon = true } }

    fun start() = worker.execute {
        try {
            // The callback only says that something changed; reading everything again can't lose count.
            ops.startWatchingActive((MICROPHONE + CAMERA).toTypedArray(), worker) { _, _, _, _ -> read() }
            read()
        } catch (e: Throwable) {
            failed(e)
        }
    }

    private fun read() = try {
        val active = (AppOpsManager::class.java.getMethod("getPackagesForOps", Array<String>::class.java)
            .invoke(ops, (MICROPHONE + CAMERA).toTypedArray()) as List<*>?).orEmpty()
            .flatMap { p -> p!!.javaClass.getMethod("getOps").invoke(p) as List<*> }
            .filter { o -> o!!.javaClass.getMethod("isRunning").invoke(o) as Boolean }
            .map { o -> o!!.javaClass.getMethod("getOpStr").invoke(o) as String }
        changed(State(active.any { it in MICROPHONE }, active.any { it in CAMERA }))
    } catch (e: Throwable) {
        failed(e)
    }

    private fun failed(e: Throwable) {
        log("privacy indicator: ${e.stackTraceToString()}")
        changed(State(microphone = false, camera = false, known = false))
    }

    private companion object {
        val MICROPHONE = listOf("android:record_audio", "android:phone_call_microphone")
        val CAMERA = listOf("android:camera", "android:phone_call_camera")
    }
}
