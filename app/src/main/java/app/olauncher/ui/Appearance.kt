package app.olauncher.ui

import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import app.olauncher.data.AppModel
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Appearance(private val owner: LauncherFragment, private val refresh: () -> Unit) {
    private val ctx get() = owner.requireContext()
    private val prefs get() = ctx.personal
    private fun change(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit(action = block)
        refresh()
    }

    private fun choices(title: String, names: List<String>, current: Int, select: (Int) -> Unit) {
        HomeDialog(ctx).setTitle(title)
            .setSingleChoiceItems(names.toTypedArray(), current) { dialog, index ->
                dialog.dismiss()
                select(index)
            }.show()
    }

    fun iconTitle(): String {
        val pack = prefs.getString("iconPack", null) ?: return prefs.iconStyle.title
        return IconPacks.activeLabel(ctx, pack) ?: "Pack unavailable"
    }

    fun chooseStyle() {
        val options = IconStyle.entries.map { it.title } + "Installed icon pack…"
        val current = if (prefs.contains("iconPack")) options.lastIndex else prefs.iconStyle.ordinal
        choices("Icon style", options, current) { index ->
            if (index == options.lastIndex) choosePack()
            else change { remove("iconPack"); putString("iconStyle", IconStyle.entries[index].name) }
        }
    }

    private fun choosePack() {
        val context = ctx.applicationContext
        owner.viewLifecycleOwner.lifecycleScope.launch {
            val packs = withContext(Dispatchers.IO) { IconPacks.installed(context) }
            if (!owner.isResumed) return@launch
            if (packs.isEmpty()) {
                ctx.showToast("No compatible icon packs installed. Outlines and Tiles work offline.")
                return@launch
            }
            val names = packs.map { it.label }
            choices("Installed packs", names, packs.indexOfFirst { it.pkg == prefs.getString("iconPack", null) }) { i ->
                owner.viewLifecycleOwner.lifecycleScope.launch {
                    val pack = packs[i]
                    val index = withContext(Dispatchers.IO) { IconPacks.load(context, pack.pkg) }
                    if (index == null) {
                        ctx.showToast("This pack has no compatible icon map")
                        return@launch
                    }
                    val apps = owner.apps.filterIsInstance<AppModel.App>()
                    val count = apps.count { index.nameFor(it.appPackage, it.activityClassName) != null }
                    var fill = prefs.getBoolean("fillIconGaps", true)
                    HomeDialog(ctx)
                        .setTitle("${pack.label}   ·   $count of ${apps.size} matched")
                        .setMultiChoiceItems(arrayOf("Fill gaps with matching symbols or initials"),
                            booleanArrayOf(fill)) { _, _, selected -> fill = selected }
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton("Apply") { _, _ ->
                            change {
                                putString("iconStyle", IconStyle.ORIGINAL.name)
                                putString("iconPack", pack.pkg)
                                putBoolean("fillIconGaps", fill)
                            }
                        }.show()
                }
            }
        }
    }

    fun iconAssistant(app: AppModel) {
        val key = "icon|${app.profileKey}|${app.appPackage}"
        val label = app.appLabel
        val tile = prefs.iconStyle == IconStyle.TILE
        fun assign(source: String?) {
            if (owner.apps.none { it.ref == app.ref }) return
            change { putString(key, source) }
        }
        fun Actions.glyph(glyph: Glyph) {
            row(glyph.title, PersonalGlyph(ctx.highlight, tile, glyph, label)) { assign("glyph:${glyph.name}") }
        }
        Actions(ctx, "Icon for $label").apply {
            if (prefs.iconStyle == IconStyle.NONE) note("Your choice will appear when you turn icons on.")
            val suggestions = Glyph.suggestions(label, app.appPackage)
            if (suggestions.isNotEmpty()) {
                note("Suggested for this app")
                suggestions.forEach { glyph(it) }
            }
            row("Initial", PersonalGlyph(ctx.highlight, true, null, label)) { assign("initial") }
            row("All symbols") {
                Actions(ctx, "Symbols").apply {
                    Glyph.entries.sortedBy { it.title }.forEach { glyph(it) }
                }.show()
            }
            row("Accent dot") { assign("dot") }
            row("Use another app’s icon") {
                val choices = owner.apps.filterIsInstance<AppModel.App>()
                    .filter { it.user == app.user && it.appPackage != app.appPackage }.distinctBy { it.appPackage }
                if (choices.isEmpty()) ctx.showToast("No other apps in this profile")
                else owner.chooseApp("Use icon from", choices) { assign(it.appPackage) }
            }
            row("Original app icon") { assign(app.appPackage) }
            row("Follow theme") { assign(null) }
        }.show()
    }
}
