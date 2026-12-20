package app.olauncher.ui

import android.content.pm.LauncherApps
import android.os.Build
import android.os.Process
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.helper.showToast
import app.olauncher.helper.scheduleBreak
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.UUID

internal fun AppModel.choiceLabel(label: String = appLabel) = buildString {
    append(label)
    if (this@choiceLabel is AppModel.PinnedShortcut) append("  ↗")
    if (user != Process.myUserHandle()) append("  ◇")
}

/** Creation and selection work in both the favourites editor and Settings. */
internal class FolderEditor(private val owner: LauncherFragment) {
    private val ctx get() = owner.requireContext()
    private val prefs get() = ctx.personal

    val all: List<AppModel.Folder> get() = prefs.getStringSet("folderIds", emptySet()).orEmpty()
        .mapNotNull { id -> prefs.getString("name:$id", null)?.let { AppModel.Folder(id, it) } }
        .sortedWith(compareBy(Collator.getInstance()) { it.appLabel })

    fun pick(chosen: (AppModel.Folder) -> Unit) {
        Actions(ctx, "Choose folder").apply {
            row("New folder") { createWithMembers(chosen) }
            all.forEach { folder -> row(folder.appLabel) { chosen(folder) } }
        }.show()
    }

    fun promptName(
        existing: AppModel.Folder? = null,
        drafts: Collection<AppModel.Folder> = emptyList(),
        chosen: (AppModel.Folder) -> Unit
    ) {
        val field = EditText(ctx).apply {
            hint = "Folder name"
            isSingleLine = true
            setText(existing?.appLabel.orEmpty())
            selectAll()
        }
        val dialog = HomeDialog(ctx)
            .setTitle(if (existing == null) "Create folder" else "Rename folder")
            .setInput(field).setPositiveButton("Save", null).setNegativeButton(android.R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val name = field.text.toString().trim()
            if (name.length !in 1..48 || (all + drafts).any { it.id != existing?.id && it.appLabel.equals(name, true) }) {
                field.error = "Use a unique name of 1–48 characters"
            } else {
                val id = existing?.id ?: UUID.randomUUID().toString()
                dialog.dismiss()
                if (owner.isResumed) chosen(AppModel.Folder(id, name))
            }
        }
    }

    fun save(folder: AppModel.Folder, members: Set<String>? = null) {
        val ids = prefs.getStringSet("folderIds", emptySet()).orEmpty()
        prefs.edit {
            putStringSet("folderIds", ids + folder.id)
            putString("name:${folder.id}", folder.appLabel)
            if (members != null) putStringSet(folder.ref, members)
        }
    }

    fun createWithMembers(chosen: (AppModel.Folder) -> Unit) {
        promptName { folder ->
            owner.chooseApps(folder.appLabel, owner.apps, emptySet()) { members ->
                save(folder, members)
                chosen(folder)
            }
        }
    }
}

/** App pop-ups share their package/profile key between the drawer and the favourite. */
internal class Folders(private val home: HomeFragment) {
    private val ctx get() = home.requireContext()
    private val prefs get() = ctx.personal
    private val editor get() = home.folderEditor
    val all get() = editor.all

    fun withFolders(apps: List<AppModel>): List<AppModel> {
        val folders = all.filter { prefs.getBoolean("listed:${it.id}", true) }
        return if (folders.isEmpty()) apps
            else (apps + folders).sortedWith(compareBy(Collator.getInstance()) { it.appLabel })
    }

    fun manage() {
        Actions(ctx, "Folders").apply {
            row("Create folder") { editor.createWithMembers { home.refreshDrawer() } }
            all.forEach { folder -> row(folder.appLabel) { open(folder) } }
        }.show()
    }

    fun addTo(app: AppModel) {
        fun add(folder: AppModel.Folder) {
            val members = prefs.getStringSet(folder.ref, emptySet()).orEmpty()
            prefs.edit { putStringSet(folder.ref, members + app.ref) }
            ctx.showToast("Added to ${folder.appLabel}")
        }
        Actions(ctx, "Add ${app.appLabel}").apply {
            row("New folder") { editor.promptName { editor.save(it, setOf(app.ref)); home.refreshDrawer() } }
            all.forEach { folder -> row(folder.appLabel) { add(folder) } }
        }.show()
    }

    fun rename(folder: AppModel.Folder) {
        editor.promptName(folder) {
            editor.save(it)
            Prefs(ctx).updateFolderSlots(it.id, it.appLabel)
            home.refreshDrawer()
        }
    }

    private fun remove(folder: AppModel.Folder) {
        HomeDialog(ctx).setTitle("Remove ${folder.appLabel}?")
            .setMessage("This removes the folder and its widget stack. Your apps will stay installed.")
            .setPositiveButton("Remove") { _, _ ->
                val ids = prefs.getStringSet("folderIds", emptySet()).orEmpty()
                prefs.edit {
                    putStringSet("folderIds", ids - folder.id)
                    remove("name:${folder.id}")
                    remove("listed:${folder.id}")
                    remove(folder.ref)
                    for (key in listOf("tap", "up")) {
                        if (prefs.getString(key, null) == folder.ref) remove(key)
                    }
                }
                Prefs(ctx).updateFolderSlots(folder.id, null)
                home.widgets.clear(folder.ref)
                home.refreshDrawer()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun editMembers(key: String, title: String) {
        val members = prefs.getStringSet(key, emptySet()).orEmpty()
        home.chooseApps(title, home.apps, members) { selected ->
            prefs.edit { putStringSet(key, selected) }
        }
    }

    private fun members(sheet: Actions, key: String) {
        val members = prefs.getStringSet(key, emptySet()).orEmpty()
        home.apps.filter { it.ref in members }.forEach { app ->
            val glyph = Glyph.suggestions(app.appLabel, app.appPackage).firstOrNull()
            sheet.row(app.choiceLabel(), PersonalGlyph(ctx.highlight, false, glyph, app.appLabel)) { home.launch(app) }
        }
    }

    fun open(folder: AppModel.Folder) {
        Actions(ctx, folder.appLabel).apply {
            members(this, folder.ref)
            home.widgets.addTo(this, folder.ref)
            row("Edit folder", Glyph.FILES) { edit(folder) }
        }.show()
    }

    private fun edit(folder: AppModel.Folder) {
        Actions(ctx, folder.appLabel).apply {
            row("Edit apps and shortcuts") { editMembers(folder.ref, folder.appLabel) }
            val base = Prefs(ctx)
            if ((1..Constants.MAX_FAVOURITES).none { base.folderId(it) == folder.id }) {
                row("Add to favourites") { home.pin(folder) }
            }
            val listed = prefs.getBoolean("listed:${folder.id}", true)
            row(if (listed) "Hide from app list" else "Show in app list") {
                prefs.edit { putBoolean("listed:${folder.id}", !listed) }
                home.refreshDrawer()
            }
            row("Rename folder") { rename(folder) }
            divider()
            row("Remove folder") { remove(folder) }
        }.show()
    }

    fun appPopup(app: AppModel, title: String, extra: Actions.() -> Unit = {}) {
        val key = "folder|${app.profileKey}|${app.appPackage}"
        val context = ctx
        home.viewLifecycleOwner.lifecycleScope.launch {
            val launcher = context.getSystemService(LauncherApps::class.java)
            val shortcuts = if (Build.VERSION.SDK_INT >= 25) withContext(Dispatchers.IO) {
                runCatching {
                    val query = LauncherApps.ShortcutQuery().setPackage(app.appPackage).setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
                    launcher.getShortcuts(query, app.user).orEmpty().filter { it.isEnabled }.sortedBy { it.rank }
                }.getOrDefault(emptyList())
            } else emptyList()
            if (!home.isResumed || home.apps.none { it.ref == app.ref }) return@launch
            Actions(context, title).apply {
                if (context.personal.getBoolean("previews", true)) {
                    val notes = HomeAlerts.active().filter {
                        it.packageName == app.appPackage && it.user == app.user && !home.inPlayer(it)
                    }
                    notes.forEach { alertActions(context, it); divider() }
                }
                members(this, key)
                if (Build.VERSION.SDK_INT >= 25) shortcuts.forEach { shortcut ->
                    row(shortcut.shortLabel?.toString() ?: shortcut.id) {
                        context.withPause(app) {
                            runCatching { launcher.startShortcut(shortcut, null, null) }
                                .onSuccess { context.scheduleBreak(app); home.closeDrawer() }
                                .onFailure { context.showToast("Shortcut unavailable") }
                        }
                    }
                }
                home.widgets.addTo(this, key)
                row("Edit pop-up folder", Glyph.FILES) { editMembers(key, title) }
                extra()
            }.show()
        }
    }
}
