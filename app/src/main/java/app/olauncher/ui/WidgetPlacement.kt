package app.olauncher.ui

import app.olauncher.R
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Placement(val height: Int = 0, val width: Int = 100, val offset: Int = 0, val space: Int = 0) {
    fun save(context: Context, slot: String) = context.personal.edit {
        putInt(stackKey("widgetHeight", slot), height)
        putInt(stackKey("widgetWidth", slot), width)
        putInt(stackKey("widgetOffset", slot), offset)
        putInt(stackKey("widgetGap", slot), space)
    }

    companion object {
        fun read(ctx: Context, slot: String) = with(ctx.personal) {
            val height = if (slot == HOME_STACK && ctx.hasMonochromeLayout) ctx.homeSpace.panelHeight else 0
            Placement(getInt(stackKey("widgetHeight", slot), height).coerceIn(0, 520),
                getInt(stackKey("widgetWidth", slot), 100).coerceIn(40, 100),
                getInt(stackKey("widgetOffset", slot), 0).coerceIn(0, 100),
                getInt(stackKey("widgetGap", slot), 0).coerceIn(0, 120))
        }
    }
}

/** Leave taps and vertical lists to the provider. Steal only a horizontal stack
 * swipe, or a long hold followed by a deliberate vertical resize. */
internal class WidgetFrame(
    context: Context, private val slot: String, val naturalHeight: Int,
    private val cycle: ((Int) -> Unit)?, private val edit: () -> Unit
) : FrameLayout(context) {
    private var position = Placement.read(context, slot)
    val preferredHeight get() = context.px(position.height.takeIf { it > 0 } ?: naturalHeight)
    val preferredGap get() = context.px(position.space)
    private var start = position
    private var downX = 0f
    private var downY = 0f
    private var switching = false
    private var editing = false
    private var changed = false
    private var tracking = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val animated by lazy { !context.isEinkDisplay() && !context.isSystemAnimationsDisabled() }
    private val sizeChange = OnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
        if (r - l != oldR - oldL && position.width < 100) place()
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = context.px(3).toFloat() }
    private val hold = Runnable {
        if (tracking && isAttachedToWindow) {
            editing = true
            cancelChild()
            parent?.requestDisallowInterceptTouchEvent(true)
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            invalidate()
        }
    }

    init {
        ViewCompat.addAccessibilityAction(this, context.getString(R.string.widget_options)) { _, _ ->
            edit()
            true
        }
    }

    private fun cancelChild() {
        val cancel = MotionEvent.obtain(0, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    fun place(value: Placement = position) {
        position = value
        val parentWidth = (parent as? LinearLayout)?.width ?: 0
        val w = (parentWidth * value.width / 100f).roundToInt()
        val h = preferredHeight
        layoutParams = LinearLayout.LayoutParams(if (w == 0 || value.width == 100) -1 else w, h).apply {
            marginStart = (parentWidth - w) * value.offset / 100
            topMargin = context.px(value.space)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        (parent as? View)?.addOnLayoutChangeListener(sizeChange)
    }

    fun arrive(direction: Int) {
        if (direction == 0 || !animated) return
        translationX = context.px(28) * direction.toFloat()
        alpha = .56f
        settle()
    }

    private fun settle() {
        animate().translationX(0f).alpha(1f).setDuration(165L)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    override fun onDetachedFromWindow() {
        (parent as? View)?.removeOnLayoutChangeListener(sizeChange)
        animate().cancel()
        removeCallbacks(hold)
        tracking = false
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (editing) {
            outline.color = context.highlight
            canvas.drawRoundRect(2f, 2f, width - 2f, height - 2f, context.px(12).toFloat(), context.px(12).toFloat(), outline)
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val dx = event.rawX - downX
        val dy = event.rawY - downY
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (alpha != 1f || translationX != 0f) {
                    animate().cancel()
                    alpha = 1f
                    translationX = 0f
                }
                start = position
                downX = event.rawX
                downY = event.rawY
                editing = false
                switching = false
                changed = false
                tracking = true
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_POINTER_DOWN -> removeCallbacks(hold)
            MotionEvent.ACTION_MOVE -> {
                if (abs(dx) > slop || abs(dy) > slop) removeCallbacks(hold)
                if (editing && (changed || abs(dy) > slop)) {
                    val initial = start.height.takeIf { it > 0 } ?: naturalHeight
                    val size = initial + (dy / resources.displayMetrics.density).roundToInt()
                    place(start.copy(height = size.coerceIn(56, 520)))
                    changed = true
                } else if (cycle != null && !switching && !editing && abs(dx) > slop && abs(dx) > abs(dy)) {
                    switching = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    cancelChild()
                }
                if (switching && animated) {
                    val limit = context.px(64).toFloat()
                    translationX = (dx * .44f).coerceIn(-limit, limit)
                    alpha = 1f - .32f * abs(translationX) / limit
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> {
                removeCallbacks(hold)
                tracking = false
                val cancel = event.actionMasked == MotionEvent.ACTION_CANCEL
                if (editing) {
                    editing = false
                    invalidate()
                    if (cancel) place(start) else if (changed) position.save(context, slot) else edit()
                    return true
                }
                if (switching) {
                    switching = false
                    if (!cancel && abs(dx) >= context.px(32)) cycle?.invoke(if (dx < 0) 1 else -1)
                    else if (animated) settle()
                    return true
                }
            }
        }
        if (!editing && !switching) super.dispatchTouchEvent(event)
        return true
    }
}

internal fun editPlacement(ctx: Context, slot: String, frame: WidgetFrame?, done: () -> Unit) {
    val original = Placement.read(ctx, slot)
    var value = original
    val panel = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.px(22), ctx.px(8), ctx.px(22), 0)
    }
    fun slider(title: String, initial: Int, range: IntRange, unit: String, set: (Int) -> Unit) {
        val label = TextView(ctx)
        fun display(n: Int) { label.text = ctx.getString(R.string.placement_value, title, n, unit) }
        display(initial)
        panel.addView(label)
        panel.addView(SeekBar(ctx).apply {
            contentDescription = title
            max = range.last - range.first
            progress = initial - range.first
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                    val n = range.first + progress
                    display(n)
                    set(n)
                    frame?.place(value)
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }, -1, ctx.px(44))
    }
    slider("Height", value.height.takeIf { it > 0 } ?: frame?.naturalHeight ?: 160, 56..520, " dp") { value = value.copy(height = it) }
    slider("Width", value.width, 40..100, "%") { value = value.copy(width = it) }
    slider("Horizontal position", value.offset, 0..100, "%") { value = value.copy(offset = it) }
    slider("Space above", value.space, 0..120, " dp") { value = value.copy(space = it) }
    val dialog = HomeDialog(ctx).setTitle("Widget position").setView(panel)
        .setPositiveButton("Save") { _, _ -> value.save(ctx, slot); done() }
        .setNeutralButton("Reset") { _, _ -> Placement().save(ctx, slot); done() }
        .setNegativeButton(android.R.string.cancel) { _, _ -> frame?.place(original) }
        .setOnCancelListener { frame?.place(original) }.create()
    dialog.window?.apply {
        setGravity(if (slot == BOTTOM_STACK) Gravity.TOP else Gravity.BOTTOM)
        clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }
    dialog.show()
}
