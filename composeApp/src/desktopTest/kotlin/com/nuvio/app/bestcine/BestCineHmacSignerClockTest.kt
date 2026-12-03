package com.nuvio.app.bestcine

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestCineHmacSignerClockTest {
    private val trustedUrl = "https://api.example.test/bc_tok123/bestcine-tv/catalog.json"
    private val trustedHost = "api.example.test"

    @BeforeTest
    @AfterTest
    fun resetClock() {
        BestCineHmacSigner.resetClockOffsetForTest()
    }

    @Test
    fun parsesRfc1123HttpDateAccurately() {
        val dateHeader = "Thu, 03 Dec 2026 03:27:29 GMT"
        val expectedMs = ZonedDateTime.parse(dateHeader, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        assertEquals(expectedMs, BestCineHmacSigner.parseHttpDateEpochMs(dateHeader))
    }

    @Test
    fun ignoresUntrustedOrPlainHttpOrigins() {
        val dateHeader = "Thu, 03 Dec 2026 03:27:29 GMT"
        val oneHourBehindMs = ZonedDateTime.parse(dateHeader, DateTimeFormatter.RFC_1123_DATE_TIME)
            .minusHours(1)
            .toInstant()
            .toEpochMilli()

        assertFalse(
            BestCineHmacSigner.observeServerDateHeader(
                url = "http://api.example.test/bc_tok123/bestcine-tv/catalog.json",
                dateHeader = dateHeader,
                nowMs = oneHourBehindMs,
                trustedHostOverride = trustedHost,
            ),
        )
        assertFalse(
            BestCineHmacSigner.observeServerDateHeader(
                url = "https://other.example.com/bc_tok123/bestcine-tv/catalog.json",
                dateHeader = dateHeader,
                nowMs = oneHourBehindMs,
                trustedHostOverride = trustedHost,
            ),
        )
        assertEquals(0L, BestCineHmacSigner.currentClockOffsetMs())
    }

    @Test
    fun calibratesOneHourClockDriftAndResetsWhenClockMatches() {
        val dateHeader = "Thu, 03 Dec 2026 03:27:29 GMT"
        val serverMs = ZonedDateTime.parse(dateHeader, DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
        val oneHourBehindMs = serverMs - 3_600_000L

        assertTrue(
            BestCineHmacSigner.observeServerDateHeader(
                url = trustedUrl,
                dateHeader = dateHeader,
                nowMs = oneHourBehindMs,
                trustedHostOverride = trustedHost,
            ),
        )
        assertEquals(3_600_000L, BestCineHmacSigner.currentClockOffsetMs())

        // Once clock is within 30s tolerance again, offset resets to 0.
        assertTrue(
            BestCineHmacSigner.observeServerDateHeader(
                url = trustedUrl,
                dateHeader = dateHeader,
                nowMs = serverMs - 5_000L,
                trustedHostOverride = trustedHost,
            ),
        )
        assertEquals(0L, BestCineHmacSigner.currentClockOffsetMs())
    }
}
