package app.olauncher.ui

import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import app.olauncher.MainActivity
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The system document picker gives access only to a file chosen by the user. */
internal class BackupMenu(private val owner: SettingsFragment) {
    private val ctx get() = owner.requireContext()
    private val export = owner.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@registerForActivityResult
        val app = ctx.applicationContext
        owner.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val data = LauncherBackup.export(app)
                    requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).use { it.write(data) }
                }.isSuccess
            }
            app.showToast(if (saved) "Backup saved" else "Couldn’t save this backup")
        }
    }
    private val load = owner.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val app = ctx.applicationContext
        owner.viewLifecycleOwner.lifecycleScope.launch {
            val backup = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                        LauncherBackup.read(input, app.widgetProviders())
                    }
                }.getOrNull()
            }
            if (backup == null) app.showToast("Choose a valid GadgetLauncher backup under 2 MB")
            else owner.viewLifecycleOwner.lifecycle.withResumed { preview(backup) }
        }
    }

    fun show() {
        Actions(ctx, "Backup and restore").apply {
            note("Save your Home profiles, favourites, folders, appearance, commands and gestures. Keep the file private. It can contain app names and saved destinations.")
            row("Save backup") {
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
                runCatching { export.launch("GadgetLauncher-$date.json") }
                    .onFailure { ctx.showToast("No file picker available") }
            }
            row("Restore from file") {
                runCatching { load.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    .onFailure { ctx.showToast("No file picker available") }
            }
            owner.widgets.reconnectRow(this)
            divider()
            note("Wallpaper, font files, permissions and app data stay on this device. Android may ask you to reconnect widgets or pin shortcuts again.")
        }.show()
    }

    private fun preview(backup: LauncherBackup) {
        val summary = buildString {
            append("Home profiles  ·  ${backup.homes}\nFavourites on the active Home  ·  ${backup.favourites}\nFolders  ·  ${backup.folders}")
            if (backup.reconnect > 0) append("\nWidgets to reconnect  ·  ${backup.reconnect}")
            append("\n\nRestoring replaces your current profiles, layout, folders, appearance and gestures. Apps already hidden stay hidden.")
            if (backup.reconnect > 0) append(" Reconnect widgets from Home widgets in each profile.")
        }
        HomeDialog(ctx).setTitle("Restore this setup?").setMessage(summary)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Restore") { _, _ ->
                if (ctx.personal.getInt("pendingWidget", -1) > 0) {
                    ctx.showToast("Finish setting up your widget first")
                    return@setPositiveButton
                }
                val activity = owner.requireActivity() as MainActivity
                activity.undoBar?.dismiss()
                owner.widgets.releaseUnused(backup.restore(ctx))
                owner.onBackupRestored()
            }.show()
    }
}
