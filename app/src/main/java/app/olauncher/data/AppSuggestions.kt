package app.olauncher.data

import android.content.Context
import android.os.Process
import android.os.UserHandle
import androidx.core.content.edit
import kotlin.math.pow

/** Only successful launcher opens of explicitly selected personal apps contribute.
 * Store one decaying score and its day per selection, never a history of launches. */
internal class AppSuggestions(context: Context) {
    private val prefs = context.getSharedPreferences("suggestions", Context.MODE_PRIVATE)
    val selected: Set<String> get() = prefs.getStringSet("selected", emptySet()).orEmpty()
    private val today get() = System.currentTimeMillis() / Constants.ONE_DAY_IN_MILLIS

    fun choose(refs: Set<String>) {
        val removed = selected - refs
        prefs.edit {
            if (refs.isEmpty()) clear()
            else {
                putStringSet("selected", refs.toSet())
                for (ref in removed) {
                    remove("score|$ref")
                    remove("day|$ref")
                }
            }
        }
    }

    fun forget(pkg: String, user: UserHandle) {
        if (user != Process.myUserHandle()) return
        val current = selected
        val other = current.filterNot { it.startsWith("$user|$pkg|app|") }
        if (current.size != other.size) choose(other.toSet())
    }

    private fun score(ref: String, day: Long): Float {
        val age = day - prefs.getLong("day|$ref", day)
        if (age !in 0L..14L) return 0f
        return prefs.getFloat("score|$ref", 0f) * .5f.pow(age / 7f)
    }

    fun opened(app: AppModel.App, day: Long = today) {
        if (app.user != Process.myUserHandle() || app.ref !in selected) return
        val ref = app.ref
        val next = (1f + score(ref, day)).coerceAtMost(16f)
        prefs.edit {
            putFloat("score|$ref", next)
            putLong("day|$ref", day)
        }
    }

    fun ranked(
        visible: List<AppModel>,
        occupied: Set<String>,
        remaining: Int,
        day: Long = today
    ): List<AppModel.App> {
        val allowed = selected
        if (remaining <= 0 || allowed.isEmpty()) return emptyList()
        return visible.asSequence().filterIsInstance<AppModel.App>()
            .filter { it.user == Process.myUserHandle() && it.ref in allowed && it.ref !in occupied }
            .mapNotNull { app ->
                val ref = app.ref
                val weight = score(ref, day)
                if (weight == 0f || prefs.getFloat("score|$ref", 0f) <= 1f) null else app to weight
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .take(minOf(3, remaining)).toList()
    }
}
