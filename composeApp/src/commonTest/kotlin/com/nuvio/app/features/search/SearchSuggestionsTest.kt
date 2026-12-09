package com.nuvio.app.features.search

import com.nuvio.app.features.tmdb.TmdbService
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchSuggestionsTest {

    @Test
    fun parsesTmdbMultiSuggestionsAndFiltersPeopleAndAdults() {
        val raw = """
            {
              "results": [
                {"media_type":"person","name":"Bryan Cranston"},
                {"media_type":"tv","name":"Breaking Bad","first_air_date":"2008-01-20","adult":false,"genre_ids":[18,80]},
                {"media_type":"movie","title":"Toy Story","release_date":"1995-11-22","adult":false,"genre_ids":[16,10751]},
                {"media_type":"movie","title":"Adult Movie","release_date":"2020-01-01","adult":true,"genre_ids":[18]}
              ]
            }
        """.trimIndent()

        val all = TmdbService.parseTmdbMultiSuggestionsJson(raw, limit = 6, kidsOnly = false)
        assertEquals(2, all.size)
        assertEquals("Breaking Bad", all[0].title)
        assertEquals("Série • 2008", all[0].subtitle)
        assertEquals("Toy Story", all[1].title)
        assertEquals("Filme • 1995", all[1].subtitle)

        val kids = TmdbService.parseTmdbMultiSuggestionsJson(raw, limit = 6, kidsOnly = true)
        assertEquals(listOf("Toy Story"), kids.map { it.title })
    }

    @Test
    fun mergesRecentSearchesAndRemoteWithoutDuplicates() {
        val merged = buildMergedSearchSuggestions(
            query = "break",
            recentSearches = listOf("Breaking Bad", "Other Show"),
            remoteSuggestions = listOf(
                SearchSuggestion(title = "Breaking Bad", subtitle = "Série • 2008", mediaType = "series"),
                SearchSuggestion(title = "Prison Break", subtitle = "Série • 2005", mediaType = "series"),
                SearchSuggestion(title = "Breaking Dawn", subtitle = "Filme • 2011", mediaType = "movie"),
            ),
            limit = 6,
        )
        assertEquals(listOf("Breaking Bad", "Breaking Dawn", "Prison Break"), merged.map { it.title })
        assertEquals(true, merged[0].fromHistory)
    }
}
