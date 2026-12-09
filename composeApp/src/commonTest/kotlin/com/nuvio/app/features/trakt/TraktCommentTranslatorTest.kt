package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TraktCommentTranslatorTest {

    @Test
    fun parsesMultiSegmentGoogleTranslateJson() {
        val raw = """[[["Ótimo episódio! ","Great episode! ",null,null,10],["Final incrível.","Amazing ending.",null,null,10]],null,"en"]"""
        assertEquals("Ótimo episódio! Final incrível.", parseGoogleTranslateJson(raw))
    }

    @Test
    fun returnsNullForInvalidOrEmptyJson() {
        assertNull(parseGoogleTranslateJson(""))
        assertNull(parseGoogleTranslateJson("{}"))
        assertNull(parseGoogleTranslateJson("not-json"))
    }

    @Test
    fun splitsLongReviewRespectingMaxChunkSize() {
        val longText = List(40) { "Paragraph $it with some review text about this movie." }.joinToString("\n")
        val chunks = splitTextForTranslation(longText, maxChunkChars = 300)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 300 })
    }
}
