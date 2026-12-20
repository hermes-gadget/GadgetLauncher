package app.olauncher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs

/** A tap toggles the preview. Dragging and pinching adjust the same crop as the sliders. */
class WallpaperPhotoView(context: Context, attrs: AttributeSet?) : AppCompatImageView(context, attrs) {
    // Android enlarges static wallpaper around the centre of Home. Apply that scale
    // to the view so Android also maps touches back into the original crop space.
    // Baking it into the bitmap would zoom the photo twice after saving.
    private val homeScale by lazy(LazyThreadSafetyMode.NONE) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return@lazy 1f
        // The scale belongs to Android, has no public R constant and varies by device.
        @SuppressLint("DiscouragedApi")
        val id = resources.getIdentifier("config_wallpaperMaxScale", "dimen", "android")
        if (id == 0) return@lazy 1f
        try {
            resources.getFloat(id).takeIf { it.isFinite() && it >= 1f } ?: 1f
        } catch (_: Resources.NotFoundException) {
            1f
        }
    }

    internal var crop: WallpaperCrop? = null
        set(value) {
            field = value
            // Current already shows the system wallpaper, including its own zoom.
            val scale = if (value == null) 1f else homeScale
            scaleX = scale
            scaleY = scale
        }

    internal var onCropChanged: (() -> Unit)? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var x = 0f
    private var y = 0f
    private var dragged = false
    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val current = crop ?: return false
            current.magnify(width, height, detector.focusX, detector.focusY, current.zoom * detector.scaleFactor)
            onCropChanged?.invoke()
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val current = crop
        if (current == null || !isEnabled) return super.onTouchEvent(event)
        pinch.onTouchEvent(event)
        val pointer = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0) 1 else 0
        val nextX = event.getX(pointer)
        val nextY = event.getY(pointer)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> dragged = false
            MotionEvent.ACTION_POINTER_DOWN -> dragged = true
            MotionEvent.ACTION_MOVE -> {
                if (!dragged && abs(nextX - x) < slop && abs(nextY - y) < slop) return true
                dragged = true
                if (event.pointerCount == 1 && !pinch.isInProgress) {
                    current.drag(width, height, nextX - x, nextY - y)
                    onCropChanged?.invoke()
                }
            }
            MotionEvent.ACTION_UP -> if (!dragged) performClick()
        }
        x = nextX
        y = nextY
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
