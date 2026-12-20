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
 * Compact a layout that can fit on one screen. When scrolling is necessary,
 * keep the user's spacing and widget heights throughout the column.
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
        val minWidget = context.px(72)
        val rowSavings = savings.sum()
        val widgetSavings = frames.sumOf { it.preferredGap + (it.preferredHeight - minWidget).coerceAtLeast(0) }
        if (excess > rowSavings + widgetSavings) return

        // Start with the least flexible rows so the others can take up any
        // slack left by two-line previews or large text.
        if (rowSavings > 0) {
            savings.indices.sortedBy { savings[it] }.forEachIndexed { i, index ->
                val remaining = labels.size - i
                val delta = minOf((excess + remaining - 1) / remaining, savings[index])
                if (delta == 0) return@forEachIndexed
                val row = labels[index]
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
                (frame.preferredHeight - minWidget).coerceAtLeast(0))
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
