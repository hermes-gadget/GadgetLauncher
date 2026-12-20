package app.olauncher.ui

import android.animation.Animator
import android.animation.ValueAnimator
import android.view.View
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import androidx.fragment.app.Fragment
import app.olauncher.R
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled

open class BaseFragment : Fragment() {
    override fun onCreateAnimation(transit: Int, enter: Boolean, nextAnim: Int): Animation? {
        if (nextAnim == 0 || resources.configuration.layoutDirection != View.LAYOUT_DIRECTION_RTL) return null
        val mirrored = when (nextAnim) {
            R.anim.enter_right -> R.anim.enter_left
            R.anim.enter_left -> R.anim.enter_right
            R.anim.exit_left -> R.anim.exit_right
            R.anim.exit_right -> R.anim.exit_left
            else -> return null
        }
        if (requireContext().isSystemAnimationsDisabled() || requireContext().isEinkDisplay()) return null
        return AnimationUtils.loadAnimation(requireContext(), mirrored)
    }

    override fun onCreateAnimator(transit: Int, enter: Boolean, nextAnim: Int): Animator? {
        if (nextAnim != 0 && (requireContext().isSystemAnimationsDisabled() || requireContext().isEinkDisplay()))
            return ValueAnimator.ofFloat(0f, 1f).setDuration(0)
        return null
    }
}
