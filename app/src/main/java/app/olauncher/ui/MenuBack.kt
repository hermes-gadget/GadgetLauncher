package app.olauncher.ui

import android.content.Context
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import app.olauncher.MainActivity
import kotlin.math.abs

/** A sheet can take the place of another sheet or the settings fragment.
 * Keep a way back only for the child opened by this particular action. */
internal fun Context.openSubmenu(previous: () -> Unit, action: () -> Unit) {
    if (this is MainActivity) openMenuFrom(previous, action) else action()
}

/** Android normally intercepts an edge drag and sends ACTION_CANCEL. Handle
 * completed inward drags here as well for three-button navigation and older OSes.
 * Observe at the window so a row, switch or scrolling list can be the touch target. */
internal class MenuBack(context: Context, private val back: () -> Unit) {
    private val edge = context.px(24)
    private val threshold = context.px(48)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val metrics = context.resources.displayMetrics
    private var direction = 0
    private var startX = 0f
    private var startY = 0f
    private var claimed = false

    fun dispatch(event: MotionEvent, send: (MotionEvent) -> Boolean): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            claimed = false
            startX = event.rawX
            startY = event.rawY
            direction = when {
                startX < edge -> 1
                startX > metrics.widthPixels - edge -> -1
                else -> 0
            }
        }
        if (direction == 0 && !claimed) return send(event)
        val inward = (event.rawX - startX) * direction
        val vertical = abs(event.rawY - startY)
        when (event.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> direction = 0
            MotionEvent.ACTION_MOVE -> if (!claimed) {
                if (vertical > slop && vertical >= inward) direction = 0
                else if (inward > slop && inward > vertical * 1.5f) {
                    claimed = true
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    send(cancel)
                    cancel.recycle()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val complete = claimed && event.actionMasked == MotionEvent.ACTION_UP &&
                    inward >= threshold && inward > vertical * 1.5f
                val consumed = claimed
                claimed = false
                direction = 0
                if (complete) back()
                return consumed || send(event)
            }
        }
        return claimed || send(event)
    }

    fun install(window: Window) {
        val original = window.callback ?: return
        window.callback = object : Window.Callback by original {
            override fun dispatchTouchEvent(event: MotionEvent) =
                dispatch(event, original::dispatchTouchEvent)
        }
    }
}
