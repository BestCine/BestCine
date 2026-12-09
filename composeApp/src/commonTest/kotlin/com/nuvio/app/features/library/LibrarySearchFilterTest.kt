package com.nuvio.app.features.library

import kotlin.test.Test
import kotlin.test.assertEquals

class LibrarySearchFilterTest {

    private val sampleSections = listOf(
        LibrarySection(
            type = "movie",
            displayTitle = "Filmes",
            items = listOf(
                LibraryItem(id = "tt1", type = "movie", name = "Ação Explosiva", releaseInfo = "2024", genres = listOf("Ação"), savedAtEpochMs = 1L),
                LibraryItem(id = "tt2", type = "movie", name = "Cidade de Deus", releaseInfo = "2002", genres = listOf("Drama", "Crime"), savedAtEpochMs = 2L),
            ),
        ),
        LibrarySection(
            type = "series",
            displayTitle = "Séries",
            items = listOf(
                LibraryItem(id = "tt3", type = "series", name = "Breaking Bad", releaseInfo = "2008", genres = listOf("Drama"), savedAtEpochMs = 3L),
            ),
        ),
    )

    @Test
    fun matchesIgnoringAccentsAndCase() {
        val filtered = filterLibrarySectionsByQuery(sampleSections, "acao")
        assertEquals(1, filtered.size)
        assertEquals(listOf("tt1"), filtered.first().items.map { it.id })
    }

    @Test
    fun matchesByYearAndGenreTokens() {
        val filtered = filterLibrarySectionsByQuery(sampleSections, "drama 2002")
        assertEquals(1, filtered.size)
        assertEquals(listOf("tt2"), filtered.first().items.map { it.id })
    }

    @Test
    fun blankQueryReturnsOriginalSections() {
        assertEquals(sampleSections, filterLibrarySectionsByQuery(sampleSections, "   "))
    }

    @Test
    fun noMatchReturnsEmptyList() {
        assertEquals(emptyList(), filterLibrarySectionsByQuery(sampleSections, "interestelar"))
    }
}
