package com.nuvio.app.bestcine.tv

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.bestcine.BestCineParentalControl
import com.nuvio.app.bestcine.BestCinePlatformStorage
import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.fetchAddonResponseText
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.addons.httpPostJsonWithHeaders
import com.nuvio.app.features.player.PlayerLaunch
import com.nuvio.app.features.player.sanitizePlaybackHeaders
import com.nuvio.app.features.player.sanitizePlaybackResponseHeaders
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamParser
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object BestCineTvRepository {
    private val log = Logger.withTag("BestCineTv")
    private val json = Json { ignoreUnknownKeys = true }

    private val _uiState = MutableStateFlow(BestCineTvUiState())
    val uiState: StateFlow<BestCineTvUiState> = _uiState.asStateFlow()

    private const val EPG_CACHE_TTL_MS = 5 * 60_000L
    private const val MATCHES_CACHE_TTL_MS = 5 * 60_000L
    private const val STABLE_FAV_PREFIX = "bc_ch::"
    private const val LEGACY_TV_FAV_PREFIX = "bcname:"
    private const val CLOUD_FAV_MAX = 250
    private const val RECENTS_CLOUD_REFRESH_MS = 45_000L
    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var syncedFavoritesToken: String? = null
    private var pushFavoritesJob: Job? = null
    private var syncedRecentsToken: String? = null
    private var lastRecentsSyncAtMs: Long = 0L
    private var pushRecentsJob: Job? = null
    private var matchesLoadJob: Job? = null
    private var catalogLoadJob: Job? = null
    private var preferredSourceLoaded: Boolean = false
    private val preferredSourceByChannelKey: LinkedHashMap<String, Int> = LinkedHashMap()

    private const val MAX_PREFERRED_SOURCES = 200

    private fun ensurePreferredSourcesLoaded() {
        if (preferredSourceLoaded) return
        preferredSourceLoaded = true
        val raw = runCatching { BestCinePlatformStorage.loadTvPreferredSourceMapJson() }.getOrNull().orEmpty()
        if (raw.isBlank()) return
        runCatching {
            val decoded = json.decodeFromString<Map<String, Int>>(raw)
            preferredSourceByChannelKey.clear()
            decoded.forEach { (k, v) ->
                if (k.isNotBlank() && v >= 0) {
                    preferredSourceByChannelKey[k] = v
                }
            }
        }
    }

    fun preferredSourceIndexFor(channel: BestCineTvChannel, streamsSize: Int): Int {
        if (streamsSize <= 1) return 0
        ensurePreferredSourcesLoaded()
        val key = stableFavoriteKey(channel)
        val saved = preferredSourceByChannelKey[key] ?: return 0
        return if (saved in 0 until streamsSize) saved else 0
    }

    fun rememberPreferredSourceForChannel(channel: BestCineTvChannel, index: Int) {
        if (index < 0) return
        ensurePreferredSourcesLoaded()
        val key = stableFavoriteKey(channel)
        if (preferredSourceByChannelKey[key] == index) return
        preferredSourceByChannelKey.remove(key)
        preferredSourceByChannelKey[key] = index
        while (preferredSourceByChannelKey.size > MAX_PREFERRED_SOURCES) {
            val oldestKey = preferredSourceByChannelKey.entries.firstOrNull()?.key ?: break
            preferredSourceByChannelKey.remove(oldestKey)
        }
        val snapshot = preferredSourceByChannelKey.toMap()
        runCatching {
            BestCinePlatformStorage.saveTvPreferredSourceMapJson(json.encodeToString(snapshot))
        }
    }

    @Serializable
    private data class TvFavoritesGetResponseDto(
        val ok: Boolean = false,
        val hasRemote: Boolean = false,
        val favorites: List<String> = emptyList(),
        val updatedAt: Long = 0L,
    )

    @Serializable
    private data class TvFavoritesPostRequestDto(
        val favorites: List<String>,
        val mode: String = "replace",
        @kotlinx.serialization.SerialName("profile_id")
        val profileId: Int = 1,
    )

    @Serializable
    private data class TvRecentsGetResponseDto(
        val ok: Boolean = false,
        val hasRemote: Boolean = false,
        val recents: List<String> = emptyList(),
        val updatedAt: Long = 0L,
    )

    @Serializable
    private data class TvRecentsPostRequestDto(
        val recents: List<String>,
        val mode: String = "prepend",
        @kotlinx.serialization.SerialName("profile_id")
        val profileId: Int = 1,
    )

    internal data class CloudFavoriteReconcileResult(
        val mergedKeys: Set<String>,
        val shouldPushToCloud: Boolean,
        val pushMode: String = "merge",
    )

    internal data class CloudRecentsReconcileResult(
        val mergedKeys: List<String>,
        val shouldPushToCloud: Boolean,
        val pushMode: String = "merge",
    )

    internal fun canonicalRecentsForCloud(
        keys: List<String>,
        maxItems: Int = BESTCINE_TV_MAX_RECENTS,
    ): List<String> {
        if (maxItems <= 0) return emptyList()
        val seen = LinkedHashSet<String>(maxItems)
        for (raw in keys) {
            val clean = raw.trim()
            if (clean.isEmpty() || isVolatileBestCineChannelId(clean) || clean.length > 160) continue
            seen.add(clean)
            if (seen.size >= maxItems) break
        }
        return seen.toList()
    }

    internal fun reconcileCloudRecents(
        localKeys: List<String>,
        remoteKeys: List<String>,
        hasRemote: Boolean,
        alreadySyncedForToken: Boolean,
        maxItems: Int = BESTCINE_TV_MAX_RECENTS,
    ): CloudRecentsReconcileResult {
        val cleanRemote = canonicalRecentsForCloud(remoteKeys, maxItems)
        val localCanonical = canonicalRecentsForCloud(localKeys, maxItems)

        if (!hasRemote) {
            return CloudRecentsReconcileResult(
                mergedKeys = localCanonical,
                shouldPushToCloud = localCanonical.isNotEmpty(),
                pushMode = "merge",
            )
        }

        if (cleanRemote.isEmpty()) {
            return if (!alreadySyncedForToken && localCanonical.isNotEmpty()) {
                CloudRecentsReconcileResult(
                    mergedKeys = localCanonical,
                    shouldPushToCloud = true,
                    pushMode = "merge",
                )
            } else {
                CloudRecentsReconcileResult(
                    mergedKeys = emptyList(),
                    shouldPushToCloud = false,
                )
            }
        }

        if (!alreadySyncedForToken && localCanonical.any { it !in cleanRemote }) {
            val merged = canonicalRecentsForCloud(cleanRemote + localCanonical, maxItems)
            return CloudRecentsReconcileResult(
                mergedKeys = merged,
                shouldPushToCloud = merged != cleanRemote,
                pushMode = "merge",
            )
        }

        return CloudRecentsReconcileResult(
            mergedKeys = cleanRemote,
            shouldPushToCloud = false,
        )
    }

    internal fun canonicalFavoritesForCloud(keys: Set<String>): List<String> =
        keys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !isVolatileBestCineChannelId(it) && it.length <= 160 }
            .distinct()
            .sorted()
            .take(CLOUD_FAV_MAX)
            .toList()

    internal fun reconcileCloudFavorites(
        localKeys: Set<String>,
        remoteKeys: List<String>,
        hasRemote: Boolean,
        alreadySyncedForToken: Boolean,
    ): CloudFavoriteReconcileResult {
        val cleanRemote = remoteKeys.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it.length <= 160 }
            .toCollection(linkedSetOf())
        val localCanonical = canonicalFavoritesForCloud(localKeys).toSet()

        if (!hasRemote) {
            return CloudFavoriteReconcileResult(
                mergedKeys = localKeys,
                shouldPushToCloud = localCanonical.isNotEmpty(),
                pushMode = "merge",
            )
        }

        if (cleanRemote.isEmpty()) {
            return if (!alreadySyncedForToken && localCanonical.isNotEmpty()) {
                CloudFavoriteReconcileResult(
                    mergedKeys = localKeys,
                    shouldPushToCloud = true,
                    pushMode = "merge",
                )
            } else {
                CloudFavoriteReconcileResult(
                    mergedKeys = emptySet(),
                    shouldPushToCloud = false,
                )
            }
        }

        if (!alreadySyncedForToken && localCanonical.any { it !in cleanRemote }) {
            val combined = linkedSetOf<String>()
            combined.addAll(cleanRemote)
            combined.addAll(localCanonical)
            return CloudFavoriteReconcileResult(
                mergedKeys = combined,
                shouldPushToCloud = true,
                pushMode = "merge",
            )
        }

        return CloudFavoriteReconcileResult(
            mergedKeys = cleanRemote,
            shouldPushToCloud = false,
        )
    }
    private val epgNowRegex = Regex(
        """Agora\s*\(\s*(\d{2}):(\d{2})\s*[–—-]\s*(\d{2}):(\d{2})\s*\)\s*:\s*(.+)""",
        RegexOption.IGNORE_CASE,
    )
    private val whitespaceRegex = Regex("\\s+")

    internal fun currentBrtMinute(): Int =
        ((((bestCineCurrentTimeMillis() / 60_000L) - 180L) % 1440L + 1440L) % 1440L).toInt()

    internal fun parseEpgWindow(rawText: String): BestCineTvEpgWindow? {
        if (rawText.isBlank()) return null
        val firstLine = rawText
            .lineSequence()
            .map(String::trim)
            .firstOrNull { it.contains("agora", ignoreCase = true) }
            ?: return null
        val match = epgNowRegex.find(firstLine) ?: return null
        val sh = match.groupValues[1].toIntOrNull() ?: return null
        val sm = match.groupValues[2].toIntOrNull() ?: return null
        val eh = match.groupValues[3].toIntOrNull() ?: return null
        val em = match.groupValues[4].toIntOrNull() ?: return null
        val title = match.groupValues[5].trim().ifEmpty { return null }
        if (sh !in 0..23 || sm !in 0..59 || eh !in 0..23 || em !in 0..59) return null
        val startMin = sh * 60 + sm
        val endMin = eh * 60 + em
        val duration = if (endMin > startMin) endMin - startMin else (1440 - startMin) + endMin
        if (duration <= 0 || duration > 12 * 60) return null
        return BestCineTvEpgWindow(
            title = title,
            startLabel = "${match.groupValues[1]}:${match.groupValues[2]}",
            endLabel = "${match.groupValues[3]}:${match.groupValues[4]}",
            startMinutes = startMin,
            endMinutes = endMin,
            durationMinutes = duration,
        )
    }
    private data class CachedEpg(val details: BestCineTvEpgDetails, val fetchedAtMs: Long)
    private val epgCache = mutableMapOf<String, CachedEpg>()
    private var allRawChannels: List<BestCineTvChannel> = emptyList()
    private var indexedChannelsRef: List<BestCineTvChannel> = emptyList()
    private var channelsById: Map<String, BestCineTvChannel> = emptyMap()
    private var channelsByStableKey: Map<String, List<BestCineTvChannel>> = emptyMap()
    private var channelsByNormName: Map<String, List<BestCineTvChannel>> = emptyMap()
    private var favoritesLoadedProfileId: Int? = null
    private var persistedFavoriteKeys: Set<String> = emptySet()
    private var recentsLoadedProfileId: Int? = null
    private var persistedRecentKeys: List<String> = emptyList()

    private fun ensureChannelIndexes(channels: List<BestCineTvChannel>) {
        if (channels === indexedChannelsRef) return
        indexedChannelsRef = channels
        channelsById = channels.associateBy { it.id }
        channelsByStableKey = channels.groupBy { stableFavoriteKey(it) }
        channelsByNormName = channels.groupBy { normalizeKeyPart(it.name) }
    }

    private fun updateCategoryCount(
        categories: List<BestCineTvCategoryItem>,
        targetName: String,
        newCount: Int,
    ): List<BestCineTvCategoryItem> {
        val current = categories.firstOrNull { it.name == targetName }
        if (current != null && current.count == newCount) return categories
        return categories.map { item ->
            if (item.name == targetName) item.copy(count = newCount) else item
        }
    }

    fun onProfileChanged() {
        closeEmbeddedPlayer()
        pushFavoritesJob?.cancel()
        pushFavoritesJob = null
        pushRecentsJob?.cancel()
        pushRecentsJob = null
        favoritesLoadedProfileId = null
        recentsLoadedProfileId = null
        syncedFavoritesToken = null
        syncedRecentsToken = null
        lastRecentsSyncAtMs = 0L
        if (allRawChannels.isNotEmpty()) {
            publishFilteredChannels(allRawChannels)
        }
        syncScope.launch {
            syncFavoritesFromCloud(force = true)
            syncRecentsFromCloud(force = true)
        }
    }

    fun onAccountSessionChanged(syncNow: Boolean = false) {
        pushFavoritesJob?.cancel()
        pushFavoritesJob = null
        syncedFavoritesToken = null
        pushRecentsJob?.cancel()
        pushRecentsJob = null
        syncedRecentsToken = null
        lastRecentsSyncAtMs = 0L
        if (syncNow) {
            syncScope.launch {
                syncFavoritesFromCloud(force = true)
                syncRecentsFromCloud(force = true)
            }
        }
    }

    suspend fun syncFavoritesFromCloud(force: Boolean = false) {
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (!token.startsWith("bc_")) return
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val syncKey = "$token|p$profileId"
        val alreadySynced = syncedFavoritesToken == syncKey
        if (!force && alreadySynced) return

        val url = "${session.normalizedBaseUrl}/api/app/tv-favorites?token=${token.encodeURLQueryComponent()}&profile_id=$profileId"
        val response = runCatching {
            withContext(Dispatchers.Default) {
                val raw = httpGetTextWithHeaders(
                    url = url,
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Cache-Control" to "no-store, no-cache",
                    ),
                )
                json.decodeFromString<TvFavoritesGetResponseDto>(raw)
            }
        }.getOrNull() ?: return

        if (!response.ok) return
        if (ProfileRepository.activeProfileId.coerceIn(1, 6) != profileId) return

        val localKeys = ensurePersistedFavoritesLoaded(profileId)
        val reconciled = reconcileCloudFavorites(
            localKeys = localKeys,
            remoteKeys = response.favorites,
            hasRemote = response.hasRemote,
            alreadySyncedForToken = alreadySynced,
        )
        syncedFavoritesToken = syncKey

        if (reconciled.mergedKeys != persistedFavoriteKeys) {
            persistedFavoriteKeys = reconciled.mergedKeys
            runCatching { BestCinePlatformStorage.saveTvFavoriteChannelIds(profileId, reconciled.mergedKeys) }
            if (allRawChannels.isNotEmpty()) {
                publishFilteredChannels(allRawChannels)
            }
        }

        if (reconciled.shouldPushToCloud) {
            schedulePushFavoritesToCloud(mode = reconciled.pushMode, immediate = true)
        }
    }

    private fun schedulePushFavoritesToCloud(mode: String = "replace", immediate: Boolean = false) {
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (!token.startsWith("bc_")) return
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val syncKey = "$token|p$profileId"
        val payloadList = canonicalFavoritesForCloud(persistedFavoriteKeys)
        pushFavoritesJob?.cancel()
        pushFavoritesJob = syncScope.launch {
            if (!immediate) delay(600L)
            val url = "${session.normalizedBaseUrl}/api/app/tv-favorites"
            val body = json.encodeToString(
                TvFavoritesPostRequestDto(
                    favorites = payloadList,
                    mode = mode,
                    profileId = profileId,
                ),
            )
            runCatching {
                httpPostJsonWithHeaders(
                    url = url,
                    body = body,
                    headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "Accept" to "application/json",
                        "Cache-Control" to "no-store",
                    ),
                )
                syncedFavoritesToken = syncKey
            }.onFailure { err ->
                log.w(err) { "Falha silenciosa ao sincronizar favoritos de TV na nuvem" }
            }
        }
    }

    suspend fun syncRecentsFromCloud(force: Boolean = false) {
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (!token.startsWith("bc_")) return
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val syncKey = "$token|p$profileId"
        val alreadySynced = syncedRecentsToken == syncKey
        val nowMs = bestCineCurrentTimeMillis()
        if (!force && alreadySynced && (nowMs - lastRecentsSyncAtMs) < RECENTS_CLOUD_REFRESH_MS) return

        val url = "${session.normalizedBaseUrl}/api/app/tv-recents?token=${token.encodeURLQueryComponent()}&profile_id=$profileId"
        val response = runCatching {
            withContext(Dispatchers.Default) {
                val raw = httpGetTextWithHeaders(
                    url = url,
                    headers = mapOf(
                        "Accept" to "application/json",
                        "Cache-Control" to "no-store, no-cache",
                    ),
                )
                json.decodeFromString<TvRecentsGetResponseDto>(raw)
            }
        }.getOrNull() ?: return

        if (!response.ok) return
        if (ProfileRepository.activeProfileId.coerceIn(1, 6) != profileId) return

        val localKeys = ensurePersistedRecentsLoaded(profileId)
        val reconciled = reconcileCloudRecents(
            localKeys = localKeys,
            remoteKeys = response.recents,
            hasRemote = response.hasRemote,
            alreadySyncedForToken = alreadySynced,
        )
        syncedRecentsToken = syncKey
        lastRecentsSyncAtMs = bestCineCurrentTimeMillis()

        if (reconciled.mergedKeys != persistedRecentKeys) {
            persistedRecentKeys = reconciled.mergedKeys
            runCatching { BestCinePlatformStorage.saveTvRecentChannelKeys(profileId, reconciled.mergedKeys) }
            if (allRawChannels.isNotEmpty()) {
                publishFilteredChannels(allRawChannels)
            }
        }

        if (reconciled.shouldPushToCloud) {
            schedulePushRecentsToCloud(
                keys = reconciled.mergedKeys,
                mode = reconciled.pushMode,
                immediate = true,
            )
        }
    }

    private fun schedulePushRecentsToCloud(
        keys: List<String>,
        mode: String = "prepend",
        immediate: Boolean = false,
    ) {
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (!token.startsWith("bc_")) return
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val syncKey = "$token|p$profileId"
        val payloadList = canonicalRecentsForCloud(keys)
        if (payloadList.isEmpty() && mode != "replace") return
        pushRecentsJob?.cancel()
        pushRecentsJob = syncScope.launch {
            if (!immediate) delay(450L)
            val url = "${session.normalizedBaseUrl}/api/app/tv-recents"
            val body = json.encodeToString(
                TvRecentsPostRequestDto(
                    recents = payloadList,
                    mode = mode,
                    profileId = profileId,
                ),
            )
            runCatching {
                val raw = httpPostJsonWithHeaders(
                    url = url,
                    body = body,
                    headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "Accept" to "application/json",
                        "Cache-Control" to "no-store",
                    ),
                )
                syncedRecentsToken = syncKey
                lastRecentsSyncAtMs = bestCineCurrentTimeMillis()
                val parsed = runCatching { json.decodeFromString<TvRecentsGetResponseDto>(raw) }.getOrNull()
                if (parsed != null && parsed.ok && ProfileRepository.activeProfileId.coerceIn(1, 6) == profileId) {
                    val serverRecents = canonicalRecentsForCloud(parsed.recents)
                    if (serverRecents != persistedRecentKeys) {
                        persistedRecentKeys = serverRecents
                        runCatching { BestCinePlatformStorage.saveTvRecentChannelKeys(profileId, serverRecents) }
                        if (allRawChannels.isNotEmpty()) {
                            publishFilteredChannels(allRawChannels)
                        }
                    }
                }
            }.onFailure { err ->
                log.w(err) { "Falha silenciosa ao sincronizar recém assistidos de TV na nuvem" }
            }
        }
    }

    private fun publishFilteredChannels(rawChannels: List<BestCineTvChannel>) {
        val isRestricted = BestCineParentalControl.isRestricted()
        val visibleChannels = BestCineParentalControl.filterTvChannels(rawChannels)
        ensureChannelIndexes(visibleChannels)
        val groupedByCategory = visibleChannels.groupBy { it.group }
        val favoriteIds = resolveAndMigrateFavorites(visibleChannels)
        val recentIds = resolveAndMigrateRecents(visibleChannels)
        val currentMatches = _uiState.value.matchesState.matches
        val availableMatchesNow = if (currentMatches.isEmpty()) {
            emptyList()
        } else {
            BestCineTvMatchesParser.filterAvailableMatches(visibleChannels, currentMatches)
        }
        _uiState.update { state ->
            val effectiveAvailableMatches = if (state.matchesState.matches === currentMatches) {
                availableMatchesNow
            } else {
                BestCineTvMatchesParser.filterAvailableMatches(visibleChannels, state.matchesState.matches)
            }
            val categories = buildCategories(visibleChannels, favoriteIds, recentIds, effectiveAvailableMatches.size, groupedByCategory)
            val validSelectedCategory = if (categories.any { it.name == state.selectedCategory }) {
                state.selectedCategory
            } else {
                BESTCINE_TV_ALL_CATEGORY
            }
            state.copy(
                isLoadingCatalog = false,
                hasLoadedOnce = true,
                channels = visibleChannels,
                channelsByCategory = groupedByCategory,
                categories = categories,
                favoriteChannelIds = favoriteIds,
                recentChannelIds = recentIds,
                matchesState = state.matchesState.copy(availableMatches = effectiveAvailableMatches),
                selectedCategory = validSelectedCategory,
                catalogError = when {
                    visibleChannels.isNotEmpty() -> null
                    isRestricted && rawChannels.isNotEmpty() ->
                        "Nenhum canal infantil disponível na sua grade atual (Controle Parental ativo)."
                    else ->
                        "Nenhum canal de TV ativo para sua conta. Verifique se a TV ao vivo está ativada no painel do BestCine."
                },
            )
        }
    }

    private fun normalizeKeyPart(value: String): String =
        value.trim().lowercase().replace(whitespaceRegex, " ")

    private fun isVolatileBestCineChannelId(channelId: String): Boolean =
        channelId.trim().startsWith("bestcine_tv_", ignoreCase = true)

    private fun stableFavoriteKey(channel: BestCineTvChannel): String =
        if (isVolatileBestCineChannelId(channel.id)) {
            "$STABLE_FAV_PREFIX${normalizeKeyPart(channel.group)}::${normalizeKeyPart(channel.name)}"
        } else {
            channel.id.trim()
        }

    private fun extractStableFavoriteName(key: String): String? {
        if (key.startsWith(STABLE_FAV_PREFIX)) {
            val rest = key.removePrefix(STABLE_FAV_PREFIX)
            val sep = rest.indexOf("::")
            return if (sep >= 0) rest.substring(sep + 2).takeIf { it.isNotEmpty() } else rest.takeIf { it.isNotEmpty() }
        }
        if (key.startsWith(LEGACY_TV_FAV_PREFIX)) {
            return key.removePrefix(LEGACY_TV_FAV_PREFIX).trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    private fun ensurePersistedFavoritesLoaded(profileId: Int = ProfileRepository.activeProfileId): Set<String> {
        val safeProfileId = profileId.coerceIn(1, 6)
        if (favoritesLoadedProfileId != safeProfileId) {
            favoritesLoadedProfileId = safeProfileId
            persistedFavoriteKeys = runCatching { BestCinePlatformStorage.loadTvFavoriteChannelIds(safeProfileId) }
                .getOrDefault(emptySet())
        }
        return persistedFavoriteKeys
    }

    /**
     * Resolve os favoritos persistidos contra a grade atual de canais.
     * Migra automaticamente IDs numéricos voláteis (`bestcine_tv_<index>`) para chaves estáveis
     * baseadas em grupo + nome normalizado (`bc_ch::<grupo>::<nome>`), preservando favoritos
     * mesmo quando os índices dos canais mudam no servidor ou após atualizações do app.
     */
    private fun resolveAndMigrateFavorites(channels: List<BestCineTvChannel>): Set<String> {
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val loaded = ensurePersistedFavoritesLoaded(profileId)
        if (channels.isEmpty() || loaded.isEmpty()) return emptySet()

        val updatedPersisted = loaded.toMutableSet()
        var migrated = false

        ensureChannelIndexes(channels)
        val byId = channelsById
        val byStableKey = channelsByStableKey
        val byNormName = channelsByNormName

        val resolvedIds = linkedSetOf<String>()

        loaded.forEach { key ->
            if (key.startsWith(STABLE_FAV_PREFIX) || key.startsWith(LEGACY_TV_FAV_PREFIX)) {
                val exactMatches = if (key.startsWith(STABLE_FAV_PREFIX)) byStableKey[key].orEmpty() else emptyList()
                if (exactMatches.isNotEmpty()) {
                    exactMatches.forEach { resolvedIds += it.id }
                } else {
                    val savedName = extractStableFavoriteName(key)
                    val fallbackMatches = if (savedName != null) byNormName[savedName].orEmpty() else emptyList()
                    if (fallbackMatches.isNotEmpty()) {
                        fallbackMatches.forEach { resolvedIds += it.id }
                        if (fallbackMatches.size == 1) {
                            val newKey = stableFavoriteKey(fallbackMatches.first())
                            if (newKey != key) {
                                updatedPersisted.remove(key)
                                updatedPersisted.add(newKey)
                                migrated = true
                            }
                        }
                    }
                }
            } else {
                val direct = byId[key]
                if (direct != null) {
                    resolvedIds += direct.id
                    if (isVolatileBestCineChannelId(key)) {
                        val stable = stableFavoriteKey(direct)
                        updatedPersisted.remove(key)
                        updatedPersisted.add(stable)
                        migrated = true
                    }
                }
            }
        }

        if (migrated) {
            persistedFavoriteKeys = updatedPersisted
            val snapshotToSave = updatedPersisted.toSet()
            syncScope.launch {
                runCatching { BestCinePlatformStorage.saveTvFavoriteChannelIds(profileId, snapshotToSave) }
            }
            schedulePushFavoritesToCloud(mode = "merge")
        }

        return resolvedIds
    }

    private fun ensurePersistedRecentsLoaded(profileId: Int = ProfileRepository.activeProfileId): List<String> {
        if (recentsLoadedProfileId != profileId) {
            recentsLoadedProfileId = profileId
            persistedRecentKeys = runCatching { BestCinePlatformStorage.loadTvRecentChannelKeys(profileId) }
                .getOrDefault(emptyList())
                .take(BESTCINE_TV_MAX_RECENTS)
        }
        return persistedRecentKeys
    }

    internal fun recordRecentKey(
        existing: List<String>,
        newKey: String,
        maxItems: Int = BESTCINE_TV_MAX_RECENTS,
    ): List<String> {
        val clean = newKey.trim()
        if (clean.isEmpty() || maxItems <= 0) return existing.take(maxItems.coerceAtLeast(0))
        return buildList(maxItems) {
            add(clean)
            for (item in existing) {
                val t = item.trim()
                if (t.isNotEmpty() && t != clean) {
                    add(t)
                    if (size >= maxItems) break
                }
            }
        }
    }

    private fun resolveAndMigrateRecents(channels: List<BestCineTvChannel>): List<String> {
        val profileId = ProfileRepository.activeProfileId
        val loaded = ensurePersistedRecentsLoaded(profileId)
        if (channels.isEmpty() || loaded.isEmpty()) return emptyList()

        ensureChannelIndexes(channels)
        val byId = channelsById
        val byStableKey = channelsByStableKey
        val byNormName = channelsByNormName

        val updatedPersisted = mutableListOf<String>()
        var migrated = false
        val resolvedIds = linkedSetOf<String>()

        for (key in loaded) {
            var matched: BestCineTvChannel? = null
            var canonicalKey = key
            if (key.startsWith(STABLE_FAV_PREFIX) || key.startsWith(LEGACY_TV_FAV_PREFIX)) {
                val exact = if (key.startsWith(STABLE_FAV_PREFIX)) byStableKey[key].orEmpty().firstOrNull() else null
                if (exact != null) {
                    matched = exact
                } else {
                    val savedName = extractStableFavoriteName(key)
                    val fallback = if (savedName != null) byNormName[savedName].orEmpty().firstOrNull() else null
                    if (fallback != null) {
                        matched = fallback
                        val newKey = stableFavoriteKey(fallback)
                        if (newKey != key) {
                            canonicalKey = newKey
                            migrated = true
                        }
                    }
                }
            } else {
                val direct = byId[key]
                if (direct != null) {
                    matched = direct
                    if (isVolatileBestCineChannelId(key)) {
                        canonicalKey = stableFavoriteKey(direct)
                        migrated = true
                    }
                }
            }
            if (canonicalKey.isNotEmpty() && canonicalKey !in updatedPersisted && updatedPersisted.size < BESTCINE_TV_MAX_RECENTS) {
                updatedPersisted += canonicalKey
            }
            if (matched != null && resolvedIds.size < BESTCINE_TV_MAX_RECENTS) {
                resolvedIds += matched.id
            }
        }

        if (migrated) {
            persistedRecentKeys = updatedPersisted
            val snapshotToSave = updatedPersisted.toList()
            syncScope.launch {
                runCatching { BestCinePlatformStorage.saveTvRecentChannelKeys(profileId, snapshotToSave) }
            }
        }
        return resolvedIds.toList()
    }

    private fun recordRecentChannelIds(channel: BestCineTvChannel): List<String> {
        val profileId = ProfileRepository.activeProfileId
        val stableKey = stableFavoriteKey(channel)
        val current = ensurePersistedRecentsLoaded(profileId)
        val updated = recordRecentKey(current, stableKey, BESTCINE_TV_MAX_RECENTS)
        if (updated != persistedRecentKeys) {
            persistedRecentKeys = updated
            syncScope.launch {
                runCatching { BestCinePlatformStorage.saveTvRecentChannelKeys(profileId, updated) }
            }
        }
        if (!isVolatileBestCineChannelId(stableKey)) {
            schedulePushRecentsToCloud(keys = listOf(stableKey), mode = "prepend")
        }
        val channels = _uiState.value.channels
        return if (channels.isNotEmpty()) {
            resolveAndMigrateRecents(channels)
        } else {
            listOf(channel.id)
        }
    }

    private fun buildCategories(
        channels: List<BestCineTvChannel>,
        favoriteIds: Set<String>,
        recentIds: List<String>,
        matchesCount: Int = 0,
        groupedByCategory: Map<String, List<BestCineTvChannel>>? = null,
    ): List<BestCineTvCategoryItem> {
        val countsByGroup = groupedByCategory?.mapValues { it.value.size }
            ?: channels.groupingBy { it.group }.eachCount()
        ensureChannelIndexes(channels)
        val favCount = favoriteIds.count { it in channelsById }
        val recentCount = recentIds.asSequence().distinct().count { it in channelsById }
        return buildList {
            add(BestCineTvCategoryItem(BESTCINE_TV_ALL_CATEGORY, channels.size))
            add(BestCineTvCategoryItem(BESTCINE_TV_FAVORITES_CATEGORY, favCount))
            add(BestCineTvCategoryItem(BESTCINE_TV_RECENTS_CATEGORY, recentCount))
            add(BestCineTvCategoryItem(BESTCINE_TV_MATCHES_CATEGORY, matchesCount))
            addAll(
                countsByGroup.entries
                    .sortedBy { it.key.lowercase() }
                    .map { (groupName, count) -> BestCineTvCategoryItem(groupName, count) },
            )
        }
    }

    fun toggleFavoriteChannel(channelId: String) {
        val cleanId = channelId.trim()
        if (cleanId.isEmpty()) return
        val profileId = ProfileRepository.activeProfileId.coerceIn(1, 6)
        val currentPersisted = ensurePersistedFavoritesLoaded(profileId).toMutableSet()
        val channels = _uiState.value.channels
        ensureChannelIndexes(channels)
        val channel = channelsById[cleanId]

        val targetKey = channel?.let(::stableFavoriteKey) ?: cleanId
        val targetNormName = channel?.let { normalizeKeyPart(it.name) }

        val matchingKeys = currentPersisted.filter { key ->
            key == cleanId ||
                key == targetKey ||
                (targetNormName != null && (key.startsWith(STABLE_FAV_PREFIX) || key.startsWith(LEGACY_TV_FAV_PREFIX)) &&
                    extractStableFavoriteName(key) == targetNormName &&
                    channelsByStableKey[key].orEmpty().none { other -> other.id != cleanId })
        }

        if (matchingKeys.isNotEmpty()) {
            currentPersisted.removeAll(matchingKeys.toSet())
        } else {
            currentPersisted.add(targetKey)
        }

        persistedFavoriteKeys = currentPersisted
        val snapshotToSave = currentPersisted.toSet()
        syncScope.launch {
            runCatching { BestCinePlatformStorage.saveTvFavoriteChannelIds(profileId, snapshotToSave) }
        }
        schedulePushFavoritesToCloud(mode = "replace")

        val resolvedIds = if (channels.isNotEmpty()) {
            resolveAndMigrateFavorites(channels)
        } else {
            currentPersisted
        }
        val favCount = if (channels.isNotEmpty()) resolvedIds.count { it in channelsById } else resolvedIds.size
        _uiState.update { state ->
            state.copy(
                favoriteChannelIds = resolvedIds,
                categories = updateCategoryCount(state.categories, BESTCINE_TV_FAVORITES_CATEGORY, favCount),
            )
        }
    }

    fun setSelectedCategory(category: String) {
        _uiState.update { state ->
            if (category == BESTCINE_TV_MATCHES_CATEGORY && state.activeChannel != null) {
                state.copy(
                    selectedCategory = category,
                    activeChannel = null,
                    activeStreams = emptyList(),
                    activeStreamIndex = 0,
                    isFullscreen = false,
                    activeEpgDetails = null,
                    isLoadingEpg = false,
                )
            } else {
                state.copy(selectedCategory = category)
            }
        }
    }

    fun openBroadcastSearch(broadcastName: String) {
        val query = BestCineTvMatchesParser.cleanBroadcastSearchTerm(broadcastName)
        _uiState.update { state ->
            state.copy(
                selectedCategory = BESTCINE_TV_ALL_CATEGORY,
                searchQuery = query,
                activeChannel = null,
                activeStreams = emptyList(),
                activeStreamIndex = 0,
                isFullscreen = false,
                activeEpgDetails = null,
                isLoadingEpg = false,
            )
        }
    }

    suspend fun ensureMatchesLoaded(forceRefresh: Boolean = false) {
        if (matchesLoadJob?.isActive == true) {
            matchesLoadJob?.join()
            return
        }
        val current = _uiState.value.matchesState
        if (current.isLoading) return
        val now = bestCineCurrentTimeMillis()
        if (!forceRefresh && current.hasLoadedOnce && current.matches.isNotEmpty() && (now - current.fetchedAtMs < MATCHES_CACHE_TTL_MS)) {
            return
        }

        val job = syncScope.launch {
            _uiState.update { state ->
                state.copy(
                    matchesState = state.matchesState.copy(
                        isLoading = true,
                        error = null,
                    ),
                )
            }

            val fetched = runCatching {
                BestCineTvMatchesParser.fetchDailyMatches(
                    serverBaseUrl = resolveBestCineServerBaseUrl(),
                )
            }

            fetched.fold(
                onSuccess = { result ->
                    val doneAt = bestCineCurrentTimeMillis()
                    val currentChannels = _uiState.value.channels
                    val computedAvailable = BestCineTvMatchesParser.filterAvailableMatches(currentChannels, result.matches)
                    _uiState.update { state ->
                        val available = if (state.channels === currentChannels) {
                            computedAvailable
                        } else {
                            BestCineTvMatchesParser.filterAvailableMatches(state.channels, result.matches)
                        }
                        val validSelectedSport = state.matchesState.selectedSportKey
                            ?.takeIf { sel -> result.sportPills.any { it.id == sel } }
                        val nextMatchesState = BestCineMatchesState(
                            isLoading = false,
                            hasLoadedOnce = true,
                            matches = result.matches,
                            availableMatches = available,
                            sportPills = result.sportPills,
                            source = result.source,
                            selectedSportKey = validSelectedSport,
                            error = null,
                            fetchedAtMs = doneAt,
                        )
                        state.copy(
                            matchesState = nextMatchesState,
                            categories = buildCategories(state.channels, state.favoriteChannelIds, state.recentChannelIds, available.size),
                        )
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    log.w(err) { "Erro ao carregar jogos de hoje" }
                    val detail = formatTechnicalErrorDetail(err)
                    _uiState.update { state ->
                        state.copy(
                            matchesState = state.matchesState.copy(
                                isLoading = false,
                                hasLoadedOnce = true,
                                error = buildString {
                                    append("Não foi possível carregar os jogos de hoje.")
                                    if (detail != null) append("\n(Motivo: $detail)")
                                },
                            ),
                        )
                    }
                },
            )
        }
        matchesLoadJob = job
        job.join()
    }

    fun setSelectedSportKey(sportKey: String?) {
        _uiState.update { state ->
            state.copy(
                matchesState = state.matchesState.copy(selectedSportKey = sportKey),
            )
        }
    }

    fun setCategorySearchQuery(query: String) {
        _uiState.update { it.copy(categorySearchQuery = query) }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectActiveStreamIndex(index: Int, rememberForChannel: Boolean = false) {
        val activeChannel = _uiState.value.activeChannel
        if (rememberForChannel && activeChannel != null && index in _uiState.value.activeStreams.indices) {
            rememberPreferredSourceForChannel(activeChannel, index)
        }
        _uiState.update { state ->
            if (index !in state.activeStreams.indices) state
            else state.copy(activeStreamIndex = index)
        }
    }

    fun setFullscreen(enabled: Boolean) {
        _uiState.update { state ->
            val next = enabled && state.activeChannel != null
            if (state.isFullscreen == next) state else state.copy(isFullscreen = next)
        }
    }

    private val _pendingOpenPartyPanelToken = MutableStateFlow(0L)
    val pendingOpenPartyPanelToken: StateFlow<Long> = _pendingOpenPartyPanelToken.asStateFlow()

    fun requestOpenPartyPanelInTv() {
        _pendingOpenPartyPanelToken.value += 1L
    }

    fun consumePendingOpenPartyPanelToken(token: Long) {
        if (_pendingOpenPartyPanelToken.value == token) {
            _pendingOpenPartyPanelToken.value = 0L
        }
    }

    fun closeEmbeddedPlayer() {
        _uiState.update {
            it.copy(
                activeChannel = null,
                activeStreams = emptyList(),
                activeStreamIndex = 0,
                isFullscreen = false,
                activeEpgDetails = null,
                isLoadingEpg = false,
            )
        }
    }

    suspend fun loadChannelEpgDetails(channel: BestCineTvChannel) {
        val now = bestCineCurrentTimeMillis()
        epgCache[channel.id]?.takeIf { now - it.fetchedAtMs < EPG_CACHE_TTL_MS }?.let { cached ->
            if (_uiState.value.activeChannel?.id == channel.id) {
                _uiState.update { it.copy(activeEpgDetails = cached.details, isLoadingEpg = false) }
            }
            return
        }

        // Exibe imediatamente o resumo do catálogo enquanto busca o EPG completo em /meta/tv/
        val fallbackDetails = parseEpgDescription(channel.epgSummary)
        if (_uiState.value.activeChannel?.id == channel.id) {
            _uiState.update { it.copy(activeEpgDetails = fallbackDetails, isLoadingEpg = true) }
        }

        val addonBaseUrl = resolveBestCineAddonBaseUrl() ?: run {
            if (_uiState.value.activeChannel?.id == channel.id) {
                _uiState.update { it.copy(isLoadingEpg = false) }
            }
            return
        }

        val metaUrl = "$addonBaseUrl/bestcine-tv/meta/${channel.id}.json"
        val fetched = runCatching {
            withContext(Dispatchers.Default) {
                val payload = fetchAddonResponseText(metaUrl, forceRefresh = false)
                json.decodeFromString<BestCineTvMetaResponseDto>(payload)
            }
        }.getOrNull()

        val rawDesc = fetched?.meta?.description?.trim()?.takeIf { it.isNotEmpty() } ?: channel.epgSummary
        val parsed = parseEpgDescription(rawDesc)
        epgCache[channel.id] = CachedEpg(details = parsed, fetchedAtMs = bestCineCurrentTimeMillis())

        if (_uiState.value.activeChannel?.id == channel.id) {
            _uiState.update { it.copy(activeEpgDetails = parsed, isLoadingEpg = false) }
        }
    }

    private fun parseEpgDescription(raw: String): BestCineTvEpgDetails {
        val lines = raw.lineSequence()
            .map(String::trim)
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) return BestCineTvEpgDetails(rawText = "")

        var nowLine: String? = null
        val synopsisLines = mutableListOf<String>()
        val upcomingLines = mutableListOf<String>()
        var footerLine: String? = null

        lines.forEach { line ->
            when {
                line.contains("AGORA", ignoreCase = true) && nowLine == null -> nowLine = line
                line.startsWith("⏭") || line.startsWith("📅") || line.startsWith("Próximo", ignoreCase = true) -> {
                    upcomingLines += line
                }
                line.startsWith("📺") -> footerLine = line
                nowLine != null && upcomingLines.isEmpty() -> synopsisLines += line
                else -> synopsisLines += line
            }
        }

        return BestCineTvEpgDetails(
            nowLine = nowLine,
            nowWindow = nowLine?.let(::parseEpgWindow),
            synopsis = synopsisLines.joinToString("\n").takeIf { it.isNotBlank() },
            upcomingLines = upcomingLines,
            footerLine = footerLine,
            rawText = raw,
        )
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null, isBannerError = false) }
    }

    suspend fun ensureCatalogLoaded(forceRefresh: Boolean = false) {
        if (catalogLoadJob?.isActive == true) {
            catalogLoadJob?.join()
            return
        }
        val current = _uiState.value
        if (current.isLoadingCatalog) return
        if (!forceRefresh && current.hasLoadedOnce && current.channels.isNotEmpty()) {
            syncScope.launch {
                syncRecentsFromCloud(force = false)
            }
            return
        }

        val addonBaseUrl = resolveBestCineAddonBaseUrl()
        if (addonBaseUrl == null) {
            _uiState.update {
                it.copy(
                    isLoadingCatalog = false,
                    hasLoadedOnce = true,
                    catalogError = "Conecte sua conta BestCine em Configurações > Conta para carregar os canais de TV ao vivo.",
                )
            }
            return
        }

        val job = syncScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingCatalog = true,
                    catalogError = null,
                    bannerMessage = null,
                )
            }

            val catalogUrl = "$addonBaseUrl/bestcine-tv/catalog.json"
            log.i { "Carregando grade de TV ao vivo exclusiva BestCine (1 requisição): $catalogUrl" }

            val result = runCatching {
                val payload = fetchAddonResponseText(catalogUrl, forceRefresh = forceRefresh)
                val dto = json.decodeFromString<BestCineTvCatalogResponseDto>(payload)
                dto.metas
                    .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                    .map { meta ->
                        val groupName = meta.genres.firstOrNull { it.isNotBlank() }?.trim() ?: "Outros"
                        val summary = meta.description.orEmpty().trim()
                        val firstLine = summary
                            .lineSequence()
                            .map(String::trim)
                            .firstOrNull { it.isNotEmpty() }
                            .orEmpty()
                        BestCineTvChannel(
                            id = meta.id.trim(),
                            name = meta.name.trim(),
                            group = groupName,
                            logoUrl = meta.poster?.takeIf { it.isNotBlank() },
                            backgroundUrl = meta.background?.takeIf { it.isNotBlank() } ?: meta.poster?.takeIf { it.isNotBlank() },
                            epgSummary = summary,
                            epgFirstLine = firstLine,
                            epgWindow = parseEpgWindow(firstLine),
                        )
                    }
            }

            result.fold(
                onSuccess = { channels ->
                    allRawChannels = channels
                    if (forceRefresh) {
                        BestCineTvZappingGuard.clearCache()
                    }
                    publishFilteredChannels(channels)
                    syncScope.launch {
                        syncFavoritesFromCloud(force = forceRefresh)
                        syncRecentsFromCloud(force = forceRefresh)
                    }
                },
                onFailure = { error ->
                    if (error is CancellationException) throw error
                    log.e(error) { "Erro ao carregar grade de TV BestCine" }
                    val detail = formatTechnicalErrorDetail(error)
                    _uiState.update {
                        it.copy(
                            isLoadingCatalog = false,
                            hasLoadedOnce = true,
                            catalogError = buildString {
                                append("Não foi possível carregar os canais ao vivo no momento. Verifique sua conexão e tente novamente.")
                                if (detail != null) append("\n(Motivo: $detail)")
                            },
                        )
                    }
                },
            )
        }
        catalogLoadJob = job
        job.join()
    }

    private fun resolveCategoryAfterOpeningChannel(
        currentCategory: String,
        categories: List<BestCineTvCategoryItem>,
        channel: BestCineTvChannel,
    ): String {
        if (currentCategory != BESTCINE_TV_MATCHES_CATEGORY) return currentCategory
        return categories.firstOrNull {
            it.name.equals(channel.group, ignoreCase = true)
        }?.name ?: BESTCINE_TV_ALL_CATEGORY
    }

    suspend fun openChannelEmbedded(channel: BestCineTvChannel): BestCineTvResolveResult {
        if (BestCineParentalControl.isRestricted() && !BestCineParentalControl.isKidsTvChannel(channel)) {
            val msg = "Controle Parental ativo: apenas canais infantis são permitidos neste perfil."
            _uiState.update {
                it.copy(
                    openingChannelId = null,
                    bannerMessage = msg,
                    isBannerError = true,
                )
            }
            return BestCineTvResolveResult.Error(msg)
        }
        val current = _uiState.value
        if (current.activeChannel?.id == channel.id && current.activeStreams.isNotEmpty()) {
            return BestCineTvResolveResult.Ready(channel, current.activeStreams, fromCache = true)
        }

        // 1. Reaproveita cache curto em RAM (45s) — zero hit no servidor!
        BestCineTvZappingGuard.getCachedStreams(channel.id)?.let { cached ->
            val recentIds = recordRecentChannelIds(channel)
            _uiState.update { state ->
                val nextCategory = resolveCategoryAfterOpeningChannel(state.selectedCategory, state.categories, channel)
                state.copy(
                    openingChannelId = null,
                    selectedCategory = nextCategory,
                    searchQuery = if (nextCategory != state.selectedCategory) "" else state.searchQuery,
                    recentChannelIds = recentIds,
                    categories = updateCategoryCount(state.categories, BESTCINE_TV_RECENTS_CATEGORY, recentIds.size),
                    activeChannel = channel,
                    activeStreams = cached,
                    activeStreamIndex = preferredSourceIndexFor(channel, cached.size),
                    bannerMessage = null,
                    isBannerError = false,
                )
            }
            return BestCineTvResolveResult.Ready(channel = channel, streams = cached, fromCache = true)
        }

        val addonBaseUrl = resolveBestCineAddonBaseUrl()
            ?: return BestCineTvResolveResult.Error("Conta BestCine não conectada.")

        // 2. Valida guarda preventiva de zapping ANTES de bater no servidor
        when (val guard = BestCineTvZappingGuard.checkAndRecordNetworkFetch(channel.id)) {
            is BestCineTvZappingGuard.CheckOutcome.Blocked -> {
                _uiState.update {
                    it.copy(
                        openingChannelId = null,
                        bannerMessage = guard.message,
                        isBannerError = true,
                    )
                }
                return BestCineTvResolveResult.Cooldown(
                    message = guard.message,
                    retryAfterSeconds = guard.retryAfterSeconds,
                )
            }
            BestCineTvZappingGuard.CheckOutcome.Allowed -> Unit
        }

        _uiState.update {
            it.copy(
                openingChannelId = channel.id,
                bannerMessage = "Sintonizando ${channel.name}...",
                isBannerError = false,
            )
        }

        val streamUrl = "$addonBaseUrl/bestcine-tv/stream/${channel.id}.json"
        val fetched = runCatching {
            withContext(Dispatchers.Default) {
                val payload = fetchAddonResponseText(streamUrl, forceRefresh = true)
                StreamParser.parse(
                    payload = payload,
                    addonName = BestCineBranding.APP_NAME,
                    addonId = "bestcine",
                    addonLogo = channel.logoUrl,
                )
            }
        }

        return fetched.fold(
            onSuccess = { streams ->
                val shieldItem = streams.firstOrNull { isShieldWarningStream(it) }
                if (shieldItem != null) {
                    val shieldText = (shieldItem.title ?: shieldItem.description ?: "Aguarde alguns segundos antes de trocar de canal.")
                        .replace("\n\n", " — ")
                        .replace("\n", " ")
                    _uiState.update {
                        it.copy(
                            openingChannelId = null,
                            bannerMessage = shieldText,
                            isBannerError = true,
                        )
                    }
                    return@fold BestCineTvResolveResult.Cooldown(message = shieldText, retryAfterSeconds = 10)
                }

                val playable = streams.filter { !it.url.isNullOrBlank() }
                if (playable.isEmpty()) {
                    val msg = "Nenhuma fonte ao vivo disponível para ${channel.name} no momento."
                    _uiState.update {
                        it.copy(
                            openingChannelId = null,
                            bannerMessage = msg,
                            isBannerError = true,
                        )
                    }
                    return@fold BestCineTvResolveResult.Error(msg)
                }

                BestCineTvZappingGuard.cacheStreams(channel.id, playable)
                val recentIds = recordRecentChannelIds(channel)
                _uiState.update { state ->
                    val nextCategory = resolveCategoryAfterOpeningChannel(state.selectedCategory, state.categories, channel)
                    state.copy(
                        openingChannelId = null,
                        selectedCategory = nextCategory,
                        searchQuery = if (nextCategory != state.selectedCategory) "" else state.searchQuery,
                        recentChannelIds = recentIds,
                        categories = updateCategoryCount(state.categories, BESTCINE_TV_RECENTS_CATEGORY, recentIds.size),
                        activeChannel = channel,
                        activeStreams = playable,
                        activeStreamIndex = preferredSourceIndexFor(channel, playable.size),
                        bannerMessage = null,
                        isBannerError = false,
                    )
                }
                BestCineTvResolveResult.Ready(channel = channel, streams = playable, fromCache = false)
            },
            onFailure = { error ->
                val msg = "Erro ao abrir ${channel.name}: ${error.message ?: "falha de conexão"}"
                _uiState.update {
                    it.copy(
                        openingChannelId = null,
                        bannerMessage = msg,
                        isBannerError = true,
                    )
                }
                BestCineTvResolveResult.Error(msg)
            },
        )
    }

    fun resolveChannelGroup(channelId: String?, channelName: String?): String? {
        val cleanId = channelId?.trim().orEmpty()
        val cleanName = channelName?.trim().orEmpty()
        val snapshot = _uiState.value
        val active = snapshot.activeChannel
        if (active != null && ((cleanId.isNotEmpty() && active.id == cleanId) || (cleanName.isNotEmpty() && active.name.equals(cleanName, ignoreCase = true)))) {
            return active.group.takeIf { it.isNotBlank() }
        }
        val byId = if (cleanId.isNotEmpty()) snapshot.channels.firstOrNull { it.id == cleanId } else null
        if (byId != null) return byId.group.takeIf { it.isNotBlank() }
        val byName = if (cleanName.isNotEmpty()) snapshot.channels.firstOrNull { it.name.equals(cleanName, ignoreCase = true) } else null
        return byName?.group?.takeIf { it.isNotBlank() }
    }

    suspend fun openChannelForParty(
        channelId: String,
        channelName: String,
        preferredGroup: String? = null,
    ): BestCineTvResolveResult {
        if (_uiState.value.channels.isEmpty()) {
            ensureCatalogLoaded(forceRefresh = false)
        }
        val channels = _uiState.value.channels
        val cleanId = channelId.trim()
        val cleanName = channelName.trim()
        val cleanGroup = preferredGroup?.trim().orEmpty()

        val found = channels.firstOrNull { cleanId.isNotEmpty() && it.id == cleanId }
            ?: channels.firstOrNull {
                cleanName.isNotEmpty() &&
                    it.name.equals(cleanName, ignoreCase = true) &&
                    (cleanGroup.isEmpty() || it.group.equals(cleanGroup, ignoreCase = true))
            }
            ?: channels.firstOrNull {
                cleanName.isNotEmpty() && it.name.equals(cleanName, ignoreCase = true)
            }
            ?: return BestCineTvResolveResult.Error(
                if (cleanGroup.isNotEmpty()) {
                    "O canal \"$cleanName\" ($cleanGroup) não está disponível no seu plano atual."
                } else {
                    "O canal \"$cleanName\" não está disponível na sua lista de TV."
                },
            )
        return openChannelEmbedded(found)
    }

    fun buildPlayerLaunch(
        channel: BestCineTvChannel,
        stream: StreamItem,
    ): PlayerLaunch? {
        val url = stream.url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val requestHeaders = sanitizePlaybackHeaders(stream.behaviorHints.proxyHeaders?.request.orEmpty())
        val responseHeaders = sanitizePlaybackResponseHeaders(stream.behaviorHints.proxyHeaders?.response.orEmpty())
        val label = listOfNotNull(
            stream.name?.trim()?.takeIf { it.isNotEmpty() }?.replace("\n", " "),
            stream.title?.trim()?.takeIf { it.isNotEmpty() }?.lineSequence()?.firstOrNull(),
        ).distinct().joinToString(" • ").ifBlank { BestCineBranding.APP_NAME }

        return PlayerLaunch(
            profileId = ProfileRepository.activeProfileId,
            title = channel.name,
            sourceUrl = url,
            sourceHeaders = requestHeaders,
            sourceResponseHeaders = responseHeaders,
            streamType = stream.streamType,
            logo = channel.logoUrl,
            poster = channel.logoUrl,
            background = channel.backgroundUrl,
            streamTitle = channel.name,
            streamSubtitle = label,
            pauseDescription = channel.epgSummary.takeIf { it.isNotBlank() },
            providerName = BestCineBranding.APP_NAME,
            providerAddonId = "bestcine",
            contentType = "tv",
            videoId = channel.id,
            parentMetaId = channel.id,
            parentMetaType = "tv",
            stream = stream,
            sourceAutoSelected = true,
        )
    }

    private fun resolveBestCineServerBaseUrl(): String? {
        BestCineAccountRepository.ensureLoaded()
        BestCineAccountRepository.state.value.session?.normalizedBaseUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return resolveBestCineAddonBaseUrl()
            ?.replace(Regex("/bc_[^/]+$"), "")
            ?.trimEnd('/')
            ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }

    private fun resolveBestCineAddonBaseUrl(): String? {
        BestCineAccountRepository.ensureLoaded()
        val session = BestCineAccountRepository.state.value.session
        if (session != null && session.user.tokenInstalacao.isNotBlank()) {
            return "${session.normalizedBaseUrl}/${session.user.tokenInstalacao.trim()}"
        }

        val installed = AddonRepository.uiState.value.addons.firstOrNull { addon ->
            addon.enabled && (
                addon.manifestUrl.contains("/bc_", ignoreCase = false) ||
                    addon.manifestUrl.contains("bestcine", ignoreCase = true)
                )
        }
        return installed?.manifestUrl
            ?.removeSuffix("/manifest.json")
            ?.trimEnd('/')
    }

    private fun formatTechnicalErrorDetail(error: Throwable): String? {
        val rawMessage = error.message
            ?.trim()
            ?.replace(Regex("/bc_[A-Za-z0-9_-]+"), "/bc_***")
            ?.replace(Regex("token=[^&\\s]+", RegexOption.IGNORE_CASE), "token=***")
            ?.takeIf { it.isNotEmpty() }
        val kind = error::class.simpleName?.takeIf { it.isNotBlank() }
        val combined = when {
            rawMessage != null && kind != null && !rawMessage.contains(kind, ignoreCase = true) ->
                "$kind: $rawMessage"
            rawMessage != null -> rawMessage
            else -> kind
        } ?: return null
        return if (combined.length > 140) combined.take(137) + "..." else combined
    }

    private fun isShieldWarningStream(stream: StreamItem): Boolean {
        val name = stream.name.orEmpty()
        val title = stream.title.orEmpty()
        val url = stream.url.orEmpty()
        return name.contains("Shield", ignoreCase = true) ||
            title.contains("ZAPPING MUITO RÁPIDO", ignoreCase = true) ||
            title.contains("EXPORTAÇÃO M3U BLOQUEADA", ignoreCase = true) ||
            title.contains("RASPAGEM M3U DETECTADA", ignoreCase = true) ||
            url.contains("image2url.com/r2/default/videos/", ignoreCase = true)
    }
}
