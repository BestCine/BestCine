package com.nuvio.app.features.search

import com.nuvio.app.features.library.normalizeLibrarySearchText

internal fun buildMergedSearchSuggestions(
    query: String,
    recentSearches: List<String>,
    remoteSuggestions: List<SearchSuggestion>,
    limit: Int = 6,
): List<SearchSuggestion> {
    val normQuery = normalizeLibrarySearchText(query)
    if (normQuery.isEmpty() || limit <= 0) return emptyList()

    val seenTitles = hashSetOf<String>()
    val result = mutableListOf<SearchSuggestion>()

    fun tryAdd(item: SearchSuggestion) {
        if (result.size >= limit) return
        val cleanTitle = item.title.trim()
        if (cleanTitle.isEmpty()) return
        val normTitle = normalizeLibrarySearchText(cleanTitle)
        if (normTitle.isEmpty() || !seenTitles.add(normTitle)) return
        result += item.copy(title = cleanTitle)
    }

    // 1. Sugestões do histórico recente que combinam com o texto digitado
    recentSearches
        .asSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .filter { candidate ->
            val normCand = normalizeLibrarySearchText(candidate)
            normCand != normQuery && normCand.contains(normQuery)
        }
        .sortedByDescending { normalizeLibrarySearchText(it).startsWith(normQuery) }
        .take(2)
        .forEach { recent ->
            tryAdd(
                SearchSuggestion(
                    title = recent,
                    subtitle = "Busca recente",
                    fromHistory = true,
                ),
            )
        }

    // 2. Sugestões do catálogo (TMDB) priorizando prefixo exato
    val sortedRemote = remoteSuggestions.sortedByDescending {
        normalizeLibrarySearchText(it.title).startsWith(normQuery)
    }
    for (suggestion in sortedRemote) {
        tryAdd(suggestion)
    }

    return result
}
