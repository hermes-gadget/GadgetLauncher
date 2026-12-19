package app.olauncher.ui

import android.content.SharedPreferences
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

internal enum class Palette(val title: String, val accent: Int, val onLight: Int) {
    MINT("Mint", 0xff9ce8d4.toInt(), 0xff164b48.toInt()),
    AMBER("Amber", 0xffffcd93.toInt(), 0xff6f3c09.toInt()),
    LILAC("Lilac", 0xffcbbcff.toInt(), 0xff503284.toInt()),
    SKY("Sky", 0xff99d7ff.toInt(), 0xff0a486f.toInt()),
    ROSE("Rose", 0xffffb8ca.toInt(), 0xff7c2246.toInt()),
    PEAR("Pear", 0xffd5ec97.toInt(), 0xff324d04.toInt()),
    CHALK("Chalk", 0xfff2f2ed.toInt(), 0xff1d2b32.toInt())
}

internal enum class IconStyle(val title: String) {
    ORIGINAL("App icons"), OUTLINE("Outlines"), TILE("Tiles"), INITIAL("Initials"), DOTS("Dots"), NONE("Text only")
}

internal enum class ClockLayout(val title: String, val twelve: String, val full: String, val size: Int) {
    LARGE("Large", "h:mm", "HH:mm", 62),
    STACK("Stacked", "h\nmm", "HH\nmm", 58),
    COMPACT("Compact", "h:mm a", "HH:mm", 36),
    SECONDS("With seconds", "h:mm:ss", "HH:mm:ss", 42)
}

internal val typefaces = linkedMapOf(
    "sans-serif" to "Sans", "sans-serif-light" to "Light", "serif" to "Serif",
    "monospace" to "Mono", "sans-serif-condensed" to "Condensed"
)

internal val SharedPreferences.palette: Palette
    get() = Palette.entries.getOrNull(getInt("palette", Palette.CHALK.ordinal)) ?: Palette.CHALK

internal val SharedPreferences.iconStyle: IconStyle
    get() = IconStyle.entries.find { it.name == getString("iconStyle", null) } ?: when {
        contains("icons") && !getBoolean("icons", false) -> IconStyle.NONE
        getBoolean("dots", false) -> IconStyle.DOTS
        getBoolean("icons", false) || contains("iconPack") -> IconStyle.ORIGINAL
        else -> IconStyle.NONE
    }

internal val SharedPreferences.clockLayout: ClockLayout
    get() = ClockLayout.entries.find { it.name == getString("clockLayout", null) } ?: ClockLayout.LARGE

internal const val LABEL_FONT = "sans-serif-light"
internal const val LABEL_SIZE = 26
internal val SharedPreferences.customAccent: Int?
    get() = if (contains("customAccent")) getInt("customAccent", 0) or 0xff000000.toInt() else null
internal val SharedPreferences.accentName get() = customAccent?.hexColour() ?: palette.title
internal fun Int.hexColour() = "#%06X".format(java.util.Locale.ROOT, this and 0xffffff)

internal const val DEFAULT_TINT = 55

internal val SharedPreferences.wallpaperTint: Int
    get() = if (getBoolean("tint", true)) getInt("tintAmount", DEFAULT_TINT).coerceIn(0, 100) else 0

internal data class Theme(
    val name: String,
    val palette: Palette = Palette.MINT,
    val icons: IconStyle = IconStyle.ORIGINAL,
    val font: String = "sans-serif",
    val clock: String = "sans-serif-light",
    val layout: ClockLayout = ClockLayout.LARGE,
    val size: Int = 19,
    val tint: Boolean = true,
    val author: String = "",
    val tintAmount: Int = DEFAULT_TINT,
    val customAccent: Int? = null
) {
    init {
        require(name.isNotBlank() && name.length <= 48 && author.length <= 48)
        require((name + author).none { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() })
        require(customAccent == null || customAccent ushr 24 == 255)
        require(font in typefaces && clock in typefaces && size in 14..28 && tintAmount in 0..100)
    }

    fun applyTo(prefs: SharedPreferences) {
        prefs.edit {
            putInt("palette", palette.ordinal)
            if (customAccent == null) remove("customAccent") else putInt("customAccent", customAccent)
            putString("iconStyle", icons.name)
            remove("iconPack")
            putString("font", font)
            putString("clock", clock)
            putString("clockLayout", layout.name)
            putInt("size", size)
            putBoolean("tint", tint)
            putInt("tintAmount", tintAmount)
        }
    }

    fun encode(): JSONObject = JSONObject()
        .put("name", name).put("author", author).put("palette", palette.name)
        .put("icons", icons.name).put("font", font).put("clock", clock)
        .put("layout", layout.name).put("size", size).put("tint", tint).put("tintAmount", tintAmount)
        .put("customAccent", customAccent)

    companion object {
        val builtIns = listOf(
            Theme("GadgetLauncher", Palette.CHALK, IconStyle.NONE, LABEL_FONT, size = LABEL_SIZE),
            Theme("Mint"),
            Theme("Amber", Palette.AMBER, IconStyle.DOTS, "serif", "serif"),
            Theme("Lilac", Palette.LILAC, IconStyle.NONE, "sans-serif-light", "monospace"),
            Theme("High tide", Palette.SKY, IconStyle.OUTLINE, layout = ClockLayout.STACK),
            Theme("Rose garden", Palette.ROSE, IconStyle.TILE, "sans-serif", "serif", ClockLayout.COMPACT),
            Theme("Daybreak", Palette.PEAR, IconStyle.INITIAL, "sans-serif-condensed", "monospace", ClockLayout.SECONDS),
            Theme("Paper", Palette.CHALK, IconStyle.OUTLINE, "sans-serif", "sans-serif", size = 22)
        )

        fun capture(prefs: SharedPreferences, name: String) = Theme(
            name, prefs.palette, prefs.iconStyle,
            prefs.getString("font", LABEL_FONT)?.takeIf { it in typefaces } ?: "sans-serif",
            prefs.getString("clock", null)?.takeIf { it in typefaces } ?: "sans-serif-light",
            prefs.clockLayout, prefs.getInt("size", LABEL_SIZE).coerceIn(14, 28), prefs.getBoolean("tint", true),
            tintAmount = prefs.getInt("tintAmount", DEFAULT_TINT).coerceIn(0, 100),
            customAccent = prefs.customAccent
        )

        fun decode(data: JSONObject): Theme {
            require(data.keys().asSequence().all { it in fields })
            return Theme(data.get("name") as String, Palette.valueOf(data.getString("palette")),
                IconStyle.valueOf(data.getString("icons")), data.getString("font"),
                data.getString("clock"), ClockLayout.valueOf(data.getString("layout")),
                data.get("size") as Int, data.get("tint") as Boolean,
                if (data.has("author")) data.get("author") as String else "",
                if (data.has("tintAmount")) data.get("tintAmount") as Int else DEFAULT_TINT,
                if (data.has("customAccent")) data.get("customAccent") as Int else null)
        }

        private val fields = setOf("name", "author", "palette", "icons", "font", "clock", "layout", "size", "tint", "tintAmount", "customAccent")
    }
}

// A gallery is just a collection of the same small, declarative records as a single theme.
// No assets, network links, executable content or preferences outside the allowlist.
internal object ThemeFile {
    const val LIMIT = 128 * 1024
    const val MAX_THEMES = 100
    private const val VERSION = "olauncher.themes/1"

    fun encode(themes: List<Theme>): String {
        require(themes.size in 1..MAX_THEMES)
        return JSONObject().put("format", VERSION).put("themes", JSONArray().apply {
            themes.forEach { put(it.encode()) }
        }).toString(2).also { require(it.toByteArray().size <= LIMIT) }
    }

    fun decode(raw: String): List<Theme> {
        require(raw.toByteArray().size <= LIMIT)
        val root = JSONObject(raw)
        require(root.length() == 2 && root.getString("format") == VERSION)
        val themes = root.getJSONArray("themes")
        require(themes.length() in 1..MAX_THEMES)
        return (0 until themes.length()).map { Theme.decode(themes.getJSONObject(it)) }
    }

    fun read(input: InputStream): List<Theme> {
        val bytes = ByteArray(LIMIT + 1)
        var offset = 0
        while (offset <= LIMIT) {
            val count = input.read(bytes, offset, bytes.size - offset)
            if (count < 0) break
            require(count > 0)
            offset += count
        }
        require(offset <= LIMIT)
        return decode(String(bytes, 0, offset, Charsets.UTF_8))
    }
}
