package app.olauncher.ui

import android.app.Dialog
import android.content.Context
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.view.doOnAttach
import app.olauncher.MainActivity
import app.olauncher.helper.showKeyboard

/** Android routes a repeated Home press to the existing launcher activity.
 * Let that activity cancel its own transient windows, including nested pickers. */
internal fun <D : Dialog> D.onHome(owner: Context): D = apply {
    (owner as? MainActivity)?.overlays?.add(this)
}

internal class HomeDialog(private val owner: Context) : com.google.android.material.dialog.MaterialAlertDialogBuilder(owner) {
    override fun create(): AlertDialog = super.create().onHome(owner)
}

internal fun AlertDialog.Builder.setInput(field: EditText): AlertDialog.Builder {
    val ctx = field.context
    field.doOnAttach { it.showKeyboard() }
    return setView(FrameLayout(ctx).apply {
        setPadding(ctx.px(20), ctx.px(6), ctx.px(20), 0)
        addView(field, -1, -2)
    })
}
