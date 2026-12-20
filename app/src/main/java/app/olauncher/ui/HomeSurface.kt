package app.olauncher.ui

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.core.view.WindowInsetsCompat
import app.olauncher.R
import kotlin.math.abs

/** Keep exclusions local to the visible Home view. Settings and other apps get normal Back. */
class HomeSurface(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    private val edge = context.px(32)
    private var unregisterBack: (() -> Unit)? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var leftSwipe = false
    private var covered = false
    private var systemTouch = false
    private var homeGestureHeight = 0
    internal var motion: DrawerMotion? = null
    internal var favouriteDrag: FavouriteDrag? = null
    var closeDrawer: (() -> Unit)? = null
        set(value) {
            field = value
            updateBackHandler()
            protectEdges()
        }

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val types = WindowInsetsCompat.Type.mandatorySystemGestures() or WindowInsetsCompat.Type.navigationBars()
        homeGestureHeight = WindowInsetsCompat.toWindowInsetsCompat(insets, this).getInsets(types).bottom
        return super.dispatchApplyWindowInsets(insets)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            favouriteDrag?.cancel()
            // A system Home swipe must never start a second launcher gesture,
            // including on devices where ACTION_CANCEL arrives a little late.
            systemTouch = homeGestureHeight > 0 && height > 0 && ev.y >= height - homeGestureHeight
        }
        if (systemTouch) return true
        if (favouriteDrag?.active == true) return super.dispatchTouchEvent(ev)
        return motion?.dispatch(ev) { super.dispatchTouchEvent(it) } ?: super.dispatchTouchEvent(ev)
    }

    // RecyclerView calls the framework parent for touch scrolls. A fling
    // reaching the top on its own must never dismiss the list.
    override fun onStartNestedScroll(child: View, target: View, nestedScrollAxes: Int): Boolean =
        child.id == R.id.liveDrawer && target.id == R.id.recyclerView &&
            nestedScrollAxes and SCROLL_AXIS_VERTICAL != 0

    override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int) {
        motion?.unconsumedPull = (-dyUnconsumed).coerceAtLeast(0)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updateBackHandler()
    }

    override fun onDetachedFromWindow() {
        unregisterBack?.invoke()
        unregisterBack = null
        super.onDetachedFromWindow()
    }

    // The drawer is an overlay. Its Back should close the keyboard and the
    // drawer together, rather than asking for a second swipe after IME dismissal.
    private fun updateBackHandler() {
        unregisterBack?.invoke()
        unregisterBack = null
        if (Build.VERSION.SDK_INT < 33 || !isAttachedToWindow || closeDrawer == null) return
        val dispatcher = findOnBackInvokedDispatcher() ?: return
        val callback = if (Build.VERSION.SDK_INT >= 34) predictiveBack()
            else android.window.OnBackInvokedCallback { closeDrawer?.invoke() }
        dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback)
        unregisterBack = { dispatcher.unregisterOnBackInvokedCallback(callback) }
    }

    @RequiresApi(34)
    private fun predictiveBack(): android.window.OnBackInvokedCallback = object : android.window.OnBackAnimationCallback {
        override fun onBackStarted(backEvent: android.window.BackEvent) { motion?.startBack() }
        override fun onBackProgressed(backEvent: android.window.BackEvent) { motion?.progressBack(backEvent.progress) }
        override fun onBackCancelled() { motion?.cancelBack() }
        override fun onBackInvoked() { closeDrawer?.invoke() }
    }

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK || closeDrawer == null) return super.dispatchKeyEventPreIme(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) closeDrawer?.invoke()
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        protectEdges()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Floating menus can leave the edges of the underlying window exposed.
        // Neither edge belongs to Home while a dialog has focus.
        covered = !hasWindowFocus
        protectEdges()
    }

    private fun protectEdges() {
        if (Build.VERSION.SDK_INT < 29 || width == 0) return
        systemGestureExclusionRects = if (covered) emptyList() else buildList {
            if (closeDrawer == null) add(Rect(0, 0, edge, height))
            add(Rect(width - edge, 0, width, height))
        }
    }

    // With three-button navigation there is no system edge recogniser. Only take
    // a horizontal swipe from the very left, leaving app rows and vertical scroll alone.
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                leftSwipe = closeDrawer != null && downX < edge
            }
            MotionEvent.ACTION_POINTER_DOWN -> leftSwipe = false
            MotionEvent.ACTION_MOVE -> if (leftSwipe) {
                val dx = event.x - downX
                val dy = abs(event.y - downY)
                if (dy > slop && dy >= dx) leftSwipe = false
                else if (dx > slop && dx > dy) return true
            }
        }
        return false
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!leftSwipe) return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP && event.x - downX > context.px(48)) {
            closeDrawer?.invoke()
        }
        return true
    }
}
