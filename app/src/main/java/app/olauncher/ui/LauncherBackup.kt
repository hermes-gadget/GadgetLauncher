package app.olauncher.ui

import android.content.Context
import android.content.SharedPreferences
import android.view.Gravity
import androidx.core.content.edit
import app.olauncher.data.AppSuggestions
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.favouriteKeys
import app.olauncher.data.launcherPrefs
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.InputStream

private const val FORMAT = "GadgetLauncher"
private const val LIMIT = 2 * 1024 * 1024
private val idPattern = Regex("[a-zA-Z0-9_-]{1,64}")
private val profileKey = Regex("profile:([a-zA-Z0-9_-]{1,64}):(.+)")
private val swipeKey = Regex("(APP_NAME|APP_PACKAGE|APP_USER|APP_ACTIVITY_CLASS_NAME|IS_SHORTCUT|SHORTCUT_ID)_SWIPE_(LEFT|RIGHT)")
private val appKey = Regex("(CLOCK|CALENDAR|SCREEN_TIME)_APP_(PACKAGE|USER|CLASS_NAME)")
private val alignments = setOf(Gravity.START, Gravity.END, Gravity.CENTER)
private val baseFlags = setOf("AUTO_SHOW_KEYBOARD", "OPEN_SINGLE_MATCH", "BOLD_FONT", "STATUS_BAR",
    "SWIPE_LEFT_ENABLED", "SWIPE_RIGHT_ENABLED", "HOME_BOTTOM_ALIGNMENT")
private val localFlags = setOf("battery", "dimSearch", "colourMarkers", "hideRail", "hideAdd", "hideButton",
    "tint", "icons", "dots", "fillIconGaps", "fahrenheit")
private val rowFields = setOf("widgets", "currentWidget", "reconnect")

private enum class Field { TEXT, SET, FLAG, NUMBER, SCALE, TIME, ACTION, STACK }

private fun stackName(key: String): String? {
    val field = key.substringBefore(':')
    if (field !in stackFields) return null
    val slot = key.substringAfter(':', HOME_STACK)
    return field.takeIf { ':' !in key || slot == BOTTOM_STACK || slot == "button:tap" ||
        slot == "button:up" || slot.startsWith("folder|") }
}

/** List the settings that may travel. Ignore runtime state, host IDs, caches and permissions. */
private fun field(key: String, base: Boolean): Field? {
    if (key.startsWith("profile:")) {
        val local = profileKey.matchEntire(key)?.groupValues?.get(2) ?: return null
        if (local !in (if (base) homeFields else homeStacks)) return null
        return field(local, base)
    }
    if (base) return when {
        key in baseFlags || key.startsWith("IS_SHORTCUT_") && (key in favouriteKeys || swipeKey.matches(key)) -> Field.FLAG
        key in setOf("HOME_ALIGNMENT", "APP_LABEL_ALIGNMENT", "APP_THEME", "DATE_TIME_VISIBILITY") -> Field.NUMBER
        key == "TEXT_SIZE_SCALE" -> Field.SCALE
        key in favouriteKeys && key.startsWith("UNTIL_") -> Field.TIME
        key in favouriteKeys && key.startsWith("RIGHT_ACTION_") -> Field.ACTION
        key == "HIDDEN_APPS" -> Field.SET
        key in favouriteKeys || swipeKey.matches(key) || appKey.matches(key) || key == ACTIVE_HOME ||
            key.startsWith(HOME_NAME) && key.removePrefix(HOME_NAME).matches(idPattern) ||
            key.startsWith("label|") || key.startsWith("shortcut:") -> Field.TEXT
        else -> null
    }
    val stack = stackName(key)
    return when {
        stack != null -> if (stack in rowFields) Field.STACK else Field.NUMBER
        key in localFlags || key.startsWith("listed:") -> Field.FLAG
        key in setOf("size", "iconSize", "spacing", "palette", "customAccent", "tintAmount", "panelInk", "panelAccent") -> Field.NUMBER
        key in setOf("folderIds", "audioApps", "pause") || key.startsWith("folder|") -> Field.SET
        key.startsWith(COMMAND_PREFIX) && validCommand(key.removePrefix(COMMAND_PREFIX)) -> Field.ACTION
        key in setOf("font", "clock", "clockLayout", "themeName", "savedThemes", "iconStyle", "iconPack",
            "tap", "up", "headline") || key.startsWith("icon|") || key.startsWith("name:") -> Field.TEXT
        else -> null
    }
}

private fun readNumber(key: String, value: Any): Int {
    val number = value as Int
    val valid = when (key.substringBefore(':')) {
        "HOME_ALIGNMENT", "APP_LABEL_ALIGNMENT" -> number in alignments
        "APP_THEME" -> number in setOf(-1, 1, 2)
        "DATE_TIME_VISIBILITY" -> number in -1..3
        "size" -> number in 14..28
        "iconSize" -> number in 24..44
        "spacing" -> number in 48..70
        "palette" -> number in Palette.entries.indices
        "widgetHeight" -> number in 0..520
        "widgetWidth" -> number in 40..100
        "widgetGap" -> number in 0..120
        "tintAmount", "widgetOffset" -> number in 0..100
        else -> true // ARGB colours
    }
    require(valid)
    return number
}

private fun strings(list: JSONArray): Set<String> {
    require(list.length() <= 4096)
    return List(list.length()) { (list.get(it) as String).also { text -> require(text.length <= 4096) } }.toSet()
}

private fun readFields(json: JSONObject, base: Boolean): MutableMap<String, Any> {
    require(json.length() <= 12000)
    val result = mutableMapOf<String, Any>()
    for (key in json.keys()) {
        require(key.length <= 4096 && key.none { it.isISOControl() })
        val value = json.get(key)
        val local = profileKey.matchEntire(key)?.groupValues?.get(2) ?: key
        result[key] = when (requireNotNull(field(key, base))) {
            Field.NUMBER -> readNumber(local, value)
            Field.SCALE -> (value as Number).toFloat().also { require(it in 0.5f..2f) }
            Field.FLAG -> value as Boolean
            Field.TIME -> {
                require(value is Int || value is Long)
                (value as Number).toLong().also { require(it > 0) }
            }
            Field.SET -> strings(value as JSONArray)
            Field.ACTION -> requireNotNull(QuickAction.decode(value as String)).encode()
            Field.STACK -> error("Widget IDs cannot be imported")
            Field.TEXT -> (value as String).also { text ->
                if (local == "savedThemes") ThemeFile.decode(text) else require(text.length <= 4096)
                when (local) {
                    "font", "clock" -> require(text in typefaces || FontSlot.entries.any { it.key == text })
                    "iconStyle" -> IconStyle.valueOf(text)
                    "clockLayout" -> ClockLayout.valueOf(text)
                }
            }
        }
    }
    return result
}

private fun portable(values: Map<String, *>, base: Boolean): JSONObject = JSONObject().apply {
    values.forEach { (key, value) ->
        val type = field(key, base)
        if (type != null && type != Field.STACK) put(key, if (value is Set<*>) JSONArray(value.toList()) else value)
    }
}

internal class LauncherBackup private constructor(
    private val base: Map<String, Any>, private val personal: Map<String, Any>, private val suggestions: Set<String>
) {
    val homes = base.keys.count { it.startsWith(HOME_NAME) }
    val favourites = (1..Constants.MAX_FAVOURITES).count {
        ("FOLDER_ID_$it" in base || !(base["APP_PACKAGE_$it"] as? String).isNullOrBlank()) &&
            (base["UNTIL_$it"] as? Long ?: Long.MAX_VALUE) > System.currentTimeMillis()
    }
    val folders = (personal["folderIds"] as? Set<*>)?.size ?: 0
    val reconnect = personal.entries.sumOf { (key, value) ->
        val local = profileKey.matchEntire(key)?.groupValues?.get(2) ?: key
        if (stackName(local) == "reconnect") missingWidgets(value as? String).size else 0
    }

    private fun replace(store: SharedPreferences, isBase: Boolean, fields: Map<String, Any>) {
        val old = store.all
        store.edit {
            for (key in old.keys) if (field(key, isBase) != null) remove(key)
            fields.forEach { (key, value) -> writeValue(key, value) }
            // Never reveal apps hidden on the receiving device.
            if (isBase) {
                val hidden = (old["HIDDEN_APPS"] as? Set<*>).orEmpty() + (fields["HIDDEN_APPS"] as? Set<*>).orEmpty()
                putStringSet("HIDDEN_APPS", hidden.filterIsInstance<String>().toSet())
            }
        }
    }

    /** Called on the main thread only after the user accepts a fully parsed preview. */
    fun restore(ctx: Context): Set<Int> {
        check(ctx.personal.getInt("pendingWidget", -1) <= 0)
        val old = ctx.personal.hostedWidgetIds()
        replace(ctx.launcherPrefs, true, base)
        replace(ctx.personal, false, personal)
        AppSuggestions(ctx).choose(suggestions)
        ctx.getSharedPreferences("before_monochrome", Context.MODE_PRIVATE).edit { clear() }
        Prefs(ctx).expireFavourites()
        invalidateIcons()
        return old - ctx.personal.hostedWidgetIds()
    }

    companion object {
        fun export(ctx: Context, providers: Map<Int, String> = ctx.widgetProviders()): ByteArray {
            val settings = portable(ctx.launcherPrefs.all, true)
                .put(ACTIVE_HOME, ctx.activeHome)
            HomeProfiles(ctx).names.forEach { (id, name) -> settings.put(HOME_NAME + id, name) }
            val values = ctx.personal.all
            val bytes = JSONObject().put("format", FORMAT).put("version", 1)
                .put("settings", settings).put("personal", portable(values, false))
                .put("stacks", WidgetTransfer(providers).export(values))
                .put("suggestions", JSONArray(AppSuggestions(ctx).selected.toList()))
                .toString().toByteArray(Charsets.UTF_8)
            // Avoid creating a file we cannot subsequently import.
            read(bytes.inputStream(), providers)
            return bytes
        }

        fun read(input: InputStream, providers: Map<Int, String>): LauncherBackup {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(count > 0 && bytes.size() + count <= LIMIT)
                bytes.write(buffer, 0, count)
            }
            val parser = JSONTokener(bytes.toString("UTF-8"))
            val root = parser.nextValue() as JSONObject
            require(parser.nextClean() == '\u0000' && root.get("format") == FORMAT && root.get("version") == 1)
            val base = readFields(root.getJSONObject("settings"), true)
            val local = readFields(root.getJSONObject("personal"), false)
            val names = base.filterKeys { it.startsWith(HOME_NAME) }
            val active = base[ACTIVE_HOME] as String
            require(HOME_NAME + DEFAULT_HOME in names && HOME_NAME + active in names)
            require(names.values.all { it is String && it.isNotBlank() && it.length <= 36 && it.none(Char::isISOControl) })
            require(names.values.map { (it as String).lowercase() }.distinct().size == names.size)
            WidgetTransfer(providers).restore(root.getJSONObject("stacks"), local) { field(it, false) == Field.STACK }
            for (key in base.keys + local.keys) {
                val id = profileKey.matchEntire(key)?.groupValues?.get(1) ?: continue
                require(id != active && HOME_NAME + id in names)
            }
            (local["folderIds"] as? Set<*>)?.forEach { id ->
                require(id is String && id.matches(idPattern) && (local["name:$id"] as? String)?.isNotBlank() == true)
            }
            return LauncherBackup(base, local, strings(root.getJSONArray("suggestions")))
        }
    }
}
