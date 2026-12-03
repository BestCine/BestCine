package com.nuvio.app.features.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackStallResumeTest {

    @Test
    fun closedStreamAfterPlaybackKeepsTheStalledPositionForTheNextPrepare() {
        val initialPositionMs = 1_193_023L
        val stalledPositionMs = 1_245_041L
        val session = PlaybackReopenSession(initialPositionMs)

        assertEquals(initialPositionMs, session.prepareStartPositionMs())
        session.onReady()

        val reopened = session.onFailure(
            failure = PlaybackSourceFailure.ClosedStream,
            positionMs = stalledPositionMs,
            durationMs = 2_721_803L,
        )

        assertTrue(reopened)
        assertEquals(stalledPositionMs, session.prepareStartPositionMs())
        assertTrue(session.probeAttempted)

        val adoptedRewoundPosition = session.onFailure(
            failure = PlaybackSourceFailure.ReadPositionOutOfRange,
            positionMs = initialPositionMs,
            durationMs = 2_721_803L,
        )

        assertFalse(adoptedRewoundPosition)
        assertEquals(stalledPositionMs, session.prepareStartPositionMs())
        assertFalse(
            useVodCacheForSource(
                vodCacheEnabled = true,
                youtubeChunked = false,
                adaptive = false,
                loopback = true,
            ),
        )
    }

    @Test
    fun startupFailureDoesNotReplaceTheInitialPosition() {
        val session = PlaybackReopenSession(initialPositionMs = 1_193_023L)

        val reopened = session.onFailure(
            failure = PlaybackSourceFailure.ClosedStream,
            positionMs = 0L,
            durationMs = 0L,
        )

        assertFalse(reopened)
        assertEquals(1_193_023L, session.prepareStartPositionMs())
        assertFalse(session.probeAttempted)
    }

    @Test
    fun loopbackSessionAllowsUpToThreeReopenAttemptsOnSeekStalls() {
        val session = PlaybackReopenSession(initialPositionMs = 60_000L, maxReopenAttempts = 3)
        session.onReady()

        assertTrue(session.onFailure(PlaybackSourceFailure.ClosedStream, 240_000L, 1_800_000L))
        assertTrue(session.onFailure(PlaybackSourceFailure.ReadPositionOutOfRange, 90_000L, 1_800_000L))
        assertTrue(session.onFailure(PlaybackSourceFailure.ClosedStream, 90_000L, 1_800_000L))
        assertFalse(session.onFailure(PlaybackSourceFailure.ClosedStream, 90_000L, 1_800_000L))
        assertEquals(90_000L, session.prepareStartPositionMs())

        session.onReady()
        assertTrue(session.onFailure(PlaybackSourceFailure.ClosedStream, 310_000L, 1_800_000L))
        assertEquals(310_000L, session.prepareStartPositionMs())
    }
}
