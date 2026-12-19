package app.olauncher.ui

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.widget.EditText
import androidx.core.app.NotificationCompat
import androidx.lifecycle.MutableLiveData
import app.olauncher.helper.showToast
import kotlinx.coroutines.*

internal fun StatusBarNotification.canPreview() =
    user == Process.myUserHandle() && notification.visibility != Notification.VISIBILITY_SECRET &&
        notification.flags and Notification.FLAG_GROUP_SUMMARY == 0

class HomeAlerts : NotificationListenerService() {
    companion object {
        private var service: HomeAlerts? = null
        internal val changed = MutableLiveData<Unit>()
        internal fun active() = service?.snapshot.orEmpty()

        internal fun dismiss(alert: StatusBarNotification) {
            if (alert.isClearable && alert in active()) service?.cancelNotification(alert.key)
        }
    }

    // API 24+ delivers listener callbacks on the main thread. Read the initial binder
    // snapshot off-thread and keep any more recent updates that raced that read.
    private val notes = mutableMapOf<String, StatusBarNotification>()
    private var snapshot = emptyList<StatusBarNotification>()
    private var initialRead: Job? = null
    private val changedDuringRead = mutableSetOf<String>()

    override fun onListenerConnected() {
        initialRead?.cancel()
        changedDuringRead.clear()
        service = this
        notes.clear()
        publish()
        initialRead = CoroutineScope(Dispatchers.Main).launch {
            val current = withContext(Dispatchers.IO) {
                runCatching { activeNotifications }.getOrNull().orEmpty()
            }
            for (alert in current) {
                if (alert.key !in changedDuringRead && alert.canPreview()) notes[alert.key] = alert
            }
            changedDuringRead.clear()
            publish()
        }
    }

    override fun onListenerDisconnected() {
        initialRead?.cancel()
        changedDuringRead.clear()
        notes.clear()
        snapshot = emptyList()
        if (service === this) {
            service = null
            changed.value = Unit
        }
    }

    override fun onDestroy() {
        onListenerDisconnected()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (service !== this) return
        if (initialRead?.isActive == true) changedDuringRead.add(sbn.key)
        if (sbn.canPreview()) notes[sbn.key] = sbn else notes.remove(sbn.key)
        publish()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (service !== this) return
        if (initialRead?.isActive == true) changedDuringRead.add(sbn.key)
        if (notes.remove(sbn.key) != null) publish()
    }

    private fun publish() {
        snapshot = notes.values.sortedByDescending { it.postTime }
        changed.postValue(Unit)
    }
}

internal fun StatusBarNotification.summary(): String = runCatching {
    val extras = notification.extras
    listOfNotNull(extras.getCharSequence(Notification.EXTRA_TITLE),
        extras.getCharSequence(Notification.EXTRA_TEXT) ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        .joinToString(" · ").replace('\n', ' ').take(160)
}.getOrDefault("")

/** The home row gets a one-line preview. Only a deliberate swipe reveals the
 * expanded plain text. Do not load attachments, RemoteViews or external URIs. */
internal fun StatusBarNotification.expandedText(): String {
    if (!canPreview()) return ""
    return runCatching {
        val extras = notification.extras
        val messages = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
            ?.messages.orEmpty().takeLast(12).mapNotNull { message ->
                val text = message.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val sender = message.person?.name?.toString().orEmpty().trim()
                if (sender.isEmpty()) text else "$sender  ·  $text"
            }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)
        val body = if (messages.isNotEmpty()) messages.joinToString("\n")
            else extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.takeIf { it.isNotBlank() }
                ?: extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n")?.takeIf { it.isNotBlank() }
                ?: return summary()
        listOfNotNull(title?.toString()?.trim()?.takeIf { it.isNotEmpty() }, body)
            .distinct().joinToString("\n").take(4096)
    }.getOrElse { summary() }
}

// Only a tap on a currently visible notification can launch its activity.
@Suppress("DEPRECATION")
private fun PendingIntent.invokeFromHome(ctx: Context, alert: StatusBarNotification, result: Intent? = null) {
    runCatching {
        check(alert in HomeAlerts.active())
        val options = if (Build.VERSION.SDK_INT >= 34 && isActivity) {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                else ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            ).toBundle()
        } else null
        send(ctx, 0, result, null, null, null, options)
    }.onFailure { ctx.showToast("Notification action unavailable") }
}

internal fun Actions.alertActions(ctx: Context, alert: StatusBarNotification) {
    val notification = alert.notification
    val summary = alert.expandedText()
    val open = notification.contentIntent
    if (open != null) row(summary.ifBlank { "Open notification" }) { open.invokeFromHome(ctx, alert) }
    else if (summary.isNotEmpty()) note(summary)

    for (action in notification.actions.orEmpty()) {
        val input = action.remoteInputs?.firstOrNull { it.allowFreeFormInput }
        val pending = action.actionIntent ?: continue
        row(action.title?.toString() ?: "Open") {
            if (input == null) {
                pending.invokeFromHome(ctx, alert)
            } else {
                val field = EditText(ctx).apply { hint = input.label?.toString() }
                HomeDialog(ctx).setTitle(action.title?.toString()).setMessage(alert.summary()).setInput(field)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Send") { _, _ ->
                        val message = field.text.toString().trim()
                        if (message.isNotEmpty()) {
                            val result = Intent()
                            RemoteInput.addResultsToIntent(arrayOf(input), result, Bundle().apply {
                                putCharSequence(input.resultKey, message)
                            })
                            pending.invokeFromHome(ctx, alert, result)
                        }
                    }.show()
            }
        }
    }
    if (alert.isClearable) row("Dismiss notification") {
        runCatching { HomeAlerts.dismiss(alert) }.onFailure { ctx.showToast("Could not dismiss") }
    }
}
