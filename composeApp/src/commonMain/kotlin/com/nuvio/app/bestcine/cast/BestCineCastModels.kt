package com.nuvio.app.bestcine.cast

import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.watchprogress.WatchProgressPlaybackSession

data class BestCineCastDevice(
    val id: String,
    val friendlyName: String,
    val manufacturer: String = "",
    val modelName: String = "",
    val hostIp: String = "",
    val locationUrl: String,
    val avTransportControlUrl: String,
    val renderingControlUrl: String? = null,
) {
    val subtitle: String
        get() = listOf(manufacturer, modelName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" • ")
            .ifBlank { hostIp.ifBlank { "Dispositivo DLNA / Smart TV" } }
}

data class BestCineCastEpisodeRef(
    val videoId: String,
    val season: Int,
    val episode: Int,
    val title: String = "",
    val thumbnail: String? = null,
    val overview: String? = null,
    val released: String? = null,
    val hasAired: Boolean = true,
) {
    val shortCode: String
        get() = "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"

    val displayLabel: String
        get() = "T${season}E${episode}"
}

data class BestCineCastSeriesContext(
    val parentMetaId: String,
    val parentMetaType: String,
    val contentType: String? = null,
    val seriesTitle: String,
    val episodes: List<BestCineCastEpisodeRef> = emptyList(),
    val currentEpisode: BestCineCastEpisodeRef,
    val bingeGroup: String? = null,
    val providerAddonId: String? = null,
    val providerName: String? = null,
    val streamName: String? = null,
    val streamSubtitle: String? = null,
    val streamFilename: String? = null,
    val wasP2p: Boolean = false,
    val playbackSessionTemplate: WatchProgressPlaybackSession? = null,
) {
    val nextEpisode: BestCineCastEpisodeRef?
        get() {
            if (episodes.isEmpty()) return null
            val sorted = episodes.sortedWith(
                compareBy<BestCineCastEpisodeRef> { it.season }.thenBy { it.episode },
            )
            val currentIdx = sorted.indexOfFirst {
                it.season == currentEpisode.season && it.episode == currentEpisode.episode
            }
            if (currentIdx < 0) return null
            val candidate = sorted.getOrNull(currentIdx + 1) ?: return null
            return candidate.takeIf { it.hasAired }
        }
}

data class BestCineCastMedia(
    val title: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val contentType: String = "video/mp4",
    val isLive: Boolean = false,
    val startPositionMs: Long = 0L,
    val startProgressFraction: Float? = null,
    val durationMs: Long = 0L,
    val isP2pSource: Boolean = false,
    val playbackSession: WatchProgressPlaybackSession? = null,
    val seriesContext: BestCineCastSeriesContext? = null,
)

data class BestCineCastNextEpisodeFallbackEvent(
    val id: Long,
    val parentMetaId: String,
    val episode: BestCineCastEpisodeRef,
    val reason: String,
)

data class BestCineCastEpisodeSwitchedEvent(
    val id: Long,
    val parentMetaId: String,
    val episode: BestCineCastEpisodeRef,
    val stream: StreamItem,
    val resolvedUrl: String,
    val isP2pSource: Boolean,
)

data class BestCineCastState(
    val isScanning: Boolean = false,
    val devices: List<BestCineCastDevice> = emptyList(),
    val activeDevice: BestCineCastDevice? = null,
    val activeMedia: BestCineCastMedia? = null,
    val isConnecting: Boolean = false,
    val isPlayingOnTv: Boolean = false,
    val isLoadingNextEpisode: Boolean = false,
    val autoPlayNextEpisode: Boolean = false,
    val volumePercent: Int = 50,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
) {
    val isCasting: Boolean
        get() = activeDevice != null && activeMedia != null

    val nextEpisode: BestCineCastEpisodeRef?
        get() = activeMedia?.seriesContext?.nextEpisode
}
