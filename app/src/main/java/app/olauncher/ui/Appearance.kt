package app.olauncher.ui

import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import app.olauncher.data.AppModel
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class Appearance(private val home: HomeFragment, private val refresh: () -> Unit) {
    private val ctx get() = home.requireContext()
    private val prefs get() = ctx.personal
    private val gallery = ThemeGallery(home, refresh)
    private val importFont = home.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) home.viewLifecycleOwner.lifecycleScope.launch {
            val context = ctx.applicationContext
            val loaded = withContext(Dispatchers.IO) { context.importFace(uri) }
            if (loaded) {
                change { putString("font", "custom"); putString("clock", "custom") }
            } else ctx.showToast("Choose a valid TTF or OTF file under 12 MB")
        }
    }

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

    fun show() {
        Actions(ctx, "Appearance").apply {
            row("Themes   ·   Presets, files and community") { gallery.show() }
            row("Accent   ·   ${prefs.palette.title}") {
                Actions(ctx, "Accent").apply {
                    for (palette in Palette.entries) {
                        val sample = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(palette.accent) }
                        row(palette.title, sample) { change { putInt("palette", palette.ordinal) } }
                    }
                }.show()
            }
            val pack = prefs.getString("iconPack", null)
            val label = pack?.let { IconPacks.activeLabel(ctx, it) }
            val iconTitle = if (pack == null) prefs.iconStyle.title else label ?: "Pack unavailable"
            row("Icon style   ·   $iconTitle") {
                val options = IconStyle.entries.map { it.title } + "Installed icon pack…"
                choices("Icon style", options, if (pack != null) options.lastIndex else prefs.iconStyle.ordinal) { index ->
                    if (index == options.lastIndex) choosePack()
                    else change { remove("iconPack"); putString("iconStyle", IconStyle.entries[index].name) }
                }
            }
            if (label != null) {
                val fillGaps = prefs.getBoolean("fillIconGaps", true)
                row("Missing icons   ·   " + if (fillGaps) "Auto-replace" else "Originals") {
                    change { putBoolean("fillIconGaps", !fillGaps) }
                }
            }
            row("Icon assistant") {
                val apps = home.apps.filterIsInstance<AppModel.App>().distinctBy { it.appPackage to it.user }
                home.chooseApp("Choose an app", apps, ::iconAssistant)
            }
            row("Clock layout   ·   ${prefs.clockLayout.title}") {
                choices("Clock layout", ClockLayout.entries.map { it.title }, prefs.clockLayout.ordinal) { index ->
                    change { putString("clockLayout", ClockLayout.entries[index].name) }
                }
            }
            for ((key, title) in listOf("font" to "App font", "clock" to "Clock font")) {
                val fonts = typefaces.toMutableMap()
                if (ctx.fontFile.isFile) fonts["custom"] = "Imported"
                val current = prefs.getString(key, if (key == "clock") "sans-serif-light" else "sans-serif")
                row("$title   ·   ${fonts[current] ?: "Sans"}") {
                    choices(title, fonts.values.toList(), fonts.keys.indexOf(current)) { i ->
                        change { putString(key, fonts.keys.elementAt(i)) }
                    }
                }
            }
            row("Import font   ·   TTF or OTF") {
                runCatching {
                    importFont.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream"))
                }.onFailure { ctx.showToast("No file picker available") }
            }
            val size = prefs.getInt("size", 19)
            row("Label size   ·   $size sp") {
                val sizes = (14..28).toList()
                choices("Label size", sizes.map { "$it sp" }, sizes.indexOf(size)) { index ->
                    change { putInt("size", sizes[index]) }
                }
            }
            row("Wallpaper tint   ·   ${prefs.wallpaperTint}%") { editTint() }
        }.show()
    }

    private fun editTint() {
        val original = prefs.wallpaperTint
        val bar = SeekBar(ctx).apply {
            max = 100
            progress = original
            contentDescription = "Wallpaper tint"
            setPadding(ctx.px(28), ctx.px(20), ctx.px(28), ctx.px(20))
        }
        var amount = original
        val dialog = HomeDialog(ctx).setTitle("Wallpaper tint   ·   $original%")
            .setView(bar)
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("Reset", null)
            .setPositiveButton("Apply") { _, _ ->
                amount = bar.progress
                prefs.edit {
                    putBoolean("tint", amount > 0)
                    putInt("tintAmount", amount)
                }
            }
            .setOnDismissListener { home.previewTint(amount) }
            .create()
        dialog.window?.apply {
            setDimAmount(0f)
            setGravity(Gravity.BOTTOM)
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                dialog.setTitle("Wallpaper tint   ·   $value%")
                home.previewTint(value)
            }
            override fun onStartTrackingTouch(bar: SeekBar) = Unit
            override fun onStopTrackingTouch(bar: SeekBar) = Unit
        })
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { bar.progress = DEFAULT_TINT }
    }

    private fun choosePack() {
        val context = ctx.applicationContext
        home.viewLifecycleOwner.lifecycleScope.launch {
            val packs = withContext(Dispatchers.IO) { IconPacks.installed(context) }
            if (!home.isResumed) return@launch
            if (packs.isEmpty()) {
                ctx.showToast("No compatible icon packs installed. Outlines and Tiles work offline.")
                return@launch
            }
            val names = packs.map { it.label }
            choices("Installed packs", names, packs.indexOfFirst { it.pkg == prefs.getString("iconPack", null) }) { i ->
                home.viewLifecycleOwner.lifecycleScope.launch {
                    val pack = packs[i]
                    val index = withContext(Dispatchers.IO) { IconPacks.load(context, pack.pkg) }
                    if (index == null) {
                        ctx.showToast("This pack has no compatible icon map")
                        return@launch
                    }
                    val apps = home.apps.filterIsInstance<AppModel.App>()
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
            if (home.apps.none { it.ref == app.ref }) return
            change { putString(key, source) }
        }
        fun Actions.glyph(glyph: Glyph) {
            row(glyph.title, PersonalGlyph(ctx.accent, tile, glyph, label)) { assign("glyph:${glyph.name}") }
        }
        Actions(ctx, "Icon for $label").apply {
            if (prefs.iconStyle == IconStyle.NONE) note("Your choice will appear when you turn icons on.")
            val suggestions = Glyph.suggestions(label, app.appPackage)
            if (suggestions.isNotEmpty()) {
                note("Suggested for this app")
                suggestions.forEach { glyph(it) }
            }
            row("Initial", PersonalGlyph(ctx.accent, true, null, label)) { assign("initial") }
            row("All symbols") {
                Actions(ctx, "Symbols").apply {
                    Glyph.entries.sortedBy { it.title }.forEach { glyph(it) }
                }.show()
            }
            row("Accent dot") { assign("dot") }
            row("Use another app’s icon") {
                val choices = home.apps.filterIsInstance<AppModel.App>()
                    .filter { it.user == app.user && it.appPackage != app.appPackage }.distinctBy { it.appPackage }
                if (choices.isEmpty()) ctx.showToast("No other apps in this profile")
                else home.chooseApp("Use icon from", choices) { assign(it.appPackage) }
            }
            row("Original app icon") { assign(app.appPackage) }
            row("Follow theme") { assign(null) }
        }.show()
    }
}
