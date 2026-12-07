package hiero.kirin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread

/** If the Thor was switched off while Kirin ran, puts back the animation setting Kirin had changed. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        thread {
            try {
                Root.run(ctx, "sh /data/local/tmp/kirin/kirind.sh settings; echo done")
            } catch (e: Exception) {
                Log.w("Kirin", "could not restore settings", e)
            } finally {
                pending.finish()
            }
        }
    }
}
