package app.olauncher.helper

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.*
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.AppModel
import app.olauncher.data.Prefs
import app.olauncher.ui.personal
import java.util.concurrent.TimeUnit

private const val CHANNEL = "breaks"
private const val CHECK = "check-selected-app"
private const val PERIODIC = "check-current-session"
private const val NOTICE = 849

internal fun Context.scheduleBreaks() {
    val work = WorkManager.getInstance(this)
    if (personal.getStringSet("reminders", emptySet()).isNullOrEmpty()) {
        work.cancelUniqueWork(CHECK)
        work.cancelUniqueWork(PERIODIC)
        getSystemService(NotificationManager::class.java).cancel(NOTICE)
        return
    }
    // Catch long sessions started outside the launcher, without a polling service.
    val request = PeriodicWorkRequestBuilder<BreakWorker>(15, TimeUnit.MINUTES)
        .setInitialDelay(15, TimeUnit.MINUTES).build()
    work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
}

internal fun Context.scheduleBreak(app: AppModel) {
    if (app.user != Process.myUserHandle() ||
        app.appPackage !in personal.getStringSet("reminders", emptySet()).orEmpty()) return
    val minutes = personal.getInt("reminderMinutes", 15).coerceIn(1, 180)
    val request = OneTimeWorkRequestBuilder<BreakWorker>()
        .setInitialDelay(minutes * 60L + 3, TimeUnit.SECONDS).build()
    WorkManager.getInstance(this).enqueueUniqueWork(CHECK, ExistingWorkPolicy.REPLACE, request)
}

class BreakWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        if (ctx.personal.getStringSet("reminders", emptySet()).isNullOrEmpty() ||
            !ctx.appUsagePermissionGranted() ||
            !NotificationManagerCompat.from(ctx).areNotificationsEnabled() ||
            !ctx.getSystemService(PowerManager::class.java).isInteractive ||
            ctx.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return Result.success()
        try {
            val now = System.currentTimeMillis()
            val events = ctx.getSystemService(UsageStatsManager::class.java)
                .queryEvents(now - TimeUnit.HOURS.toMillis(6), now) ?: return Result.success()
            val event = UsageEvents.Event()
            val session = UseSession()
            while (events.hasNextEvent() && !isStopped) {
                events.getNextEvent(event)
                @Suppress("DEPRECATION")
                when (event.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND -> session.resume(event.packageName, event.timeStamp)
                    UsageEvents.Event.MOVE_TO_BACKGROUND -> session.pause(event.packageName, event.timeStamp)
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN,
                    UsageEvents.Event.DEVICE_SHUTDOWN -> session.reset()
                }
            }
            val pkg = session.activePackage() ?: return Result.success()
            if (!isStopped && pkg !in setOf(ctx.packageName, "android") &&
                "$pkg|${Process.myUserHandle()}" !in Prefs(ctx).hiddenApps) notifyIfDue(ctx, session, pkg, now)
        } catch (_: SecurityException) {
            // Either permission can be revoked while the check is running.
        }
        return Result.success()
    }

    @SuppressLint("MissingPermission")
    private fun notifyIfDue(ctx: Context, session: UseSession, pkg: String, now: Long) = synchronized(lock) {
        val prefs = ctx.personal
        if (pkg !in prefs.getStringSet("reminders", emptySet()).orEmpty()) return@synchronized
        val limit = prefs.getInt("reminderMinutes", 15).coerceIn(1, 180)
        if (!session.due(now, limit * 60_000L, prefs.getLong("lastReminder", 0L))) return@synchronized
        val manager = ctx.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Time reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val home = PendingIntent.getActivity(ctx, NOTICE, Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val minutes = (now - session.started) / 60_000L
        val note = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_break).setContentTitle("Time for a break?")
            .setContentText("$minutes minutes in one app. Tap to return home.")
            .setContentIntent(home).setAutoCancel(true).setTimeoutAfter(5 * 60_000L)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        manager.notify(NOTICE, note)
        prefs.edit { putLong("lastReminder", now) }
    }

    private companion object { val lock = Any() }
}
