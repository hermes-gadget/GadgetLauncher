package app.olauncher.ui

import androidx.core.graphics.toColorInt
import androidx.core.graphics.createBitmap
import app.olauncher.R
import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.TextView
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

internal data class Crop(val scale: Float, val x: Float, val y: Float)

internal fun crop(
    width: Int, height: Int, targetWidth: Int, targetHeight: Int, offset: Float,
    vertical: Float = offset, zoom: Float = 1f
): Crop {
    val scale = max(targetWidth.toFloat() / width, targetHeight.toFloat() / height) * zoom.coerceIn(1f, 4f)
    return Crop(scale, (targetWidth - width * scale) * offset.coerceIn(0f, 1f),
        (targetHeight - height * scale) * vertical.coerceIn(0f, 1f))
}

/** Keep the crop independent of preview pixels so an edit is reproduced at display resolution. */
internal class WallpaperCrop(private val width: Int, private val height: Int) {
    var x = .5f
    var y = .5f
    var zoom = 1f
        set(value) { field = value.coerceIn(1f, 4f) }

    fun at(w: Int, h: Int) = crop(width, height, w, h, x, y, zoom)

    fun drag(w: Int, h: Int, dx: Float, dy: Float) {
        val scale = at(w, h).scale
        val excessX = width * scale - w
        val excessY = height * scale - h
        if (excessX > .5f) x = (x - dx / excessX).coerceIn(0f, 1f)
        if (excessY > .5f) y = (y - dy / excessY).coerceIn(0f, 1f)
    }

    fun magnify(w: Int, h: Int, focusX: Float, focusY: Float, nextZoom: Float) {
        val previous = at(w, h)
        zoom = nextZoom
        val current = at(w, h)
        val ratio = current.scale / previous.scale
        drag(w, h, focusX - (focusX - previous.x) * ratio - current.x,
            focusY - (focusY - previous.y) * ratio - current.y)
    }

    fun reset() {
        x = .5f
        y = .5f
        zoom = 1f
    }
}

internal class PersonalWallpaper(private val owner: Fragment) {
    private val ctx get() = owner.requireContext()
    private val picker = owner.registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) owner.viewLifecycleOwner.lifecycleScope.launch {
            val context = ctx.applicationContext
            val bitmap = withContext(Dispatchers.IO) { runCatching { decode(context, uri) }.getOrNull() }
            if (bitmap == null) ctx.showToast("Could not open that image") else preview(bitmap)
        }
    }

    fun choose() {
        val manager = WallpaperManager.getInstance(ctx)
        if (!manager.isWallpaperSupported || !manager.isSetWallpaperAllowed) {
            ctx.showToast("Wallpaper changes are disabled on this device")
            return
        }
        Actions(ctx, "Home wallpaper").apply {
            row("Choose a photo or image") {
                runCatching { picker.launch("image/*") }.onFailure { ctx.showToast("No image picker available") }
            }
            row("Solid colour") {
                val hex = EditText(ctx).apply { hint = "#102025"; isSingleLine = true }
                HomeDialog(ctx).setTitle("Hex colour").setInput(hex)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Preview") { _, _ ->
                        val code = hex.text.toString().trim().removePrefix("#")
                        if (code.matches(Regex("[0-9a-fA-F]{6}"))) {
                            preview(createBitmap(1, 1).apply {
                                eraseColor("#$code".toColorInt())
                            })
                        } else ctx.showToast("Enter six hex digits")
                    }.show()
            }
        }.show()
    }

    private fun decode(context: Context, uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > 3072) decoder.setTargetSize(
                    max(1, info.size.width * 3072 / longest), max(1, info.size.height * 3072 / longest))
            }
        }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        while (max(options.outWidth, options.outHeight) / options.inSampleSize > 3072) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        val source = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
        }.getOrNull()
        val matrix = Matrix()
        when (orientation) {
            2 -> matrix.setScale(-1f, 1f)
            3 -> matrix.setRotate(180f)
            4 -> matrix.setScale(1f, -1f)
            5 -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            6 -> matrix.setRotate(90f)
            7 -> { matrix.setRotate(270f); matrix.postScale(-1f, 1f) }
            8 -> matrix.setRotate(270f)
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // Zoom and pan also have labelled sliders.
    private fun preview(source: Bitmap) {
        val metrics = ctx.resources.displayMetrics
        val ratio = metrics.widthPixels.toFloat() / metrics.heightPixels
        val height = minOf(2560, metrics.heightPixels)
        val width = (height * ratio).roundToInt().coerceAtLeast(1)
        val solid = source.width == 1 && source.height == 1
        val previewHeight = (metrics.heightPixels * if (solid) .42f else .4f).toInt()
        val position = WallpaperCrop(source.width, source.height)
        val previewWidth = (previewHeight * ratio).roundToInt().coerceAtLeast(1)
        val image = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.MATRIX
            source.density = Bitmap.DENSITY_NONE
            setImageBitmap(source)
        }
        fun transform(w: Int, h: Int): Matrix {
            val crop = position.at(w, h)
            return Matrix().apply {
                setScale(crop.scale, crop.scale)
                postTranslate(crop.x, crop.y)
            }
        }
        val horizontal = source.width.toFloat() / source.height > ratio
        val slider = SeekBar(ctx).apply { contentDescription = "Crop position" }
        val zoom = SeekBar(ctx).apply { contentDescription = "Zoom"; max = 300 }
        val hint = TextView(ctx).apply {
            gravity = Gravity.CENTER
            textSize = 14f
            setTextColor(ctx.ink)
        }
        fun display() {
            image.imageMatrix = transform(previewWidth, previewHeight)
            slider.progress = ((if (horizontal) position.x else position.y) * 100).roundToInt()
            zoom.progress = ((position.zoom - 1) * 100).roundToInt()
            hint.text = ctx.getString(R.string.photo_adjustment, zoom.progress + 100)
        }
        fun listen(bar: SeekBar, update: (Int) -> Unit) {
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, user: Boolean) {
                    if (user) {
                        update(value)
                        display()
                    }
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        listen(slider) {
            if (horizontal) position.x = it / 100f else position.y = it / 100f
        }
        listen(zoom) { position.magnify(previewWidth, previewHeight, previewWidth / 2f, previewHeight / 2f, 1f + it / 100f) }
        val pinch = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                position.magnify(previewWidth, previewHeight, detector.focusX, detector.focusY,
                    position.zoom * detector.scaleFactor)
                display()
                return true
            }
        })
        var oldX = 0f
        var oldY = 0f
        image.setOnTouchListener { _, event ->
            pinch.onTouchEvent(event)
            val pointer = if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == 0) 1 else 0
            val x = event.getX(pointer)
            val y = event.getY(pointer)
            if (event.actionMasked == MotionEvent.ACTION_MOVE && event.pointerCount == 1 && !pinch.isInProgress) {
                position.drag(previewWidth, previewHeight, x - oldX, y - oldY)
                display()
            }
            oldX = x
            oldY = y
            true
        }
        display()
        val layout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(ctx.px(16), 0, ctx.px(16), 0)
            addView(image, previewWidth, previewHeight)
            if (!solid) {
                addView(hint, -1, -2)
                addView(zoom, -1, ctx.px(42))
                if (kotlin.math.abs(source.width.toFloat() / source.height - ratio) > .001f) {
                    addView(slider, -1, ctx.px(42))
                }
            }
        }
        val dialog = HomeDialog(ctx).setTitle("Home wallpaper").setView(layout)
            .apply { if (!solid) setNeutralButton("Reset", null) }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Set wallpaper") { _, _ ->
                val manager = WallpaperManager.getInstance(ctx)
                val matrix = transform(width, height)
                owner.lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            val result = createBitmap(width, height)
                            Canvas(result).drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
                            manager.setBitmap(result, null, false, WallpaperManager.FLAG_SYSTEM) > 0
                        }.getOrDefault(false)
                    }
                    if (!success && owner.isAdded) ctx.showToast("Could not set wallpaper")
                }
            }.show()
        if (!solid) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            position.reset()
            display()
        }
    }
}
