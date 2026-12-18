package app.olauncher.ui

import java.text.Normalizer
import java.util.Locale

internal object AlphabetIndex {
    const val SECTIONS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"
    private val marks = Regex("\\p{M}+")

    fun section(label: String): Char {
        val plain = Normalizer.normalize(label.trim(), Normalizer.Form.NFD)
            .replace(marks, "").uppercase(Locale.ROOT)
        return plain.firstOrNull()?.takeIf { it in 'A'..'Z' } ?: '#'
    }

    fun positions(labels: List<String>): Map<Char, Int> = buildMap {
        labels.forEachIndexed { index, label ->
            if (label.isNotBlank()) putIfAbsent(section(label), index)
        }
    }

    fun at(y: Float, height: Int, sections: List<Char>): Char? {
        if (height <= 0 || sections.isEmpty() || !y.isFinite()) return null
        return sections[(y / height * sections.size).toInt().coerceIn(sections.indices)]
    }
}
