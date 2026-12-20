package app.olauncher.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.BatteryManager
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.TextClock
import app.olauncher.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun Context.homeDate(battery: Boolean): String {
    val day = SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(Date()).replace(".,", ",")
    if (!battery) return day
    val level = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    return if (level in 1..100) getString(R.string.day_battery, day, level) else day
}

/** Share formats and width constraints between the editor and the actual Home clock. */
internal fun TextClock.showClock(
    layout: ClockLayout, face: Typeface, bold: Boolean, available: Int, maxHeightPx: Int = Int.MAX_VALUE
) {
    setTypeface(face, if (bold) Typeface.BOLD else Typeface.NORMAL)
    format12Hour = layout.twelve
    format24Hour = layout.full
    maxLines = if (layout == ClockLayout.STACK) 2 else 1
    val example = if (DateFormat.is24HourFormat(context)) layout.full else layout.twelve
    val sample = Paint(paint).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, layout.size.toFloat(), resources.displayMetrics)
    }
    val width = example.lines().maxOf {
        sample.measureText(it.replace("h", "88").replace("a", "PM").replace(Regex("[Hms]"), "8"))
    }
    val height = with(sample.fontMetrics) { (bottom - top) * maxLines }
    textSize = layout.size * minOf(1f, available.coerceAtLeast(1) / width, maxHeightPx.coerceAtLeast(1) / height)
}
