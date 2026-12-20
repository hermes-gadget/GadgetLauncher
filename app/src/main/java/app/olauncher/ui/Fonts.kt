package app.olauncher.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.olauncher.helper.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

// The original shared import remains usable even after replacing just one typeface.
internal enum class FontSlot(val key: String, val fileName: String) {
    SHARED("custom", "personal-font"), APP("custom-app", "app-font"), CLOCK("custom-clock", "clock-font");

    @Volatile private var cached: Typeface? = null
    fun file(ctx: Context) = File(ctx.filesDir, fileName)
    fun face(ctx: Context) = cached ?: runCatching { loadFont(file(ctx)) }.getOrNull()?.also { cached = it }
    fun store(ctx: Context, draft: ImportedFont): Boolean {
        if (!draft.file.renameTo(file(ctx))) return false
        cached = draft.face
        return true
    }
}

internal fun Context.face(name: String?): Typeface {
    val file = FontSlot.entries.find { it.key == name } ?: return Typeface.create(name, Typeface.NORMAL)
    return file.face(this) ?: Typeface.DEFAULT
}

internal fun Context.fontNames(slot: FontSlot, pending: Boolean = false) = typefaces.toMutableMap().apply {
    if (FontSlot.SHARED.file(this@fontNames).isFile) put(FontSlot.SHARED.key, "Original import")
    if (pending || slot.file(this@fontNames).isFile) put(slot.key, "Imported")
}

internal fun Context.selectFont(title: Int, options: Map<String, String>, current: String, select: (String) -> Unit) {
    HomeDialog(this).setTitle(title)
        .setSingleChoiceItems(options.values.toTypedArray(), options.keys.indexOf(current)) { dialog, index ->
            dialog.dismiss()
            select(options.keys.elementAt(index))
        }.setNegativeButton(android.R.string.cancel, null).show()
}

internal class ImportedFont(val file: File, val face: Typeface)

internal class FontPicker(private val owner: Fragment, private val picked: (ImportedFont) -> Unit) {
    private val picker = owner.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val ctx = owner.requireContext().applicationContext
        owner.viewLifecycleOwner.lifecycleScope.launch {
            var result: ImportedFont? = null
            try {
                withContext(Dispatchers.IO) { result = ctx.readFont(uri) }
                val draft = result
                if (draft != null) {
                    picked(draft)
                    result = null
                } else ctx.showToast("Choose a valid TTF or OTF file under 12 MB")
            } finally {
                result?.file?.delete()
            }
        }
    }

    fun open() {
        runCatching {
            picker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream"))
        }.onFailure { owner.requireContext().showToast("No file picker available") }
    }
}

// Reject truncated or mislabelled files before Android can silently replace them
// with the system font. Both TrueType and OpenType use an sfnt table directory.
internal fun validFont(file: File): Boolean = runCatching {
    RandomAccessFile(file, "r").use { input ->
        val length = input.length()
        if (length !in 12..12L * 1024 * 1024) return false
        if (input.readInt() !in setOf(0x00010000, 0x4f54544f, 0x74727565)) return false
        val count = input.readUnsignedShort()
        if (count !in 1..256 || 12 + count * 16 > length) return false
        input.seek(12)
        val tables = mutableSetOf<String>()
        repeat(count) {
            val tag = ByteArray(4)
            input.readFully(tag)
            tables.add(String(tag, Charsets.US_ASCII))
            input.skipBytes(4)
            val offset = input.readInt()
            val size = input.readInt()
            if (offset < 12 + count * 16 || size < 0 || offset.toLong() + size > length) return false
        }
        tables.containsAll(setOf("head", "maxp", "cmap")) && tables.any { it in setOf("glyf", "CFF ", "CFF2") }
    }
}.getOrDefault(false)

private fun loadFont(file: File): Typeface? {
    if (!validFont(file)) return null
    return if (Build.VERSION.SDK_INT >= 26) Typeface.Builder(file).build() else Typeface.createFromFile(file)
}

private fun Context.readFont(uri: Uri): ImportedFont? {
    val tmp = runCatching { File.createTempFile("incoming-font", ".tmp", cacheDir) }.getOrNull() ?: return null
    val font = runCatching {
        contentResolver.openInputStream(uri)!!.use { input ->
            tmp.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    total += count
                    require(total <= 12 * 1024 * 1024)
                    output.write(buffer, 0, count)
                }
            }
        }
        loadFont(tmp)
    }.getOrNull()
    if (font == null) {
        tmp.delete()
        return null
    }
    return ImportedFont(tmp, font)
}
