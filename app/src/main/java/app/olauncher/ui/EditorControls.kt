package app.olauncher.ui

import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import app.olauncher.R
import app.olauncher.databinding.SettingSliderBinding
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider

internal fun MaterialToolbar.fitTitle() {
    val heading = children.filterIsInstance<TextView>().firstOrNull { it.text == title } ?: return
    heading.setHorizontallyScrolling(false)
    TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(heading, 14, 22, 1, TypedValue.COMPLEX_UNIT_SP)
}

internal fun Fragment.editorToolbar(view: View, toolbar: MaterialToolbar) {
    toolbar.fitTitle()
    toolbar.setNavigationOnClickListener { findNavController().popBackStack() }
    ViewCompat.setOnApplyWindowInsetsListener(view) { root, insets ->
        val bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars()
            or WindowInsetsCompat.Type.displayCutout())
        // Extend the app bar behind the cutout, including on the transparent photo editor.
        (toolbar.parent as View).updatePadding(top = bars.top)
        root.setPadding(bars.left, 0, bars.right, bars.bottom)
        insets
    }
}

internal fun MaterialSwitch.applyAccent() {
    val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    trackTintList = ColorStateList(states, intArrayOf(context.highlight,
        com.google.android.material.color.MaterialColors.getColor(this, com.google.android.material.R.attr.colorSurfaceVariant)))
    thumbTintList = ColorStateList(states, intArrayOf(context.getColor(R.color.settings_surface),
        context.getColor(R.color.settings_detail)))
}

internal fun TextView.settingAction(action: () -> Unit) {
    val row = parent as android.view.ViewGroup
    row.getChildAt(0).labelFor = id
    setOnClickListener { action() }
    row.setOnClickListener { performClick() }
}

internal fun Slider.applyAccent() {
    thumbTintList = ColorStateList.valueOf(context.highlight)
    trackActiveTintList = ColorStateList.valueOf(context.highlight)
    trackInactiveTintList = ColorStateList.valueOf(context.getColor(R.color.settings_track))
    haloTintList = ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(context.highlight, 36))
}

internal fun SettingSliderBinding.configure(
    @StringRes title: Int, range: IntRange, current: Int, unit: String, changed: (Int) -> Unit
) {
    val ctx = root.context
    label.setText(title)
    slider.contentDescription = label.text
    slider.valueFrom = range.first.toFloat()
    slider.valueTo = range.last.toFloat()
    slider.stepSize = 1f
    slider.value = current.coerceIn(range).toFloat()
    slider.applyAccent()
    fun display(amount: Int) {
        value.text = ctx.getString(R.string.editor_measurement, amount, unit)
        ViewCompat.setStateDescription(slider, value.text)
    }
    display(slider.value.toInt())
    slider.clearOnChangeListeners()
    slider.addOnChangeListener(Slider.OnChangeListener { _, amount, fromUser ->
        display(amount.toInt())
        if (fromUser) changed(amount.toInt())
    })
}
