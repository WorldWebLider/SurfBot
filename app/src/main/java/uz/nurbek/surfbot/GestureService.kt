package uz.nurbek.surfbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/** Only makes swipes and taps, and listens for the volume shortcut. It cannot read what is on the screen. */
class GestureService : AccessibilityService() {
    companion object { @Volatile var instance: GestureService? = null }

    private var lastVolDown = 0L

    /** App currently in front. The bot touches the screen only while this is the game. */
    @Volatile var front: String = ""; private set

    override fun onServiceConnected() { instance = this }
    override fun onInterrupt() {}
    override fun onDestroy() { instance = null; super.onDestroy() }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // our own floating button, the status bar and the keyboard are not "another app"
        if (pkg == packageName && event.className?.toString()?.contains("Activity") != true) return
        if (pkg == "com.android.systemui" || pkg.contains("inputmethod") || pkg.contains("honeyboard")) return
        if (pkg != BotService.GAME && !event.isFullScreen) return      // side panels and small pop-ups over the game
        front = pkg
    }

    fun back() = performGlobalAction(GLOBAL_ACTION_BACK)

    /** Double-press Volume Down = bot on/off. */
    override fun onKeyEvent(event: KeyEvent): Boolean {
        val bot = BotService.instance ?: return false
        if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && event.action == KeyEvent.ACTION_DOWN) {
            val now = SystemClock.uptimeMillis()
            if (now - lastVolDown < 450) { lastVolDown = 0; bot.toggle(); return true }
            lastVolDown = now
        }
        return false
    }

    fun perform(path: Path, ms: Long): Boolean =
        dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build(), null, null)

    fun doubleTap(p1: Path, p2: Path, d1: Long, gap: Long, d2: Long): Boolean =
        dispatchGesture(GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p1, 0, d1))
            .addStroke(GestureDescription.StrokeDescription(p2, d1 + gap, d2)).build(), null, null)
}
