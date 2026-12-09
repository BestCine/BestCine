package com.nuvio.app.bestcine.cast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestCineCastResumeHelperTest {

    @Test
    fun `resumes from saved position when local player is still at zero`() {
        val pos = BestCineCastResumeHelper.resolveInitialCastPositionMs(
            displayedPositionMs = 0L,
            activeInitialPositionMs = 0L,
            savedEntryPositionMs = 1_240_000L, // 20m40s
            savedEntryDurationMs = 3_600_000L, // 60m
            savedEntryCompleted = false,
        )
        assertEquals(1_240_000L, pos)
    }

    @Test
    fun `prefers activeInitialPositionMs when user opens DLNA before local player seeks`() {
        val pos = BestCineCastResumeHelper.resolveInitialCastPositionMs(
            displayedPositionMs = 2_000L,
            activeInitialPositionMs = 900_000L,
            savedEntryPositionMs = 600_000L,
            savedEntryDurationMs = 3_600_000L,
            savedEntryCompleted = false,
        )
        assertEquals(900_000L, pos)
    }

    @Test
    fun `prefers current local playback position when already playing past threshold`() {
        val pos = BestCineCastResumeHelper.resolveInitialCastPositionMs(
            displayedPositionMs = 1_500_000L,
            activeInitialPositionMs = 900_000L,
            savedEntryPositionMs = 600_000L,
            savedEntryDurationMs = 3_600_000L,
            savedEntryCompleted = false,
        )
        assertEquals(1_500_000L, pos)
    }

    @Test
    fun `starts from zero when video is already completed or near end credits`() {
        assertEquals(
            0L,
            BestCineCastResumeHelper.resolveInitialCastPositionMs(
                displayedPositionMs = 0L,
                activeInitialPositionMs = 0L,
                savedEntryPositionMs = 3_500_000L,
                savedEntryDurationMs = 3_600_000L,
                savedEntryCompleted = true,
            ),
        )
        assertEquals(
            0,
            BestCineCastResumeHelper.resolveResumeTargetSeconds(
                startPositionMs = 3_400_000L, // 94.4%
                startProgressFraction = null,
                knownDurationSec = 3600,
            ),
        )
    }

    @Test
    fun `computes target seconds from progress fraction once TV reports duration`() {
        assertEquals(
            0,
            BestCineCastResumeHelper.resolveResumeTargetSeconds(
                startPositionMs = 0L,
                startProgressFraction = 0.50f,
                knownDurationSec = 0,
            ),
        )
        assertEquals(
            1800,
            BestCineCastResumeHelper.resolveResumeTargetSeconds(
                startPositionMs = 0L,
                startProgressFraction = 0.50f,
                knownDurationSec = 3600,
            ),
        )
        assertEquals(
            0,
            BestCineCastResumeHelper.resolveResumeTargetSeconds(
                startPositionMs = 0L,
                startProgressFraction = 0.95f,
                knownDurationSec = 3600,
            ),
        )
    }

    @Test
    fun `tv readiness waits for PLAYING and rejects TRANSITIONING`() {
        assertFalse(BestCineCastResumeHelper.isTvReadyForInitialSeek("TRANSITIONING", 0, 3600))
        assertFalse(BestCineCastResumeHelper.isTvReadyForInitialSeek("STOPPED", 0, 0))
        assertTrue(BestCineCastResumeHelper.isTvReadyForInitialSeek("PLAYING", 0, 0))
        assertTrue(BestCineCastResumeHelper.isTvReadyForInitialSeek(null, 2, 3600))
        assertFalse(BestCineCastResumeHelper.isTvReadyForInitialSeek(null, 0, 0))
    }

    @Test
    fun `verifies whether TV landed near target with keyframe tolerance`() {
        assertTrue(BestCineCastResumeHelper.hasTvLandedNearTarget(tvPositionSec = 1192, targetSec = 1200))
        assertTrue(BestCineCastResumeHelper.hasTvLandedNearTarget(tvPositionSec = 1212, targetSec = 1200))
        assertFalse(BestCineCastResumeHelper.hasTvLandedNearTarget(tvPositionSec = 4, targetSec = 1200))
    }
}
