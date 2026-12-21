package com.nuvio.app.features.home

import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.bestcine.catalog.BestCineSmartCatalogsConfigDto
import com.nuvio.app.bestcine.catalog.BestCineSmartCatalogsPushConfigDto
import com.nuvio.app.bestcine.catalog.BestCineSmartCatalogsSync
import com.nuvio.app.bestcine.catalog.BestCineStreamingCatalogConfig
import com.nuvio.app.bestcine.catalog.BestCineStreamingCatalogs
import com.nuvio.app.features.addons.AddonRepository
import androidx.compose.ui.text.intl.Locale
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.collection.Collection
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.servers.ServerCatalog
import com.nuvio.app.features.servers.ServerRepository
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

data class HomeCatalogSettingsItem(
    val key: String,
    val defaultTitle: String,
    val addonName: String,
    val customTitle: String = "",
    val enabled: Boolean = true,
    val heroSourceEnabled: Boolean = true,
    val order: Int = 0,
    val isCollection: Boolean = false,
    val collectionId: String? = null,
    val isPinnedToTop: Boolean = false,
) {
    val displayTitle: String
        get() = customTitle.ifBlank { defaultTitle }
}

data class HomeCatalogSettingsUiState(
    val heroEnabled: Boolean = true,
    val showCatalogType: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val showBestCineDefaultCatalogs: Boolean = true,
    val items: List<HomeCatalogSettingsItem> = emptyList(),
    val streamingCatalogConfig: BestCineStreamingCatalogConfig = BestCineStreamingCatalogConfig(),
) {
    val signature: String
        get() = buildString {
            append(heroEnabled)
            append('|')
            append(showCatalogType)
            append('|')
            append(hideUnreleasedContent)
            append('|')
            append(showBestCineDefaultCatalogs)
            append('|')
            append(streamingCatalogConfig.signature)
            append('|')
            append(
                items.joinToString(separator = "|") { item ->
                    "${item.key}:${item.order}:${item.enabled}:${item.heroSourceEnabled}:${item.customTitle}"
                }
            )
        }
}

internal data class HomeCatalogPreference(
    val customTitle: String,
    val enabled: Boolean,
    val heroSourceEnabled: Boolean,
    val order: Int,
)

internal data class HomeCatalogSettingsSnapshot(
    val heroEnabled: Boolean,
    val showCatalogType: Boolean,
    val hideUnreleasedContent: Boolean,
    val preferences: Map<String, HomeCatalogPreference>,
)

@Serializable
private data class StoredHomeCatalogPreference(
    val key: String,
    val customTitle: String = "",
    val enabled: Boolean = true,
    val heroSourceEnabled: Boolean = true,
    val order: Int = 0,
)

@Serializable
private data class StoredHomeCatalogSettingsPayload(
    val heroEnabled: Boolean = true,
    val showCatalogType: Boolean = true,
    val hideUnreleasedContent: Boolean = false,
    val showBestCineDefaultCatalogs: Boolean = true,
    val items: List<StoredHomeCatalogPreference> = emptyList(),
    val releasesCatalogEnabled: Boolean = true,
    val momentCatalogEnabled: Boolean = true,
    val seasonalCatalogEnabled: Boolean = true,
    val runtimeCatalogsEnabled: Boolean = false,
    val runtimeCatalogIds: List<String> = emptyList(),
    val streamingCatalogsEnabled: Boolean = false,
    val streamingCatalogProviders: List<String> = emptyList(),
    val streamingCatalogIncludeMovies: Boolean = true,
    val streamingCatalogIncludeSeries: Boolean = true,
    val smartCatalogsUpdatedAtMs: Long = 0L,
)

object HomeCatalogSettingsRepository {
    const val HERO_SOURCE_SELECTION_LIMIT = 2

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _uiState = MutableStateFlow(HomeCatalogSettingsUiState())
    val uiState: StateFlow<HomeCatalogSettingsUiState> = _uiState.asStateFlow()

    private val emptySnapshot = HomeCatalogSettingsSnapshot(
        heroEnabled = true,
        showCatalogType = true,
        hideUnreleasedContent = false,
        preferences = emptyMap(),
    )
    private val snapshotRef = atomic(emptySnapshot)
    private val syncMutex = Mutex()
    private var hasLoaded = false
    private var lastPersistedPayload: String? = null
    private var definitions: List<HomeCatalogDefinition> = emptyList()
    private var collectionDefinitions: List<CollectionCatalogDefinition> = emptyList()
    private var lastCatalogSync: CatalogSyncInput? = null
    private var lastCollectionSync: Pair<List<Collection>, String>? = null
    private val preferencesRef = atomic<Map<String, StoredHomeCatalogPreference>>(emptyMap())
    private var preferences: Map<String, StoredHomeCatalogPreference>
        get() = preferencesRef.value
        set(value) {
            preferencesRef.value = value
        }
    private var heroEnabled = true
    private var showCatalogType = true
    private var hideUnreleasedContent = false
    private var showBestCineDefaultCatalogs = true
    private var releasesCatalogEnabled = true
    private var momentCatalogEnabled = true
    private var seasonalCatalogEnabled = true
    private var runtimeCatalogsEnabled = false
    private var runtimeCatalogIds: List<String> = emptyList()
    private var streamingCatalogsEnabled = false
    private var streamingCatalogProviders: List<String> = emptyList()
    private var streamingCatalogIncludeMovies = true
    private var streamingCatalogIncludeSeries = true
    private var smartCatalogsUpdatedAtMs = 0L

    fun onProfileChanged() {
        BestCineSmartCatalogsSync.onProfileChanged()
        hasLoaded = false
        preferences = emptyMap()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        showBestCineDefaultCatalogs = true
        releasesCatalogEnabled = true
        momentCatalogEnabled = true
        seasonalCatalogEnabled = true
        runtimeCatalogsEnabled = false
        runtimeCatalogIds = emptyList()
        streamingCatalogsEnabled = false
        streamingCatalogProviders = emptyList()
        streamingCatalogIncludeMovies = true
        streamingCatalogIncludeSeries = true
        smartCatalogsUpdatedAtMs = 0L
        definitions = emptyList()
        collectionDefinitions = emptyList()
        snapshotRef.value = emptySnapshot
        lastPersistedPayload = null
        lastCatalogSync = null
        lastCollectionSync = null
        _uiState.value = HomeCatalogSettingsUiState()
    }

    fun clearLocalState() {
        BestCineSmartCatalogsSync.onProfileChanged()
        hasLoaded = false
        definitions = emptyList()
        collectionDefinitions = emptyList()
        lastCatalogSync = null
        lastCollectionSync = null
        preferences = emptyMap()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        showBestCineDefaultCatalogs = true
        releasesCatalogEnabled = true
        momentCatalogEnabled = true
        seasonalCatalogEnabled = true
        runtimeCatalogsEnabled = false
        runtimeCatalogIds = emptyList()
        streamingCatalogsEnabled = false
        streamingCatalogProviders = emptyList()
        streamingCatalogIncludeMovies = true
        streamingCatalogIncludeSeries = true
        smartCatalogsUpdatedAtMs = 0L
        snapshotRef.value = emptySnapshot
        lastPersistedPayload = null
        _uiState.value = HomeCatalogSettingsUiState()
    }

    suspend fun syncCatalogs(addons: List<ManagedAddon>) = withContext(Dispatchers.Default) {
        syncMutex.withLock {
            syncCatalogsInternal(addons)
        }
    }

    /**
     * Recarrega os catálogos e aplica a ordem exata retornada pelo manifest.json do BestCine,
     * preservando catálogos de outros addons extras logo abaixo e coleções fixadas.
     */
    suspend fun syncBestCineCatalogOrder(
        addons: List<ManagedAddon>,
        bestCineManifestUrl: String,
    ) = withContext(Dispatchers.Default) {
        syncMutex.withLock {
            ensureLoaded()
            val hadPersistedPreferencesBeforeSync = preferences.isNotEmpty()
            val preSyncPreferences = preferences
            lastCatalogSync = null
            syncCatalogsInternal(addons)

            val builtinKeysOrdered = definitions
                .filter { it.manifestUrl == BUILTIN_CINEMETA_MANIFEST_URL }
                .map { it.key }
            val builtinKeySet = builtinKeysOrdered.toSet()

            val bestCineDefs = definitions.filter {
                it.key !in builtinKeySet && (
                    it.manifestUrl.trim().equals(bestCineManifestUrl.trim(), ignoreCase = true) ||
                        bestCineManifestUrl.contains(it.manifestUrl.substringBefore("?")) ||
                        it.manifestUrl.contains(bestCineManifestUrl.substringBefore("?"))
                    )
            }.ifEmpty { definitions.filter { it.key !in builtinKeySet } }
            if (builtinKeysOrdered.isEmpty() && bestCineDefs.isEmpty()) {
                HomeRepository.refresh(addons, force = true)
                return@withLock
            }

            val bestCineKeysOrdered = bestCineDefs.map { it.key }
            val primaryKeySet = builtinKeySet + bestCineKeysOrdered
            val otherKeysOrdered = allOrderedKeys().filterNot { it in primaryKeySet }
            val mergedOrder = builtinKeysOrdered + bestCineKeysOrdered + otherKeysOrdered

            val updatedPreferences = preferences.toMutableMap()
            val tvCatalogKeys = definitions
                .filter { it.type.equals("tv", ignoreCase = true) || it.type.equals("channel", ignoreCase = true) }
                .mapTo(mutableSetOf()) { it.key }

            val finalOrder = if (hadPersistedPreferencesBeforeSync) {
                val existingOrdered = mergedOrder
                    .filter { it in preSyncPreferences }
                    .sortedBy { preSyncPreferences[it]?.order ?: Int.MAX_VALUE }
                val newKeys = mergedOrder.filterNot { it in preSyncPreferences }
                existingOrdered + newKeys
            } else {
                mergedOrder
            }

            // Ao sincronizar manifesto no startup ou após atualizações, preserva os `order` já
            // configurados pelo usuário para evitar colisões com addons externos e coleções que
            // ainda não terminaram de carregar; apenas chaves realmente novas entram ao final.
            var nextNewOrder = (updatedPreferences.values.maxOfOrNull(StoredHomeCatalogPreference::order) ?: -1) + 1
            var heroCount = 0
            finalOrder.forEachIndexed { index, key ->
                val existing = if (hadPersistedPreferencesBeforeSync) preSyncPreferences[key] else null
                val isPrimaryCatalog = key in primaryKeySet
                val isCollection = collectionDefinitions.any { it.key == key }
                val isTvCatalog = key in tvCatalogKeys
                val isStreamingCatalog = BestCineStreamingCatalogs.isStreamingKey(key)
                val heroEnabledForItem = when {
                    isCollection || isTvCatalog -> false
                    hadPersistedPreferencesBeforeSync -> {
                        existing?.heroSourceEnabled == true && heroCount < HERO_SOURCE_SELECTION_LIMIT
                    }
                    isStreamingCatalog -> false
                    isPrimaryCatalog -> heroCount < HERO_SOURCE_SELECTION_LIMIT
                    else -> heroCount < HERO_SOURCE_SELECTION_LIMIT
                }
                if (heroEnabledForItem) heroCount += 1

                val resolvedOrder = if (hadPersistedPreferencesBeforeSync) {
                    existing?.order ?: nextNewOrder++
                } else {
                    index
                }

                updatedPreferences[key] = StoredHomeCatalogPreference(
                    key = key,
                    customTitle = existing?.customTitle.orEmpty(),
                    enabled = existing?.enabled ?: true,
                    heroSourceEnabled = heroEnabledForItem,
                    order = resolvedOrder,
                )
            }
            preferences = updatedPreferences.toMap()
            enforcePinnedCollectionsAtTop()
            publish()
            persist()
            HomeRepository.applyCurrentSettings()
            HomeRepository.refresh(addons, force = true)
        }
    }

    private fun syncCatalogsInternal(addons: List<ManagedAddon>) {
        ensureLoaded()
        val collections = CollectionRepository.collections.value
        val syncInput = CatalogSyncInput(
            addons = addons,
            collections = collections,
            locale = Locale.current.toLanguageTag(),
            serverRevision = ServerRepository.uiState.value.revision,
            streamingSignature = currentStreamingCatalogConfig().signature,
            showBestCineDefaultCatalogs = showBestCineDefaultCatalogs,
        )
        if (lastCatalogSync == syncInput) return
        definitions = buildHomeCatalogDefinitions(addons)
        collectionDefinitions = buildCollectionDefinitions(collections)
        lastCatalogSync = syncInput
        lastCollectionSync = lastCollectionSync?.takeIf {
            it.first == collections && it.second == syncInput.locale
        }
        if (definitions.isEmpty() && collectionDefinitions.isEmpty()) {
            publish()
            return
        }
        normalizePreferences()
        enforcePinnedCollectionsAtTop()
        publish()
        persist()
    }

    suspend fun syncCollections(
        collections: List<Collection>,
        addons: List<ManagedAddon> = AddonRepository.uiState.value.addons.enabledAddons(),
    ) = withContext(Dispatchers.Default) {
        syncMutex.withLock {
            syncCollectionsInternal(collections = collections, addons = addons)
        }
    }

    private fun syncCollectionsInternal(
        collections: List<Collection>,
        addons: List<ManagedAddon>,
    ) {
        ensureLoaded()
        val syncInput = collections to Locale.current.toLanguageTag()
        if (lastCollectionSync == syncInput) return
        if (definitions.isEmpty()) definitions = buildHomeCatalogDefinitions(addons)
        collectionDefinitions = buildCollectionDefinitions(collections)
        lastCatalogSync = lastCatalogSync?.takeIf {
            it.collections == collections && it.locale == syncInput.second
        }
        lastCollectionSync = syncInput
        normalizePreferences()
        enforcePinnedCollectionsAtTop()
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
    }

    internal fun snapshot(): HomeCatalogSettingsSnapshot {
        ensureLoaded()
        return snapshotRef.value
    }

    fun setHeroEnabled(enabled: Boolean) {
        ensureLoaded()
        if (heroEnabled == enabled) return
        heroEnabled = enabled
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
    }

    fun setShowCatalogType(enabled: Boolean) {
        ensureLoaded()
        if (showCatalogType == enabled) return
        showCatalogType = enabled
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
        HomeCatalogSettingsSyncService.triggerPush()
    }

    fun setHideUnreleasedContent(enabled: Boolean) {
        ensureLoaded()
        if (hideUnreleasedContent == enabled) return
        hideUnreleasedContent = enabled
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
        HomeCatalogSettingsSyncService.triggerPush()
    }

    fun setHeroSourceEnabled(key: String, enabled: Boolean) {
        updatePreference(key, pushRemote = false) { preference ->
            if (!enabled) {
                preference.copy(heroSourceEnabled = false)
            } else if (selectedHeroSourceCount(excludingKey = key) >= HERO_SOURCE_SELECTION_LIMIT) {
                preference
            } else {
                preference.copy(heroSourceEnabled = true)
            }
        }
    }

    fun setEnabled(key: String, enabled: Boolean) {
        updatePreference(key) { preference ->
            preference.copy(
                enabled = enabled,
                heroSourceEnabled = if (enabled) preference.heroSourceEnabled else false,
            )
        }
        if (!enabled) {
            promoteHeroSourcesIfNoneActive()
        }
    }

    private fun promoteHeroSourcesIfNoneActive() {
        val tvCatalogKeys = definitions
            .filter { it.type.equals("tv", ignoreCase = true) || it.type.equals("channel", ignoreCase = true) }
            .mapTo(mutableSetOf()) { it.key }
        val activeCatalogKeys = definitions
            .map { it.key }
            .filterNot { it in tvCatalogKeys }
            .sortedBy { preferences[it]?.order ?: Int.MAX_VALUE }
        val currentHeroCount = activeCatalogKeys.count { key ->
            val pref = preferences[key]
            pref?.enabled != false && pref?.heroSourceEnabled == true
        }
        if (currentHeroCount > 0) return
        val updated = preferences.toMutableMap()
        var promoted = 0
        for (catalogKey in activeCatalogKeys) {
            if (promoted >= HERO_SOURCE_SELECTION_LIMIT) break
            val pref = updated[catalogKey] ?: continue
            if (!pref.enabled) continue
            updated[catalogKey] = pref.copy(heroSourceEnabled = true)
            promoted += 1
        }
        if (promoted > 0) {
            preferences = updated.toMap()
            publish()
            persist()
            HomeRepository.applyCurrentSettings()
        }
    }

    fun setCustomTitle(key: String, title: String) {
        updatePreference(key) { preference ->
            preference.copy(customTitle = title)
        }
    }

    fun showBestCineDefaultCatalogs(): Boolean {
        ensureLoaded()
        return showBestCineDefaultCatalogs
    }

    fun setShowBestCineDefaultCatalogs(enabled: Boolean) {
        ensureLoaded()
        if (showBestCineDefaultCatalogs == enabled) return
        showBestCineDefaultCatalogs = enabled
        applyStreamingCatalogConfigChange()
    }

    fun streamingCatalogConfig(): BestCineStreamingCatalogConfig {
        ensureLoaded()
        return currentStreamingCatalogConfig()
    }

    private fun currentStreamingCatalogConfig(): BestCineStreamingCatalogConfig =
        BestCineStreamingCatalogConfig(
            releasesCatalogEnabled = releasesCatalogEnabled,
            momentCatalogEnabled = momentCatalogEnabled,
            seasonalCatalogEnabled = seasonalCatalogEnabled,
            runtimeCatalogsEnabled = runtimeCatalogsEnabled,
            selectedRuntimeIds = runtimeCatalogIds,
            enabled = streamingCatalogsEnabled,
            selectedProviderIds = streamingCatalogProviders,
            includeMovies = streamingCatalogIncludeMovies,
            includeSeries = streamingCatalogIncludeSeries,
        )

    fun setReleasesCatalogEnabled(enabled: Boolean) {
        ensureLoaded()
        if (releasesCatalogEnabled == enabled) return
        releasesCatalogEnabled = enabled
        applyStreamingCatalogConfigChange()
    }

    fun setMomentCatalogEnabled(enabled: Boolean) {
        ensureLoaded()
        if (momentCatalogEnabled == enabled) return
        momentCatalogEnabled = enabled
        applyStreamingCatalogConfigChange()
    }

    fun setSeasonalCatalogEnabled(enabled: Boolean) {
        ensureLoaded()
        if (seasonalCatalogEnabled == enabled) return
        seasonalCatalogEnabled = enabled
        applyStreamingCatalogConfigChange()
    }

    fun setRuntimeCatalogsEnabled(enabled: Boolean) {
        ensureLoaded()
        if (runtimeCatalogsEnabled == enabled) return
        runtimeCatalogsEnabled = enabled
        if (enabled && runtimeCatalogIds.isEmpty()) {
            runtimeCatalogIds = BestCineStreamingCatalogs.defaultRuntimeIds
        }
        applyStreamingCatalogConfigChange()
    }

    fun toggleRuntimeCatalog(runtimeId: String) {
        ensureLoaded()
        val normalizedId = runtimeId.trim().lowercase()
        if (BestCineStreamingCatalogs.runtimeCatalogById(normalizedId) == null) return
        val next = if (normalizedId in runtimeCatalogIds) {
            runtimeCatalogIds.filterNot { it == normalizedId }
        } else {
            BestCineStreamingCatalogs.normalizeRuntimeIds(runtimeCatalogIds + normalizedId)
        }
        if (next == runtimeCatalogIds) return
        runtimeCatalogIds = next
        applyStreamingCatalogConfigChange()
    }

    fun setStreamingCatalogsEnabled(enabled: Boolean) {
        ensureLoaded()
        if (streamingCatalogsEnabled == enabled) return
        streamingCatalogsEnabled = enabled
        if (enabled && streamingCatalogProviders.isEmpty()) {
            streamingCatalogProviders = BestCineStreamingCatalogs.defaultStarterProviderIds
        }
        applyStreamingCatalogConfigChange()
    }

    fun toggleStreamingProvider(providerId: String) {
        ensureLoaded()
        val normalizedId = providerId.trim().lowercase()
        if (BestCineStreamingCatalogs.providerById(normalizedId) == null) return
        val next = if (normalizedId in streamingCatalogProviders) {
            streamingCatalogProviders.filterNot { it == normalizedId }
        } else {
            BestCineStreamingCatalogs.normalizeProviderIds(streamingCatalogProviders + normalizedId)
        }
        if (next == streamingCatalogProviders) return
        streamingCatalogProviders = next
        applyStreamingCatalogConfigChange()
    }

    fun setStreamingIncludeMovies(enabled: Boolean) {
        ensureLoaded()
        if (streamingCatalogIncludeMovies == enabled) return
        streamingCatalogIncludeMovies = enabled
        if (!streamingCatalogIncludeMovies && !streamingCatalogIncludeSeries) {
            streamingCatalogIncludeSeries = true
        }
        applyStreamingCatalogConfigChange()
    }

    fun setStreamingIncludeSeries(enabled: Boolean) {
        ensureLoaded()
        if (streamingCatalogIncludeSeries == enabled) return
        streamingCatalogIncludeSeries = enabled
        if (!streamingCatalogIncludeMovies && !streamingCatalogIncludeSeries) {
            streamingCatalogIncludeMovies = true
        }
        applyStreamingCatalogConfigChange()
    }

    private fun applyStreamingCatalogConfigChange(pushRemote: Boolean = true) {
        if (pushRemote) {
            smartCatalogsUpdatedAtMs = maxOf(bestCineCurrentTimeMillis(), smartCatalogsUpdatedAtMs + 1L)
        }
        val enabledAddons = AddonRepository.uiState.value.addons.enabledAddons()
        definitions = buildHomeCatalogDefinitions(enabledAddons)
        lastCatalogSync = null
        normalizePreferences()
        enforcePinnedCollectionsAtTop()
        publish()
        persist()
        HomeRepository.refresh(enabledAddons, force = false)
        if (pushRemote) {
            BestCineSmartCatalogsSync.schedulePush()
        }
    }

    fun smartCatalogsUpdatedAtMs(): Long {
        ensureLoaded()
        return smartCatalogsUpdatedAtMs
    }

    fun recordSyncedSmartCatalogsTimestamp(updatedAtMs: Long) {
        ensureLoaded()
        if (updatedAtMs <= smartCatalogsUpdatedAtMs) return
        smartCatalogsUpdatedAtMs = updatedAtMs
        persist()
    }

    fun hasNonDefaultSmartCatalogsConfig(): Boolean {
        ensureLoaded()
        return !showBestCineDefaultCatalogs ||
            !releasesCatalogEnabled ||
            !momentCatalogEnabled ||
            !seasonalCatalogEnabled ||
            runtimeCatalogsEnabled ||
            streamingCatalogsEnabled ||
            !streamingCatalogIncludeMovies ||
            !streamingCatalogIncludeSeries ||
            (runtimeCatalogIds.isNotEmpty() && runtimeCatalogIds != BestCineStreamingCatalogs.defaultRuntimeIds) ||
            (streamingCatalogProviders.isNotEmpty() && streamingCatalogProviders != BestCineStreamingCatalogs.defaultStarterProviderIds)
    }

    fun exportSmartCatalogsForSync(): BestCineSmartCatalogsPushConfigDto {
        ensureLoaded()
        val effectiveRuntimes = if (!runtimeCatalogsEnabled && runtimeCatalogIds.isEmpty()) {
            BestCineStreamingCatalogs.defaultRuntimeIds
        } else {
            runtimeCatalogIds
        }
        val effectiveProviders = if (!streamingCatalogsEnabled && streamingCatalogProviders.isEmpty()) {
            BestCineStreamingCatalogs.defaultStarterProviderIds
        } else {
            streamingCatalogProviders
        }
        val ts = if (smartCatalogsUpdatedAtMs > 0L) smartCatalogsUpdatedAtMs else bestCineCurrentTimeMillis()
        return BestCineSmartCatalogsPushConfigDto(
            defaultHomeCatalogs = showBestCineDefaultCatalogs,
            lancamentos = releasesCatalogEnabled,
            momento = momentCatalogEnabled,
            sazonal = seasonalCatalogEnabled,
            tempoAtivo = runtimeCatalogsEnabled,
            tempoRapidos = BestCineStreamingCatalogs.RUNTIME_QUICK_MOVIES_ID in effectiveRuntimes,
            tempoMini = BestCineStreamingCatalogs.RUNTIME_SHORT_SERIES_ID in effectiveRuntimes,
            tempoEpicos = BestCineStreamingCatalogs.RUNTIME_EPIC_MOVIES_ID in effectiveRuntimes,
            streamingAtivo = streamingCatalogsEnabled,
            streamingMovies = streamingCatalogIncludeMovies,
            streamingSeries = streamingCatalogIncludeSeries,
            streamingPlatforms = effectiveProviders,
            updatedAt = ts,
        )
    }

    fun applyRemoteSmartCatalogsConfig(
        remote: BestCineSmartCatalogsConfigDto,
        remoteUpdatedAtMs: Long,
    ): Boolean {
        ensureLoaded()
        val nextRuntimes = BestCineStreamingCatalogs.normalizeRuntimeIds(
            buildList {
                if (remote.tempoRapidos) add(BestCineStreamingCatalogs.RUNTIME_QUICK_MOVIES_ID)
                if (remote.tempoMini) add(BestCineStreamingCatalogs.RUNTIME_SHORT_SERIES_ID)
                if (remote.tempoEpicos) add(BestCineStreamingCatalogs.RUNTIME_EPIC_MOVIES_ID)
            },
        )
        val nextProviders = BestCineStreamingCatalogs.normalizeProviderIds(remote.streamingPlatforms)
        var nextMovies = remote.streamingMovies
        var nextSeries = remote.streamingSeries
        if (!nextMovies && !nextSeries) {
            nextMovies = true
        }

        val changed = showBestCineDefaultCatalogs != remote.defaultHomeCatalogs ||
            releasesCatalogEnabled != remote.lancamentos ||
            momentCatalogEnabled != remote.momento ||
            seasonalCatalogEnabled != remote.sazonal ||
            runtimeCatalogsEnabled != remote.tempoAtivo ||
            runtimeCatalogIds != nextRuntimes ||
            streamingCatalogsEnabled != remote.streamingAtivo ||
            streamingCatalogProviders != nextProviders ||
            streamingCatalogIncludeMovies != nextMovies ||
            streamingCatalogIncludeSeries != nextSeries

        showBestCineDefaultCatalogs = remote.defaultHomeCatalogs
        releasesCatalogEnabled = remote.lancamentos
        momentCatalogEnabled = remote.momento
        seasonalCatalogEnabled = remote.sazonal
        runtimeCatalogsEnabled = remote.tempoAtivo
        runtimeCatalogIds = nextRuntimes
        streamingCatalogsEnabled = remote.streamingAtivo
        streamingCatalogProviders = nextProviders
        streamingCatalogIncludeMovies = nextMovies
        streamingCatalogIncludeSeries = nextSeries
        if (remoteUpdatedAtMs > smartCatalogsUpdatedAtMs) {
            smartCatalogsUpdatedAtMs = remoteUpdatedAtMs
        }

        if (changed) {
            applyStreamingCatalogConfigChange(pushRemote = false)
        } else {
            persist()
        }
        return changed
    }

    fun resetToDefaults() {
        ensureLoaded()
        heroEnabled = true
        showCatalogType = true
        hideUnreleasedContent = false
        showBestCineDefaultCatalogs = true
        releasesCatalogEnabled = true
        momentCatalogEnabled = true
        seasonalCatalogEnabled = true
        runtimeCatalogsEnabled = false
        runtimeCatalogIds = emptyList()
        streamingCatalogsEnabled = false
        streamingCatalogProviders = emptyList()
        streamingCatalogIncludeMovies = true
        streamingCatalogIncludeSeries = true
        smartCatalogsUpdatedAtMs = maxOf(bestCineCurrentTimeMillis(), smartCatalogsUpdatedAtMs + 1L)
        preferences = emptyMap()
        val enabledAddons = AddonRepository.uiState.value.addons.enabledAddons()
        definitions = buildHomeCatalogDefinitions(enabledAddons)
        lastCatalogSync = null
        normalizePreferences()
        publish()
        persist()
        HomeRepository.refresh(enabledAddons, force = false)
        HomeCatalogSettingsSyncService.triggerPush()
        BestCineSmartCatalogsSync.schedulePush()
    }

    fun moveUp(key: String) {
        move(key = key, direction = -1)
    }

    fun moveDown(key: String) {
        move(key = key, direction = 1)
    }

    fun moveByIndex(fromIndex: Int, toIndex: Int) {
        ensureLoaded()
        val allKeys = allOrderedKeys()
        if (allKeys.isEmpty()) return
        if (fromIndex !in allKeys.indices || toIndex !in allKeys.indices) return
        if (fromIndex == toIndex) return
        val orderedKeys = allKeys.toMutableList()
        orderedKeys.add(toIndex, orderedKeys.removeAt(fromIndex))
        applyActiveOrderPreservingUnloaded(orderedKeys)
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
        HomeCatalogSettingsSyncService.triggerPush()
    }

    private fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true

        val payload = HomeCatalogSettingsStorage.loadPayload().orEmpty().trim()
        if (payload.isEmpty()) return

        val parsedPayload = runCatching {
            json.decodeFromString<StoredHomeCatalogSettingsPayload>(payload)
        }.getOrNull()

        if (parsedPayload != null) {
            lastPersistedPayload = payload
            heroEnabled = parsedPayload.heroEnabled
            showCatalogType = parsedPayload.showCatalogType
            hideUnreleasedContent = parsedPayload.hideUnreleasedContent
            showBestCineDefaultCatalogs = parsedPayload.showBestCineDefaultCatalogs
            releasesCatalogEnabled = parsedPayload.releasesCatalogEnabled
            momentCatalogEnabled = parsedPayload.momentCatalogEnabled
            seasonalCatalogEnabled = parsedPayload.seasonalCatalogEnabled
            runtimeCatalogsEnabled = parsedPayload.runtimeCatalogsEnabled
            runtimeCatalogIds = BestCineStreamingCatalogs.normalizeRuntimeIds(parsedPayload.runtimeCatalogIds)
            streamingCatalogsEnabled = parsedPayload.streamingCatalogsEnabled
            streamingCatalogProviders = BestCineStreamingCatalogs.normalizeProviderIds(parsedPayload.streamingCatalogProviders)
            streamingCatalogIncludeMovies = parsedPayload.streamingCatalogIncludeMovies
            streamingCatalogIncludeSeries = parsedPayload.streamingCatalogIncludeSeries
            smartCatalogsUpdatedAtMs = parsedPayload.smartCatalogsUpdatedAtMs
            if (!streamingCatalogIncludeMovies && !streamingCatalogIncludeSeries) {
                streamingCatalogIncludeMovies = true
            }
            preferences = parsedPayload.items.associateBy { it.key }
            publish()
            return
        }

        val legacyItems = runCatching {
            json.decodeFromString<List<StoredHomeCatalogPreference>>(payload)
        }.getOrDefault(emptyList())

        preferences = legacyItems.associateBy { it.key }
        publish()
    }

    private fun normalizePreferences() {
        val current = preferences
        data class UnifiedEntry(val key: String, val isCollection: Boolean)
        val catalogEntries = definitions.map { UnifiedEntry(it.key, false) }
        val collectionEntries = collectionDefinitions.map { UnifiedEntry(it.key, true) }
        val allEntries = catalogEntries + collectionEntries
        val knownKeys = allEntries.mapTo(linkedSetOf(), UnifiedEntry::key)
        var nextOrder = (current.values.maxOfOrNull(StoredHomeCatalogPreference::order) ?: -1) + 1

        val orderedEntries = allEntries.mapIndexed { defaultIndex, entry ->
            Triple(
                entry,
                current[entry.key]?.order ?: (nextOrder + defaultIndex),
                defaultIndex,
            )
        }.sortedWith(
            compareBy<Triple<UnifiedEntry, Int, Int>>(
                { it.second },
                { it.third },
            ),
        ).map { it.first }

        val normalized = current
            .filterKeys { it !in knownKeys }
            .toMutableMap()
        val tvCatalogKeys = definitions
            .filter { it.type.equals("tv", ignoreCase = true) || it.type.equals("channel", ignoreCase = true) }
            .mapTo(mutableSetOf()) { it.key }
        var enabledHeroSourceCount = 0
        orderedEntries.forEach { entry ->
            val stored = current[entry.key]
            val isTvCatalog = entry.key in tvCatalogKeys
            val isStreamingCatalog = BestCineStreamingCatalogs.isStreamingKey(entry.key)
            val heroSourceEnabled = if (entry.isCollection || isTvCatalog) {
                false
            } else {
                (stored?.heroSourceEnabled ?: !isStreamingCatalog) &&
                    enabledHeroSourceCount < HERO_SOURCE_SELECTION_LIMIT
            }
            if (heroSourceEnabled) {
                enabledHeroSourceCount += 1
            }
            normalized[entry.key] = StoredHomeCatalogPreference(
                key = entry.key,
                customTitle = stored?.customTitle.orEmpty(),
                enabled = stored?.enabled ?: true,
                heroSourceEnabled = heroSourceEnabled,
                order = stored?.order ?: nextOrder++,
            )
        }
        // Se os catálogos que alimentavam o Hero foram desativados/ocultados (ex.: ao desligar
        // os catálogos padrão do BestCine), promove automaticamente até 2 catálogos ativos restantes
        // para que o banner Hero nunca fique vazio.
        if (enabledHeroSourceCount == 0) {
            orderedEntries.forEach { entry ->
                if (enabledHeroSourceCount >= HERO_SOURCE_SELECTION_LIMIT) return@forEach
                if (entry.isCollection || entry.key in tvCatalogKeys) return@forEach
                val pref = normalized[entry.key] ?: return@forEach
                if (!pref.enabled) return@forEach
                normalized[entry.key] = pref.copy(heroSourceEnabled = true)
                enabledHeroSourceCount += 1
            }
        }
        preferences = normalized.toMap()
    }

    private fun publish() {
        snapshotRef.value = HomeCatalogSettingsSnapshot(
            heroEnabled = heroEnabled,
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            preferences = preferences.mapValues { (_, value) ->
                HomeCatalogPreference(
                    customTitle = value.customTitle,
                    enabled = value.enabled,
                    heroSourceEnabled = value.heroSourceEnabled,
                    order = value.order,
                )
            },
        )
        val catalogItems = definitions
            .map { definition ->
                val preference = preferences[definition.key]
                HomeCatalogSettingsItem(
                    key = definition.key,
                    defaultTitle = definition.defaultTitle,
                    addonName = definition.addonName,
                    customTitle = preference?.customTitle.orEmpty(),
                    enabled = preference?.enabled ?: true,
                    heroSourceEnabled = preference?.heroSourceEnabled ?: true,
                    order = preference?.order ?: 0,
                )
            }

        val collectionItems = collectionDefinitions.map { colDef ->
            val preference = preferences[colDef.key]
            HomeCatalogSettingsItem(
                key = colDef.key,
                defaultTitle = colDef.title,
                addonName = colDef.subtitle,
                customTitle = preference?.customTitle.orEmpty(),
                enabled = preference?.enabled ?: true,
                heroSourceEnabled = false,
                order = preference?.order ?: 0,
                isCollection = true,
                collectionId = colDef.collectionId,
                isPinnedToTop = colDef.isPinnedToTop,
            )
        }

        val items = (catalogItems + collectionItems)
            .sortedBy { it.order }

        val nextState = HomeCatalogSettingsUiState(
            heroEnabled = heroEnabled,
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            showBestCineDefaultCatalogs = showBestCineDefaultCatalogs,
            items = items,
            streamingCatalogConfig = currentStreamingCatalogConfig(),
        )
        if (_uiState.value != nextState) _uiState.value = nextState
    }

    private fun persist() {
        val payload = json.encodeToString(
            StoredHomeCatalogSettingsPayload(
                heroEnabled = heroEnabled,
                showCatalogType = showCatalogType,
                hideUnreleasedContent = hideUnreleasedContent,
                showBestCineDefaultCatalogs = showBestCineDefaultCatalogs,
                items = preferences.values.sortedBy { it.order },
                releasesCatalogEnabled = releasesCatalogEnabled,
                momentCatalogEnabled = momentCatalogEnabled,
                seasonalCatalogEnabled = seasonalCatalogEnabled,
                runtimeCatalogsEnabled = runtimeCatalogsEnabled,
                runtimeCatalogIds = runtimeCatalogIds,
                streamingCatalogsEnabled = streamingCatalogsEnabled,
                streamingCatalogProviders = streamingCatalogProviders,
                streamingCatalogIncludeMovies = streamingCatalogIncludeMovies,
                streamingCatalogIncludeSeries = streamingCatalogIncludeSeries,
                smartCatalogsUpdatedAtMs = smartCatalogsUpdatedAtMs,
            ),
        )
        if (payload == lastPersistedPayload) return
        HomeCatalogSettingsStorage.savePayload(payload)
        lastPersistedPayload = payload
    }

    private fun updatePreference(
        key: String,
        pushRemote: Boolean = true,
        transform: (StoredHomeCatalogPreference) -> StoredHomeCatalogPreference,
    ) {
        ensureLoaded()
        val current = preferences[key] ?: defaultPreferenceForMissingKey(key) ?: return
        val updated = transform(current)
        if (updated == current) return
        preferences = preferences + (key to updated)
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
        if (pushRemote) {
            HomeCatalogSettingsSyncService.triggerPush()
        }
    }

    private fun selectedHeroSourceCount(excludingKey: String? = null): Int {
        val catalogKeys = definitions.mapTo(mutableSetOf()) { it.key }
        return preferences.count { (itemKey, preference) ->
            itemKey != excludingKey && itemKey in catalogKeys && preference.heroSourceEnabled
        }
    }

    private fun move(
        key: String,
        direction: Int,
    ) {
        ensureLoaded()
        val orderedKeys = allOrderedKeys().toMutableList()
        if (orderedKeys.isEmpty()) return

        val currentIndex = orderedKeys.indexOf(key)
        if (currentIndex == -1) return

        val targetIndex = currentIndex + direction
        if (targetIndex !in orderedKeys.indices) return

        val movingKey = orderedKeys.removeAt(currentIndex)
        orderedKeys.add(targetIndex, movingKey)

        applyActiveOrderPreservingUnloaded(orderedKeys)

        publish()
        persist()
        HomeRepository.applyCurrentSettings()
        HomeCatalogSettingsSyncService.triggerPush()
    }

    fun exportToSyncPayload(): SyncHomeCatalogPayload {
        ensureLoaded()
        val catalogDefinitionsByKey = definitions.associateBy { it.key }
        val collectionDefinitionsByKey = collectionDefinitions.associateBy { it.key }
        val items = preferences.values
            .filterNot { ServerCatalog.isServerKey(it.key) }
            .sortedBy { it.order }
            .map { pref ->
            val catalogDefinition = catalogDefinitionsByKey[pref.key]
            val collectionDefinition = collectionDefinitionsByKey[pref.key]
            val isCollection = collectionDefinition != null || pref.key.startsWith("collection_")
            if (isCollection) {
                SyncCatalogItem(
                    addonId = "",
                    type = "",
                    catalogId = "",
                    enabled = pref.enabled,
                    order = pref.order,
                    customTitle = pref.customTitle,
                    isCollection = true,
                    collectionId = collectionDefinition?.collectionId ?: pref.key.removePrefix("collection_"),
                    key = pref.key,
                )
            } else {
                val legacyParts = pref.key.split(':', limit = 3)
                SyncCatalogItem(
                    addonId = catalogDefinition?.addonIdForSync() ?: legacyParts.getOrElse(0) { "" },
                    type = catalogDefinition?.type ?: legacyParts.getOrElse(1) { "" },
                    catalogId = catalogDefinition?.catalogId ?: legacyParts.getOrElse(2) { "" },
                    enabled = pref.enabled,
                    order = pref.order,
                    customTitle = pref.customTitle,
                    isCollection = false,
                    key = pref.key,
                )
            }
        }
        return SyncHomeCatalogPayload(
            showCatalogType = showCatalogType,
            hideUnreleasedContent = hideUnreleasedContent,
            updatedAt = bestCineCurrentTimeMillis(),
            items = items,
        )
    }

    fun applyFromRemote(payload: SyncHomeCatalogPayload) {
        ensureLoaded()
        showCatalogType = payload.showCatalogType
        hideUnreleasedContent = payload.hideUnreleasedContent
        if (payload.items.isNotEmpty()) {
            val existingHeroState = preferences.mapValues { it.value.heroSourceEnabled }
            val remotePreferences = payload.items.associate { item ->
                val key = item.preferenceKey()
                key to StoredHomeCatalogPreference(
                    key = key,
                    customTitle = item.customTitle,
                    enabled = item.enabled,
                    heroSourceEnabled = existingHeroState[key] ?: true,
                    order = item.order,
                )
            }
            val remoteKeys = remotePreferences.keys
            val knownKeys = knownPreferenceKeys()
            val preservedPreferences = preferences.filterKeys { key ->
                key !in remoteKeys && (key in knownKeys || key.requiresExplicitSyncKey())
            }
            preferences = preservedPreferences + remotePreferences
            normalizePreferences()
            enforcePinnedCollectionsAtTop()
        }
        hasLoaded = true
        publish()
        persist()
        HomeRepository.applyCurrentSettings()
    }

    private fun allOrderedKeys(): List<String> {
        val catalogKeys = definitions.map { it.key }
        val collectionKeys = collectionDefinitions.map { it.key }
        return (catalogKeys + collectionKeys)
            .sortedBy { key -> preferences[key]?.order ?: Int.MAX_VALUE }
    }

    private fun enforcePinnedCollectionsAtTop() {
        val orderedKeys = allOrderedKeys()
        if (orderedKeys.isEmpty()) return

        val pinnedCollectionKeys = collectionDefinitions
            .asSequence()
            .filter { it.isPinnedToTop }
            .map { it.key }
            .toSet()
        if (pinnedCollectionKeys.isEmpty()) return

        val pinnedKeys = orderedKeys.filter { it in pinnedCollectionKeys }
        if (pinnedKeys.isEmpty()) return

        val nonPinnedKeys = orderedKeys.filterNot { it in pinnedCollectionKeys }
        val reorderedKeys = pinnedKeys + nonPinnedKeys
        if (reorderedKeys == orderedKeys) return

        val pinnedSet = pinnedKeys.toSet()
        val remainingEntries = preferences.values
            .filterNot { it.key in pinnedSet }
            .sortedWith(
                compareBy<StoredHomeCatalogPreference>(
                    { it.order },
                    { it.key },
                ),
            )
        val updatedPreferences = LinkedHashMap<String, StoredHomeCatalogPreference>(preferences.size)
        var slot = 0
        pinnedKeys.forEach { itemKey ->
            val current = preferences[itemKey] ?: return@forEach
            updatedPreferences[itemKey] = current.copy(order = slot++)
        }
        remainingEntries.forEach { pref ->
            updatedPreferences[pref.key] = pref.copy(order = slot++)
        }
        preferences = updatedPreferences.toMap()
    }

    private fun applyActiveOrderPreservingUnloaded(orderedActiveKeys: List<String>) {
        val activeKeySet = orderedActiveKeys.toSet()
        val activePositionByKey = orderedActiveKeys.withIndex().associate { (idx, k) -> k to idx }
        val allEntriesSorted = preferences.values.sortedWith(
            compareBy<StoredHomeCatalogPreference>(
                { it.order },
                { activePositionByKey[it.key] ?: Int.MAX_VALUE },
                { it.key },
            ),
        )
        val activeSlots = mutableListOf<Int>()
        val updatedPreferences = LinkedHashMap<String, StoredHomeCatalogPreference>(preferences.size)
        allEntriesSorted.forEachIndexed { denseSlot, pref ->
            if (pref.key in activeKeySet) {
                activeSlots += denseSlot
            } else {
                updatedPreferences[pref.key] = pref.copy(order = denseSlot)
            }
        }
        var nextExtraSlot = allEntriesSorted.size
        orderedActiveKeys.forEachIndexed { index, itemKey ->
            val current = preferences[itemKey] ?: return@forEachIndexed
            val targetSlot = activeSlots.getOrElse(index) { nextExtraSlot++ }
            updatedPreferences[itemKey] = current.copy(order = targetSlot)
        }
        preferences = updatedPreferences.toMap()
    }

    private fun defaultPreferenceForMissingKey(key: String): StoredHomeCatalogPreference? {
        val isCollection = collectionDefinitions.any { it.key == key }
        val isCatalog = definitions.any { it.key == key }
        if (!isCollection && !isCatalog) return null

        return StoredHomeCatalogPreference(
            key = key,
            enabled = true,
            heroSourceEnabled = isCatalog &&
                selectedHeroSourceCount(excludingKey = key) < HERO_SOURCE_SELECTION_LIMIT,
            order = _uiState.value.items.firstOrNull { it.key == key }?.order
                ?: ((preferences.values.maxOfOrNull { it.order } ?: -1) + 1),
        )
    }

    private fun knownPreferenceKeys(): Set<String> =
        definitions.mapTo(mutableSetOf()) { it.key }.also { keys ->
            keys.addAll(collectionDefinitions.map { it.key })
        }

    private fun HomeCatalogDefinition.addonIdForSync(): String {
        val suffix = ":$type:$catalogId"
        return key.removeSuffix(suffix)
    }

    private fun SyncCatalogItem.preferenceKey(): String {
        val raw = key.ifBlank {
            if (isCollection) {
                "collection_$collectionId"
            } else {
                "$addonId:$type:$catalogId"
            }
        }
        return if (raw.startsWith("bestcine_tmdb_br:")) {
            "bestcine_streaming_br:" + raw.removePrefix("bestcine_tmdb_br:")
        } else {
            raw
        }
    }

    private fun String.requiresExplicitSyncKey(): Boolean =
        !startsWith("collection_") && count { it == ':' } > 2
}

internal data class CollectionCatalogDefinition(
    val key: String,
    val collectionId: String,
    val title: String,
    val subtitle: String,
    val isPinnedToTop: Boolean,
)

internal fun visibleCollectionsWithUniqueIds(collections: List<Collection>): List<Collection> =
    collections
        .filter { collection -> collection.folders.isNotEmpty() }
        .distinctBy(Collection::id)

internal fun buildCollectionDefinitions(collections: List<Collection>): List<CollectionCatalogDefinition> =
    visibleCollectionsWithUniqueIds(collections).map { collection ->
        CollectionCatalogDefinition(
            key = "collection_${collection.id}",
            collectionId = collection.id,
            title = collection.title,
            subtitle = runBlocking { getString(Res.string.collections_folder_count, collection.folders.size) },
            isPinnedToTop = collection.pinToTop,
        )
    }

private data class CatalogSyncInput(
    val addons: List<ManagedAddon>,
    val collections: List<Collection>,
    val locale: String,
    val serverRevision: Int,
    val streamingSignature: String,
    val showBestCineDefaultCatalogs: Boolean,
)
