package app.olauncher.ui

import android.Manifest
import android.content.Intent
import androidx.core.net.toUri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import app.olauncher.data.AppModel
import app.olauncher.helper.appUsagePermissionGranted
import app.olauncher.helper.scheduleBreaks
import app.olauncher.helper.showToast

internal class BreakSettings(private val owner: SettingsFragment) {
    private val ctx get() = owner.requireContext()
    private val permission = owner.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) show() else ctx.showToast("Reminder notifications remain off")
    }

    private fun notificationSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${ctx.packageName}".toUri())
        if (Build.VERSION.SDK_INT >= 26) {
            intent.action = Settings.ACTION_APP_NOTIFICATION_SETTINGS
            intent.data = null
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        }
        runCatching { owner.startActivity(intent) }
    }

    fun show() {
        val prefs = ctx.personal
        val minutes = prefs.getInt("reminderMinutes", 15)
        val packages = prefs.getStringSet("reminders", emptySet()).orEmpty()
        Actions(ctx, "Time reminders").apply {
            note("One notification per extended session in selected personal apps. Android may delay it. Usage is checked on this device.")
            row("Apps   ·   " + if (packages.isEmpty()) "Off" else packages.size) { selectApps() }
            row("Remind after   ·   $minutes min") {
                val options = listOf(5, 10, 15, 20, 30, 45, 60, 90)
                HomeDialog(ctx).setTitle("Minutes in one app")
                    .setItems(options.map { "$it minutes" }.toTypedArray()) { _, i ->
                        prefs.edit { putInt("reminderMinutes", options[i]) }
                        this@BreakSettings.show()
                    }.show()
            }
            if (!ctx.appUsagePermissionGranted()) row("Allow usage access") {
                runCatching { owner.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                    .onFailure { ctx.showToast("Usage access unavailable") }
            }
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) row("Allow reminder notifications") {
                if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else notificationSettings()
            }
            if (packages.isNotEmpty()) row("Turn off all reminders") {
                prefs.edit { remove("reminders"); remove("lastReminder") }
                ctx.scheduleBreaks()
            }
        }.show()
    }

    private fun selectApps() {
        val apps = owner.apps.filterIsInstance<AppModel.App>()
            .filter { it.user == Process.myUserHandle() }.distinctBy { it.appPackage }
        val packages = ctx.personal.getStringSet("reminders", emptySet()).orEmpty()
        owner.chooseApps("Remind me in", apps, packages, { it.appPackage }) { selected ->
            ctx.personal.edit { putStringSet("reminders", selected) }
            ctx.scheduleBreaks()
            show()
        }
    }
}
