package app.olauncher.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import app.olauncher.MainActivity
import app.olauncher.data.Prefs
import app.olauncher.data.favouriteKeys
import app.olauncher.data.launcherPrefs
import app.olauncher.helper.showToast
import java.util.UUID

internal const val DEFAULT_HOME = "main"
internal const val ACTIVE_HOME = "activeHome"
internal const val HOME_NAME = "homeName:"
internal fun profilePrefix(id: String) = "profile:$id:"
internal val homeFields = favouriteKeys + setOf("HOME_ALIGNMENT", "HOME_BOTTOM_ALIGNMENT", "DATE_TIME_VISIBILITY")
internal val stackFields = setOf("widgets", "currentWidget", "widgetHeight", "widgetWidth", "widgetGap",
    "widgetOffset", "widgetBackground", "reconnect")
internal val homeStacks = stackFields.flatMap { listOf(it, "$it:$BOTTOM_STACK") }.toSet()
internal val Context.activeHome get() = launcherPrefs.getString(ACTIVE_HOME, DEFAULT_HOME) ?: DEFAULT_HOME

internal fun SharedPreferences.Editor.writeValue(key: String, value: Any?) {
    when (value) {
        null -> remove(key)
        is Boolean -> putBoolean(key, value)
        is Float -> putFloat(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is String -> putString(key, value)
        is Set<*> -> putStringSet(key, value.map { it as String }.toSet())
        else -> error("Unsupported launcher setting")
    }
}

/** Existing consumers always use the live keys. Only inactive Homes need a copy. */
internal class HomeProfiles(private val ctx: Context) {
    private val base = ctx.launcherPrefs
    val active get() = ctx.activeHome
    val names: Map<String, String> get() = buildMap {
        put(DEFAULT_HOME, "Home")
        base.all.forEach { (key, name) ->
            if (key.startsWith(HOME_NAME) && name is String) put(key.removePrefix(HOME_NAME), name)
        }
    }

    fun validName(name: String, id: String? = null): Boolean =
        name.isNotBlank() && name.length <= 36 && name.none { it.isISOControl() } &&
            names.none { (key, value) -> key != id && value.equals(name, true) }

    fun rename(id: String, name: String) {
        require(id in names && validName(name, id))
        base.edit { putString(HOME_NAME + id, name) }
    }

    fun create(name: String, copy: Boolean): Boolean {
        if (!validName(name)) return false
        return switch(UUID.randomUUID().toString(), name, copy)
    }

    fun activate(id: String) = id in names && switch(id, null, false)

    private fun switch(id: String, newName: String?, copy: Boolean): Boolean {
        if (id == active) return true
        if (ctx.personal.getInt("pendingWidget", -1) > 0) return false
        (ctx as? MainActivity)?.undoBar?.dismiss()
        val current = profilePrefix(active)
        val next = profilePrefix(id)
        fun exchange(store: SharedPreferences, fields: Set<String>) {
            val values = store.all
            store.edit {
                for (key in fields) {
                    writeValue(current + key, values[key])
                    if (!copy) writeValue(key, values[next + key])
                    remove(next + key)
                }
                if (store === base) {
                    if (newName != null) putString(HOME_NAME + id, newName)
                    putString(ACTIVE_HOME, id)
                }
            }
        }
        exchange(ctx.personal, homeStacks)
        exchange(base, homeFields)
        Prefs(ctx).expireFavourites()
        return true
    }

    /** Return widget IDs for the host to release after checking the other Homes. */
    fun delete(id: String): Set<Int> {
        require(id in names && id != active && id != DEFAULT_HOME)
        val prefix = profilePrefix(id)
        val candidates = ctx.personal.hostedWidgetIds()
        ctx.personal.edit { homeStacks.forEach { remove(prefix + it) } }
        base.edit {
            homeFields.forEach { remove(prefix + it) }
            remove(HOME_NAME + id)
        }
        return candidates - ctx.personal.hostedWidgetIds()
    }
}

internal fun isWidgetList(key: String) = key == "widgets" || key.startsWith("widgets:") ||
    (key.startsWith("profile:") && key.substringAfter(':').substringAfter(':') in setOf("widgets", "widgets:below"))

internal fun SharedPreferences.hostedWidgetIds(): Set<Int> = all.asSequence()
    .filter { isWidgetList(it.key) }.flatMap { widgetIds(it.value as? String) }.filter { it > 0 }.toSet()

internal class ProfileMenu(private val owner: SettingsFragment, private val changed: () -> Unit) {
    private val ctx get() = owner.requireContext()
    private val profiles get() = HomeProfiles(ctx)

    fun show() {
        val homes = profiles
        Actions(ctx, "Home profiles").apply {
            note("Each Home remembers its favourites, clock visibility, alignment and widgets. Changes save automatically.")
            for ((id, name) in homes.names) {
                if (id == homes.active) row("$name   ·   In use") { edit(id) }
                else row(name) {
                    if (homes.activate(id)) changed() else ctx.showToast("Finish setting up your widget first")
                }
            }
            divider()
            row("New profile") { name(null) }
            row("Manage profiles") {
                Actions(ctx, "Manage profiles").apply {
                    for ((id, name) in profiles.names) row(name) { edit(id) }
                }.show()
            }
        }.show()
    }

    private fun name(id: String?) {
        val input = EditText(ctx).apply {
            hint = "Profile name"
            isSingleLine = true
            setText(id?.let { profiles.names[it] }.orEmpty())
            selectAll()
        }
        val dialog = HomeDialog(ctx).setTitle(if (id == null) "New profile" else "Rename profile")
            .setInput(input).setPositiveButton(if (id == null) "Next" else "Save", null)
            .setNegativeButton(android.R.string.cancel, null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val value = input.text.toString().trim()
            if (!profiles.validName(value, id)) {
                input.error = "Choose a unique name of 1–36 characters"
                return@setOnClickListener
            }
            dialog.dismiss()
            if (id != null) {
                profiles.rename(id, value)
                changed()
            } else {
                fun create(copy: Boolean) {
                    if (profiles.create(value, copy)) changed() else ctx.showToast("Finish setting up your widget first")
                }
                Actions(ctx, value).apply {
                    note("Switch to this Home now. Your current Home will be saved.")
                    row("Start empty") { create(false) }
                    row("Copy current Home   ·   Keep the same widgets with independent positions") { create(true) }
                }.show()
            }
        }
    }

    private fun edit(id: String) {
        val label = profiles.names[id] ?: return
        Actions(ctx, label).apply {
            row("Rename profile") { name(id) }
            if (id != DEFAULT_HOME && profiles.active != id) {
                row("Delete profile") {
                    HomeDialog(ctx).setTitle("Delete $label?")
                        .setMessage("This removes its favourites and widget layout. Other Homes stay as they are.")
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("Delete") { _, _ ->
                            owner.widgets.releaseUnused(profiles.delete(id))
                            changed()
                        }.show()
                }
            } else if (id != DEFAULT_HOME) note("Switch to another Home before deleting this one.")
        }.show()
    }
}
