package hiero.kirin

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Screens where columns are in front. The home screen stays visible behind them and Android doesn't tell it, so the engine does
 * (only root and the adb shell user can send this). Without an engine nothing is ever covered by columns.
 */
class HomeState : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val display = intent.getIntExtra("display", -1)
        if (intent.getBooleanExtra("columns", false)) covered += display else covered -= display
        listeners.toList().forEach { it() }
    }

    companion object {
        val covered = HashSet<Int>()
        val listeners = LinkedHashSet<() -> Unit>()
    }
}
