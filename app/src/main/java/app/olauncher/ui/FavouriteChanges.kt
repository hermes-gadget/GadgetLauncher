package app.olauncher.ui

import android.content.Context
import android.view.View
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import app.olauncher.MainActivity
import app.olauncher.MainViewModel
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.data.favouriteKeys
import app.olauncher.data.launcherPrefs
import com.google.android.material.snackbar.Snackbar
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

internal enum class PinDuration(val label: String) {
    HOUR("For one hour"), TODAY("Until midnight"), WEEK("Until Monday");

    fun end(now: Calendar = Calendar.getInstance()): Long {
        if (this == HOUR) return now.timeInMillis + 3_600_000
        val date = now.clone() as Calendar
        // Calendar days, rather than fixed 24-hour intervals, span daylight saving changes.
        do { date.add(Calendar.DAY_OF_MONTH, 1) }
        while (this == WEEK && date.get(Calendar.DAY_OF_WEEK) != Calendar.MONDAY)
        date.set(Calendar.HOUR_OF_DAY, 0)
        date.set(Calendar.MINUTE, 0)
        date.set(Calendar.SECOND, 0)
        date.set(Calendar.MILLISECOND, 0)
        return date.timeInMillis
    }
}

internal fun Context.pinDuration(until: Long = 0L, chosen: (Long) -> Unit) {
    Actions(this, "Temporary favourite").apply {
        if (until > 0) {
            note("Expires ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(until))}")
            row("Keep permanently") { chosen(0) }
        }
        PinDuration.entries.forEach { duration -> row(duration.label) { chosen(duration.end()) } }
    }.show()
}

/** Never reverse an edit made later, or an edit on a different Home. */
internal class FavouriteChange(ctx: Context) {
    private val store = ctx.launcherPrefs
    private val profile = ctx.activeHome
    private fun snapshot() = store.all.filterKeys { it in favouriteKeys }
    private val before = snapshot()
    private var after: Map<String, *>? = null

    fun record(): Boolean {
        after = snapshot()
        return before.isNotEmpty() && before != after
    }

    fun undo(ctx: Context): Boolean {
        if (profile != ctx.activeHome || snapshot() != after) return false
        store.edit { favouriteKeys.forEach { writeValue(it, before[it]) } }
        after = null
        Prefs(ctx).expireFavourites()
        return true
    }
}

internal fun Fragment.changeFavourites(message: String, change: () -> Unit) {
    val activity = requireActivity() as MainActivity
    val edit = FavouriteChange(activity)
    change()
    if (!edit.record()) return
    activity.undoBar?.dismiss()
    val root = activity.findViewById<View>(android.R.id.content)
    activity.undoBar = Snackbar.make(root, message, Snackbar.LENGTH_LONG).apply {
        setBackgroundTint(activity.getColor(R.color.setting_group))
        setTextColor(activity.getColor(R.color.settings_ink))
        setActionTextColor(activity.highlight)
        root.findViewById<View>(R.id.homeActions)?.takeIf { it.isShown }?.let { setAnchorView(it) }
        setAction("Undo") {
            if (edit.undo(activity)) ViewModelProvider(activity)[MainViewModel::class.java].refreshHome(true)
        }
        addCallback(object : Snackbar.Callback() {
            override fun onDismissed(bar: Snackbar, event: Int) {
                if (activity.undoBar === bar) activity.undoBar = null
            }
        })
        show()
    }
}
