package app.olauncher.helper

/** Reduce Android usage events in timestamp order. Activity switches within one app
 * usually include a small pause between windows. No event history is retained. */
internal class UseSession {
    var app: String? = null
        private set
    var started = 0L
        private set
    private var paused: Long? = null

    fun resume(packageName: String, time: Long) {
        if (packageName != app || paused?.let { time - it > 2_000L } == true) started = time
        app = packageName
        paused = null
    }

    fun pause(packageName: String, time: Long) {
        if (packageName == app) paused = time
    }

    fun reset() {
        app = null
        paused = null
    }

    fun activePackage(): String? = app?.takeIf { paused == null }

    fun due(now: Long, threshold: Long, lastReminder: Long): Boolean =
        activePackage() != null && started > lastReminder && now - started >= threshold
}
