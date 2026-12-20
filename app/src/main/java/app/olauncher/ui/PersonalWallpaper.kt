package app.olauncher.ui

import androidx.core.graphics.createBitmap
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

internal fun decodeWallpaper(context: Context, uri: Uri): Bitmap? {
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

internal fun Context.wallpaperShade(amount: Int): Int {
    val base = if (dark) 0x071116 else 0xffffff
    return base or (((amount.coerceIn(0, 100) * 255 + 50) / 100) shl 24)
}

internal fun WallpaperCrop.matrix(width: Int, height: Int): Matrix {
    val crop = at(width, height)
    return Matrix().apply {
        setScale(crop.scale, crop.scale)
        postTranslate(crop.x, crop.y)
    }
}

// Keep the launcher shade out of the file sent to Android. It can be changed independently.
internal fun wallpaperBitmap(source: Bitmap, crop: WallpaperCrop, screenWidth: Int, screenHeight: Int): Bitmap {
    val height = minOf(2560, screenHeight)
    val width = (screenWidth.toFloat() * height / screenHeight).roundToInt().coerceAtLeast(1)
    return createBitmap(width, height).also {
        Canvas(it).drawBitmap(source, crop.matrix(width, height), Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
