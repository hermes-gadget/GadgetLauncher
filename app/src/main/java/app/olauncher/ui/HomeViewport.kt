package app.olauncher.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.core.view.children
import androidx.core.view.isVisible
import app.olauncher.R

/**
 * Fit actual measured content, including clock, media, stack controls, navigation
 * insets and font scale. Never overwrite the user's preferred widget dimensions.
 * ScrollView remains an accessibility fallback for content taller than the screen
 * even at minimum sizes. In the normal case the column has no scroll range.
 */
class HomeViewport(context: Context, attrs: AttributeSet) : ScrollView(context, attrs) {
    private val column by lazy { findViewById<LinearLayout>(R.id.column) }
    private val rows by lazy { findViewById<LinearLayout>(R.id.homeAppsLayout) }
    private val boxes by lazy {
        listOf(findViewById<LinearLayout>(R.id.glance), findViewById<LinearLayout>(R.id.glanceBottom))
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val frames = boxes.mapNotNull { it.getChildAt(0) as? WidgetFrame }
        val labels = rows.children.filter { it.isVisible && it.id != R.id.suggestions }.toList()
        // Re-evaluate from the desired sizes when a widget, clock or row disappears.
        frames.forEach { it.fit(it.preferredHeight, it.preferredGap) }
        labels.forEach { it.fit(LinearLayout.LayoutParams.WRAP_CONTENT) }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        var excess = column.measuredHeight - measuredHeight
        if (excess <= 0) return

        val minRow = context.px(48)
        val savings = labels.map { row ->
            // Never squeeze a second line of a notification into a single row.
            if (row is android.widget.TextView && row.lineCount <= 1)
                (row.measuredHeight - maxOf(minRow, row.lineHeight + row.compoundPaddingTop + row.compoundPaddingBottom))
                    .coerceAtLeast(0)
            else 0
        }
        val trim = minOf(excess, savings.sum())
        if (trim > 0) {
            val step = (trim + labels.size - 1) / labels.size
            labels.forEachIndexed { i, row ->
                val delta = minOf(step, savings[i])
                row.fit(row.measuredHeight - delta)
                excess -= delta
            }
        }
        for (frame in frames) {
            val gap = minOf(excess.coerceAtLeast(0), frame.preferredGap)
            frame.fit(frame.preferredHeight, frame.preferredGap - gap)
            excess -= gap
        }
        // Share a tight budget across both stacks, redistributing unused space.
        frames.sortedBy { it.preferredHeight }.forEachIndexed { i, frame ->
            val remaining = frames.size - i
            val reduction = minOf((excess.coerceAtLeast(0) + remaining - 1) / remaining,
                (frame.preferredHeight - context.px(72)).coerceAtLeast(0))
            frame.fit(frame.preferredHeight - reduction)
            excess -= reduction
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun View.fit(height: Int, gap: Int? = null) {
        val params = layoutParams as LinearLayout.LayoutParams
        if (params.height == height && (gap == null || params.topMargin == gap)) return
        params.height = height
        if (gap != null) params.topMargin = gap
        // Already measuring. Invalidate cached measurements without requesting another pass.
        forceLayout()
        (parent as View).forceLayout()
        column.forceLayout()
    }
}
