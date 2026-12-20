package app.olauncher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import app.olauncher.R
import com.google.android.material.slider.Slider

internal fun swatch(rgb: Int) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setStroke(2, 0x33000000)
    setColor(rgb)
}

internal fun chooseAccent(ctx: Context, changed: () -> Unit) {
    val prefs = ctx.personal
    Actions(ctx, ctx.getString(R.string.accent_colour)).apply {
        for (palette in Palette.entries) {
            val selected = prefs.customAccent == null && prefs.palette == palette
            row(if (selected) "${palette.title}   ·   Selected" else palette.title, swatch(palette.accent)) {
                prefs.edit { remove("customAccent"); putInt("palette", palette.ordinal) }
                changed()
            }
        }
        divider()
        val current = prefs.customAccent
        row(if (current == null) "Custom colour" else "Custom colour   ·   ${current.hexColour()}",
            swatch(current ?: prefs.palette.accent)) {
            customColour(ctx, current ?: prefs.palette.accent) { colour ->
                prefs.edit { putInt("customAccent", colour) }
                changed()
            }
        }
    }.show()
}

internal fun parseAccent(input: String): Int? {
    val hex = input.trim().removePrefix("#")
    if (hex.length != 6 || hex.any { it !in "0123456789abcdefABCDEF" }) return null
    return hex.toInt(16) or Color.BLACK
}

internal fun customColour(ctx: Context, initial: Int, confirm: String = "Apply", save: (Int) -> Unit) {
    val panel = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(ctx.px(24), 0, ctx.px(24), ctx.px(8))
    }
    val preview = View(ctx)
    val hex = EditText(ctx).apply {
        isSingleLine = true
        hint = "Hex colour"
        contentDescription = "Hex colour"
        setText(initial.hexColour())
        setSelectAllOnFocus(true)
    }
    panel.addView(LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(preview, ctx.px(44), ctx.px(44))
        addView(hex.outlined(), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = ctx.px(16) })
    })
    val sliders = listOf("Red", "Green", "Blue").map { name ->
        panel.addView(TextView(ctx).apply {
            text = name
            setPadding(0, ctx.px(8), 0, 0)
        })
        Slider(ctx).apply {
            applyAccent()
            contentDescription = name
            valueFrom = 0f
            valueTo = 255f
            stepSize = 1f
            isTickVisible = false
            panel.addView(this, -1, -2)
        }
    }
    fun update(colour: Int) {
        preview.background = swatch(colour)
        sliders[0].value = Color.red(colour).toFloat()
        sliders[1].value = Color.green(colour).toFloat()
        sliders[2].value = Color.blue(colour).toFloat()
    }
    update(initial)
    val dialog = HomeDialog(ctx).setTitle("Custom colour")
        .setView(ScrollView(ctx).apply { addView(panel) })
        .setNegativeButton(android.R.string.cancel, null)
        .setPositiveButton(confirm) { _, _ -> parseAccent(hex.text.toString())?.let(save) }
        .show()
    hex.doAfterTextChanged {
        val colour = parseAccent(it.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = colour != null
        if (colour != null) update(colour)
    }
    sliders.forEach { slider ->
        slider.addOnChangeListener { _, _, user ->
            if (user) hex.setText(Color.rgb(sliders[0].value.toInt(), sliders[1].value.toInt(),
                sliders[2].value.toInt()).hexColour())
        }
    }
}
