package app.olauncher.helper

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.doOnDetach
import app.olauncher.R
import java.util.function.Consumer

/** Let Android animate and dismiss the window. Never hold it open for a second fade. */
internal fun Window.enableDialogBlur() {
    if (Build.VERSION.SDK_INT < 31 || context.isEinkDisplay()) return
    val usualDim = attributes.dimAmount
    val radius = context.resources.getDimensionPixelSize(R.dimen.dialog_blur_behind_radius)
    addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
    val availability = Consumer<Boolean> { available ->
        attributes = attributes.apply { blurBehindRadius = if (available) radius else 0 }
        setDimAmount(if (available) .3f else usualDim)
    }
    windowManager.addCrossWindowBlurEnabledListener(availability)
    decorView.doOnDetach { windowManager.removeCrossWindowBlurEnabledListener(availability) }
}
