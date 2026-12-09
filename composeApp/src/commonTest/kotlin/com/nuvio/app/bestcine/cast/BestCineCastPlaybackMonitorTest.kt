package com.nuvio.app.bestcine.cast

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class BestCineCastPlaybackMonitorTest {

    @Test
    fun detectsImmediateErrorOccurredWhenStopped() {
        val monitor = BestCineCastPlaybackMonitor(isLive = true, startedAtMs = 1_000L)
        val outcome = monitor.onSample(
            transport = DlnaTransportInfo(state = "STOPPED", status = "ERROR_OCCURRED"),
            nowMs = 3_000L,
        )
        assertIs<DlnaMonitorOutcome.PlaybackFailed>(outcome)
        assertEquals(BestCineCastPlaybackMonitor.CODEC_OR_FORMAT_ERROR_MESSAGE, outcome.reason)
    }

    @Test
    fun detectsErrorOccurredOnTwoConsecutiveTransitioningPolls() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        val first = monitor.onSample(
            transport = DlnaTransportInfo(state = "TRANSITIONING", status = "ERROR_OCCURRED"),
            nowMs = 2_500L,
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(first)

        val second = monitor.onSample(
            transport = DlnaTransportInfo(state = "TRANSITIONING", status = "ERROR_OCCURRED"),
            nowMs = 4_000L,
        )
        assertIs<DlnaMonitorOutcome.PlaybackFailed>(second)
    }

    @Test
    fun detectsCodecRejectionWhenTransitioningDropsToStopped() {
        val monitor = BestCineCastPlaybackMonitor(isLive = true, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("TRANSITIONING", "OK"), nowMs = 2_000L),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 4_000L),
        )
        val outcome = monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 6_000L)
        assertIs<DlnaMonitorOutcome.PlaybackFailed>(outcome)
    }

    @Test
    fun detectsSamsungFlashPlayingThenImmediateCodecRejection() {
        val monitor = BestCineCastPlaybackMonitor(isLive = true, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 2_500L, positionSec = 0),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 4_000L, positionSec = 0),
        )
        val outcome = monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 5_500L, positionSec = 0)
        assertIs<DlnaMonitorOutcome.PlaybackFailed>(outcome)
    }

    @Test
    fun respectsStartupGracePeriodWhenTvInitiallyReportsStopped() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        // TV ainda não começou a carregar nos primeiros 5s
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 2_500L),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 4_500L),
        )
        // Entra em TRANSITIONING e depois PLAYING -> nunca falha
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("TRANSITIONING", "OK"), nowMs = 6_000L),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 8_000L),
        )
    }

    @Test
    fun neverFailsDuringLongBufferingInTransitioning() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        var t = 2_500L
        repeat(15) {
            assertIs<DlnaMonitorOutcome.KeepPlaying>(
                monitor.onSample(DlnaTransportInfo("TRANSITIONING", "OK"), nowMs = t),
            )
            t += 2_000L
        }
    }

    @Test
    fun keepsPlayingWhilePausedOrOnTransientNullPoll() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 5_000L, positionSec = 10, durationSec = 3600),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PAUSED_PLAYBACK", "OK"), nowMs = 20_000L, positionSec = 25, durationSec = 3600),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(null, nowMs = 25_000L, positionSec = 25, durationSec = 3600),
        )
    }

    @Test
    fun detectsUserStopOnRemoteAfterNormalPlayback() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 5_000L, positionSec = 300, durationSec = 3600),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 30_000L, positionSec = 300, durationSec = 3600),
        )
        val outcome = monitor.onSample(
            DlnaTransportInfo("STOPPED", "OK"),
            nowMs = 33_000L,
            positionSec = 0,
            durationSec = 3600,
        )
        val ended = assertIs<DlnaMonitorOutcome.PlaybackEnded>(outcome)
        assertEquals(false, ended.completed)
    }

    @Test
    fun marksCompletedWhenVodFinishesNearEnd() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 5_000L, positionSec = 3500, durationSec = 3600),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("STOPPED", "OK"), nowMs = 60_000L, positionSec = 3590, durationSec = 3600),
        )
        val outcome = monitor.onSample(
            DlnaTransportInfo("STOPPED", "OK"),
            nowMs = 63_000L,
            positionSec = 0,
            durationSec = 3600,
        )
        val ended = assertIs<DlnaMonitorOutcome.PlaybackEnded>(outcome)
        assertEquals(true, ended.completed)
    }

    @Test
    fun ignoresStoppedDuringSeekGracePeriod() {
        val monitor = BestCineCastPlaybackMonitor(isLive = false, startedAtMs = 1_000L)
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(DlnaTransportInfo("PLAYING", "OK"), nowMs = 5_000L, positionSec = 60, durationSec = 3600),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(
                DlnaTransportInfo("STOPPED", "OK"),
                nowMs = 20_000L,
                positionSec = 60,
                durationSec = 3600,
                withinSeekGracePeriod = true,
            ),
        )
        assertIs<DlnaMonitorOutcome.KeepPlaying>(
            monitor.onSample(
                DlnaTransportInfo("STOPPED", "OK"),
                nowMs = 21_500L,
                positionSec = 60,
                durationSec = 3600,
                withinSeekGracePeriod = true,
            ),
        )
    }
}
