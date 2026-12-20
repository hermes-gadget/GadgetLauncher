package app.olauncher.ui

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.os.Build
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.doOnAttach
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.Prefs
import app.olauncher.helper.hideStatusBar
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.transparentNavigation
import com.google.android.material.textfield.TextInputLayout

/** Android routes a repeated Home press to the existing launcher activity.
 * Let that activity cancel its own transient windows, including nested pickers. */
internal fun <D : Dialog> D.onHome(
    owner: Context,
    parent: (() -> Unit)? = (owner as? MainActivity)?.menuParent,
    listener: DialogInterface.OnCancelListener? = null
): D = apply {
    (owner as? MainActivity)?.overlays?.add(this)
    window?.let {
        it.transparentNavigation()
        if (owner.isEinkDisplay() || owner.isSystemAnimationsDisabled()) it.setWindowAnimations(R.style.NoWindowAnimation)
        MenuBack(owner) { if (isShowing) cancel() }.install(it)
    }
    if (parent != null || listener != null) setOnCancelListener {
        listener?.onCancel(it)
        parent?.invoke()
    }
}

internal class HomeDialog(private val owner: Context) : com.google.android.material.dialog.MaterialAlertDialogBuilder(owner) {
    private val parent = (owner as? MainActivity)?.menuParent
    private var onCancel: DialogInterface.OnCancelListener? = null

    override fun setOnCancelListener(listener: DialogInterface.OnCancelListener?) = apply { onCancel = listener }
    override fun create(): AlertDialog = super.create().onHome(owner, parent, onCancel).apply {
        val hideStatus = !Prefs(owner).showStatusBar
        // A floating dialog can move by the height of the cutout as the status bar
        // disappears. Keep its touch targets and visible bounds in the same frame.
        if (hideStatus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window?.let { dialog ->
            dialog.attributes = dialog.attributes.apply { setFitInsetsIgnoringVisibility(true) }
            dialog.hideStatusBar()
        }
        setOnShowListener {
            if (hideStatus && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) window?.hideStatusBar()
            val colours = ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(androidx.core.graphics.ColorUtils.setAlphaComponent(owner.ink, 96), owner.highlight)
            )
            for (which in listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
                getButton(which)?.setTextColor(colours)
            }
        }
    }
}

internal fun AlertDialog.Builder.setInput(field: EditText): AlertDialog.Builder {
    val ctx = field.context
    field.doOnAttach { it.showKeyboard() }
    return setView(FrameLayout(ctx).apply {
        setPadding(ctx.px(24), ctx.px(8), ctx.px(24), 0)
        addView(field.outlined(), -1, -2)
    })
}

internal fun EditText.outlined(): TextInputLayout {
    val field = this
    val ctx = context
    return TextInputLayout(ctx).apply {
        boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
        boxStrokeColor = ctx.highlight
        hintTextColor = ColorStateList.valueOf(ctx.highlight)
        field.background = null
        field.setTextColor(ctx.getColor(R.color.settings_ink))
        field.setPadding(ctx.px(16), ctx.px(16), ctx.px(16), ctx.px(16))
        addView(field, -1, -2)
    }
}
