package app.olauncher.ui

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import androidx.core.content.edit
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs

/** In portrait a short phone can fit the last row beside the button. Keep the
 * stack tall enough to read, then allow scrolling instead of shrinking touch targets. */
internal class HomeSpace(heightDp: Int) {
    val bottom = (heightDp - 600).coerceIn(40, 106)
    // Top margin, extra navigation inset, stack controls and list margin.
    private val content = heightDp - bottom - 42 - 16 - 48 - 6
    val spacing = when {
        content >= 516 -> 56
        content >= 474 -> 54
        else -> 48
    }
    val panelHeight = (content - 5 * spacing).coerceIn(172, 236)
}

internal val Context.homeSpace: HomeSpace get() = with(resources.displayMetrics) {
    HomeSpace((heightPixels / density).toInt())
}

// Both built-in panels already show the clock and date. Keep the layout
// stable when swiping a mixed stack and honour explicit clock choices.
internal fun Context.effectiveDateTime(prefs: Prefs): Int {
    val mode = prefs.dateTimeVisibility
    if (mode != Constants.DateTime.AUTO) return mode
    return if (stackIds(HOME_STACK).any(::isPanel) || stackIds(BOTTOM_STACK).any(::isPanel))
        Constants.DateTime.OFF else Constants.DateTime.ON
}

internal val Context.favouriteLimit: Int get() =
    if (stackIds(HOME_STACK).isNotEmpty() || stackIds(BOTTOM_STACK).isNotEmpty()) 6 else 8

internal val Context.favouriteSpacing: Int get() {
    if (personal.contains("spacing")) return personal.getInt("spacing", 54).coerceIn(48, 70)
    return if (hasMonochromeLayout) homeSpace.spacing else 54
}

internal val Context.hasMonochromeLayout get() =
    getSharedPreferences("before_monochrome", Context.MODE_PRIVATE).getBoolean("saved", false)

/** Save only the controls the preset touches. Favourites, Android widget IDs, per-app
 * overrides, photos, the weather location and permission choices stay under user control. */
internal class Monochrome(private val context: Context) {
    private val personal = context.personal
    private val base = Prefs(context)
    private val previous = context.getSharedPreferences("before_monochrome", Context.MODE_PRIVATE)
    val active get() = context.hasMonochromeLayout
    private val fields = listOf(
        "palette", "customAccent", "font", "clock", "clockLayout", "size", "iconStyle", "iconPack", "tint", "tintAmount",
        "panelInk", "panelAccent", "colourMarkers", "hideRail", "hideAdd",
        "spacing", "iconSize", "widgetHeight", "widgetWidth", "widgetOffset", "widgetGap", "widgetBackground"
    )

    private fun SharedPreferences.Editor.copy(key: String, value: Any?) {
        when (value) {
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Boolean -> putBoolean(key, value)
            else -> remove(key)
        }
    }

    fun apply() {
        if (!active) {
            val current = personal.all
            previous.edit {
                fields.forEach { copy(it, current[it]) }
                putInt("dateTime", base.dateTimeVisibility)
                putInt("alignment", base.homeAlignment)
                putBoolean("bottom", base.homeBottomAlignment)
                putBoolean("status", base.showStatusBar)
                putInt("selected", personal.getInt("currentWidget", -1))
                putString("stack", context.stackIds(HOME_STACK).joinToString(","))
                putBoolean("saved", true)
            }
        }
        Theme("Monochrome", Palette.CHALK, IconStyle.OUTLINE, size = 17).applyTo(personal)
        base.dateTimeVisibility = Constants.DateTime.OFF
        base.homeAlignment = Gravity.START
        base.homeBottomAlignment = false
        base.showStatusBar = false
        personal.edit {
            putBoolean("hideRail", true)
            putBoolean("hideAdd", true)
            putBoolean("colourMarkers", false)
            // Unset dimensions adapt to display size until manually overridden.
            remove("spacing")
            remove("widgetHeight")
            remove("widgetWidth")
            remove("widgetOffset")
            remove("widgetGap")
            putInt("iconSize", 29)
            remove("panelInk")
            remove("panelAccent")
            remove("widgetBackground")
        }
        context.addDayPanels()
    }

    fun restore() {
        if (!active) return
        val snapshot = previous.all
        personal.edit { fields.forEach { copy(it, snapshot[it]) } }
        base.dateTimeVisibility = previous.getInt("dateTime", Constants.DateTime.ON)
        base.homeAlignment = previous.getInt("alignment", Gravity.START)
        base.homeBottomAlignment = previous.getBoolean("bottom", false)
        base.showStatusBar = previous.getBoolean("status", false)
        val oldStack = widgetIds(previous.getString("stack", previous.getString("panels", "")))
        val current = context.stackIds(HOME_STACK)
        val retained = oldStack.filter { it in current } + current.filter { !isPanel(it) && it !in oldStack }
        val selection = previous.getInt("selected", -1).takeIf { it in retained } ?: -1
        context.saveStack(HOME_STACK, retained, selection)
        previous.edit { clear() }
    }
}

internal class HomeLayout(private val home: HomeFragment) {
    private val ctx get() = home.requireContext()
    private val prefs get() = ctx.personal

    fun show() {
        val preset = Monochrome(ctx)
        Actions(ctx, "Home layout").apply {
            if (!preset.active) {
                row("Use Monochrome", PersonalGlyph(ctx.ink, false, Glyph.HOME, "")) {
                    preset.apply()
                    home.refreshHomeLayout()
                }
                note("Swipe between the weekday and weather. Outline icons and a hidden alphabet leave room for your wallpaper.")
            } else {
                row("Restore previous layout") {
                    preset.restore()
                    home.refreshHomeLayout()
                }
                note("Restoring keeps your current favourites, wallpaper and Android widgets.")
            }
            fun toggle(key: String, hide: String, show: String) {
                val hidden = prefs.getBoolean(key, key == "hideAdd")
                row(if (hidden) show else hide) {
                    prefs.edit { putBoolean(key, !hidden) }
                    home.refreshHomeLayout()
                }
            }
            toggle("hideRail", "Hide alphabet until touched", "Keep alphabet visible")
            toggle("hideAdd", "Hide Add favourite after setup", "Keep Add favourite visible")
            toggle("hideButton", "Hide button", "Show button")
            sizes(this, "Favourite spacing", "spacing", ctx.favouriteSpacing, listOf(48, 54, 56, 62, 70))
            sizes(this, "Icon size", "iconSize", 32, listOf(24, 29, 32, 36, 40, 44))
            val count = home.suggestions.selected.size
            row("Often used   ·   " + if (count == 0) "Off" else "$count selected") { suggestionSettings() }
            note("The settings gear stays available when search is hidden.")
        }.show()
    }

    fun suggestionSettings() {
        val suggestions = home.suggestions
        val selected = suggestions.selected
        Actions(ctx, "Often used").apply {
            note("Choose personal apps that can appear below your favourites. After two opens, up to three can fill spare places. Recent use counts more. Hold a suggestion to pin it or stop seeing it.")
            row("Choose apps") {
                val eligible = home.apps.filterIsInstance<AppModel.App>()
                    .filter { it.user == android.os.Process.myUserHandle() }
                home.chooseApps("Often used", eligible, selected) {
                    suggestions.choose(it)
                    home.renderSuggestions()
                }
            }
            note("Only opens from this launcher count. Scores stay on this device. No Usage Access needed.")
            if (selected.isNotEmpty()) row("Turn off and clear scores") {
                suggestions.choose(emptySet())
                home.renderSuggestions()
            }
        }.show()
    }

    private fun sizes(sheet: Actions, title: String, key: String, fallback: Int, values: List<Int>) {
        val current = prefs.getInt(key, fallback)
        sheet.row("$title   ·   $current dp") {
            HomeDialog(ctx).setTitle(title)
                .setSingleChoiceItems(values.map { "$it dp" }.toTypedArray(), values.indexOf(current)) { dialog, i ->
                    prefs.edit { putInt(key, values[i]) }
                    dialog.dismiss()
                    home.refreshHomeLayout()
                }.setNegativeButton(android.R.string.cancel, null).show()
        }
    }
}
