package app.olauncher.ui

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.doOnAttach
import app.olauncher.MainActivity
import app.olauncher.helper.showKeyboard
import app.olauncher.helper.transparentNavigation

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
    override fun create(): AlertDialog = super.create().onHome(owner, parent, onCancel)
}

internal fun AlertDialog.Builder.setInput(field: EditText): AlertDialog.Builder {
    val ctx = field.context
    field.doOnAttach { it.showKeyboard() }
    return setView(FrameLayout(ctx).apply {
        setPadding(ctx.px(20), ctx.px(6), ctx.px(20), 0)
        addView(field, -1, -2)
    })
}
