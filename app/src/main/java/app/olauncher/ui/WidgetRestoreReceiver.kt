package app.olauncher.ui

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.edit

/** Android can assign different IDs when restoring a backup on a new device. */
class WidgetRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED ||
            intent.getIntExtra(AppWidgetManager.EXTRA_HOST_ID, -1) != WIDGET_HOST_ID) return
        val before = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS) ?: return
        val after = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS) ?: return
        if (before.isEmpty() || before.size != after.size ||
            before.any { it <= 0 } || after.any { it <= 0 } ||
            before.toSet().size != before.size || after.toSet().size != after.size) return
        val mapping = before.zip(after).toMap()
        val prefs = context.personal
        val snapshot = prefs.all
        prefs.edit {
            for ((key, value) in snapshot) {
                if (!isWidgetList(key)) continue
                val current = key.replaceFirst("widgets", "currentWidget")
                val ids = widgetIds(value as? String).mapNotNull { if (isPanel(it)) it else mapping[it] }
                putString(key, ids.joinToString(","))
                val active = snapshot[current] as? Int ?: -1
                putInt(current, if (isPanel(active)) active else mapping[active] ?: -1)
            }
            remove("pendingWidget")
            remove("pendingStack")
            remove("replaceWidget")
            remove("pendingReconnect")
        }
    }
}
