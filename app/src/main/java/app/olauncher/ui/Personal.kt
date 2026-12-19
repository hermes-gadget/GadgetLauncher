package app.olauncher.ui

import androidx.core.graphics.drawable.toDrawable
import androidx.appcompat.content.res.AppCompatResources
import android.content.Context
import android.content.pm.LauncherApps
import app.olauncher.helper.getColorFromAttr
import app.olauncher.helper.hideStatusBar
import android.graphics.Typeface
import app.olauncher.R
import app.olauncher.data.Prefs
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.LinearLayout
import android.widget.TextView
import app.olauncher.data.AppModel
import com.google.android.material.bottomsheet.BottomSheetDialog
import kotlinx.coroutines.*

internal val Context.personal get() = getSharedPreferences("personal", Context.MODE_PRIVATE)
internal val Context.dark get() = getColorFromAttr(R.attr.primaryColor) == android.graphics.Color.WHITE
internal val Context.ink get() = if (dark) -1 else 0xff102025.toInt()
internal val Context.accent get() = personal.palette.accent
internal val Context.highlight get() = if (dark) accent else personal.palette.onLight
internal fun Context.px(value: Int) = (value * resources.displayMetrics.density).toInt()
/** The basic layout already reserves 32dp for gesture navigation and a 12dp button gap.
 * Make extra room on three-button devices. Avoid stretching the wallpaper background. */
internal fun View.launcherInsets(update: (extra: Int, keyboard: Int) -> Unit) {
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
        val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
        update((bottom - context.px(32)).coerceAtLeast(0), insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
        insets
    }
    ViewCompat.requestApplyInsets(this)
}

internal fun View.setBottomSpace(dp: Int, extra: Int) {
    val params = layoutParams as ViewGroup.MarginLayoutParams
    val value = context.px(dp) + extra
    if (params.bottomMargin != value) {
        params.bottomMargin = value
        layoutParams = params
    }
}

// Resolve against the visible catalogue only. A missing work profile must never
// silently turn into the personal instance of the same package.
internal fun List<AppModel>.resolve(pkg: String, user: String, component: String?, shortcut: String?): AppModel? {
    val profile = user.ifBlank { android.os.Process.myUserHandle().toString() }
    val candidates = filter { it.appPackage == pkg && it.profileKey == profile }
    if (!shortcut.isNullOrBlank()) {
        return candidates.filterIsInstance<AppModel.PinnedShortcut>().find { it.shortcutId == shortcut }
    }
    val activities = candidates.filterIsInstance<AppModel.App>()
    return activities.find { it.activityClassName == component } ?: activities.singleOrNull()
}

private val icons = android.util.LruCache<String, android.graphics.drawable.Drawable.ConstantState>(48)

internal fun invalidateIcons() {
    icons.evictAll()
    IconPacks.invalidate()
}

internal fun TextView.cancelIcon() {
    (getTag(R.id.icon_job) as? Job)?.cancel()
    setTag(R.id.icon_job, null)
}

internal fun TextView.showFolderIcon(size: Int = 30) {
    if (context.personal.iconStyle == IconStyle.NONE) return
    val side = context.px(context.personal.getInt("iconSize", size).coerceIn(24, 44))
    val icon = AppCompatResources.getDrawable(context, R.drawable.ic_folder)?.mutate() ?: return
    icon.setTint(context.highlight)
    icon.setBounds(0, 0, side, side)
    compoundDrawablePadding = context.px(16)
    setCompoundDrawablesRelative(icon, null, null, null)
}

internal fun TextView.styleRow(app: AppModel?, size: Int, label: String = app?.appLabel.orEmpty()) {
    cancelIcon()
    setCompoundDrawablesRelative(null, null, null, null)
    val prefs = context.personal
    val settings = Prefs(context)
    setTypeface(context.face(prefs.getString("font", "sans-serif")), if (settings.boldFont) Typeface.BOLD else Typeface.NORMAL)
    textSize = prefs.getInt("size", 19).toFloat()
    val style = prefs.iconStyle
    if (app == null || app.appPackage.isEmpty() || style == IconStyle.NONE) return
    val pkg = app.appPackage
    val profile = app.user
    val profileKey = app.profileKey
    val component = (app as? AppModel.App)?.activityClassName
    compoundDrawablePadding = context.px(16)
    val source = prefs.getString("icon|$profileKey|$pkg", null)?.takeUnless { "$it|$profileKey" in settings.hiddenApps }
    if (source == "dot" || (source == null && style == IconStyle.DOTS)) {
        val dot = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(context.highlight)
            setBounds(0, 0, context.px(10), context.px(10))
        }
        setCompoundDrawablesRelative(dot, null, null, null)
        return
    }
    // Reserve icon space before binder calls finish so labels never jump sideways.
    val side = context.px(prefs.getInt("iconSize", size).coerceIn(24, 44))
    val chosenGlyph = source?.takeIf { it.startsWith("glyph:") }?.substringAfter(':')
        ?.let { name -> Glyph.entries.find { it.name == name } }
    if (chosenGlyph != null || source == "initial" || (source == null && style != IconStyle.ORIGINAL)) {
        val initial = source == "initial" || (source == null && style == IconStyle.INITIAL)
        val glyph = if (initial) null else chosenGlyph ?: Glyph.suggestions(label, pkg).firstOrNull()
        val icon = PersonalGlyph(context.highlight, style == IconStyle.TILE || initial, glyph, label)
        icon.setBounds(0, 0, side, side)
        setCompoundDrawablesRelative(icon, null, null, null)
        return
    }
    val pack = prefs.getString("iconPack", null)?.takeIf {
        source == null && "$it|${android.os.Process.myUserHandle()}" !in settings.hiddenApps
    }
    val fillGaps = pack != null && prefs.getBoolean("fillIconGaps", true)
    val cacheKey = "$pack|$fillGaps|$profileKey|${source ?: pkg}|$component|${resources.displayMetrics.densityDpi}"
    icons.get(cacheKey)?.newDrawable(resources)?.let {
        it.setBounds(0, 0, side, side)
        setCompoundDrawablesRelative(it, null, null, null)
        return
    }
    val placeholder = 0.toDrawable()
    placeholder.setBounds(0, 0, side, side)
    setCompoundDrawablesRelative(placeholder, null, null, null)
    val ctx = context.applicationContext
    val highlight = context.highlight
    val job = CoroutineScope(Dispatchers.Main).launch {
        val icon = withContext(Dispatchers.IO) {
            runCatching {
                if (pack != null) {
                    val index = IconPacks.load(ctx, pack)
                    val themed = index?.drawable(pkg, component)
                    if (themed != null) return@runCatching themed
                    if (index != null && fillGaps) {
                        val glyph = Glyph.suggestions(label, pkg).firstOrNull()
                        return@runCatching PersonalGlyph(highlight, false, glyph, label)
                    }
                }
                val launcher = ctx.getSystemService(LauncherApps::class.java)
                val entries = launcher.getActivityList(source ?: pkg, profile)
                val activity = entries.firstOrNull { it.componentName.className == component }
                    ?: entries.firstOrNull() ?: launcher.getActivityList(pkg, profile).firstOrNull()
                activity?.getBadgedIcon(0)
            }.getOrNull()
        } ?: return@launch
        if (source == null) icon.constantState?.let { icons.put(cacheKey, it) }
        icon.setBounds(0, 0, side, side)
        setCompoundDrawablesRelative(icon, null, null, null)
    }
    setTag(R.id.icon_job, job)
}

internal class Actions(private val context: Context, title: String) {
    private val dialog = BottomSheetDialog(context).onHome(context)
    private val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xff152126.toInt())
            val r = context.px(24).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
        setPadding(context.px(18), context.px(12), context.px(18), context.px(32))
    }

    init {
        column.addView(TextView(context).apply {
            text = title
            setTextColor(context.accent)
            textSize = 22f
            gravity = Gravity.CENTER_VERTICAL
            minHeight = context.px(60)
            setPadding(context.px(8), 0, context.px(8), 0)
        })
    }

    fun content(view: android.view.View) { column.addView(view, -1, -2) }

    fun divider() {
        column.addView(View(context).apply { setBackgroundColor(0x26c2d8d9) },
            LinearLayout.LayoutParams(-1, context.px(1)).apply {
                setMargins(context.px(8), context.px(8), context.px(8), context.px(8))
            })
    }

    fun note(label: CharSequence) {
        content(TextView(context).apply {
            text = label
            setTextColor(0xffbdd0d2.toInt())
            textSize = 14f
            setPadding(context.px(8), context.px(4), context.px(8), context.px(12))
        })
    }

    fun row(label: CharSequence, glyph: Glyph, action: () -> Unit) {
        row(label, PersonalGlyph(context.accent, false, glyph, ""), action)
    }

    fun row(label: CharSequence, icon: android.graphics.drawable.Drawable? = null, action: () -> Unit) {
        content(TextView(context).apply {
            text = label
            setTextColor(-1)
            textSize = 17f
            minHeight = context.px(52)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.px(8), context.px(6), context.px(8), context.px(6))
            if (icon != null) {
                icon.setBounds(0, 0, context.px(28), context.px(28))
                compoundDrawablePadding = context.px(16)
                setCompoundDrawablesRelative(icon, null, null, null)
            }
            val ripple = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
            setBackgroundResource(ripple.resourceId)
            setOnClickListener {
                dialog.dismiss()
                action()
            }
        })
    }

    fun show() {
        if (column.parent == null) {
            dialog.setContentView(androidx.core.widget.NestedScrollView(context).apply { addView(column) })
        }
        dialog.setOnShowListener {
            dialog.findViewById<android.view.View>(com.google.android.material.R.id.design_bottom_sheet)
                ?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            dialog.behavior.state = com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        if (!Prefs(context).showStatusBar) dialog.window?.hideStatusBar()
    }
}

/** Only modify the rows the user could see, preserving temporarily locked or inactive profiles. */
internal fun updateSelection(saved: Set<String>, choices: List<String>, checked: BooleanArray): Set<String> {
    val selected = saved.toMutableSet()
    choices.forEachIndexed { i, key ->
        if (checked[i]) selected.add(key) else selected.remove(key)
    }
    return selected
}

internal fun Context.withPause(app: AppModel, launch: () -> Unit) {
    if ("${app.profileKey}|${app.appPackage}" !in personal.getStringSet("pause", emptySet()).orEmpty()) {
        launch()
        return
    }
    val dialog = HomeDialog(this)
        .setTitle("Open ${app.appLabel}?")
        .setMessage("Take a breath. Is this what you picked up your phone for?")
        .setNegativeButton("Go back", null)
        .setPositiveButton("Continue") { _, _ -> launch() }.show()
    val next = dialog.getButton(-1)
    next.isEnabled = false
    next.postDelayed({ next.isEnabled = true }, 3000)
}
