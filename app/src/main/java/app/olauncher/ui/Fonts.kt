package app.olauncher.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.RandomAccessFile

internal val Context.fontFile get() = File(filesDir, "personal-font")
@Volatile private var custom: Typeface? = null

internal fun Context.face(name: String?): Typeface {
    if (name != "custom") return Typeface.create(name, Typeface.NORMAL)
    return custom ?: runCatching { loadFont(fontFile) }.getOrNull()?.also { custom = it } ?: Typeface.DEFAULT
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

internal fun Context.importFace(uri: Uri): Boolean {
    val tmp = runCatching { File.createTempFile("incoming-font", ".tmp", filesDir) }.getOrNull() ?: return false
    return try {
        contentResolver.openInputStream(uri)?.use { input ->
            tmp.outputStream().use { output ->
                val buffer = ByteArray(8192)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    total += count
                    if (total > 12 * 1024 * 1024) return false
                    output.write(buffer, 0, count)
                }
            }
        } ?: return false
        val font = loadFont(tmp) ?: return false
        if (!tmp.renameTo(fontFile)) return false
        custom = font
        true
    } catch (_: Exception) {
        false
    } finally {
        tmp.delete()
    }
}
