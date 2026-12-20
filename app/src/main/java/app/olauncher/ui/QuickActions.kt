package app.olauncher.ui

import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.widget.EditText
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import app.olauncher.data.AppModel
import app.olauncher.helper.scheduleBreak
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

internal const val COMMAND_PREFIX = "command:"

internal enum class ActionKind(val label: String) {
    APP("App or pinned shortcut"), SHORTCUT("App shortcut"), FOLDER("Folder"), PROFILE("Home profile"),
    NAVIGATE("Directions"), WIFI("Wi-Fi"), BLUETOOTH("Bluetooth"), SETTINGS("Android settings"),
    VIDEO("Video camera"), CAMERA("Camera")
}

/** Backup files contain typed actions, never arbitrary intents, URLs or executable commands. */
internal data class QuickAction(
    val kind: ActionKind, val target: String = "", val shortcut: String = "", val label: String = ""
) {
    init {
        require(target.length <= 2048 && shortcut.length <= 1024 && label.length <= 128)
        require((target + shortcut + label).none { it.isISOControl() })
        if (kind != ActionKind.SHORTCUT) require(shortcut.isEmpty() && label.isEmpty())
        when (kind) {
            ActionKind.APP -> require(target.isNotBlank() && ("|app|" in target || "|shortcut|" in target))
            ActionKind.SHORTCUT -> require("|app|" in target && shortcut.isNotBlank() && label.isNotBlank())
            ActionKind.FOLDER -> require(target.startsWith("folder|") && target.length > 7)
            ActionKind.PROFILE -> require(target.isNotBlank() && target.length <= 64)
            ActionKind.NAVIGATE -> require(target.isNotBlank() && target.length <= 240)
            else -> require(target.isEmpty())
        }
    }

    fun encode() = JSONObject().put("kind", kind.name).put("target", target)
        .put("shortcut", shortcut).put("label", label).toString()

    fun description(owner: LauncherFragment): String? = when (kind) {
        ActionKind.APP -> owner.apps.find { it.ref == target }?.choiceLabel()
        ActionKind.SHORTCUT -> owner.apps.find { it.ref == target }?.let { "${it.choiceLabel()} · $label" }
        ActionKind.FOLDER -> owner.folderEditor.all.find { it.ref == target }?.appLabel
        ActionKind.PROFILE -> HomeProfiles(owner.requireContext()).names[target]
        ActionKind.NAVIGATE -> "Directions to $target"
        else -> kind.label
    }

    companion object {
        fun decode(value: String?): QuickAction? = value?.let { raw ->
            runCatching {
                val json = JSONObject(raw)
                QuickAction(ActionKind.valueOf(json.getString("kind")), json.getString("target"),
                    json.getString("shortcut"), json.getString("label"))
            }.getOrNull()
        }
    }
}

internal fun commandKey(text: String) = text.trim().lowercase(Locale.ROOT)
internal fun validCommand(text: String) = text.length in 1..32 && text == commandKey(text) &&
    !text.startsWith("!") && text.none { it.isISOControl() }

internal fun Context.commands() = personal.all.mapNotNull { (key, value) ->
    if (!key.startsWith(COMMAND_PREFIX)) null
    else QuickAction.decode(value as? String)?.let { key.removePrefix(COMMAND_PREFIX) to it }
}.toMap().toSortedMap()

@RequiresApi(25)
internal suspend fun Context.appShortcuts(app: AppModel): List<ShortcutInfo> = withContext(Dispatchers.IO) {
    runCatching {
        val query = LauncherApps.ShortcutQuery().setPackage(app.appPackage).setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST)
        getSystemService(LauncherApps::class.java).getShortcuts(query, app.user).orEmpty()
            .filter { it.isEnabled }.sortedBy { it.rank }
    }.getOrDefault(emptyList())
}

internal fun HomeFragment.runAction(action: QuickAction) {
    if (!isResumed) return
    val ctx = requireContext()
    val target = action.target
    fun unavailable() = ctx.showToast("Action unavailable")
    fun launchIntent(intent: Intent, fallback: Intent? = null) {
        val started = runCatching { startActivity(intent) }.isSuccess ||
            (fallback != null && runCatching { startActivity(fallback) }.isSuccess)
        if (started) closeDrawer() else unavailable()
    }
    when (action.kind) {
        ActionKind.APP -> apps.find { it.ref == target }?.let { launch(it) } ?: unavailable()
        ActionKind.FOLDER -> folderEditor.all.find { it.ref == target }?.let {
            closeDrawer()
            folders.open(it)
        } ?: unavailable()
        ActionKind.SHORTCUT -> {
            val app = apps.filterIsInstance<AppModel.App>().find { it.ref == target } ?: return unavailable()
            if (Build.VERSION.SDK_INT < 25) return unavailable()
            ctx.withPause(app) {
                if (isResumed && apps.any { it.ref == target }) {
                    runCatching {
                        ctx.getSystemService(LauncherApps::class.java)
                            .startShortcut(app.appPackage, action.shortcut, null, null, app.user)
                    }.onSuccess { ctx.scheduleBreak(app); closeDrawer() }
                        .onFailure { unavailable() }
                }
            }
        }
        ActionKind.PROFILE -> {
            if (!HomeProfiles(ctx).activate(target)) return unavailable()
            closeDrawer()
            refreshHomeLayout()
            view?.findViewById<HomeViewport>(app.olauncher.R.id.homeScroll)?.scrollTo(0, 0)
        }
        ActionKind.NAVIGATE -> {
            val address = Uri.encode(target)
            launchIntent(Intent(Intent.ACTION_VIEW, "google.navigation:q=$address".toUri()),
                Intent(Intent.ACTION_VIEW, "geo:0,0?q=$address".toUri()))
        }
        ActionKind.WIFI -> {
            val settings = Intent(Settings.ACTION_WIFI_SETTINGS)
            if (Build.VERSION.SDK_INT >= 29) launchIntent(Intent(Settings.Panel.ACTION_WIFI), settings)
            else launchIntent(settings)
        }
        ActionKind.BLUETOOTH -> launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        ActionKind.SETTINGS -> launchIntent(Intent(Settings.ACTION_SETTINGS))
        ActionKind.CAMERA -> launchIntent(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        ActionKind.VIDEO -> launchIntent(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA))
    }
}

internal class ActionPicker(private val owner: LauncherFragment) {
    private val ctx get() = owner.requireContext()

    private fun prompt(title: String, hint: String, initial: String = "", validate: (String) -> String?,
                       save: (String) -> Unit) {
        val input = EditText(ctx).apply {
            this.hint = hint
            isSingleLine = true
            setText(initial)
            selectAll()
        }
        val dialog = HomeDialog(ctx).setTitle(title).setInput(input)
            .setPositiveButton(if (initial.isEmpty()) "Next" else "Save", null)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = input.text.toString().trim()
            val error = validate(value)
            if (error != null) input.error = error
            else {
                dialog.dismiss()
                if (owner.isResumed) save(value)
            }
        }
    }

    fun commands() {
        val current = ctx.commands()
        Actions(ctx, "Search commands").apply {
            note("Type a phrase in app search, then tap the action or press Enter. Try “wifi” for Wi-Fi or “scan” for a shortcut.")
            current.forEach { (phrase, action) ->
                row("$phrase   ·   ${action.description(owner) ?: "Unavailable"}") { edit(phrase, action) }
            }
            if (current.isNotEmpty()) divider()
            row("Add command") { phrase() }
        }.show()
    }

    private fun edit(word: String, action: QuickAction) {
        Actions(ctx, word).apply {
            note(action.description(owner) ?: "Unavailable")
            row("Change action") { choose(word) { save(word, it) } }
            row("Rename command") { phrase(word, action) }
            row("Remove command") {
                ctx.personal.edit { remove(COMMAND_PREFIX + word) }
                commands()
            }
        }.show()
    }

    private fun save(word: String, action: QuickAction, previous: String? = null) {
        ctx.personal.edit {
            if (previous != null) remove(COMMAND_PREFIX + previous)
            putString(COMMAND_PREFIX + word, action.encode())
        }
        commands()
    }

    private fun phrase(existing: String = "", action: QuickAction? = null) {
        prompt(if (action == null) "Add command" else "Rename command", "Search phrase", existing, { text ->
            val word = commandKey(text)
            when {
                !validCommand(word) -> "Use 1–32 characters. The ! prefix opens web search."
                word != existing && ctx.personal.contains(COMMAND_PREFIX + word) -> "This phrase is already in use"
                else -> null
            }
        }) { text ->
            val word = commandKey(text)
            if (action != null) save(word, action, existing)
            else choose(word) { save(word, it) }
        }
    }

    fun choose(title: String, reset: (() -> Unit)? = null, picked: (QuickAction) -> Unit) {
        Actions(ctx, title).apply {
            if (reset != null) row("Pop-up and shortcuts   ·   Default") { reset() }
            row("App or pinned shortcut") {
                owner.chooseApp("Choose an app or shortcut", owner.apps) { app ->
                    // Third-party shortcut IDs can exceed the portable action format.
                    val action = runCatching { QuickAction(ActionKind.APP, app.ref) }.getOrNull()
                    if (action == null) ctx.showToast("Shortcut unavailable") else picked(action)
                }
            }
            if (Build.VERSION.SDK_INT >= 25) row("App shortcut") {
                owner.chooseApp("Choose an app", owner.apps.filterIsInstance<AppModel.App>()) { app ->
                    shortcuts(app, picked)
                }
            }
            row("Folder") { owner.folderEditor.pick { picked(QuickAction(ActionKind.FOLDER, it.ref)) } }
            val homes = HomeProfiles(ctx).names
            if (homes.size > 1) row("Home profile") {
                Actions(ctx, "Home profile").apply {
                    homes.forEach { (id, name) -> row(name) { picked(QuickAction(ActionKind.PROFILE, id)) } }
                }.show()
            }
            row("Directions to a place") {
                prompt("Directions", "Place or address", validate = {
                    if (it.length !in 1..240 || it.any(Char::isISOControl)) "Enter a place or address" else null
                }) { picked(QuickAction(ActionKind.NAVIGATE, it)) }
            }
            row("Android actions") {
                Actions(ctx, "Android actions").apply {
                    listOf(ActionKind.WIFI, ActionKind.BLUETOOTH, ActionKind.CAMERA, ActionKind.VIDEO,
                        ActionKind.SETTINGS).forEach { kind -> row(kind.label) { picked(QuickAction(kind)) } }
                }.show()
            }
        }.show()
    }

    @RequiresApi(25)
    private fun shortcuts(app: AppModel, picked: (QuickAction) -> Unit) {
        owner.viewLifecycleOwner.lifecycleScope.launch {
            val options = ctx.appShortcuts(app)
            if (!owner.isResumed || owner.apps.none { it.ref == app.ref }) return@launch
            Actions(ctx, app.choiceLabel()).apply {
                if (options.isEmpty()) note("This app has no available shortcuts. Check that GadgetLauncher is your default launcher.")
                options.forEach { option ->
                    val text = option.shortLabel?.toString()?.filterNot { it.isISOControl() }
                        ?.take(128)?.takeIf { it.isNotBlank() } ?: "Shortcut"
                    row(text) {
                        val action = runCatching { QuickAction(ActionKind.SHORTCUT, app.ref, option.id, text) }.getOrNull()
                        if (action == null) ctx.showToast("Shortcut unavailable") else picked(action)
                    }
                }
            }.show()
        }
    }
}
