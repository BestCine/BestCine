package com.nuvio.app.features.streams

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineAnimeIdResolver
import com.nuvio.app.core.build.AppFeaturePolicy
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.isOfficialTorrentio
import com.nuvio.app.features.addons.supportsResource
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.plugins.PluginsUiState
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerStreams

internal fun AddonManifest.supportsStream(
    type: String,
    videoId: String,
    parentMetaId: String? = null,
): Boolean {
    if (supportsResource("stream", type, videoId)) return true
    val normalizedType = when (type.trim().lowercase()) {
        "show", "tvshow" -> "series"
        "tv" -> if (videoId.startsWith("bestcine_tv_", ignoreCase = true)) "tv" else "series"
        "anime" -> "series"
        else -> type
    }
    if (normalizedType != type && supportsResource("stream", normalizedType, videoId)) return true
    // IDs traduzíveis para IMDb (tt...) antes de consultar o BestCine:
    // - Animes/TVDB via ARM (kitsu:, mal:, anilist:, anidb:, tvdb:, type=anime)
    // - Progresso sincronizado da Conta Nuvio/TMDB/Trakt/Simkl (tmdb:, imdb:tt..., trakt:, simkl:)
    val isTranslatableExternalId = BestCineAnimeIdResolver.isAnimeMetaId(videoId) ||
        videoId.startsWith("tmdb:", ignoreCase = true) ||
        videoId.startsWith("imdb:tt", ignoreCase = true) ||
        videoId.startsWith("trakt:", ignoreCase = true) ||
        videoId.startsWith("simkl:", ignoreCase = true) ||
        type.equals("anime", ignoreCase = true)
    if (isTranslatableExternalId) {
        return supportsResource("stream", normalizedType, "tt0000000")
    }
    val parent = parentMetaId?.trim()?.takeIf { it.isNotEmpty() && it != videoId }
    if (parent != null) {
        return supportsStream(type = type, videoId = parent, parentMetaId = null)
    }
    return false
}

internal fun ManagedAddon.isAllowedStreamProvider(): Boolean =
    enabled && (
        AddonRepository.isBestCineOfficialAddonUrl(manifestUrl) ||
            manifest?.isOfficialTorrentio == true
        )

internal fun ManagedAddon.effectiveManifestForPlayback(): AddonManifest? {
    manifest?.let { return it }
    if (!isAllowedStreamProvider()) return null
    val session = BestCineAccountRepository.state.value.session
        ?.takeIf { it.user.tokenInstalacao.isNotBlank() }
        ?: return null
    return BestCineAccountRepository.loadCachedOrFallbackOfficialManifest(session.manifestUrl)
}

internal fun hasCompatiblePlaybackSource(
    addons: List<ManagedAddon>,
    plugins: PluginsUiState,
    type: String,
    videoId: String,
    parentMetaId: String? = null,
): Boolean = addons.any { it.isAllowedStreamProvider() && it.manifest?.supportsStream(type, videoId, parentMetaId) == true } ||
    (plugins.pluginsEnabled && plugins.scrapers.any { it.enabled && it.supportsType(type) })

internal class PlaybackAvailability(
    private val addons: List<ManagedAddon>,
    private val plugins: PluginsUiState,
    private val bestCineFallbackManifest: AddonManifest? = null,
) {
    fun canStream(
        type: String,
        videoId: String,
        parentMetaId: String? = null,
    ): Boolean {
        if (hasCompatiblePlaybackSource(addons, plugins, type, videoId, parentMetaId)) return true
        if (bestCineFallbackManifest != null && bestCineFallbackManifest.supportsStream(type, videoId, parentMetaId)) {
            BestCineAccountRepository.ensureOfficialManifestAvailableAsync()
            return true
        }
        return MetaDetailsRepository.findEmbeddedStreams(videoId).isNotEmpty() ||
            ServerStreams.canServe(type, videoId)
    }

    fun canPlay(
        type: String,
        videoId: String,
        parentMetaId: String,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): Boolean = canStream(type, videoId, parentMetaId) || DownloadsRepository.findPlayableDownload(
        parentMetaId = parentMetaId,
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        videoId = videoId,
    ) != null

    companion object {
        fun current(): PlaybackAvailability {
            BestCineAccountRepository.ensureLoaded()
            val session = BestCineAccountRepository.state.value.session
                ?.takeIf { it.user.tokenInstalacao.isNotBlank() }
            val fallbackManifest = session?.let {
                BestCineAccountRepository.loadCachedOrFallbackOfficialManifest(it.manifestUrl)
            }
            return PlaybackAvailability(
                addons = AddonRepository.uiState.value.addons,
                plugins = if (AppFeaturePolicy.pluginsEnabled) {
                    PluginRepository.uiState.value
                } else {
                    PluginsUiState(pluginsEnabled = false)
                },
                bestCineFallbackManifest = fallbackManifest,
            )
        }
    }
}

@Composable
internal fun rememberPlaybackAvailability(): PlaybackAvailability {
    val bestCineAccount by remember {
        BestCineAccountRepository.ensureLoaded()
        BestCineAccountRepository.state
    }.collectAsStateWithLifecycle()
    val addons by remember {
        AddonRepository.initialize()
        AddonRepository.uiState
    }.collectAsStateWithLifecycle()
    val plugins = if (AppFeaturePolicy.pluginsEnabled) {
        val state by remember {
            PluginRepository.initialize()
            PluginRepository.uiState
        }.collectAsStateWithLifecycle()
        state
    } else {
        PluginsUiState(pluginsEnabled = false)
    }
    val downloads by remember {
        DownloadsRepository.ensureLoaded()
        DownloadsRepository.uiState
    }.collectAsStateWithLifecycle()
    val servers by remember {
        ServerRepository.ensureLoaded()
        ServerRepository.uiState
    }.collectAsStateWithLifecycle()
    return remember(addons, plugins, downloads, servers.revision, bestCineAccount.session) {
        val session = bestCineAccount.session?.takeIf { it.user.tokenInstalacao.isNotBlank() }
        val fallbackManifest = session?.let {
            BestCineAccountRepository.loadCachedOrFallbackOfficialManifest(it.manifestUrl)
        }
        PlaybackAvailability(
            addons = addons.addons,
            plugins = plugins,
            bestCineFallbackManifest = fallbackManifest,
        )
    }
}
