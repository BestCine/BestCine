package com.nuvio.app.features.library

internal fun normalizeLibrarySearchText(value: String): String {
    if (value.isBlank()) return ""
    val sb = StringBuilder(value.length)
    var lastWasSpace = true
    for (ch in value.trim().lowercase()) {
        val mapped = when (ch) {
            'á', 'à', 'â', 'ã', 'ä', 'å' -> 'a'
            'é', 'è', 'ê', 'ë' -> 'e'
            'í', 'ì', 'î', 'ï' -> 'i'
            'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
            'ú', 'ù', 'û', 'ü' -> 'u'
            'ç' -> 'c'
            'ñ' -> 'n'
            else -> ch
        }
        if (mapped.isWhitespace()) {
            if (!lastWasSpace) {
                sb.append(' ')
                lastWasSpace = true
            }
        } else {
            sb.append(mapped)
            lastWasSpace = false
        }
    }
    return sb.toString().trim()
}

internal fun matchesLibrarySearch(item: LibraryItem, normalizedQuery: String): Boolean {
    if (normalizedQuery.isEmpty()) return true
    val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val haystack = buildString {
        append(normalizeLibrarySearchText(item.name))
        item.releaseInfo?.let {
            append(' ')
            append(normalizeLibrarySearchText(it))
        }
        if (item.genres.isNotEmpty()) {
            append(' ')
            append(normalizeLibrarySearchText(item.genres.joinToString(" ")))
        }
    }
    return tokens.all { token -> haystack.contains(token) }
}

internal fun filterLibrarySectionsByQuery(
    sections: List<LibrarySection>,
    query: String,
): List<LibrarySection> {
    val normalizedQuery = normalizeLibrarySearchText(query)
    if (normalizedQuery.isEmpty()) return sections
    return sections.mapNotNull { section ->
        val filteredItems = section.items.filter { matchesLibrarySearch(it, normalizedQuery) }
        if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
    }
}
