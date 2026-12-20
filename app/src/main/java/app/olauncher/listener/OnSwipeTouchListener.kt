package app.olauncher.listener

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/** GestureDetector handles timing. Distance alone is enough for a deliberate slow swipe. */
internal open class OnSwipeTouchListener(context: Context, private val target: View? = null) : View.OnTouchListener {
    private val threshold = 44 * context.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var startX = 0f
    private var fromEdge = false
    private var startY = 0f
    private var handled = false
    private var touched: View? = null
    private var heldMotion: ((MotionEvent) -> Unit)? = null
    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (!handled) target?.performClick()
            handled = true
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            handled = true
            onDoubleClick()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            if (handled || touched?.isAttachedToWindow != true) return
            handled = true
            heldMotion = onHold(e)
            if (heldMotion != null) return
            if (target != null) target.performLongClick() else onLongClick()
        }
    }).apply { if (target != null) setOnDoubleTapListener(null) }

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            startX = event.x
            val edge = 32 * view.resources.displayMetrics.density
            fromEdge = event.rawX < edge || event.rawX > view.rootView.width - edge
            startY = event.y
            touched = view
            heldMotion = null
            handled = false
            target?.isPressed = true
        }
        if (action == MotionEvent.ACTION_POINTER_DOWN) handled = true
        val dx = event.x - startX
        val dy = event.y - startY
        if (action == MotionEvent.ACTION_MOVE && abs(dx) > slop && abs(dx) > abs(dy)) {
            view.parent?.requestDisallowInterceptTouchEvent(true)
        }
        detector.onTouchEvent(event)
        heldMotion?.invoke(event)
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            heldMotion = null
            target?.isPressed = false
            touched = null
            if (!handled && action == MotionEvent.ACTION_UP) {
                when {
                    !fromEdge && abs(dx) > abs(dy) && abs(dx) > threshold -> if (dx > 0) onSwipeRight() else onSwipeLeft()
                    abs(dy) > abs(dx) && abs(dy) > threshold -> if (dy > 0) onSwipeDown() else onSwipeUp()
                }
            }
        }
        return true
    }

    /** Return a receiver for the rest of this touch, or use the normal long click. */
    open fun onHold(event: MotionEvent): ((MotionEvent) -> Unit)? = null
    open fun onSwipeRight() {}
    open fun onSwipeLeft() {}
    open fun onSwipeUp() {}
    open fun onSwipeDown() {}
    open fun onLongClick() {}
    open fun onDoubleClick() {}
}
