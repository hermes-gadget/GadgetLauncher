package app.olauncher.ui

import android.graphics.*
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import java.util.Locale
import kotlin.math.min

/** Original line art on a 24-unit square. The same shapes are used on tiles and outlines. */
internal enum class Glyph(val title: String, val keywords: String, data: String) {
    MAIL("Mail", "mail email inbox gmail outlook protonmail", "M5 5H19Q21 5 21 7V17Q21 19 19 19H5Q3 19 3 17V7Q3 5 5 5ZM4 7L12 13L20 7"),
    PHONE("Phone", "phone dialer calls incallui", "M4 3H8L10 8L7 10Q9 15 14 17L16 14L21 16V20Q21 22 17 21Q5 18 3 6Q2 3 4 3Z"),
    CHAT("Chat", "sms chat messaging messenger messages textra signal whatsapp telegram discord slack teams mms conversations", "M8 18L4 21V8Q4 4 9 4H15Q21 4 21 10V12Q21 18 15 18ZM9 10H16M9 13H13"),
    BROWSER("Web", "web browser internet chrome firefox chromium brave edge opera duckduckgo", "M3 12A9 9 0 1 0 21 12A9 9 0 1 0 3 12ZM3 12H21M12 3Q4 12 12 21Q20 12 12 3"),
    MAP("Maps", "map maps waze navigation transit gps uber lyft", "M12 21Q5 15 5 10A7 7 0 1 1 19 10Q19 15 12 21ZM9.5 10A2.5 2.5 0 1 0 14.5 10A2.5 2.5 0 1 0 9.5 10"),
    MUSIC("Music", "music player audio spotify song soundcloud tidal podcast podcasts radio", "M10 16V6L20 3V14M10 6L20 3M4 17A3 3 0 1 0 10 17A3 3 0 1 0 4 17M14 14A3 3 0 1 0 20 14A3 3 0 1 0 14 14"),
    CAMERA("Camera", "camera gcam", "M5 7H8L10 4H14L16 7H19Q21 7 21 9V17Q21 19 19 19H5Q3 19 3 17V9Q3 7 5 7ZM8 13A4 4 0 1 0 16 13A4 4 0 1 0 8 13"),
    PHOTO("Photos", "photos gallery picture photo images albums instagram", "M6 4H18Q20 4 20 6V18Q20 20 18 20H6Q4 20 4 18V6Q4 4 6 4ZM4 16L9 11L14 16L17 13L20 16M14 8H15"),
    VIDEO("Video", "video movies youtube tiktok twitch tv netflix vlc hulu plex", "M3 12A9 9 0 1 0 21 12A9 9 0 1 0 3 12ZM10 8L16 12L10 16Z"),
    CLOCK("Clock", "clock alarm deskclock timer stopwatch", "M3 12A9 9 0 1 0 21 12A9 9 0 1 0 3 12ZM12 7V12L16 14"),
    CALENDAR("Calendar", "calendar agenda schedule", "M6 5H18Q20 5 20 7V18Q20 20 18 20H6Q4 20 4 18V7Q4 5 6 5ZM8 3V7M16 3V7M4 10H20M8 15H10"),
    WEATHER("Weather", "weather climate forecast rain", "M8 14A6 6 0 1 1 18 10M6 19A3 3 0 0 1 6 13H9A5 5 0 0 1 18 12Q23 13 20 18Q19 19 17 19Z"),
    FILES("Files", "file files storage drive explorer downloads documentsui dropbox", "M3 7Q3 5 5 5H10L12 8H19Q21 8 21 10V17Q21 19 19 19H5Q3 19 3 17ZM3 11H20"),
    NOTES("Notes", "notes memo notepad keep todo tasks notion obsidian docs", "M6 3H18Q20 3 20 5V15L14 21H6Q4 21 4 19V5Q4 3 6 3ZM14 21V15H20M8 8H16M8 12H12"),
    BOOK("Read", "book books kindle read reader news ebooks", "M12 6Q9 3 3 5V19Q9 17 12 20Q15 17 21 19V5Q15 3 12 6ZM12 6V20"),
    USER("People", "people contacts friends social facebook linkedin", "M8 8A4 4 0 1 0 16 8A4 4 0 1 0 8 8M4 20Q5 14 12 14Q19 14 20 20Z"),
    SETTINGS("Settings", "settings setup tools controls", "M3 7H7M13 7H21M7 7A3 3 0 1 0 13 7A3 3 0 1 0 7 7M3 17H11M17 17H21M11 17A3 3 0 1 0 17 17A3 3 0 1 0 11 17"),
    CALCULATOR("Calculator", "calc calculator calculator2 math", "M3 7H11M7 3V11M14 7H21M5 15L10 20M5 20L10 15M14 16H21M14 19H21"),
    SECURITY("Security", "security vault password passwords auth authenticator bitwarden 1password pass vpn", "M6 10H18Q20 10 20 12V18Q20 20 18 20H6Q4 20 4 18V12Q4 10 6 10ZM8 10V7A4 4 0 1 1 16 7V10M12 14V16"),
    WALLET("Wallet", "bank cash wallet money finance payment payments pay cards paypal", "M6 6H18Q21 6 21 9V16Q21 19 18 19H6Q3 19 3 16V9Q3 6 6 6ZM3 10H21M7 15H10"),
    SHOP("Shop", "shop shopping store market amazon ebay vending", "M5 8H19L21 20H3ZM9 10V6A3 3 0 1 1 15 6V10"),
    GAME("Games", "games game arcade steam xbox gaming", "M7 6H17Q20 6 21 15Q22 22 15 16H9Q2 22 3 15Q4 6 7 6ZM6 11H10M8 9V13M15 12H15.2M17 10H17.2"),
    HEART("Health", "health fitness heart sleep fit run strava", "M12 20Q2 13 3 8Q4 2 12 6Q20 2 21 8Q22 13 12 20ZM9 12H15M12 9V15"),
    STAR("Favourite", "star favourite favorite", "M12 3L15 9L21 10L16.5 14.5L18 21L12 18L6 21L7.5 14.5L3 10L9 9Z"),
    PALETTE("Art", "art paint draw sketch design", "M12 3C6 3 3 7 3 12S7 21 12 21Q15 21 14 18Q13 15 16 15H18Q22 15 21 11Q20 3 12 3ZM7 12H7.3M9 8H9.3M14 7H14.3M17 10H17.3"),
    WIDGETS("Widgets", "widget widgets kwgt", "M5 4H19Q20 4 20 5V10Q20 11 19 11H5Q4 11 4 10V5Q4 4 5 4ZM4 15H10V21H4ZM15 18H21M18 15V21"),
    BUTTON("Button", "button touch gesture", "M5 13A8 8 0 1 1 15 20M10 10L21 14L16 16L14 21Z"),
    HEADPHONES("Headphones", "headset headphones", "M3 14V12C3 0 21 0 21 12V14M6 12H8V20H6Q3 20 3 17V15Q3 12 6 12ZM18 12H16V20H18Q21 20 21 17V15Q21 12 18 12Z"),
    SEARCH("Search", "search finder", "M4 10A6.5 6.5 0 1 0 17 10A6.5 6.5 0 1 0 4 10ZM15 15L21 21"),
    FOCUS("Focus", "focus time breaks wellbeing", "M6 3H18M6 21H18M7 3V6Q7 9 12 12Q17 9 17 6V3M7 21V18Q7 15 12 12Q17 15 17 18V21"),
    HOME("Home", "home house smart automation", "M3 11L12 3L21 11M6 10V20H10V14H14V20H18V10");

    val path: Path by lazy { PathParser.createPathFromPathData(data) }
    private val words = keywords.split(" ").toSet()
    companion object {
        private val split = Regex("[^a-z0-9]+")
        fun suggestions(label: String, pkg: String): List<Glyph> {
            val tokens = split.split("$label $pkg".lowercase(Locale.ROOT))
            return tokens.mapNotNull { token -> entries.firstOrNull { token in it.words } }.distinct()
        }
    }
}

internal fun initialOf(label: String): String {
    val text = label.trim()
    if (text.isEmpty()) return "•"
    return String(Character.toChars(Character.toUpperCase(text.codePointAt(0))))
}

/** Reuse antialiased masks at each icon size. The colour is set by each row, so
 * theme changes do not require regenerating or invalidating the cache. */
private val masks = object : android.util.LruCache<Int, Bitmap>(512 * 1024) {
    override fun sizeOf(key: Int, value: Bitmap) = value.allocationByteCount
}

private fun Glyph.mask(pixels: Int): Bitmap {
    val key = ordinal * 256 + pixels
    masks.get(key)?.let { return it }
    val bitmap = createBitmap(pixels, pixels, Bitmap.Config.ALPHA_8)
    Canvas(bitmap).apply {
        scale(pixels / 24f, pixels / 24f)
        drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
    }
    masks.put(key, bitmap)
    return bitmap
}

internal class PersonalGlyph(
    private val colour: Int, private val tile: Boolean, private val glyph: Glyph?, label: String
) : Drawable() {
    private val initial = initialOf(label)
    private val square = RectF(0f, 0f, 24f, 24f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private var opacity = 255

    override fun draw(canvas: Canvas) {
        val side = min(bounds.width(), bounds.height()) / 24f
        canvas.withTranslation(bounds.left.toFloat(), bounds.top.toFloat()) {
            canvas.scale(side, side)
            paint.color = colour
            paint.alpha = opacity
            paint.style = Paint.Style.FILL
            if (tile) {
                canvas.drawRoundRect(0f, 0f, 24f, 24f, 7f, 7f, paint)
                paint.color = if (Color.luminance(colour) > .38f) 0xff102025.toInt() else Color.WHITE
                paint.alpha = opacity
                canvas.scale(.8f, .8f, 12f, 12f)
            }
            if (glyph != null) {
                val pixels = (side * if (tile) 19.2f else 24f).toInt().coerceIn(1, 255)
                canvas.drawBitmap(glyph.mask(pixels), null, square, paint)
            } else {
                paint.textSize = 16f
                val width = paint.measureText(initial)
                if (width > 20f) paint.textSize *= 20f / width
                canvas.drawText(initial, 12f, 12f - (paint.ascent() + paint.descent()) / 2, paint)
            }
        }
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
