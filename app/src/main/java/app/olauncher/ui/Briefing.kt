package app.olauncher.ui

import app.olauncher.R
import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import android.provider.CalendarContract
import android.provider.CalendarContract.Instances
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import app.olauncher.helper.showToast
import kotlinx.coroutines.*
import app.olauncher.data.Prefs
import app.olauncher.data.Constants.DateTime
import java.util.Date

internal class Briefing(
    private val owner: HomeFragment,
    private val container: () -> LinearLayout,
    private val updateNotifications: () -> Unit
) {
    private val ctx get() = owner.requireContext()
    private val prefs get() = ctx.personal
    private val place get() = WeatherPlace.decode(prefs.getString("place", null))
    private var refresh: Job? = null
    private var lookup: Job? = null
    private val permission = owner.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        prefs.edit { putBoolean("agenda", it) }
        render()
        if (!it) ctx.showToast("Agenda is off. Calendar access is required to show events.")
    }

    fun settings() {
        Actions(ctx, "At a glance").apply {
            val base = Prefs(ctx)
            val mode = ctx.effectiveDateTime(base)
            val clock = DateTime.isTimeVisible(mode)
            val date = DateTime.isDateVisible(mode)
            fun change(time: Boolean, day: Boolean) {
                base.dateTimeVisibility = DateTime.visible(time, day)
                owner.refreshHomeLayout()
                settings()
            }
            row("Clock   ·   " + if (clock) "On" else "Off") { change(!clock, date) }
            row("Date   ·   " + if (date) "On" else "Off") { change(clock, !date) }
            val battery = prefs.getBoolean("battery", !base.showStatusBar)
            row("Battery percentage   ·   " + if (battery) "On" else "Off") {
                prefs.edit { putBoolean("battery", !battery) }
                owner.refreshHomeLayout()
            }
            val agenda = prefs.getBoolean("agenda", false) && hasCalendarAccess()
            row(if (agenda) "Hide agenda" else "Show next 24 hours") {
                if (agenda) {
                    prefs.edit { putBoolean("agenda", false) }
                    render()
                } else permission.launch(Manifest.permission.READ_CALENDAR)
            }
            if (agenda) row("Filter calendars") { chooseCalendars() }
            row("Weather   ·   " + (place?.label ?: prefs.getString("city", "Off"))) { cityDialog() }
            if (place != null) {
                val fahrenheit = prefs.getBoolean("fahrenheit", false)
                row("Temperature   ·   " + if (fahrenheit) "°F" else "°C") {
                    prefs.edit { putBoolean("fahrenheit", !fahrenheit) }
                    render()
                    owner.widgets.updatePanels()
                }
            }
            val enabled = ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx)
            note("Notification access lets Android share notifications with this launcher. Previews, replies and player controls stay on this device.")
            for ((key, title) in listOf("previews" to "Previews and replies", "mediaControls" to "Player controls")) {
                val selected = prefs.getBoolean(key, true)
                row("$title   ·   " + if (selected && enabled) "On" else "Off") {
                    prefs.edit { putBoolean(key, !enabled || !selected) }
                    if (!enabled) {
                        prefs.edit { putBoolean(if (key == "previews") "mediaControls" else "previews", false) }
                        openNotificationSettings()
                    }
                    updateNotifications()
                }
            }
            row("Manage Android notification access") { openNotificationSettings() }
        }.show()
    }

    private fun openNotificationSettings() {
        runCatching { owner.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            .onFailure { ctx.showToast("Notification access unavailable") }
    }

    fun weather() {
        val city = place ?: return cityDialog()
        details(city, prefs.cachedForecast(), prefs.getLong("weatherTime", 0))
    }

    private fun cityDialog() {
        val city = EditText(ctx).apply {
            hint = "City or postcode"
            setSingleLine()
            setText(place?.name ?: prefs.getString("city", ""))
            selectAll()
        }
        HomeDialog(ctx).setTitle("Local weather")
            .setMessage("Open-Meteo receives your search and the coordinates of the place you select. No GPS required.")
            .setInput(city).setNeutralButton("Turn off") { _, _ -> changeCity(null) }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Find places") { _, _ ->
                val name = city.text.toString().trim()
                if (name.length >= 2) findPlaces(name) else ctx.showToast("Enter at least two letters")
            }.show()
    }

    private fun findPlaces(name: String) {
        lookup?.cancel()
        val progress = HomeDialog(ctx).setTitle("Finding $name…")
            .setNegativeButton(android.R.string.cancel) { _, _ -> lookup?.cancel() }
            .setOnCancelListener { lookup?.cancel() }.show()
        lookup = owner.viewLifecycleOwner.lifecycleScope.launch {
            val matches = try {
                withContext(Dispatchers.IO) { runCatching { WeatherPlace.search(name) }.getOrNull() }
            } finally {
                progress.dismiss()
            }
            if (!owner.isResumed) return@launch
            if (matches.isNullOrEmpty()) {
                ctx.showToast(if (matches == null) "Could not reach Open-Meteo" else "No matching places")
                return@launch
            }
            val names = matches.map { item ->
                if (matches.count { it.label == item.label } > 1) "${item.label}  (${item.lat}, ${item.lon})" else item.label
            }
            HomeDialog(ctx).setTitle("Choose a place")
                .setItems(names.toTypedArray()) { _, i -> changeCity(matches[i]) }
                .setNegativeButton(android.R.string.cancel, null).show()
        }
    }

    private fun changeCity(city: WeatherPlace?) {
        prefs.edit {
            putString("place", city?.encode())
            remove("city")
            remove("forecast")
            remove("weatherTime")
            remove("weatherAttempt")
        }
        render()
        owner.widgets.updatePanels()
    }

    private fun line(label: String, click: () -> Unit): TextView {
        val textView = TextView(ctx).apply {
            text = label
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            minHeight = ctx.px(48)
            setTextColor(ctx.ink)
            setOnClickListener { click() }
        }
        container().addView(textView, -1, -2)
        return textView
    }

    private fun hasCalendarAccess() =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    private fun chooseCalendars() {
        val resolver = ctx.contentResolver
        owner.viewLifecycleOwner.lifecycleScope.launch {
            val choices = withContext(Dispatchers.IO) {
                val result = linkedMapOf<String, String>()
                runCatching {
                    resolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(
                        CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME
                    ), "visible=1", null, null)?.use { cursor ->
                        while (cursor.moveToNext()) result[cursor.getString(0)] = cursor.getString(1).orEmpty()
                    }
                }
                result
            }
            if (!owner.isResumed) return@launch
            if (choices.isEmpty()) return@launch ctx.showToast("No visible calendars")
            val excluded = prefs.getStringSet("excludedCalendars", emptySet()).orEmpty()
            val ids = choices.keys.toList()
            val checked = BooleanArray(ids.size) { ids[it] !in excluded }
            HomeDialog(ctx).setTitle("Calendars to show")
                .setMultiChoiceItems(choices.values.toTypedArray(), checked) { _, i, selected -> checked[i] = selected }
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Save") { _, _ ->
                    prefs.edit { putStringSet("excludedCalendars", updateSelection(excluded, ids, BooleanArray(ids.size) { !checked[it] })) }
                    render()
                }.show()
        }
    }

    private fun events(context: Context): List<Pair<Long, String>> {
        val now = System.currentTimeMillis()
        val result = mutableListOf<Pair<Long, String>>()
        val timeFormat = DateFormat.getTimeFormat(context)
        val excluded = context.personal.getStringSet("excludedCalendars", emptySet()).orEmpty()
        runCatching {
            Instances.query(context.contentResolver,
                arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.ALL_DAY,
                    Instances.SELF_ATTENDEE_STATUS, Instances.STATUS, Instances.CALENDAR_ID),
                now, now + 86_400_000L)?.use { cursor ->
                while (result.size < 3 && cursor.moveToNext()) {
                    if (cursor.getString(6) in excluded || cursor.getInt(4) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED ||
                        cursor.getInt(5) == CalendarContract.Events.STATUS_CANCELED) continue
                    val begin = cursor.getLong(2)
                    val time = when {
                        cursor.getInt(3) == 1 -> "All day"
                        begin <= now -> "Now"
                        android.text.format.DateUtils.isToday(begin) -> timeFormat.format(Date(begin))
                        else -> "Tomorrow, " + timeFormat.format(Date(begin))
                    }
                    val title = cursor.getString(1).orEmpty().ifBlank { "Calendar event" }
                    result.add(cursor.getLong(0) to "$time   ·   $title")
                }
            }
        }
        return result
    }

    fun stop() {
        refresh?.cancel()
        lookup?.cancel()
    }

    fun render(force: Boolean = false) {
        refresh?.cancel()
        container().removeAllViews()
        val context = ctx.applicationContext
        refresh = owner.viewLifecycleOwner.lifecycleScope.launch {
            if (prefs.getBoolean("agenda", false) && hasCalendarAccess()) {
                val events = withContext(Dispatchers.IO) { events(context) }
                if (hasCalendarAccess()) for ((id, title) in events) line(title) {
                    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, id)
                    runCatching { owner.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        .onFailure { ctx.showToast("Calendar unavailable") }
                }
            }
            val city = place
            if (city != null) showWeather(city, force)
            else prefs.getString("city", null)?.let { name -> line("Choose a location for $name") { cityDialog() } }
        }
    }

    private suspend fun showWeather(city: WeatherPlace, force: Boolean) {
        val now = System.currentTimeMillis()
        var updated = prefs.getLong("weatherTime", 0)
        var data = prefs.cachedForecast()
        val weatherRow = line("") { cityDialog() }
        weatherRow.visibility = if (owner.widgets.showingWeather) android.view.View.GONE else android.view.View.VISIBLE
        fun display(forecast: Forecast?, stale: Boolean) {
            weatherRow.text = if (forecast == null) "${city.name}   ·   Weather unavailable. Tap to retry"
            else "${city.name}   ${forecast.current}\n${forecast.days.first().temperatures}   ·   " +
                (if (stale) "Saved   ·   " else "") + "Open-Meteo"
            weatherRow.setOnClickListener { details(city, forecast, updated) }
        }
        val expired = data == null || now - updated !in 0..1_800_000L
        display(data, expired)
        if (!force && (!expired || now - prefs.getLong("weatherAttempt", 0) in 0..120_000L)) return
        if (data == null) weatherRow.text = ctx.getString(R.string.checking_weather, city.name)
        val fahrenheit = prefs.getBoolean("fahrenheit", false)
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val raw = city.forecast()
                Forecast.parse(raw, fahrenheit) to raw.toString()
            }.getOrNull()
        }
        prefs.edit {
            putLong("weatherAttempt", now)
            if (result != null) {
                data = result.first
                updated = now
                putString("forecast", result.second)
                putLong("weatherTime", updated)
            }
        }
        display(data, result == null)
        owner.widgets.updatePanels()
    }

    private fun details(city: WeatherPlace, forecast: Forecast?, updated: Long) {
        Actions(ctx, city.label).apply {
            if (forecast != null) {
                val stamp = Date(updated)
                note("${forecast.current}   ·   Updated ${DateFormat.getDateFormat(ctx).format(stamp)} ${DateFormat.getTimeFormat(ctx).format(stamp)}")
                if (forecast.atmosphere.isNotEmpty()) note(forecast.atmosphere)
                for (day in forecast.days) {
                    val chance = day.rain?.let { "   ·   $it% precipitation" }.orEmpty()
                    note("${day.label}    ${day.temperatures}\n${day.conditions}$chance")
                }
            } else note("Could not get a forecast. Check the connection and try again.")
            row("Refresh") { render(force = true) }
            row("Choose another place") { cityDialog() }
            row("Turn off weather") { changeCity(null) }
            row("Weather data by Open-Meteo") {
                runCatching { owner.startActivity(Intent(Intent.ACTION_VIEW, "https://open-meteo.com/".toUri())) }
            }
        }.show()
    }
}
