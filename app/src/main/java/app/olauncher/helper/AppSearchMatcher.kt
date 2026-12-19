package app.olauncher.helper

import java.text.Normalizer

private val diacriticsRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
private val separatorsRegex = Regex("[-_+,.`'\\s\\p{Z}]")

/**
 * True if [appLabel] matches [query] for the app-drawer search: either a plain
 * case-insensitive substring match, or a match once both sides are normalised
 * (diacritics stripped, separator characters removed) — e.g. "cafe" matches
 * "Café", and "googlemaps" matches "Google Maps".
 */
fun appLabelMatches(appLabel: String, query: CharSequence): Boolean {
    if (appLabel.contains(query.trim(), true)) return true
    val normalizedQuery = query.normalizeForSearch()
    return normalizedQuery.isNotEmpty() && appLabel.normalizeForSearch().contains(normalizedQuery, true)
}

/** A match inside a name is useful in the list, but is too easy to type accidentally
 * while looking for a different app. Give single letters, shortcuts and symbols a tap. */
internal fun canOpenAutomatically(label: String, query: String): Boolean {
    if (query != query.trim() || query.startsWith("!")) return false
    val prefix = query.normalizeForSearch()
    return prefix.codePointCount(0, prefix.length) >= 2 && label.normalizeForSearch().startsWith(prefix, true)
}

private fun CharSequence.normalizeForSearch(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(diacriticsRegex, "")
        .replace(separatorsRegex, "")
