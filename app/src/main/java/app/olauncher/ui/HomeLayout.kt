package app.olauncher.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import androidx.core.content.edit
import app.olauncher.data.AppModel
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.launcherPrefs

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

/** Home and its wallpaper preview reserve the same space for the bottom actions. */
internal fun View.fitFavouriteSpace(rows: View, showDefault: Boolean, showQuick: Boolean, navigationExtra: Int = 0) {
    val hasFooter = showDefault || context.stackIds(BOTTOM_STACK).isNotEmpty()
    val bottom = if (hasFooter) 106 else context.homeSpace.bottom
    setBottomSpace(bottom, navigationExtra)
    val extra = if (bottom < 106) context.px(if (showQuick) 78 else 26) else 0
    if (rows.paddingRight != extra) rows.setPadding(0, 0, extra, 0)
}

// Both built-in panels already show the clock and date. Keep the layout
// stable when swiping a mixed stack and honour explicit clock choices.
internal fun Context.effectiveDateTime(prefs: Prefs): Int = effectiveDateTime(prefs.dateTimeVisibility)

internal fun Context.effectiveDateTime(mode: Int): Int {
    if (mode != Constants.DateTime.AUTO) return mode
    return if (stackIds(HOME_STACK).any(::isPanel) || stackIds(BOTTOM_STACK).any(::isPanel))
        Constants.DateTime.OFF else Constants.DateTime.ON
}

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

    fun apply() {
        if (!active) {
            val current = personal.all
            previous.edit {
                fields.forEach { writeValue(it, current[it]) }
                putString("layoutHome", context.activeHome)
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
        base.showStatusBar = previous.getBoolean("status", false)
        // The preset's appearance is global. Its layout belongs to the Home
        // on which it was applied, which may now be inactive or deleted.
        val id = previous.getString("layoutHome", DEFAULT_HOME) ?: DEFAULT_HOME
        val prefix = when {
            id == context.activeHome -> ""
            id in HomeProfiles(context).names -> profilePrefix(id)
            else -> null
        }
        personal.edit {
            fields.filterNot { it in homeStacks }.forEach { writeValue(it, snapshot[it]) }
            if (prefix != null) {
                fields.filter { it in homeStacks }.forEach { writeValue(prefix + it, snapshot[it]) }
                val oldStack = widgetIds(previous.getString("stack", previous.getString("panels", "")))
                val current = widgetIds(personal.getString(prefix + "widgets", null))
                val retained = oldStack.filter { it in current } + current.filter { !isPanel(it) && it !in oldStack }
                putString(prefix + "widgets", retained.joinToString(","))
                putInt(prefix + "currentWidget", previous.getInt("selected", -1).takeIf { it in retained } ?: -1)
            }
        }
        if (prefix != null) context.launcherPrefs.edit {
            putInt(prefix + "DATE_TIME_VISIBILITY", previous.getInt("dateTime", Constants.DateTime.ON))
            putInt(prefix + "HOME_ALIGNMENT", previous.getInt("alignment", Gravity.START))
            putBoolean(prefix + "HOME_BOTTOM_ALIGNMENT", previous.getBoolean("bottom", false))
        }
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
}
