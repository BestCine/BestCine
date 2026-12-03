package com.nuvio.app.features.details

import kotlin.test.Test
import kotlin.test.assertEquals

class MetaDetailsCanonicalTypeTest {
    @Test
    fun poisonedTvMetaTypeDoesNotOverrideMovieOrSeriesRequests() {
        assertEquals(
            "movie",
            canonicalMetaTypeForRequest(
                requestedType = "movie",
                returnedType = "tv",
                itemId = "tt22084616",
            ),
        )
        assertEquals(
            "series",
            canonicalMetaTypeForRequest(
                requestedType = "series",
                returnedType = "tv",
                itemId = "tt0944947",
            ),
        )
        assertEquals(
            "series",
            canonicalMetaTypeForRequest(
                requestedType = "anime",
                returnedType = "tv",
                itemId = "tt0388629",
            ),
        )
        assertEquals(
            "tv",
            canonicalMetaTypeForRequest(
                requestedType = "tv",
                returnedType = "tv",
                itemId = "bestcine_tv_12",
            ),
        )
    }
}
