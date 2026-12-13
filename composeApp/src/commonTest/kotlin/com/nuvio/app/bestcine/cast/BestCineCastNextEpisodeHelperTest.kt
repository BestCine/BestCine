package com.nuvio.app.bestcine.cast

import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BestCineCastNextEpisodeHelperTest {

    private fun baseContext(
        bingeGroup: String? = "bestcine-kratos-dub-1080p",
        providerAddonId: String? = "addon:bestcine",
        providerName: String? = "BestCine",
        streamName: String? = "BestCine 1080p",
        streamSubtitle: String? = "Servidor Kratos • Dublado • 1080p",
        wasP2p: Boolean = false,
    ): BestCineCastSeriesContext = BestCineCastSeriesContext(
        parentMetaId = "tt0903747",
        parentMetaType = "series",
        contentType = "series",
        seriesTitle = "Breaking Bad",
        episodes = listOf(
            BestCineCastEpisodeRef(videoId = "tt0903747:1:1", season = 1, episode = 1, title = "Piloto"),
            BestCineCastEpisodeRef(videoId = "tt0903747:1:2", season = 1, episode = 2, title = "Cat's in the Bag"),
            BestCineCastEpisodeRef(videoId = "tt0903747:2:1", season = 2, episode = 1, title = "Seven Thirty-Seven"),
        ),
        currentEpisode = BestCineCastEpisodeRef(videoId = "tt0903747:1:1", season = 1, episode = 1, title = "Piloto"),
        bingeGroup = bingeGroup,
        providerAddonId = providerAddonId,
        providerName = providerName,
        streamName = streamName,
        streamSubtitle = streamSubtitle,
        wasP2p = wasP2p,
    )

    @Test
    fun nextEpisodeResolvesInOrderAndSkipsUnaired() {
        val ctx = baseContext()
        assertEquals("tt0903747:1:2", ctx.nextEpisode?.videoId)

        val endOfSeason = ctx.copy(
            currentEpisode = BestCineCastEpisodeRef(videoId = "tt0903747:1:2", season = 1, episode = 2),
        )
        assertEquals("tt0903747:2:1", endOfSeason.nextEpisode?.videoId)

        val unairedNext = ctx.copy(
            episodes = listOf(
                BestCineCastEpisodeRef(videoId = "tt0903747:1:1", season = 1, episode = 1, hasAired = true),
                BestCineCastEpisodeRef(videoId = "tt0903747:1:2", season = 1, episode = 2, hasAired = false),
            ),
        )
        assertNull(unairedNext.nextEpisode)
    }

    @Test
    fun matcherPicksExactBingeGroupMatch() {
        val ctx = baseContext(bingeGroup = "bestcine-kratos-dub-1080p")
        val streams = listOf(
            StreamItem(
                name = "BestCine 4K",
                description = "Servidor Zeus • Legendado",
                url = "https://cdn.example.test/ep2-leg.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-zeus-leg-4k"),
            ),
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Kratos • Dublado",
                url = "https://cdn.example.test/ep2-dub.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-kratos-dub-1080p"),
            ),
        )

        val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx)
        assertNotNull(match)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.EXACT_BINGE_GROUP, match.kind)
        assertEquals("https://cdn.example.test/ep2-dub.mp4", match.stream.url)
    }

    @Test
    fun matcherReturnsNullWhenOnlyOppositeLanguageExists() {
        val ctx = baseContext(bingeGroup = "bestcine-kratos-dub-1080p")
        val streams = listOf(
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Zeus • Legendado PT-BR",
                url = "https://cdn.example.test/ep2-leg.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-zeus-leg-1080p"),
            ),
        )

        val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx)
        assertNull(match)
    }

    @Test
    fun matcherFallsBackToOtherSourceWithSameResolutionAndSameLanguage() {
        val ctx = baseContext(
            bingeGroup = "bestcine-kratos-dub-1080p",
            streamName = "BestCine 1080p",
            streamSubtitle = "Servidor Kratos • Dublado • 1080p",
        )
        val streams = listOf(
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Ares • Legendado • 1080p",
                url = "https://cdn.example.test/ep2-leg-1080.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-ares-leg-1080p"),
            ),
            StreamItem(
                name = "BestCine 720p",
                description = "Servidor Zeus • Dublado • 720p",
                url = "https://cdn.example.test/ep2-dub-720.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-zeus-dub-720p"),
            ),
            StreamItem(
                name = "Torrentio 1080p",
                description = "Dual Áudio 🇧🇷 • 1080p",
                infoHash = "0123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Zeus • Dublado • 1080p",
                url = "https://cdn.example.test/ep2-dub-1080.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
                behaviorHints = StreamBehaviorHints(bingeGroup = "bestcine-zeus-dub-1080p"),
            ),
        )

        val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx)
        assertNotNull(match)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.SAME_RESOLUTION_FALLBACK, match.kind)
        assertEquals("1080p", match.matchedResolutionLabel)
        // Prefere HTTP do mesmo addon sobre P2P de outro addon quando ambos são 1080p Dublado
        assertEquals("https://cdn.example.test/ep2-dub-1080.mp4", match.stream.url)
    }

    @Test
    fun matcherStepsDownResolutionKeepingLanguageForDubbedAndSubtitled() {
        // Caso 1: 1080p Dublado sem nenhum 1080p Dublado -> desce para 720p Dublado (ignora 1080p Legendado e 480p Dublado)
        val dubCtx = baseContext(
            bingeGroup = "bestcine-kratos-dub-1080p",
            streamName = "BestCine 1080p",
            streamSubtitle = "Servidor Kratos • Dublado • 1080p",
        )
        val dubStreams = listOf(
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Zeus • Legendado • 1080p",
                url = "https://cdn.example.test/ep2-leg-1080.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
            StreamItem(
                name = "BestCine 480p",
                description = "Servidor Hades • Dublado • 480p",
                url = "https://cdn.example.test/ep2-dub-480.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
            StreamItem(
                name = "BestCine 720p",
                description = "Servidor Apollo • Dublado • 720p",
                url = "https://cdn.example.test/ep2-dub-720.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
        )

        val dubMatch = BestCineCastNextEpisodeMatcher.findSameSourceStream(dubStreams, dubCtx)
        assertNotNull(dubMatch)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.LOWER_RESOLUTION_FALLBACK, dubMatch.kind)
        assertEquals("720p", dubMatch.matchedResolutionLabel)
        assertEquals("https://cdn.example.test/ep2-dub-720.mp4", dubMatch.stream.url)

        // Caso 2: 4K Legendado sem 4K nem 1080p Legendado -> desce para 720p Legendado (ignora 4K/1080p Dublado)
        val legCtx = baseContext(
            bingeGroup = "bestcine-kratos-leg-4k",
            streamName = "BestCine 4K",
            streamSubtitle = "Servidor Kratos • Legendado • 2160p",
        )
        val legStreams = listOf(
            StreamItem(
                name = "BestCine 4K",
                description = "Servidor Zeus • Dublado • 2160p",
                url = "https://cdn.example.test/ep2-dub-4k.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Zeus • Dublado • 1080p",
                url = "https://cdn.example.test/ep2-dub-1080.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
            StreamItem(
                name = "BestCine 720p",
                description = "Servidor Apollo • Legendado PT-BR • 720p",
                url = "https://cdn.example.test/ep2-leg-720.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
        )

        val legMatch = BestCineCastNextEpisodeMatcher.findSameSourceStream(legStreams, legCtx)
        assertNotNull(legMatch)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.LOWER_RESOLUTION_FALLBACK, legMatch.kind)
        assertEquals("720p", legMatch.matchedResolutionLabel)
        assertEquals("https://cdn.example.test/ep2-leg-720.mp4", legMatch.stream.url)
    }

    @Test
    fun matcherFingerprintNeverSwapsDubbedToSubtitled() {
        val ctx = baseContext(
            bingeGroup = null,
            streamName = "Servidor Kratos 1080p",
            streamSubtitle = "Dublado • 1080p",
        )
        val streams = listOf(
            StreamItem(
                name = "Servidor Kratos 1080p",
                description = "Legendado • 1080p",
                url = "https://cdn.example.test/ep2-leg.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
        )

        assertNull(BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx))

        val withDub = streams + StreamItem(
            name = "Servidor Kratos 1080p",
            description = "Dublado • 1080p",
            url = "https://cdn.example.test/ep2-dub.mp4",
            addonName = "BestCine",
            addonId = "addon:bestcine",
        )
        val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(withDub, ctx)
        assertNotNull(match)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.STRICT_FINGERPRINT, match.kind)
        assertEquals("https://cdn.example.test/ep2-dub.mp4", match.stream.url)
    }

    @Test
    fun matcherNeverJumpsFromBestCineHttpToTorrentioP2pAndStepsDownInsideBestCine() {
        val ctx = baseContext(
            bingeGroup = "bestcine-kratos-dub-1080p",
            providerAddonId = "addon:bestcine",
            providerName = "BestCine",
            streamName = "BestCine 1080p",
            streamSubtitle = "Servidor Kratos • Dublado • 1080p",
            wasP2p = false,
        )
        val streams = listOf(
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.MULTI.WEB-DL 🇧🇷",
                infoHash = "0123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.Dual.Audio 🇧🇷",
                infoHash = "1123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
            StreamItem(
                name = "BestCine 720p",
                description = "Servidor Apollo • Dublado • 720p",
                url = "https://cdn.example.test/ep2-dub-720.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
        )

        val match = BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx)
        assertNotNull(match)
        assertEquals(BestCineCastNextEpisodeMatcher.MatchKind.LOWER_RESOLUTION_FALLBACK, match.kind)
        assertEquals("720p", match.matchedResolutionLabel)
        assertEquals("https://cdn.example.test/ep2-dub-720.mp4", match.stream.url)
    }

    @Test
    fun matcherReturnsNullInsteadOfSwitchingToTorrentioOrMultiSubtitled() {
        val ctx = baseContext(
            bingeGroup = "bestcine-kratos-dub-1080p",
            providerAddonId = "addon:bestcine",
            providerName = "BestCine",
            streamName = "BestCine 1080p",
            streamSubtitle = "Servidor Kratos • Dublado • 1080p",
            wasP2p = false,
        )
        val streams = listOf(
            StreamItem(
                name = "BestCine 1080p",
                description = "Servidor Zeus • Legendado PT-BR • 1080p",
                url = "https://cdn.example.test/ep2-leg-1080.mp4",
                addonName = "BestCine",
                addonId = "addon:bestcine",
            ),
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.MULTI.WEB-DL 🇬🇧 🇧🇷",
                infoHash = "0123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.WEB-DL 🇧🇷",
                infoHash = "2123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
        )

        assertNull(BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx))
    }

    @Test
    fun matcherOnTorrentioP2pDoesNotTreatMultiAsPortugueseDubbed() {
        val ctx = baseContext(
            bingeGroup = null,
            providerAddonId = "addon:torrentio",
            providerName = "Torrentio",
            streamName = "Torrentio\n1080p",
            streamSubtitle = "Show.S01E01.1080p.Dublado.PT-BR",
            wasP2p = true,
        )
        val streams = listOf(
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.MULTI.WEB-DL 🇬🇧 🇫🇷",
                infoHash = "3123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
            StreamItem(
                name = "Torrentio\n1080p",
                description = "Show.S01E02.1080p.Dual.Audio 🇬🇧 🇯🇵",
                infoHash = "4123456789abcdef0123456789abcdef01234567",
                addonName = "Torrentio",
                addonId = "addon:torrentio",
            ),
        )

        assertNull(BestCineCastNextEpisodeMatcher.findSameSourceStream(streams, ctx))
    }

    @Test
    fun completionDetectorBlocksFalsePositivesAndTriggersAtRealEnd() {
        val detector = BestCineCastCompletionDetector(initialDurationSec = 2400) // 40 min

        // Mid-episode stop (e.g. user exited TV or network stall at 40%) must NEVER trigger
        assertFalse(detector.onPoll(positionSec = 960, durationSec = 2400, transportState = "PLAYING", isPlayingFlag = true, withinSeekGracePeriod = false))
        assertFalse(detector.onPoll(positionSec = 960, durationSec = 2400, transportState = "STOPPED", isPlayingFlag = true, withinSeekGracePeriod = false))

        // Near end (96%) while PAUSED must NOT trigger
        assertFalse(detector.onPoll(positionSec = 2310, durationSec = 2400, transportState = "PLAYING", isPlayingFlag = true, withinSeekGracePeriod = false))
        assertFalse(detector.onPoll(positionSec = 2310, durationSec = 2400, transportState = "PAUSED_PLAYBACK", isPlayingFlag = false, withinSeekGracePeriod = false))

        // Near end inside seek grace period must NOT trigger
        assertFalse(detector.onPoll(positionSec = 2399, durationSec = 2400, transportState = "STOPPED", isPlayingFlag = true, withinSeekGracePeriod = true))

        // Real end: STOPPED after reaching >= 95% -> triggers ONCE
        assertTrue(detector.onPoll(positionSec = 2395, durationSec = 2400, transportState = "STOPPED", isPlayingFlag = true, withinSeekGracePeriod = false))
        assertFalse(detector.onPoll(positionSec = 2395, durationSec = 2400, transportState = "STOPPED", isPlayingFlag = true, withinSeekGracePeriod = false))
    }

    @Test
    fun completionDetectorHandlesZeroWrapAndShortInvalidDuration() {
        // Invalid short duration (e.g. TV reported 0s or 60s) must never auto-advance
        val invalidDur = BestCineCastCompletionDetector(initialDurationSec = 60)
        assertFalse(invalidDur.onPoll(positionSec = 59, durationSec = 60, transportState = "PLAYING", isPlayingFlag = true, withinSeekGracePeriod = false))
        assertFalse(invalidDur.onPoll(positionSec = 0, durationSec = 60, transportState = "STOPPED", isPlayingFlag = true, withinSeekGracePeriod = false))

        // TV that resets RelTime to 00:00:00 at EOF after reaching 98%
        val wrapDetector = BestCineCastCompletionDetector(initialDurationSec = 1200)
        assertFalse(wrapDetector.onPoll(positionSec = 1180, durationSec = 1200, transportState = "PLAYING", isPlayingFlag = true, withinSeekGracePeriod = false))
        assertTrue(wrapDetector.onPoll(positionSec = 0, durationSec = 1200, transportState = "PLAYING", isPlayingFlag = true, withinSeekGracePeriod = false))
    }
}
