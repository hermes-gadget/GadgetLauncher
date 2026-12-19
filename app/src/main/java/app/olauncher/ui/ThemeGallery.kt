package app.olauncher.ui

import androidx.appcompat.content.res.AppCompatResources
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.olauncher.helper.showToast
import kotlinx.coroutines.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal class ThemeGallery(private val owner: Fragment, private val refresh: () -> Unit) {
    private val ctx get() = owner.requireContext()
    private val prefs get() = ctx.personal

    private val open = owner.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val resolver = ctx.contentResolver
            load { resolver.openInputStream(uri)!!.use(ThemeFile::read) }
        }
    }

    private val save = owner.registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) owner.viewLifecycleOwner.lifecycleScope.launch {
            val resolver = ctx.contentResolver
            val content = ThemeFile.encode(listOf(current()))
            val ok = withContext(Dispatchers.IO) {
                runCatching { resolver.openOutputStream(uri, "wt")!!.use { it.write(content.toByteArray()) } }.isSuccess
            }
            ctx.showToast(if (ok) "Theme saved" else "Could not save the theme")
        }
    }

    private fun current() = Theme.capture(prefs, prefs.getString("themeName", null) ?: "Personal")

    private fun saved(key: String): List<Theme> = prefs.getString(key, null)?.let {
        runCatching { ThemeFile.decode(it) }.getOrNull()
    }.orEmpty()

    private fun store(key: String, themes: List<Theme>) {
        prefs.edit { putString(key, if (themes.isEmpty()) null else ThemeFile.encode(themes)) }
    }

    private fun Actions.themeRow(theme: Theme, local: Boolean = false) {
        val sample = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor((theme.customAccent ?: theme.palette.accent))
        }
        val detail = theme.author.ifBlank { theme.icons.title }
        row("${theme.name}   ·   $detail", sample) { preview(theme, local) }
    }

    fun show() {
        Actions(ctx, "Themes").apply {
            row("Community catalogue") { catalogue() }
            row("Open theme file") {
                runCatching { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    .onFailure { ctx.showToast("No file picker available") }
            }
            row("Save or export current look") { nameTheme() }
            val mine = saved("savedThemes")
            if (mine.isNotEmpty()) {
                note("Saved on this phone")
                mine.forEach { themeRow(it, local = true) }
            }
            note("Included with the launcher")
            Theme.builtIns.forEach { themeRow(it) }
        }.show()
    }

    private fun nameTheme() {
        val field = EditText(ctx).apply { setSingleLine(); setText(current().name); selectAll() }
        fun named(action: (Theme) -> Unit) {
            val name = field.text.toString().trim()
            val theme = runCatching { Theme.capture(prefs, name) }.getOrNull()
            if (theme == null) ctx.showToast("Use a name of 1 to 48 characters")
            else {
                prefs.edit { putString("themeName", name) }
                action(theme)
            }
        }
        HomeDialog(ctx).setTitle("Name this look").setInput(field)
            .setMessage("Save the palette, icon style, clock, label size, tint and built-in fonts. Imported fonts use a system fallback. Apps and wallpaper stay private.")
            .setPositiveButton("Save here") { _, _ -> named(::keep) }
            .setNeutralButton("Export file") { _, _ -> named {
                runCatching { save.launch("${it.name}.json") }.onFailure { ctx.showToast("No file picker available") }
            } }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun keep(theme: Theme) {
        val themes = saved("savedThemes")
        if (theme in themes) return ctx.showToast("Already saved")
        if (themes.size == ThemeFile.MAX_THEMES) return ctx.showToast("Remove a saved theme first")
        store("savedThemes", listOf(theme) + themes)
        ctx.showToast("Saved to your themes")
    }

    private fun preview(theme: Theme, local: Boolean = false) {
        val sample = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.px(18), ctx.px(14), ctx.px(18), ctx.px(14))
            background = GradientDrawable().apply {
                cornerRadius = ctx.px(16).toFloat()
                setColor(androidx.core.graphics.ColorUtils.blendARGB(0xff52666f.toInt(), 0xff071116.toInt(),
                    if (theme.tint) theme.tintAmount / 100f else 0f))
            }
        }
        sample.addView(TextClock(ctx).apply {
            textSize = theme.layout.size * .75f
            format12Hour = theme.layout.twelve
            format24Hour = theme.layout.full
            typeface = ctx.face(theme.clock)
            setTextColor(-1)
        })
        for ((label, glyph) in listOf("Messages" to Glyph.CHAT, "Camera" to Glyph.CAMERA)) {
            sample.addView(TextView(ctx).apply {
                typeface = ctx.face(theme.font)
                text = label
                textSize = theme.size.toFloat()
                setTextColor(-1)
                gravity = Gravity.CENTER_VERTICAL
                minHeight = ctx.px(46)
                compoundDrawablePadding = ctx.px(12)
                val accent = (theme.customAccent ?: theme.palette.accent)
                val icon = when (theme.icons) {
                    IconStyle.ORIGINAL -> AppCompatResources.getDrawable(ctx, if (glyph == Glyph.CHAT)
                        android.R.drawable.sym_action_chat else android.R.drawable.ic_menu_camera)
                    IconStyle.OUTLINE -> PersonalGlyph(accent, false, glyph, label)
                    IconStyle.TILE -> PersonalGlyph(accent, true, glyph, label)
                    IconStyle.INITIAL -> PersonalGlyph(accent, true, null, label)
                    IconStyle.DOTS -> GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
                    IconStyle.NONE -> null
                }
                val side = ctx.px(if (theme.icons == IconStyle.DOTS) 10 else 27)
                icon?.setBounds(0, 0, side, side)
                setCompoundDrawablesRelative(icon, null, null, null)
            })
        }
        Actions(ctx, theme.name).apply {
            if (theme.author.isNotBlank()) note("By ${theme.author}")
            content(sample)
            note("${theme.customAccent?.hexColour() ?: theme.palette.title}   ·   ${theme.icons.title}   ·   ${theme.layout.title} clock\nYour apps, custom icons and wallpaper stay as they are.")
            row("Apply theme") {
                theme.applyTo(prefs)
                prefs.edit { putString("themeName", theme.name) }
                refresh()
            }
            if (local) row("Remove from saved") { store("savedThemes", saved("savedThemes") - theme) }
            else row("Save for later") { keep(theme) }
        }.show()
    }

    private fun catalogue() {
        val url = prefs.getString("galleryUrl", null)
        val themes = saved("gallery")
        Actions(ctx, "Community catalogue").apply {
            note("Open a shared JSON catalogue from a file or HTTPS link. A link contacts that site only when you open or refresh it. Nothing is uploaded.")
            row("Open catalogue file") {
                runCatching { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    .onFailure { ctx.showToast("No file picker available") }
            }
            row("Connect a catalogue") {
                val address = EditText(ctx).apply {
                    hint = "https://…"
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                    setSingleLine()
                }
                HomeDialog(ctx).setTitle("Catalogue link").setInput(address)
                    .setMessage("Use a public HTTPS address. This saves the link and a local copy for offline browsing.")
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton("Open") { _, _ -> connect(address.text.toString().trim()) }.show()
            }
            if (url != null) row("Refresh   ·   ${URL(url).host}") { connect(url) }
            if (themes.isNotEmpty()) {
                row("Forget catalogue") { prefs.edit { remove("gallery"); remove("galleryUrl") } }
                themes.forEach { themeRow(it) }
            }
        }.show()
    }

    private fun connect(address: String) {
        val url = runCatching { URL(address) }.getOrNull()
        if (url == null || url.protocol != "https" || url.host.isBlank() || url.userInfo != null) {
            ctx.showToast("Use a public HTTPS link")
            return
        }
        load(address) {
            val connection = (url.openConnection() as HttpsURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/json")
            }
            try {
                require(connection.responseCode == 200)
                connection.inputStream.use(ThemeFile::read)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun load(address: String? = null, read: () -> List<Theme>) {
        var job: Job? = null
        val progress = HomeDialog(ctx).setTitle("Opening themes…")
            .setNegativeButton(android.R.string.cancel) { _, _ -> job?.cancel() }
            .setOnCancelListener { job?.cancel() }.show()
        job = owner.viewLifecycleOwner.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { runCatching { read().also { ThemeFile.encode(it) } }.getOrNull() }
            } finally {
                progress.dismiss()
            }
            if (result == null) {
                ctx.showToast("Could not load themes. Check the file or connection.")
            } else if (address == null && result.size == 1) {
                preview(result.single())
            } else {
                store("gallery", result)
                prefs.edit { putString("galleryUrl", address) }
                catalogue()
            }
        }
    }
}
