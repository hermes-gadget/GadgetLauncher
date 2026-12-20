package app.olauncher.ui

import androidx.core.graphics.toColorInt
import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.ACTION_APPWIDGET_BIND
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_PROVIDER
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.SizeF
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import app.olauncher.R
import app.olauncher.helper.showToast
import app.olauncher.data.Prefs
import kotlin.math.roundToInt

internal const val HOME_STACK = "home"
internal const val BOTTOM_STACK = "below"
internal fun isHomeStack(slot: String) = slot == HOME_STACK || slot == BOTTOM_STACK
internal const val WIDGET_HOST_ID = 721
internal const val CONFIGURE_WIDGET = 1281
internal const val STACK_CAPACITY = 4

internal fun stackKey(name: String, slot: String) = if (slot == HOME_STACK) name else "$name:$slot"

internal fun widgetIds(source: String?) = source.orEmpty().split(',')
    .mapNotNull { it.toIntOrNull() }.distinct().let { ids ->
        val allowed = ids.filter { it > 0 }.take(STACK_CAPACITY)
        ids.filter { isPanel(it) || it in allowed }
    }

internal fun Context.stackIds(slot: String) = widgetIds(personal.getString(stackKey("widgets", slot), null))

internal fun Context.addDayPanels() {
    val ids = (listOf(DAY_PANEL, WEATHER_PANEL) + stackIds(HOME_STACK)).distinct()
    saveStack(HOME_STACK, ids, DAY_PANEL)
}

internal fun Context.saveStack(slot: String, list: List<Int>, current: Int) {
    personal.edit {
        putString(stackKey("widgets", slot), list.joinToString(","))
        putInt(stackKey("currentWidget", slot), current)
    }
}

/** One host per launcher activity. Binding/configuration belongs to the activity so
 * returning from external UI does not depend on a sheet or a particular fragment view. */
internal class WidgetStack(private val owner: AppCompatActivity) {
    private val prefs get() = owner.personal
    // An AppCompat activity installs its own LayoutInflater factory. RemoteViews
    // must inflate framework views or Android rejects calls like setImageBitmap.
    private val widgetContext by lazy { owner.createConfigurationContext(owner.resources.configuration) }
    private val host by lazy { AppWidgetHost(widgetContext, WIDGET_HOST_ID) }
    private val manager by lazy { AppWidgetManager.getInstance(owner) }
    private val containers = mutableMapOf<String, LinearLayout>()
    private var action: ((PanelAction) -> Unit)? = null
    private var stackChanged: (() -> Unit)? = null
    val showingWeather: Boolean get() = containers.values.any { box ->
        (box.getChildAt(0) as? WidgetFrame)?.getChildAt(0) is DayPanel
    }
    private var hidden = emptySet<String>()
    private var listening = false
    private val pending get() = prefs.getInt("pendingWidget", -1)
    private val bind = owner.registerForActivityResult(StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) configure() else finish(false)
    }

    fun attach(
        upper: LinearLayout, lower: LinearLayout,
        actions: (PanelAction) -> Unit, changed: () -> Unit
    ) {
        containers[HOME_STACK] = upper
        containers[BOTTOM_STACK] = lower
        action = actions
        stackChanged = changed
        refresh()
    }

    fun updateVisibility() {
        if (containers.isNotEmpty() && hidden != Prefs(owner).hiddenApps) refresh()
    }

    fun refresh() {
        // Switching to a Home with Android widgets need not recreate the view.
        if (!listening && containers.isNotEmpty() &&
            (prefs.contains("widgets") || prefs.all.keys.any { it.startsWith("widgets:") })) listen()
        hidden = Prefs(owner).hiddenApps.toSet()
        for ((slot, container) in containers) render(container, slot)
    }

    fun updatePanels() {
        for (box in containers.values) {
            val frame = box.getChildAt(0) as? WidgetFrame ?: continue
            (frame.getChildAt(0) as? DayPanel)?.update()
        }
    }

    private fun installPanels() {
        owner.addDayPanels()
        refresh()
    }

    private fun listen() {
        if (!listening) listening = runCatching { host.startListening() }.isSuccess
    }

    fun detach() {
        containers.clear()
        action = null
        stackChanged = null
        if (listening) runCatching { host.stopListening() }
        listening = false
    }

    private fun chooseProvider(slot: String, replace: Int? = null) {
        WidgetPicker(owner) { provider -> requestBind(slot, provider, replace) }.show()
    }

    private fun requestBind(slot: String, provider: AppWidgetProviderInfo, replace: Int?,
                            reconnect: MissingWidget? = null) {
        if (owner.stackIds(slot).count { it > 0 && it != replace } >= STACK_CAPACITY)
            return owner.showToast("Remove a widget to make space")
        if (pending > 0) finish(false)
        val id = runCatching { host.allocateAppWidgetId() }.getOrNull()
        if (id == null || id <= 0) return owner.showToast("Cannot allocate a widget")
        prefs.edit {
            putInt("pendingWidget", id)
            putString("pendingStack", slot)
            putInt("replaceWidget", replace ?: -1)
            putString("pendingReconnect", reconnect?.encode()?.toString())
        }
        val bound = runCatching { manager.bindAppWidgetIdIfAllowed(id, provider.provider) }.getOrDefault(false)
        if (bound) configure()
        else runCatching {
            bind.launch(Intent(ACTION_APPWIDGET_BIND)
                .putExtra(EXTRA_APPWIDGET_ID, id).putExtra(EXTRA_APPWIDGET_PROVIDER, provider.provider))
        }.onFailure {
            finish(false)
            owner.showToast("This device cannot grant widget access")
        }
    }

    private fun configure() {
        val id = pending
        if (id < 1) return
        val info = provider(id) ?: return finish(false)
        if (info.configure == null) return finish(true)
        runCatching {
            host.startAppWidgetConfigureActivityForResult(owner, id, 0, CONFIGURE_WIDGET, null)
        }.onFailure {
            finish(false)
            owner.showToast("Widget setup unavailable")
        }
    }

    fun finish(success: Boolean) {
        val id = pending
        if (id < 1) return
        val slot = prefs.getString("pendingStack", null) ?: HOME_STACK
        val ids = owner.stackIds(slot)
        val old = prefs.getInt("replaceWidget", -1)
        val request = prefs.getString("pendingReconnect", null)?.let { MissingWidget.decode(org.json.JSONObject(it)) }
        prefs.edit { remove("pendingWidget"); remove("pendingStack"); remove("replaceWidget"); remove("pendingReconnect") }
        if (!success || ids.count { it > 0 && it != old } >= STACK_CAPACITY || provider(id) == null) {
            runCatching { host.deleteAppWidgetId(id) }
            return
        }
        val replacement = if (old in ids) ids.map { if (it == old) id else it } else ids + id
        if (request == null) owner.saveStack(slot, replacement, id)
        else owner.completeReconnect(slot, request, id)
        if (old > 0 && old in ids) releaseUnused(setOf(old))
        if (containers.isNotEmpty()) listen()
        if (isHomeStack(slot)) redraw(slot)
        else owner.showToast("Widget added to pop-up")
        if (request != null && isHomeStack(slot)) owner.showToast("Widget reconnected")
    }

    private fun provider(id: Int): AppWidgetProviderInfo? {
        if (id <= 0) return null
        return runCatching {
            manager.getAppWidgetInfo(id)?.takeIf {
                it.profile == android.os.Process.myUserHandle() && "${it.provider.packageName}|${it.profile}" !in Prefs(owner).hiddenApps
            }
        }.getOrNull()
    }

    private fun redraw(slot: String) {
        containers[slot]?.let {
            render(it, slot)
            stackChanged?.invoke()
        }
    }

    fun releaseUnused(ids: Set<Int>) {
        val used = prefs.hostedWidgetIds()
        ids.filter { it > 0 && it !in used }.forEach { runCatching { host.deleteAppWidgetId(it) } }
    }

    fun clear(slot: String) {
        val ids = owner.stackIds(slot).toSet()
        prefs.edit { stackFields.forEach { remove(stackKey(it, slot)) } }
        releaseUnused(ids)
    }

    internal fun reconnectRow(menu: Actions) {
        val requests = prefs.all.flatMap { (key, value) ->
            if (key != "reconnect" && !key.startsWith("reconnect:")) emptyList()
            else missingWidgets(value as? String).map { key.substringAfter(':', HOME_STACK) to it }
        }
        if (requests.isEmpty()) return
        menu.row("Reconnect widgets   ·   ${requests.size} waiting") {
            val available = manager.installedProviders.filter {
                it.profile == android.os.Process.myUserHandle() &&
                    "${it.provider.packageName}|${it.profile}" !in Prefs(owner).hiddenApps
            }.associateBy { it.provider.flattenToString() }
            Actions(owner, "Reconnect widgets").apply {
                note("Choose each widget to finish Android setup. Switch Home profiles to reconnect widgets on other Homes.")
                for ((slot, request) in requests) {
                    val provider = available[request.provider]
                    val label = provider?.loadLabel(owner.packageManager)?.toString()
                    val place = when (slot) {
                        HOME_STACK -> "Above favourites"
                        BOTTOM_STACK -> "Below favourites"
                        "button:tap", "button:up" -> "Search button"
                        else -> prefs.getString("name:" + slot.removePrefix("folder|"), null) ?: "Pop-up"
                    }
                    row("${label ?: "Unavailable widget"}   ·   $place") {
                        if (provider != null) requestBind(slot, provider, null, request)
                        else owner.showToast("Install or unhide the widget’s app first")
                    }
                }
            }.show()
        }
    }

    fun manageHome() {
        fun summary(slot: String) = when (val count = owner.stackIds(slot).size) {
            0 -> "Add a widget"
            1 -> "1 widget"
            else -> "$count widgets"
        }
        Actions(owner, "Home widgets").apply {
            note("Swipe to switch widgets. Hold a widget to remove it, or hold and drag to resize it.")
            row("Above favourites   ·   ${summary(HOME_STACK)}") { manage(HOME_STACK) }
            row("Below favourites   ·   ${summary(BOTTOM_STACK)}") { manage(BOTTOM_STACK) }
            reconnectRow(this)
            row("Add weekday and weather stack") {
                installPanels()
                stackChanged?.invoke()
            }
            row("Style built-in widgets") { panelStyle() }
        }.show()
    }

    private fun panelStyle() {
        fun update(block: android.content.SharedPreferences.Editor.() -> Unit) {
            prefs.edit(action = block)
            refresh()
        }
        Actions(owner, "Built-in widgets").apply {
            row("Headline word") {
                val edit = android.widget.EditText(owner).apply {
                    setSingleLine()
                    setText(prefs.getString("headline", "Lovely"))
                    selectAll()
                }
                HomeDialog(owner).setTitle("Have a …").setInput(edit)
                    .setPositiveButton("Save") { _, _ ->
                        update { putString("headline", edit.text.toString().trim().take(18)) }
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }
            for ((key, title) in listOf("panelInk" to "Text colour", "panelAccent" to "Highlight colour")) {
                row(title) {
                    chooseColour(owner, title, allowTransparent = false) { colour ->
                        update { if (colour == null) remove(key) else putInt(key, colour) }
                    }
                }
            }
            val markers = prefs.getBoolean("colourMarkers", true)
            row(if (markers) "Use monochrome markers" else "Use coloured markers") {
                update { putBoolean("colourMarkers", !markers) }
            }
            row("Weather and units") { action?.invoke(PanelAction.WEATHER) }
        }.show()
    }

    private fun widgetName(id: Int): String = when (id) {
        DAY_PANEL -> "Weekday"
        WEATHER_PANEL -> "Outlook"
        else -> provider(id)?.loadLabel(owner.packageManager)?.toString() ?: "Unavailable widget"
    }

    // Resolve by ID, not stack position. Unavailable providers can be skipped
    // when rendering, and another widget can move while a sheet is open.
    private fun removeWidget(slot: String, id: Int) {
        val ids = owner.stackIds(slot)
        val index = ids.indexOf(id)
        if (index < 0) return
        if (ids.size == 1 && !prefs.contains(stackKey("reconnect", slot))) {
            clear(slot)
        } else {
            val remaining = ids - id
            val current = prefs.getInt(stackKey("currentWidget", slot), -1)
            val next = when {
                remaining.isEmpty() -> -1
                current in remaining -> current
                else -> remaining[index % remaining.size]
            }
            owner.saveStack(slot, remaining, next)
            if (id > 0) releaseUnused(setOf(id))
        }
        if (isHomeStack(slot)) redraw(slot) else if (ids.size > 1) open(slot)
    }

    fun manage(slot: String = HOME_STACK, pressedId: Int? = null) {
        val ids = owner.stackIds(slot)
        if (pressedId != null && pressedId !in ids) return
        val hostIds = ids.count { it > 0 }
        fun changed() {
            if (isHomeStack(slot)) redraw(slot) else manage(slot)
        }
        val title = pressedId?.let(::widgetName) ?: when (slot) {
            HOME_STACK -> "Above favourites"
            BOTTOM_STACK -> "Below favourites"
            else -> "Pop-up widgets"
        }
        Actions(owner, title).apply {
            if (pressedId != null) {
                row(owner.getString(R.string.remove_widget)) { removeWidget(slot, pressedId) }
                divider()
            }
            if (hostIds < STACK_CAPACITY) row(if (ids.isEmpty()) "Add Android widget" else "Add to stack") {
                chooseProvider(slot)
            }
            if (isHomeStack(slot)) {
                for ((id, title) in listOf(DAY_PANEL to "Weekday", WEATHER_PANEL to "Outlook")) {
                    if (id !in ids) row("Add   ·   $title") {
                        owner.saveStack(slot, ids + id, id)
                        changed()
                    }
                }
            }
            if (ids.isNotEmpty()) {
                row("Size, position and spacing") {
                    editPlacement(owner, slot, containers[slot]?.getChildAt(0) as? WidgetFrame, ::changed)
                }
                row("Background colour") {
                    chooseColour(owner, "Widget background", allowTransparent = true) { colour ->
                        prefs.edit { putInt(stackKey("widgetBackground", slot), colour ?: 0) }
                        changed()
                    }
                }
            }
            if (ids.any(::isPanel)) row("Style built-in widgets") { panelStyle() }
            for ((index, id) in ids.withIndex()) {
                val info = provider(id)
                val name = widgetName(id)
                row("${index + 1}    $name") {
                    Actions(owner, name).apply {
                        row("Show this widget") {
                            owner.saveStack(slot, ids, id)
                            if (isHomeStack(slot)) redraw(slot) else open(slot)
                        }
                        if (index > 0) row("Move to front") {
                            owner.saveStack(slot, listOf(id) + (ids - id), id)
                            changed()
                        }
                        if (info?.configure != null) row("Open widget settings") {
                            runCatching {
                                host.startAppWidgetConfigureActivityForResult(owner, id, 0, CONFIGURE_WIDGET, null)
                            }.onFailure { owner.showToast("Open the provider app to edit this widget") }
                        }
                        if (isHomeStack(slot)) {
                            val other = if (slot == HOME_STACK) BOTTOM_STACK else HOME_STACK
                            val otherIds = owner.stackIds(other)
                            if (id !in otherIds && (id < 0 || otherIds.count { it > 0 } < STACK_CAPACITY)) {
                                row(if (other == BOTTOM_STACK) "Move below favourites" else "Move above favourites") {
                                    owner.saveStack(slot, ids - id, -1)
                                    owner.saveStack(other, otherIds + id, id)
                                    refresh()
                                    stackChanged?.invoke()
                                }
                            }
                        }
                        if (id > 0 || hostIds < STACK_CAPACITY) row("Replace with Android widget") { chooseProvider(slot, id) }
                        row(owner.getString(R.string.remove_widget)) { removeWidget(slot, id) }
                    }.show()
                }
            }
        }.show()
    }

    fun open(slot: String) {
        if (owner.stackIds(slot).isEmpty()) return manage(slot)
        Actions(owner, "Widgets").apply { addTo(this, slot) }.show()
    }

    fun addTo(sheet: Actions, slot: String) {
        val used = owner.stackIds(slot).isNotEmpty()
        if (used) {
            val box = LinearLayout(owner).apply { orientation = LinearLayout.VERTICAL }
            render(box, slot, parentSheet = sheet)
            sheet.content(box)
        }
        sheet.row(if (used) "Manage widgets" else "Add widget", Glyph.WIDGETS) {
            if (used) manage(slot) else chooseProvider(slot)
        }
    }

    private fun render(box: LinearLayout, slot: String, entrance: Int = 0, parentSheet: Actions? = null) {
        box.removeAllViews()
        val available = owner.stackIds(slot).mapNotNull { id ->
            val info = provider(id)
            if (isPanel(id) || info != null) id to info else null
        }
        if (available.isEmpty()) return
        val key = stackKey("currentWidget", slot)
        val index = available.indexOfFirst { it.first == prefs.getInt(key, -1) }.coerceAtLeast(0)
        val (id, info) = available[index]
        val height = if (info == null) 212 else (info.minHeight / owner.resources.displayMetrics.density).roundToInt().coerceIn(72, 280)
        val cycle: ((Int) -> Unit)? = if (available.size < 2) null else { direction ->
            val next = (index + direction + available.size) % available.size
            prefs.edit { putInt(key, available[next].first) }
            render(box, slot, direction, parentSheet)
            if (isHomeStack(slot)) stackChanged?.invoke()
        }
        fun editCurrent() {
            if (parentSheet != null) parentSheet.open { manage(slot, id) }
            else manage(slot, id)
        }
        val frame = WidgetFrame(owner, slot, height, cycle, ::editCurrent)
        val bg = prefs.getInt(stackKey("widgetBackground", slot), 0)
        frame.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(bg)
            cornerRadius = owner.px(18).toFloat()
        }
        frame.clipToOutline = bg != 0
        if (info == null) {
            val ink = when {
                prefs.contains("panelInk") -> prefs.getInt("panelInk", owner.ink)
                android.graphics.Color.alpha(bg) < 160 -> owner.ink
                android.graphics.Color.luminance(bg) < .4f -> -1
                else -> 0xff102025.toInt()
            }
            frame.addView(DayPanel(owner, id, ink) { action?.invoke(it) }, -1, -1)
        } else {
            val widget = runCatching { host.createView(widgetContext, id, info) }.getOrNull() ?: return
            frame.addView(widget, -1, -1)
            widget.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                val density = view.resources.displayMetrics.density
                val w = (view.width / density).toInt()
                val h = (view.height / density).toInt()
                if (w > 0 && h > 0) runCatching {
                    if (Build.VERSION.SDK_INT >= 31)
                        widget.updateAppWidgetSize(android.os.Bundle(), listOf(SizeF(w.toFloat(), h.toFloat())))
                    else {
                        @Suppress("DEPRECATION")
                        widget.updateAppWidgetSize(android.os.Bundle(), w, h, w, h)
                    }
                }
            }
        }
        box.addView(frame)
        frame.place()
        frame.arrive(entrance)
        if (cycle != null) box.addView(TextView(owner).apply {
            gravity = Gravity.CENTER
            text = available.indices.joinToString("   ") { if (it == index) "●" else "○" }
            textSize = 11f
            contentDescription = "Next widget, ${index + 1} of ${available.size}"
            setTextColor(owner.highlight)
            minHeight = owner.px(48)
            setOnClickListener { cycle(1) }
            setOnLongClickListener { editCurrent(); true }
        }, -1, -2)
    }
}

private fun chooseColour(ctx: Context, title: String, allowTransparent: Boolean, chosen: (Int?) -> Unit) {
    Actions(ctx, title).apply {
        row(if (allowTransparent) "Transparent" else "Automatic") { chosen(null) }
        row("Black") { chosen(android.graphics.Color.BLACK) }
        row("White") { chosen(android.graphics.Color.WHITE) }
        row("Accent") { chosen(ctx.accent) }
        row("Custom colour") {
            val input = android.widget.EditText(ctx).apply { hint = "#RRGGBB or #AARRGGBB"; setSingleLine() }
            HomeDialog(ctx).setTitle("Hex colour").setInput(input)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton("Use colour") { _, _ ->
                    val code = input.text.toString().trim().removePrefix("#")
                    val parsed = runCatching { "#$code".toColorInt() }.getOrNull()
                    if (parsed == null || (!allowTransparent && android.graphics.Color.alpha(parsed) < 128)) {
                        ctx.showToast("Enter a visible six or eight digit colour")
                    } else chosen(parsed)
                }.show()
        }
    }.show()
}
