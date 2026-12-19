package app.olauncher.ui

import android.app.AlarmManager
import android.content.Context
import androidx.core.view.ViewCompat
import androidx.core.graphics.withTranslation
import app.olauncher.R
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import androidx.core.graphics.ColorUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

// Android host IDs are positive. These two local views never go through AppWidgetManager.
internal const val DAY_PANEL = -101
internal const val WEATHER_PANEL = -102
internal fun isPanel(id: Int) = id == DAY_PANEL || id == WEATHER_PANEL

/** Both battery counters use micro-units. Ignore unsupported properties, charging
 * current and implausible rates, including counters reported in the wrong units. */
internal fun dischargeEstimate(remainingMicroAh: Int, averageMicroA: Int): String? {
    if (remainingMicroAh <= 0 || averageMicroA >= 0 || averageMicroA == Int.MIN_VALUE) return null
    val minutes = remainingMicroAh * 60L / -averageMicroA
    if (minutes !in 1..(7 * 24 * 60L)) return null
    val hours = minutes / 60
    val duration = when {
        hours == 0L -> "$minutes min"
        hours >= 12 || minutes % 60 < 5 -> "${hours}h"
        else -> "${hours}h ${minutes % 60} min"
    }
    return "About $duration left at current use"
}

internal data class DayFacts(
    val time: String, val weekday: String, val date: String, val longDate: String,
    val alarm: String, val battery: String, val charging: String,
    val place: String?, val forecast: Forecast?, val stale: Boolean
) {
    companion object {
        fun read(context: Context): DayFacts {
            val now = Date()
            val prefs = context.personal
            val time = DateFormat.getTimeFormat(context)
            fun format(pattern: String, day: Date = now) = SimpleDateFormat(pattern, Locale.getDefault()).format(day)
            val next = context.getSystemService(AlarmManager::class.java).nextAlarmClock
            val alarm = next?.let {
                val date = Date(it.triggerTime)
                "${format("EEE", date)}  ${time.format(date)}"
            } ?: "No alarm set"
            val battery = context.getSystemService(BatteryManager::class.java)
            val level = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val charging = when {
                level == 100 -> "Fully charged"
                !battery.isCharging -> dischargeEstimate(
                    battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER),
                    battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)
                ) ?: "On battery"
                else -> {
                    val left = if (Build.VERSION.SDK_INT >= 28) battery.computeChargeTimeRemaining() else -1L
                    if (left > 60000L) "Charging  ·  ${left / 60000L} min to full" else "Charging"
                }
            }
            return DayFacts(
                time.format(now), format("EEEE"), format("d MMM"), format("d MMMM yyyy"), alarm,
                if (level in 0..100) "$level%" else "—", charging, WeatherPlace.decode(prefs.getString("place", null))?.name,
                prefs.cachedForecast(), now.time - prefs.getLong("weatherTime", 0) !in 0..1_800_000L
            )
        }
    }
}

internal enum class PanelAction { WEATHER, SEARCH, CLOCK, DATE, BATTERY }

/** A pair of locally drawn, live widget faces for people without a widget editor. */
internal class DayPanel(
    context: Context, val idInStack: Int, private val colour: Int,
    private val action: (PanelAction) -> Unit
) : View(context) {
    private val prefs = context.personal
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val heavy = Typeface.create("sans-serif-black", Typeface.BOLD)
    private val condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outlines = android.graphics.Path()
    private val textScale = resources.configuration.fontScale.coerceIn(.9f, 1.4f)
    private var facts = DayFacts.read(context)
    private var nextAction = PanelAction.WEATHER
    private val accent get() = prefs.getInt("panelAccent", colour)
    private val scale get() = min(width / 276f, height / 214f)
    private val panelTop get() = (height - 214f * scale) / 2

    init {
        // Render the infrequently updated outlined type with coverage antialiasing.
        // Some Android GPU backends rasterise thin stroked text paths with hard edges.
        if (idInStack == DAY_PANEL) setLayerType(LAYER_TYPE_SOFTWARE, null)
        isFocusable = true
        setOnClickListener {
            val requested = nextAction
            nextAction = PanelAction.WEATHER
            action(requested)
        }
        fun shortcut(label: Int, target: PanelAction) {
            ViewCompat.addAccessibilityAction(this, context.getString(label)) { _, _ ->
                action(target)
                true
            }
        }
        shortcut(R.string.panel_weather, PanelAction.WEATHER)
        shortcut(R.string.panel_clock, PanelAction.CLOCK)
        shortcut(R.string.panel_date, PanelAction.DATE)
        shortcut(R.string.panel_battery, PanelAction.BATTERY)
        if (idInStack == WEATHER_PANEL) shortcut(R.string.search_apps, PanelAction.SEARCH)
        updateDescription()
    }

    fun update() {
        facts = DayFacts.read(context)
        updateDescription()
        invalidate()
    }

    private fun updateDescription() {
        contentDescription = with(facts) {
            listOfNotNull(weekday, longDate, time, "Alarm, $alarm", "Battery $battery", charging,
                place, forecast?.current, forecast?.atmosphere?.ifEmpty { null }).joinToString(". ")
        }
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN && scale > 0f) {
            val x = event.x / scale
            val y = (event.y - panelTop) / scale
            nextAction = if (idInStack == DAY_PANEL) when {
                y !in 105f..153f -> PanelAction.WEATHER
                x < 80 -> PanelAction.CLOCK
                x < 152 -> PanelAction.DATE
                else -> PanelAction.BATTERY
            } else when {
                y < 40 && x in 38f..90f -> PanelAction.SEARCH
                y < 92 -> PanelAction.WEATHER
                y < 134 -> PanelAction.CLOCK
                y < 174 -> PanelAction.DATE
                else -> PanelAction.BATTERY
            }
        }
        if (event.actionMasked == android.view.MotionEvent.ACTION_CANCEL) nextAction = PanelAction.WEATHER
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        if (scale <= 0f) return
        canvas.withTranslation(0f, panelTop) {
            scale(this@DayPanel.scale, this@DayPanel.scale)
            if (idInStack == DAY_PANEL) headline() else outlook()
        }
    }

    private fun Canvas.label(
        value: String, x: Float, y: Float, size: Float, width: Float, font: Typeface = regular,
        ink: Int = colour, outline: Boolean = false, centred: Boolean = false, condensedText: Boolean = false
    ) {
        paint.typeface = font
        paint.color = ink
        paint.style = if (outline) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = if (outline) .85f else 1f
        paint.textSize = if (size < 20f) size * textScale else size
        paint.textAlign = if (centred) Paint.Align.CENTER else Paint.Align.LEFT
        paint.textScaleX = if (condensedText) .66f else 1f
        val measured = paint.measureText(value)
        if (measured > width) paint.textSize *= width / measured
        if (outline) {
            // Variable fonts can have overlapping contours. Join them before stroking.
            outlines.reset()
            paint.getTextPath(value, 0, value.length, x, y, outlines)
            if (!outlines.isEmpty && outlines.op(outlines, android.graphics.Path.Op.UNION)) {
                drawPath(outlines, paint)
            } else drawText(value, x, y, paint)
        } else drawText(value, x, y, paint)
        paint.style = Paint.Style.FILL
    }

    private fun contrast(ink: Int) = if (Color.luminance(ink) > .38f) 0xff0d1316.toInt() else Color.WHITE

    private fun Canvas.headline() = with(facts) {
        val heading = prefs.getString("headline", null)?.takeIf { it.isNotBlank() } ?: "LOVELY"
        label("HAVE A", 2f, 12f, 11f, 140f, heavy)
        label(heading.uppercase(), 0f, 57f, 58f, 259f, heavy, accent, condensedText = true)
        label(weekday.uppercase(), 1f, 99f, 49f, 268f, condensed, outline = true, condensedText = true)
        listOf(time, date, battery).forEachIndexed { i, text ->
            val x = i * 76f + 1
            val ink = if (i == 2) accent else colour
            paint.color = ink
            drawRoundRect(x, 115f, x + 69f, 141f, 13f, 13f, paint)
            label(text, x + 34.5f, 132f, 11.5f, 57f, heavy, contrast(ink), centred = true)
        }
        paint.color = ColorUtils.setAlphaComponent(colour, 90)
        drawLine(223f, 128f, 267f, 128f, paint)
        if (forecast != null && place != null) {
            val y = if (forecast.atmosphere.isEmpty()) 164f else 156f
            label(place + if (stale) "  ·  Saved" else "", 1f, y, 12f, 263f, heavy, accent)
            label(forecast.current + "   ·   " + forecast.days.first().temperatures, 1f, y + 15f, 11f, 268f)
            if (forecast.atmosphere.isNotEmpty()) label(forecast.atmosphere, 1f, y + 29f, 11f, 268f)
        } else {
            label("NEXT ALARM", 1f, 164f, 11f, 263f, heavy, accent)
            label(alarm, 1f, 182f, 13f, 264f)
        }
        paint.color = if (accent == colour) ColorUtils.setAlphaComponent(accent, 132) else accent
        drawCircle(24f, 204f, 9f, paint)
        paint.color = colour
        drawCircle(10f, 204f, 9f, paint)
        if (forecast != null) label("Open-Meteo", 48f, 208f, 10f, 160f)
    }

    private fun Canvas.outlook() = with(facts) {
        val temp = forecast?.temperature?.dropLast(1) ?: "—°"
        label(temp, 77f, 83f, 98f, 193f, heavy, ColorUtils.setAlphaComponent(colour, 66))
        paint.color = colour
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f
        drawRoundRect(1f, 4f, 70f, 29f, 13f, 13f, paint)
        drawCircle(53f, 15f, 4f, paint)
        drawLine(56f, 18f, 60f, 22f, paint)
        paint.style = Paint.Style.FILL
        drawRoundRect(1f, 4f, 36f, 29f, 13f, 13f, paint)
        label("°", 18f, 26f, 19f, 24f, heavy, contrast(colour), centred = true)
        label(forecast?.sky?.uppercase() ?: "WEATHER", 1f, 57f, 11f, 240f, heavy)
        label(place?.uppercase() ?: "Choose city", 0f, 81f, 24f, 235f, heavy)
        if (forecast != null) label(if (stale) "Saved   ·   Open-Meteo" else "Open-Meteo", 161f, 97f, 10f, 111f)
        paint.color = ColorUtils.setAlphaComponent(colour, 104)
        drawLine(7f, 98f, 7f, 213f, paint)
        fun item(y: Float, title: String, value: String, dot: Int) {
            paint.color = if (prefs.getBoolean("colourMarkers", true)) dot else accent
            drawCircle(7f, y, 3.5f, paint)
            label(title, 22f, y - 2, 13f, 233f, heavy)
            label(value, 22f, y + 13, 11.5f, 236f)
        }
        item(113f, time, "Alarm   ·   $alarm", 0xfff8918f.toInt())
        item(153f, weekday, longDate, 0xff9bbdff.toInt())
        item(193f, "Battery   $battery", charging, 0xffffd37c.toInt())
    }
}
