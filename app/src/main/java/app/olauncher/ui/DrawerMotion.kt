package app.olauncher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import app.olauncher.R
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import kotlin.math.abs

/**
 * The list follows the thumb behind a stationary alphabet. Favourites travel
 * just far enough to clear the top, even on a sparse or very tall Home.
 */
internal class DrawerMotion(
    private val home: FragmentHomeBinding,
    private val prepare: (fromButton: Boolean) -> Boolean,
    private val closing: () -> Unit,
    private val settled: (open: Boolean) -> Unit
) {
    private val surface = home.mainLayout
    private val ctx = surface.context
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val fling = ctx.px(650)
    private val bounds = Rect()
    private var reduceMotion = false
    private val easing = PathInterpolator(.2f, 0f, 0f, 1f)
    private val flingEasing = DecelerateInterpolator(1.35f)
    private var animator: ValueAnimator? = null
    private var fraction = 0f
    private var open = false
    private var predicting = false
    private var dragging = false
    private var tracking = false
    private var fromButton = false
    private var startX = 0f
    private var startY = 0f
    private var anchor = 0f
    private var speed: VelocityTracker? = null
    private var sharedSearch: View? = null
    var unconsumedPull = 0

    fun refreshMotionPreference() {
        // The user can change Android's animation scales while we are away.
        reduceMotion = ctx.isEinkDisplay() || ctx.isSystemAnimationsDisabled()
    }

    private fun emptySpaceBelowHome(): Int = with(home) {
        val lastRow = homeScroll.top + column.top + maxOf(homeAppsLayout.bottom, glanceBottom.bottom) - homeScroll.scrollY
        val contentBottom = maxOf(
            minOf(homeScroll.bottom, lastRow),
            if (tvScreenTime.isVisible) tvScreenTime.bottom else 0,
            if (setDefaultLauncher.isVisible) setDefaultLauncher.bottom else 0
        )
        (surface.height - contentBottom - ctx.px(8)).coerceIn(0, surface.height / 2)
    }

    private fun drawAt(position: Float) {
        fraction = position.coerceIn(0f, 1f)
        val offset = surface.height * fraction
        // Compress unused wallpaper smoothly in the middle of the gesture.
        // At either end both pages still move one pixel per pixel of drag.
        val smooth = fraction * fraction * (3f - 2f * fraction)
        home.homeContent.translationY = -offset + emptySpaceBelowHome() * smooth
        home.liveDrawer.translationY = surface.height - offset
        // The gear tucks under the bottom edge. Keep a shared search icon
        // under the thumb instead of sliding two copies past the alphabet.
        home.homeSettings.translationY = offset
        home.quick.translationY = if (sharedSearch != null) 0f else offset
    }

    private fun reveal() {
        home.homeContent.isVisible = true
        home.homeActions.isVisible = true
        home.liveDrawer.isVisible = true
        sharedSearch?.translationY = 0f
        sharedSearch = home.liveDrawer.findViewById<View>(R.id.drawerButton)?.takeIf {
            it.isVisible && home.quick.isVisible && ctx.personal.getString("tap", "search") == "search"
        }
        sharedSearch?.translationY = surface.height.toFloat()
        // Keep accessibility focus on the page which owns the interaction.
        home.homeContent.importantForAccessibility = if (open) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        home.homeActions.importantForAccessibility = home.homeContent.importantForAccessibility
        home.liveDrawer.importantForAccessibility = if (open) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        drawAt(fraction)
    }

    private fun cancelAnimation() {
        val running = animator
        animator = null
        running?.cancel()
    }

    private fun finish() {
        cancelAnimation()
        fraction = if (open) 1f else 0f
        home.homeContent.isVisible = !open
        home.homeActions.isVisible = !open
        home.liveDrawer.isVisible = open
        sharedSearch?.translationY = 0f
        sharedSearch = null
        home.quick.translationY = 0f
        home.homeSettings.translationY = 0f
        home.homeContent.translationY = 0f
        home.liveDrawer.translationY = 0f
        home.homeContent.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        home.homeActions.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        home.liveDrawer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        settled(open)
    }

    fun moveTo(show: Boolean, animate: Boolean = true, velocity: Float = 0f) {
        if (animate && animator != null && open == show) return
        cancelAnimation()
        resetTouch()
        predicting = false
        open = show
        if (!show) closing()
        val target = if (show) 1f else 0f
        val remaining = abs(target - fraction)
        if (!animate || reduceMotion || surface.height == 0 || remaining < .001f) {
            finish()
            return
        }
        reveal()
        val fast = abs(velocity) >= fling
        val durationMs = if (fast) 170 else 225
        animator = ValueAnimator.ofFloat(fraction, target).apply {
            duration = (durationMs * remaining).toLong().coerceAtLeast(85)
            interpolator = if (fast) flingEasing else easing
            addUpdateListener { drawAt(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (animation !== animator) return
                    animator = null
                    finish()
                }
            })
        }
        animator?.start()
    }

    fun startBack() {
        if (!open || !prepare(false) || reduceMotion) return
        cancelAnimation()
        resetTouch()
        predicting = true
        anchor = fraction
        reveal()
    }

    fun progressBack(progress: Float) {
        if (predicting) drawAt(anchor * (1f - progress))
    }

    fun cancelBack() {
        if (predicting) moveTo(true)
    }

    fun interrupt() {
        if (animator != null || dragging || predicting) moveTo(open, animate = false)
        else resetTouch()
    }

    fun dispose() {
        cancelAnimation()
        resetTouch()
        predicting = false
    }

    private fun resetTouch() {
        speed?.recycle()
        speed = null
        tracking = false
        dragging = false
    }

    private fun hits(view: View, e: MotionEvent): Boolean = view.isVisible &&
        view.getGlobalVisibleRect(bounds) && bounds.contains(e.rawX.toInt(), e.rawY.toInt())

    private fun begin(event: MotionEvent) {
        resetTouch()
        if (predicting || surface.height == 0) return
        startX = event.x
        startY = event.y
        // A touch on a moving page can reverse it without tapping through it.
        if (animator != null) {
            cancelAnimation()
            dragging = true
        } else if (!open && (hits(home.glance, event) || hits(home.glanceBottom, event))) {
            return
        }
        fromButton = !open && hits(home.quick, event)
        anchor = fraction
        tracking = true
        speed = VelocityTracker.obtain()
    }

    /** Let a list use the gesture up to its boundary. Observe the whole stream
     * so a RecyclerView that already intercepted the touch can hand it back. */
    fun dispatch(event: MotionEvent, send: (MotionEvent) -> Boolean): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) begin(event)
        if (predicting) return if (action == MotionEvent.ACTION_CANCEL) send(event) else true
        if (!tracking) return send(event)
        speed?.addMovement(event)
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
            if (dragging) {
                moveTo(open)
                return true
            }
            resetTouch()
            return send(event)
        }
        if (action == MotionEvent.ACTION_MOVE && !dragging) {
            val dy = event.y - startY
            val dx = event.x - startX
            if (home.rail.isTrackingTouch || (abs(dx) > slop && abs(dx) >= abs(dy))) {
                resetTouch()
                return send(event)
            }
            if (abs(dy) > slop && abs(dy) > abs(dx) * 1.15f) {
                // Once Home starts scrolling, let it keep the whole gesture even
                // at the last row or on reversal. A fresh swipe opens All apps.
                if (!open && !fromButton && home.homeScroll.canScrollVertically(if (dy < 0) 1 else -1)) {
                    resetTouch()
                    return send(event)
                }
                val list = if (open) home.liveDrawer.findViewById<RecyclerView>(R.id.recyclerView) else null
                val scrollContent = if (open) dy < 0 else dy > 0
                if (scrollContent) {
                    startY = event.y
                    startX = event.x
                    return send(event)
                }
                if (list?.canScrollVertically(-1) == true) {
                    // Deliver this MOVE once. If it crossed the top edge, the
                    // nested scroll tells us exactly how many pixels are left.
                    unconsumedPull = 0
                    val handled = send(event)
                    startY = event.y - unconsumedPull
                    startX = event.x
                    if (unconsumedPull == 0) return handled
                }
                if (!prepare(fromButton)) {
                    resetTouch()
                    return send(event)
                }
                // Cancel the pending row tap, long press, scroll or fling exactly once.
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                send(cancel)
                cancel.recycle()
                list?.stopScroll()
                dragging = true
                reveal()
            }
        }
        if (!dragging) {
            if (action == MotionEvent.ACTION_UP) resetTouch()
            // Keep the stream if a second swipe starts in the one-frame gap
            // between adding the child and Android laying out its first row.
            return send(event) || action == MotionEvent.ACTION_DOWN
        }
        val distance = startY - event.y
        if (!reduceMotion) drawAt(anchor + distance / surface.height)
        if (action == MotionEvent.ACTION_UP) {
            val velocity = speed?.let {
                it.computeCurrentVelocity(1000)
                -it.yVelocity
            } ?: 0f
            val threshold = (surface.height * .105f).coerceIn(ctx.px(48).toFloat(), ctx.px(88).toFloat())
            val show = when {
                abs(velocity) >= fling && abs(distance) > slop -> velocity > 0
                abs(distance) >= threshold -> distance > 0
                else -> open
            }
            moveTo(show, velocity = velocity)
        }
        return true
    }
}
