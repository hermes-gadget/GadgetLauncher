package app.olauncher.helper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import java.lang.ref.WeakReference

/** Invoked directly by the launcher in the same process. No screen content or events required. */
class MyAccessibilityService : AccessibilityService() {
    companion object {
        private var connection = WeakReference<MyAccessibilityService>(null)
        fun lockScreen(): Boolean = Build.VERSION.SDK_INT >= 28 && runCatching {
            connection.get()?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true
        }.getOrDefault(false)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connection = WeakReference(this)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (connection.get() === this) connection.clear()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
}
