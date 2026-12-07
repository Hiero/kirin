package hiero.kirin

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import hiero.kirin.engine.Pad

/**
 * Only for "press Back twice for Recents": keeps the controller's Back from the app until it is clear whether a second press follows,
 * then sends a single one on. The engine sees the button itself and opens Recents. It looks at no other key and no app content,
 * and is switched on only while that option is chosen.
 */
class BackService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var waiting = false
    private var kept = false
    private val single = Runnable { waiting = false; performGlobalAction(GLOBAL_ACTION_BACK) }

    override fun onKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode != KeyEvent.KEYCODE_BACK || e.device?.name != "Odin Controller") return false
        if (e.action == KeyEvent.ACTION_UP) return kept.also { kept = false }
        if (e.repeatCount > 0) return kept
        // kirind.sh sets this to 0 while the engine runs. Without the engine Back must stay an ordinary button.
        if (Settings.Global.getFloat(contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) != 0f) return false
        kept = true
        handler.removeCallbacks(single)
        waiting = !waiting
        if (waiting) handler.postDelayed(single, Pad.DOUBLE)
        return true
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
