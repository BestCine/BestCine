package com.nuvio.app.features.streams

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamQuickFiltersTest {
    @AfterTest
    fun tearDown() {
        StreamQuickFilterStore.clear()
    }

    private fun stream(
        name: String? = "BestCine",
        description: String? = null,
        url: String? = "https://cdn.example/video.mp4",
        infoHash: String? = null,
        videoSize: Long? = null,
    ) = StreamItem(
        name = name,
        description = description,
        url = url,
        infoHash = infoHash,
        addonName = "BestCine",
        addonId = "addon:bestcine",
        behaviorHints = StreamBehaviorHints(videoSize = videoSize),
    )

    @Test
    fun qualityFilterMaps360pTo480pAndFiltersOthers() {
        val s4k = stream(name = "BestCine 4K")
        val s1080 = stream(name = "BestCine 1080p")
        val s360 = stream(name = "BestCine 360p")
        val s480 = stream(name = "BestCine 480p")

        val filter = StreamQuickFilters(qualities = setOf(StreamQuickQuality.SD_480, StreamQuickQuality.UHD_4K))
        assertTrue(filter.matches(s4k))
        assertFalse(filter.matches(s1080))
        assertTrue(filter.matches(s360))
        assertTrue(filter.matches(s480))
    }

    @Test
    fun languageAndFileTypeAndUnknownSizeBehaviorsMatchSpec() {
        val gib = 1024L * 1024L * 1024L
        val ptHttpUnknownSize = stream(
            name = "BestCine 1080p",
            description = "PT Dublado\nHTTP MP4",
            url = "https://cdn.example/movie.mp4",
            videoSize = null,
        )
        val ptHttpTooLarge = stream(
            name = "BestCine 1080p",
            description = "PT Dublado",
            url = "https://cdn.example/movie.mp4",
            videoSize = 6L * gib,
        )
        val ptP2pSmall = stream(
            name = "Torrent 1080p",
            description = "Português",
            url = null,
            infoHash = "0123456789abcdef0123456789abcdef01234567",
            videoSize = 2L * gib,
        )
        val enHttpSmall = stream(
            name = "BestCine 1080p",
            description = "English",
            url = "https://cdn.example/en.mp4",
            videoSize = 2L * gib,
        )

        val filter = StreamQuickFilters(
            languages = setOf(StreamQuickLanguage.PORTUGUESE),
            fileTypes = setOf(StreamQuickFileType.HTTP),
            maxSizesGb = setOf(5),
        )
        assertTrue(filter.matches(ptHttpUnknownSize), "unknown file size must still pass")
        assertFalse(filter.matches(ptHttpTooLarge), "6 GiB exceeds ATÉ 5 GB limit")
        assertFalse(filter.matches(ptP2pSmall), "P2P must not pass HTTP-only filter")
        assertFalse(filter.matches(enHttpSmall), "English-only must not pass Portuguese filter")
    }

    @Test
    fun liveTvIsNeverHiddenAndFiltersPersistAcrossReloadsUntilCleared() {
        val liveGroup = AddonStreamGroup(
            addonName = "BestCine TV",
            addonId = "bestcine_tv",
            streams = listOf(stream(name = "Premiere", description = "Ao Vivo", videoSize = 50L * 1024 * 1024 * 1024)),
        )
        StreamQuickFilterStore.clear()
        StreamQuickFilterStore.toggleQuality(StreamQuickQuality.FHD_1080)
        StreamQuickFilterStore.toggleLanguage(StreamQuickLanguage.PORTUGUESE)

        val persistedBeforeReload = StreamQuickFilterStore.filters.value
        assertTrue(persistedBeforeReload.isActive)
        StreamQuickFilterStore.refreshFromStorage()
        assertEquals(persistedBeforeReload, StreamQuickFilterStore.filters.value)

        val liveRes = applyQuickFilters(listOf(liveGroup), StreamQuickFilterStore.filters.value, isLiveStream = true)
        assertEquals(1, liveRes.groups.first().streams.size)
        assertEquals(0, liveRes.hiddenCount)

        StreamQuickFilterStore.clear()
        StreamQuickFilterStore.refreshFromStorage()
        assertFalse(StreamQuickFilterStore.filters.value.isActive)
    }
}
