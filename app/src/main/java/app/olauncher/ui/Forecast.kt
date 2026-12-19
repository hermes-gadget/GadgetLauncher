package app.olauncher.ui

import android.net.Uri
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

internal data class WeatherPlace(val name: String, val area: String, val lat: Double, val lon: Double) {
    init {
        require(name.isNotBlank() && lat in -90.0..90.0 && lon in -180.0..180.0)
    }

    val label get() = listOf(name, area).filter { it.isNotBlank() }.joinToString(", ")
    fun encode() = JSONObject().put("name", name).put("area", area)
        .put("latitude", lat).put("longitude", lon).toString()

    companion object {
        fun decode(raw: String?) = raw?.let {
            runCatching {
                val place = JSONObject(it)
                WeatherPlace(place.getString("name"), place.getString("area"),
                    place.getDouble("latitude"), place.getDouble("longitude"))
            }.getOrNull()
        }

        fun matches(data: JSONObject): List<WeatherPlace> {
            val results = data.optJSONArray("results") ?: return emptyList()
            return (0 until results.length()).mapNotNull { n ->
                runCatching {
                    val place = results.getJSONObject(n)
                    val name = place.getString("name")
                    val area = listOf("admin2", "admin1", "country").map { place.optString(it) }
                        .filter { it.isNotBlank() && it != name }.distinct().joinToString(", ")
                    WeatherPlace(name, area, place.getDouble("latitude"), place.getDouble("longitude"))
                }.getOrNull()
            }.distinct()
        }

        fun search(name: String) = matches(fetchWeather(
            "https://geocoding-api.open-meteo.com/v1/search?count=12&name=${Uri.encode(name)}"
        ))
    }

    fun forecast() = fetchWeather(
        "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&timezone=auto" +
            "&forecast_days=7&current=temperature_2m,weather_code,relative_humidity_2m,cloud_cover" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
    )
}

private fun fetchWeather(address: String): JSONObject {
    val connection = (URL(address).openConnection() as HttpURLConnection).apply {
        connectTimeout = 5000
        readTimeout = 5000
        instanceFollowRedirects = false
    }
    return try {
        connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
    } finally {
        connection.disconnect()
    }
}

internal data class Forecast(
    val temperature: String, val sky: String, val days: List<Day>,
    val humidity: Int? = null, val cloudCover: Int? = null
) {
    val atmosphere get() = listOfNotNull(
        humidity?.let { "$it% humidity" }, cloudCover?.let { "$it% cloud cover" }
    ).joinToString("   ·   ")
    val current get() = "$temperature   $sky"
    data class Day(val label: String, val conditions: String, val temperatures: String, val rain: Int?)

    companion object {
        private fun condition(code: Int) = when (code) {
            0 -> "Clear"
            1 -> "Mostly clear"
            2 -> "Partly cloudy"
            3 -> "Overcast"
            45, 48 -> "Fog"
            in 51..55 -> "Drizzle"
            56, 57, 66, 67 -> "Freezing rain"
            in 61..65 -> "Rain"
            in 71..77, 85, 86 -> "Snow"
            in 80..82 -> "Showers"
            95, 96, 99 -> "Thunderstorms"
            else -> "Unknown"
        }

        fun parse(raw: JSONObject, fahrenheit: Boolean = false): Forecast {
            fun temperature(c: Double) = (if (fahrenheit) c * 1.8 + 32 else c).roundToInt()
            val now = raw.getJSONObject("current")
            val daily = raw.getJSONObject("daily")
            val dates = daily.getJSONArray("time")
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            val weekday = SimpleDateFormat("EEE d MMM", Locale.getDefault())
            val days = (0 until minOf(7, dates.length())).map { i ->
                val date = requireNotNull(fmt.parse(dates.getString(i)))
                val high = temperature(daily.getJSONArray("temperature_2m_max").getDouble(i))
                val low = temperature(daily.getJSONArray("temperature_2m_min").getDouble(i))
                val chance = daily.optJSONArray("precipitation_probability_max")
                    ?.optInt(i, -1)?.takeIf { it in 0..100 }
                Day(weekday.format(date), condition(daily.getJSONArray("weather_code").getInt(i)),
                    "$high° / $low°", chance)
            }
            require(days.isNotEmpty())
            val unit = if (fahrenheit) "F" else "C"
            // Cached forecasts from earlier builds and some forecast models omit these fields.
            fun percent(key: String) = now.optInt(key, -1).takeIf { it in 0..100 }
            return Forecast("${temperature(now.getDouble("temperature_2m"))}°$unit",
                condition(now.getInt("weather_code")), days, percent("relative_humidity_2m"), percent("cloud_cover"))
        }
    }
}

internal fun android.content.SharedPreferences.cachedForecast() = runCatching {
    Forecast.parse(JSONObject(getString("forecast", null) ?: ""), getBoolean("fahrenheit", false))
}.getOrNull()
