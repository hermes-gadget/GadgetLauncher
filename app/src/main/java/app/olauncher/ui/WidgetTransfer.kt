package app.olauncher.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Process
import androidx.core.content.edit
import app.olauncher.data.Prefs
import org.json.JSONArray
import org.json.JSONObject

internal data class MissingWidget(val provider: String, val position: Int, val selected: Boolean) {
    fun encode() = JSONObject().put("provider", provider).put("position", position).put("selected", selected)

    companion object {
        fun decode(json: JSONObject) = MissingWidget(json.getString("provider"), json.getInt("position"),
            json.getBoolean("selected"))
    }
}

internal fun missingWidgets(raw: String?): List<MissingWidget> {
    if (raw.isNullOrEmpty()) return emptyList()
    val items = JSONArray(raw)
    return List(items.length()) { MissingWidget.decode(items.getJSONObject(it)) }
}

internal fun List<MissingWidget>.encoded() =
    if (isEmpty()) null else JSONArray(map { it.encode() }).toString()

internal fun Context.widgetProviders(): Map<Int, String> {
    val manager = AppWidgetManager.getInstance(this)
    val hidden = Prefs(this).hiddenApps
    return personal.hostedWidgetIds().mapNotNull { id ->
        val provider = runCatching { manager.getAppWidgetInfo(id) }.getOrNull() ?: return@mapNotNull null
        if (provider.profile != Process.myUserHandle() || "${provider.provider.packageName}|${provider.profile}" in hidden)
            return@mapNotNull null
        id to provider.provider.flattenToString()
    }.toMap()
}

/** Widget IDs belong to a host. Files only carry components and built-in panel names.
 * A per-provider occurrence number allows two copies of a widget in the same stack. */
internal class WidgetTransfer(providers: Map<Int, String>) {
    private val byId = buildMap {
        put(DAY_PANEL, "weekday")
        put(WEATHER_PANEL, "outlook")
        for ((component, entries) in providers.entries.groupBy { it.value }) {
            entries.sortedBy { it.key }.forEachIndexed { i, entry -> put(entry.key, "$component#$i") }
        }
    }
    private val byName = byId.entries.associate { it.value to it.key }

    fun export(values: Map<String, *>): JSONObject {
        val stacks = JSONObject()
        for ((key, value) in values) {
            if (!isWidgetList(key)) continue
            val selected = values[key.replaceFirst("widgets", "currentWidget")]
            val ids = widgetIds(value as? String)
            val items = ids.mapNotNull { id -> byId[id]?.let { it to (id == selected) } }.toMutableList()
            val requests = missingWidgets(values[key.replaceFirst("widgets", "reconnect")] as? String)
            for (request in requests.sortedBy { it.position }) {
                if (items.count { '#' in it.first } >= STACK_CAPACITY) break
                val token = generateSequence(0) { it + 1 }.map { "${request.provider}#$it" }
                    .first { name -> items.none { it.first == name } }
                items.add(request.position.coerceIn(0, items.size), token to request.selected)
            }
            if (items.isEmpty()) continue
            stacks.put(key, JSONObject().put("items", JSONArray(items.map { it.first }))
                .put("selected", items.indexOfFirst { it.second }))
        }
        return stacks
    }

    fun restore(stacks: JSONObject, destination: MutableMap<String, Any>, validKey: (String) -> Boolean) {
        require(stacks.length() <= 512)
        for (key in stacks.keys()) {
            require(isWidgetList(key) && validKey(key))
            val spec = stacks.getJSONObject(key)
            val items = spec.getJSONArray("items")
            require(items.length() in 1..STACK_CAPACITY + 2)
            val selected = spec.getInt("selected")
            require(selected in -1 until items.length())
            val names = List(items.length()) { items.get(it) as String }
            require(names.distinct().size == names.size)
            require(names.count { it != "weekday" && it != "outlook" } <= STACK_CAPACITY)
            val pending = mutableListOf<MissingWidget>()
            val ids = names.mapIndexedNotNull { index, name ->
                byName[name] ?: run {
                    val component = name.substringBeforeLast('#')
                    require(component.length in 3..512 && component.none { it.isWhitespace() || it.isISOControl() || it == '#' })
                    require(name.substringAfterLast('#').toIntOrNull() in 0..4096)
                    val parsed = requireNotNull(ComponentName.unflattenFromString(component))
                    require(parsed.packageName.isNotEmpty() && parsed.flattenToString() == component)
                    pending.add(MissingWidget(component, index, index == selected))
                    null
                }
            }
            destination[key] = ids.joinToString(",")
            destination[key.replaceFirst("widgets", "currentWidget")] = names.getOrNull(selected)?.let(byName::get) ?: -1
            pending.encoded()?.let { destination[key.replaceFirst("widgets", "reconnect")] = it }
        }
    }
}

/** Reinsert in the original order even when the user binds the last widget first. */
internal fun Context.completeReconnect(slot: String, request: MissingWidget, id: Int) {
    val key = stackKey("reconnect", slot)
    val missing = missingWidgets(personal.getString(key, null))
    val position = request.position - missing.count { it.position < request.position }
    val ids = stackIds(slot).toMutableList()
    ids.add(position.coerceIn(0, ids.size), id)
    personal.edit {
        putString(stackKey("widgets", slot), ids.joinToString(","))
        putString(key, (missing - request).encoded())
        if (request.selected) putInt(stackKey("currentWidget", slot), id)
    }
}
