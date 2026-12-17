package com.nuvio.app.bestcine.tv

import com.nuvio.app.features.streams.StreamItem
import kotlinx.serialization.Serializable

@Serializable
data class BestCineTvMetaDto(
    val id: String = "",
    val type: String = "tv",
    val name: String = "",
    val poster: String? = null,
    val background: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
)

@Serializable
data class BestCineTvCatalogResponseDto(
    val metas: List<BestCineTvMetaDto> = emptyList(),
)

@Serializable
data class BestCineTvMetaResponseDto(
    val meta: BestCineTvMetaDto? = null,
)

data class BestCineTvEpgWindow(
    val title: String,
    val startLabel: String,
    val endLabel: String,
    val startMinutes: Int,
    val endMinutes: Int,
    val durationMinutes: Int,
) {
    fun progressAtBrtMinute(brtMinute: Int): Float {
        if (durationMinutes <= 0) return 0f
        val elapsed = if (endMinutes > startMinutes) {
            brtMinute - startMinutes
        } else {
            if (brtMinute >= startMinutes) brtMinute - startMinutes else (1440 - startMinutes) + brtMinute
        }
        return (elapsed.toFloat() / durationMinutes.toFloat()).coerceIn(0.02f, 1f)
    }
}

data class BestCineTvEpgDetails(
    val nowLine: String? = null,
    val nowWindow: BestCineTvEpgWindow? = null,
    val synopsis: String? = null,
    val upcomingLines: List<String> = emptyList(),
    val footerLine: String? = null,
    val rawText: String = "",
)

data class BestCineTvChannel(
    val id: String,
    val name: String,
    val group: String,
    val logoUrl: String?,
    val backgroundUrl: String?,
    val epgSummary: String,
    val epgFirstLine: String = "",
    val epgWindow: BestCineTvEpgWindow? = null,
)

data class BestCineTvCategoryItem(
    val name: String,
    val count: Int,
)

sealed interface BestCineTvResolveResult {
    data class Ready(
        val channel: BestCineTvChannel,
        val streams: List<StreamItem>,
        val fromCache: Boolean,
    ) : BestCineTvResolveResult

    data class Cooldown(
        val message: String,
        val retryAfterSeconds: Int,
    ) : BestCineTvResolveResult

    data class Error(
        val message: String,
    ) : BestCineTvResolveResult
}

data class BestCineSportsTeam(
    val name: String,
    val shortName: String,
    val logoUrl: String? = null,
    val score: String? = null,
)

enum class BestCineMatchState {
    UPCOMING,
    LIVE,
    FINISHED,
}

enum class BestCineSportCategory(
    val key: String,
    val label: String,
    val icon: String,
) {
    FUTEBOL("futebol", "Futebol", "⚽"),
    BASQUETE("basquete", "Basquete", "🏀"),
    VOLEI("volei", "Vôlei", "🏐"),
    TENIS("tenis", "Tênis", "🎾"),
    FUTEBOL_AMERICANO("futebol_americano", "Futebol Am.", "🏈"),
    AUTOMOBILISMO("automobilismo", "Fórmula 1", "🏎️"),
    LUTAS("lutas", "UFC / MMA", "🥊"),
}

data class BestCineSportPill(
    val id: String,
    val label: String,
    val icon: String,
)

fun defaultBestCineSportPills(): List<BestCineSportPill> =
    BestCineSportCategory.entries.map { BestCineSportPill(id = it.key, label = it.label, icon = it.icon) }

data class BestCineSportsMatch(
    val id: String,
    val league: String,
    val leagueLogoUrl: String? = null,
    val title: String,
    val kickoffMs: Long = 0L,
    val kickoffLabel: String = "",
    val state: BestCineMatchState = BestCineMatchState.UPCOMING,
    val statusLabel: String = "",
    val home: BestCineSportsTeam? = null,
    val away: BestCineSportsTeam? = null,
    val broadcasts: List<String> = emptyList(),
    val sportCategory: BestCineSportCategory = BestCineSportCategory.FUTEBOL,
    val sportKey: String = sportCategory.key,
    val sportLabel: String = sportCategory.label,
    val sportIcon: String = sportCategory.icon,
    val broadcastsFromBrazilianGuide: Boolean = false,
)

data class BestCineEpgChannelHit(
    val channel: BestCineTvChannel,
    val matchedProgramLine: String,
    val isLiveNow: Boolean,
)

data class BestCineBroadcastEpgAudit(
    val isConfirmedByEpg: Boolean = false,
    val isConflictingNow: Boolean = false,
    val currentProgramTitle: String? = null,
)

enum class BestCineMatchesSource {
    BESTCINE_SERVER,
    FUTEBOL_NA_TV,
    ESPN,
    FUTEBOL_NA_TV_AND_ESPN,
}

data class BestCineMatchesResult(
    val matches: List<BestCineSportsMatch>,
    val source: BestCineMatchesSource,
    val sportPills: List<BestCineSportPill> = defaultBestCineSportPills(),
)

data class BestCineMatchesState(
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val matches: List<BestCineSportsMatch> = emptyList(),
    val availableMatches: List<BestCineSportsMatch> = emptyList(),
    val sportPills: List<BestCineSportPill> = defaultBestCineSportPills(),
    val source: BestCineMatchesSource = BestCineMatchesSource.FUTEBOL_NA_TV,
    val selectedSportKey: String? = null,
    val error: String? = null,
    val fetchedAtMs: Long = 0L,
)

data class BestCineTvUiState(
    val isLoadingCatalog: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val channels: List<BestCineTvChannel> = emptyList(),
    val channelsByCategory: Map<String, List<BestCineTvChannel>> = emptyMap(),
    val categories: List<BestCineTvCategoryItem> = listOf(
        BestCineTvCategoryItem(BESTCINE_TV_ALL_CATEGORY, 0),
        BestCineTvCategoryItem(BESTCINE_TV_FAVORITES_CATEGORY, 0),
        BestCineTvCategoryItem(BESTCINE_TV_RECENTS_CATEGORY, 0),
        BestCineTvCategoryItem(BESTCINE_TV_MATCHES_CATEGORY, 0),
    ),
    val selectedCategory: String = BESTCINE_TV_ALL_CATEGORY,
    val favoriteChannelIds: Set<String> = emptySet(),
    val recentChannelIds: List<String> = emptyList(),
    val matchesState: BestCineMatchesState = BestCineMatchesState(),
    val categorySearchQuery: String = "",
    val searchQuery: String = "",
    val openingChannelId: String? = null,
    val activeChannel: BestCineTvChannel? = null,
    val activeStreams: List<StreamItem> = emptyList(),
    val activeStreamIndex: Int = 0,
    val isFullscreen: Boolean = false,
    val activeEpgDetails: BestCineTvEpgDetails? = null,
    val isLoadingEpg: Boolean = false,
    val bannerMessage: String? = null,
    val isBannerError: Boolean = false,
    val catalogError: String? = null,
) {
    val activeStream: StreamItem?
        get() = activeStreams.getOrNull(activeStreamIndex) ?: activeStreams.firstOrNull()
}

const val BESTCINE_TV_ALL_CATEGORY = "Todos"
const val BESTCINE_TV_FAVORITES_CATEGORY = "★ Favoritos"
const val BESTCINE_TV_RECENTS_CATEGORY = "🕒 Recém assistidos"
const val BESTCINE_TV_MATCHES_CATEGORY = "⚽ Jogos de hoje"
const val BESTCINE_TV_MAX_RECENTS = 10
