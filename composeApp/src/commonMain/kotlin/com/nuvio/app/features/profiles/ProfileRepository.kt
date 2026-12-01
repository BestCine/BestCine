package com.nuvio.app.features.profiles

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineAvatars
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.isAnonymous
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.sync.ProfileSettingsSync
import com.nuvio.app.core.sync.putSyncOriginClientId
import com.nuvio.app.core.tracking.ensureTrackingProvidersRegistered
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.collection.CollectionMobileSettingsRepository
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.details.MetaScreenSettingsRepository
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.core.ui.CardDepthStyleRepository
import com.nuvio.app.core.ui.PosterCardStyleRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.library.LibraryDisplaySettingsRepository
import com.nuvio.app.features.mdblist.MdbListSettingsRepository
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.search.SearchHistoryRepository
import com.nuvio.app.features.search.SearchRepository
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.settings.ThemeSettingsRepository
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

@Serializable
private data class StoredProfilePayload(
    val userId: String,
    val activeProfileIndex: Int = 1,
    val hasEverSelectedProfile: Boolean = false,
    val rememberLastProfileEnabled: Boolean = false,
    val profiles: List<NuvioProfile> = emptyList(),
)

/**
 * Payload enviado ao RPC `sync_push_profiles` da Conta Nuvio.
 * Mantém apenas colunas originais do schema Nuvio (sem campos exclusivos do BestCine
 * como Controle Parental, preservados localmente, e com `uses_primary_plugins = false`).
 */
@Serializable
internal data class RemoteProfilePushPayload(
    @kotlinx.serialization.SerialName("profile_index") val profileIndex: Int,
    val name: String,
    @kotlinx.serialization.SerialName("avatar_color_hex") val avatarColorHex: String,
    @kotlinx.serialization.SerialName("uses_primary_addons") val usesPrimaryAddons: Boolean = false,
    @kotlinx.serialization.SerialName("uses_primary_plugins") val usesPrimaryPlugins: Boolean = false,
    @kotlinx.serialization.SerialName("avatar_id") val avatarId: String? = null,
    @kotlinx.serialization.SerialName("avatar_url") val avatarUrl: String? = null,
    @kotlinx.serialization.SerialName("profile_background_id") val profileBackgroundId: String? = null,
    @kotlinx.serialization.SerialName("profile_background_url") val profileBackgroundUrl: String? = null,
)

object ProfileRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("ProfileRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val profileSwitchMutex = Mutex()
    private val pullMutex = Mutex()
    private fun localizedString(resource: StringResource): String = runBlocking { getString(resource) }

    private val _state = MutableStateFlow(ProfileState())
    val state: StateFlow<ProfileState> = _state.asStateFlow()

    private var activeProfileIndex: Int = 1
    private var loadedCacheForUserId: String? = null

    val activeProfileId: Int get() = activeProfileIndex

    fun setRememberLastProfileEnabled(enabled: Boolean) {
        if (_state.value.rememberLastProfileEnabled == enabled) return

        _state.value = _state.value.copy(rememberLastProfileEnabled = enabled)
        persist()
    }

    fun loadCachedProfiles(): Boolean {
        val stored = decodeStoredPayload() ?: return false
        loadedCacheForUserId = stored.userId
        applyStoredPayload(stored)
        ThemeSettingsRepository.onProfileChanged()
        return _state.value.profiles.isNotEmpty()
    }

    fun ensureLoaded(userId: String) {
        if (loadedCacheForUserId == userId && _state.value.isLoaded) return

        val stored = decodeStoredPayload()
        loadedCacheForUserId = userId
        if (stored == null || stored.profiles.isEmpty()) {
            ensureDefaultLocalProfile(userId)
            return
        }

        if (stored.userId != userId) {
            // Preserva os perfis locais salvos no dispositivo mesmo se o ID de sessão local mudar
            val migrated = stored.copy(userId = userId)
            applyStoredPayload(migrated)
            persist()
            return
        }

        applyStoredPayload(stored)
    }

    private fun ensureDefaultLocalProfile(userId: String) {
        val bcUser = BestCineAccountRepository.state.value.session?.user
        val defaultName = bcUser?.nome?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Conta BestCine", ignoreCase = true) }
            ?.take(24)
            ?: "Principal"
        val defaultAvatarUrl = normalizedAvatarUrl(bcUser?.avatar)
        val defaultProfile = NuvioProfile(
            id = "local_profile_1",
            userId = userId,
            profileIndex = 1,
            name = defaultName,
            avatarColorHex = "#1E6BFF",
            avatarUrl = defaultAvatarUrl,
        )
        activeProfileIndex = 1
        _state.value = ProfileState(
            profiles = listOf(defaultProfile),
            activeProfile = defaultProfile,
            isLoaded = true,
            hasEverSelectedProfile = false,
            rememberLastProfileEnabled = false,
        )
        persist()
    }

    /**
     * Sincroniza o perfil principal (indice 1) com nome e foto da conta Google/BestCine
     * somente quando ele ainda esta com os valores padrao do primeiro login (sem sobrescrever
     * personalizacoes feitas pelo usuario e sem tocar nos perfis secundarios).
     */
    fun syncPrimaryProfileFromBestCineAccount(accountName: String?, accountAvatarUrl: String?) {
        if (isCloudProfileSyncEnabled() && _state.value.profiles.isNotEmpty()) return
        val cleanName = accountName?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("Conta BestCine", ignoreCase = true) }
            ?.take(24)
        val cleanAvatar = normalizedAvatarUrl(accountAvatarUrl)
        if (cleanName == null && cleanAvatar == null) return

        if (_state.value.profiles.isEmpty()) {
            val loadedFromDisk = loadCachedProfiles()
            if (!loadedFromDisk && _state.value.profiles.isEmpty()) {
                val uid = (AuthRepository.state.value as? AuthState.Authenticated)?.userId ?: "local"
                val defaultProfile = NuvioProfile(
                    id = "local_profile_1",
                    userId = uid,
                    profileIndex = 1,
                    name = cleanName ?: "Principal",
                    avatarColorHex = "#1E6BFF",
                    avatarUrl = cleanAvatar,
                )
                activeProfileIndex = 1
                loadedCacheForUserId = uid
                _state.value = ProfileState(
                    profiles = listOf(defaultProfile),
                    activeProfile = defaultProfile,
                    isLoaded = true,
                    hasEverSelectedProfile = false,
                    rememberLastProfileEnabled = false,
                )
                persist()
                return
            }
        }

        val currentProfiles = _state.value.profiles
        val primaryPos = currentProfiles.indexOfFirst { it.profileIndex == 1 }
        if (primaryPos < 0) return

        val primary = currentProfiles[primaryPos]
        val isDefaultName = primary.name.isBlank() ||
            primary.name.equals("Principal", ignoreCase = true) ||
            primary.name.equals("Conta BestCine", ignoreCase = true) ||
            primary.name.equals("Profile 1", ignoreCase = true)
        val hasNoAvatar = primary.avatarUrl.isNullOrBlank() && primary.avatarId.isNullOrBlank()

        val updatedName = if (cleanName != null && isDefaultName) cleanName else primary.name
        val updatedAvatarUrl = if (cleanAvatar != null && hasNoAvatar) cleanAvatar else primary.avatarUrl

        if (updatedName == primary.name && updatedAvatarUrl == primary.avatarUrl) return

        val updatedPrimary = primary.copy(
            name = updatedName,
            avatarUrl = updatedAvatarUrl,
        )
        val updatedProfiles = currentProfiles.toMutableList().apply {
            this[primaryPos] = updatedPrimary
        }
        val updatedActive = if (_state.value.activeProfile?.profileIndex == 1) {
            updatedPrimary
        } else {
            _state.value.activeProfile
        }
        _state.value = _state.value.copy(
            profiles = updatedProfiles,
            activeProfile = updatedActive,
        )
        persist()
    }

    fun clearInMemory() {
        loadedCacheForUserId = null
        activeProfileIndex = 1
        _state.value = ProfileState()
    }

    private fun isCloudProfileSyncEnabled(): Boolean {
        val authState = AuthRepository.state.value
        return authState is AuthState.Authenticated &&
            !authState.isAnonymous &&
            AuthRepository.isNuvioBackendConfigured()
    }

    internal fun mergeRemoteProfilesPreservingLocalParental(
        remoteProfiles: List<NuvioProfile>,
        localProfiles: List<NuvioProfile>,
    ): List<NuvioProfile> {
        val localByIndex = localProfiles.associateBy { it.profileIndex }
        return remoteProfiles.map { remote ->
            val local = localByIndex[remote.profileIndex]
            val safeParentalEnabled = remote.profileIndex > 1 && (local?.parentalControlEnabled == true)
            val safeParentalMaxAge = if (safeParentalEnabled) {
                (local?.parentalMaxAge ?: 12).coerceIn(0, 16)
            } else {
                18
            }
            remote.copy(
                usesPrimaryPlugins = false,
                parentalControlEnabled = safeParentalEnabled,
                parentalMaxAge = safeParentalMaxAge,
            )
        }.sortedBy { it.profileIndex }
    }

    suspend fun pullProfiles() = pullMutex.withLock {
        // Quando a Conta Nuvio NÃO está conectada, perfis permanecem 100% locais.
        // Quando conectada em Configurações -> Serviços -> Rastreamento, sincroniza perfis
        // preservando Controle Parental local e sem nunca liberar addons de stream/plugins.
        if (!isCloudProfileSyncEnabled()) {
            if (_state.value.profiles.isEmpty()) {
                val uid = (AuthRepository.state.value as? AuthState.Authenticated)?.userId ?: "local"
                ensureDefaultLocalProfile(uid)
            } else if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
            return@withLock
        }
        try {
            SupabaseProvider.client.auth.awaitInitialization()
            val result = SupabaseProvider.client.postgrest.rpc("sync_pull_profiles")
            val remoteProfiles = result.decodeList<NuvioProfile>()
            if (remoteProfiles.isEmpty()) {
                // Resposta vazia nunca apaga perfis locais existentes
                if (_state.value.profiles.isEmpty()) {
                    val uid = (AuthRepository.state.value as? AuthState.Authenticated)?.userId ?: "local"
                    ensureDefaultLocalProfile(uid)
                } else if (!_state.value.isLoaded) {
                    _state.value = _state.value.copy(isLoaded = true)
                }
                return@withLock
            }
            val merged = mergeRemoteProfilesPreservingLocalParental(
                remoteProfiles = remoteProfiles,
                localProfiles = _state.value.profiles,
            )
            val resolvedActive = merged.find { it.profileIndex == activeProfileIndex }
                ?: merged.firstOrNull()
            _state.value = _state.value.copy(
                profiles = merged,
                isLoaded = true,
                activeProfile = resolvedActive,
            )
            if (resolvedActive != null) {
                activeProfileIndex = resolvedActive.profileIndex
            }
            syncPinCache(merged)
            persist()
            scope.launch { AvatarRepository.fetchAvatars() }
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile pull")) return@withLock
            log.e(e) { "Failed to pull profiles" }
            if (!_state.value.isLoaded) {
                _state.value = _state.value.copy(isLoaded = true)
            }
        }
    }

    suspend fun switchToProfile(profileIndex: Int) {
        profileSwitchMutex.withLock {
            withContext(Dispatchers.Default) {
                selectProfile(profileIndex)
            }
        }
    }

    private fun selectProfile(profileIndex: Int) {
        activeProfileIndex = profileIndex
        CustomPosterUrlRepository.onProfileChanged()
        val selectedProfile = _state.value.profiles.find { it.profileIndex == profileIndex }
        _state.value = _state.value.copy(
            activeProfile = selectedProfile,
            hasEverSelectedProfile = selectedProfile != null || _state.value.hasEverSelectedProfile,
        )
        persist()
        WatchedRepository.onProfileChanged(profileIndex)
        TrackingSettingsRepository.onProfileChanged()
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.onProfileChanged()
        LibraryRepository.onProfileChanged(profileIndex)
        LibraryDisplaySettingsRepository.onProfileChanged()
        WatchProgressRepository.onProfileChanged(profileIndex)
        AddonRepository.onProfileChanged(profileIndex)
        if (com.nuvio.app.core.build.AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.onProfileChanged(profileIndex)
        }
        ThemeSettingsRepository.onProfileChanged()
        PosterCardStyleRepository.onProfileChanged()
        CardDepthStyleRepository.onProfileChanged()
        PlayerSettingsRepository.onProfileChanged()
        StreamBadgeSettingsRepository.onProfileChanged()
        P2pSettingsRepository.onProfileChanged()
        HomeCatalogSettingsRepository.onProfileChanged()
        HomeRepository.clear()
        MetaScreenSettingsRepository.onProfileChanged()
        com.nuvio.app.features.shuffle.EpisodeShuffleRepository.onProfileChanged()
        ContinueWatchingPreferencesRepository.onProfileChanged()
        com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache.onProfileChanged()
        EpisodeReleaseNotificationsRepository.onProfileChanged()
        TmdbSettingsRepository.onProfileChanged()
        MdbListSettingsRepository.onProfileChanged()
        SearchHistoryRepository.onProfileChanged()
        SearchRepository.reset()
        com.nuvio.app.bestcine.tv.BestCineTvRepository.onProfileChanged()
        CollectionRepository.onProfileChanged()
        CollectionMobileSettingsRepository.onProfileChanged()
        DownloadsRepository.onProfileChanged()
        ServerRepository.onProfileChanged()
        ProfileSettingsSync.onProfileChanged()
    }

    private fun isLocalProfileManagement(): Boolean = !isCloudProfileSyncEnabled()

    internal fun toRemoteProfilePushPayload(p: ProfilePushPayload): RemoteProfilePushPayload {
        val rawAvatarId = p.avatarId?.trim()?.takeIf { it.isNotEmpty() }
        val bestCineAvatar = rawAvatarId?.let { id ->
            BestCineAvatars.catalog.firstOrNull { it.id == id }
        }
        val isBestCineLocalAvatar = rawAvatarId != null &&
            (rawAvatarId.startsWith("bc_") || bestCineAvatar != null)
        val safeAvatarId = if (isBestCineLocalAvatar) null else rawAvatarId
        val safeAvatarUrl = normalizedAvatarUrl(p.avatarUrl)
            ?: if (isBestCineLocalAvatar) normalizedAvatarUrl(bestCineAvatar?.storagePath) else null
        return RemoteProfilePushPayload(
            profileIndex = p.profileIndex,
            name = p.name,
            avatarColorHex = p.avatarColorHex,
            usesPrimaryAddons = p.usesPrimaryAddons,
            usesPrimaryPlugins = false,
            avatarId = safeAvatarId,
            avatarUrl = safeAvatarUrl,
            profileBackgroundId = p.profileBackgroundId?.trim()?.takeIf { it.isNotEmpty() },
            profileBackgroundUrl = normalizedAvatarUrl(p.profileBackgroundUrl),
        )
    }

    suspend fun pushProfiles(profiles: List<ProfilePushPayload>) {
        // Sempre aplica localmente primeiro para preservar Controle Parental (exclusivo BestCine)
        // e garantir resposta imediata na interface mesmo offline.
        applyPayloadsLocally(profiles)
        if (isLocalProfileManagement()) {
            return
        }
        try {
            SupabaseProvider.client.auth.awaitInitialization()
            val remotePayloads = profiles.map(::toRemoteProfilePushPayload)
            val params = buildJsonObject {
                put("p_client_max_profiles", MAX_PROFILES)
                put("p_profiles", json.encodeToJsonElement(remotePayloads))
                putSyncOriginClientId()
            }
            SupabaseProvider.client.postgrest.rpc("sync_push_profiles", params)
            pullProfiles()
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile push")) return
            log.e(e) { "Failed to push profiles" }
        }
    }

    suspend fun createProfile(
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
        parentalControlEnabled: Boolean = false,
        parentalMaxAge: Int = 18,
    ) {
        val existing = _state.value.profiles
        val nextIndex = ((1..MAX_PROFILES).toSet() - existing.map { it.profileIndex }.toSet()).minOrNull() ?: return
        val safeParentalEnabled = nextIndex > 1 && parentalControlEnabled
        val safeParentalMaxAge = if (safeParentalEnabled) parentalMaxAge.coerceIn(0, 16) else 18

        val allPayloads = existing.map { profile ->
            ProfilePushPayload(
                profileIndex = profile.profileIndex,
                name = profile.name,
                avatarColorHex = profile.avatarColorHex,
                usesPrimaryAddons = profile.usesPrimaryAddons,
                usesPrimaryPlugins = profile.usesPrimaryPlugins,
                avatarId = profile.avatarId,
                avatarUrl = profile.avatarUrl,
                profileBackgroundId = profile.profileBackgroundId,
                profileBackgroundUrl = profile.profileBackgroundUrl,
                parentalControlEnabled = profile.parentalControlEnabled,
                parentalMaxAge = profile.parentalMaxAge,
            )
        } + ProfilePushPayload(
            profileIndex = nextIndex,
            name = name,
            avatarColorHex = avatarColorHex,
            usesPrimaryAddons = usesPrimaryAddons,
            avatarId = avatarId,
            avatarUrl = avatarUrl,
            parentalControlEnabled = safeParentalEnabled,
            parentalMaxAge = safeParentalMaxAge,
        )

        pushProfiles(allPayloads)
    }

    suspend fun updateProfile(
        profileIndex: Int,
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        profileBackgroundId: String? = null,
        profileBackgroundUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
        parentalControlEnabled: Boolean = false,
        parentalMaxAge: Int = 18,
    ) {
        val safeParentalEnabled = profileIndex > 1 && parentalControlEnabled
        val safeParentalMaxAge = if (safeParentalEnabled) parentalMaxAge.coerceIn(0, 16) else 18
        val allPayloads = _state.value.profiles.map { profile ->
            if (profile.profileIndex == profileIndex) {
                ProfilePushPayload(
                    profileIndex = profileIndex,
                    name = name,
                    avatarColorHex = avatarColorHex,
                    usesPrimaryAddons = usesPrimaryAddons,
                    avatarId = avatarId,
                    avatarUrl = avatarUrl,
                    profileBackgroundId = profileBackgroundId,
                    profileBackgroundUrl = profileBackgroundUrl,
                    parentalControlEnabled = safeParentalEnabled,
                    parentalMaxAge = safeParentalMaxAge,
                )
            } else {
                ProfilePushPayload(
                    profileIndex = profile.profileIndex,
                    name = profile.name,
                    avatarColorHex = profile.avatarColorHex,
                    usesPrimaryAddons = profile.usesPrimaryAddons,
                    usesPrimaryPlugins = profile.usesPrimaryPlugins,
                    avatarId = profile.avatarId,
                    avatarUrl = profile.avatarUrl,
                    profileBackgroundId = profile.profileBackgroundId,
                    profileBackgroundUrl = profile.profileBackgroundUrl,
                    parentalControlEnabled = profile.parentalControlEnabled,
                    parentalMaxAge = profile.parentalMaxAge,
                )
            }
        }

        pushProfiles(allPayloads)
        if (activeProfileIndex == profileIndex) {
            HomeRepository.clear()
            SearchRepository.reset()
            com.nuvio.app.bestcine.tv.BestCineTvRepository.onProfileChanged()
        }
    }

    suspend fun deleteProfile(profileIndex: Int) {
        if (isLocalProfileManagement()) {
            val remaining = _state.value.profiles.filter { it.profileIndex != profileIndex }
            ProfilePinCacheStorage.removePayload(profileIndex)
            ServerRepository.removeProfile(profileIndex)
            _state.value = _state.value.copy(
                profiles = remaining,
                activeProfile = if (_state.value.activeProfile?.profileIndex == profileIndex) remaining.firstOrNull() else _state.value.activeProfile,
            )
            if (_state.value.activeProfile != null) {
                activeProfileIndex = _state.value.activeProfile!!.profileIndex
            }
            persist()
            return
        }
        try {
            val params = buildJsonObject {
                put("p_profile_id", profileIndex)
                putSyncOriginClientId()
            }
            SupabaseProvider.client.postgrest.rpc("sync_delete_profile_data", params)
            ServerRepository.removeProfile(profileIndex)
            pullProfiles()
        } catch (e: Throwable) {
            if (AuthRepository.signOutIfSessionInvalid(e, "Profile delete")) return
            log.e(e) { "Failed to delete profile $profileIndex" }
        }
    }

    suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult {
        if (isLocalProfileManagement() || AuthRepository.state.value !is AuthState.Authenticated) {
            return verifyPinLocally(profileIndex, pin)
        }

        return runCatching {
            val params = buildJsonObject {
                put("p_profile_id", profileIndex)
                put("p_pin", pin)
            }
            val result = SupabaseProvider.client.postgrest.rpc("verify_profile_pin", params)
            result.decodeSingle<PinVerifyResult>().also { verifyResult ->
                if (verifyResult.unlocked) {
                    pullProfiles()
                    rememberVerifiedPin(profileIndex = profileIndex, pin = pin)
                }
            }
        }.getOrElse { e ->
            log.e(e) { "Failed to verify pin" }
            verifyPinLocally(profileIndex, pin)
        }
    }

    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String? = null): PinVerifyResult {
        if (isLocalProfileManagement()) {
            val existing = _state.value.profiles.find { it.profileIndex == profileIndex }
                ?: return PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_failed))
            if (existing.pinEnabled) {
                val verify = verifyPinLocally(profileIndex, currentPin.orEmpty())
                if (!verify.unlocked) return verify
            }
            rememberVerifiedPin(profileIndex = profileIndex, pin = pin)
            setProfilePinEnabledLocally(profileIndex, enabled = true)
            return PinVerifyResult(unlocked = true)
        }
        if (AuthRepository.state.value !is AuthState.Authenticated) {
            return PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_requires_internet))
        }

        return runCatching {
            val params = buildJsonObject {
                put("p_profile_id", profileIndex)
                put("p_pin", pin)
                currentPin?.let { put("p_current_pin", it) }
            }
            SupabaseProvider.client.postgrest.rpc("set_profile_pin", params)
            pullProfiles()
            rememberVerifiedPin(profileIndex = profileIndex, pin = pin)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            log.e(e) { "Failed to set pin" }
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_set_failed))
        }
    }

    suspend fun clearPin(profileIndex: Int, currentPin: String? = null): PinVerifyResult {
        if (isLocalProfileManagement()) {
            val existing = _state.value.profiles.find { it.profileIndex == profileIndex }
            if (existing?.pinEnabled == true) {
                val verify = verifyPinLocally(profileIndex, currentPin.orEmpty())
                if (!verify.unlocked) return verify
            }
            ProfilePinCacheStorage.removePayload(profileIndex)
            setProfilePinEnabledLocally(profileIndex, enabled = false)
            return PinVerifyResult(unlocked = true)
        }
        if (AuthRepository.state.value !is AuthState.Authenticated) {
            return PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_clear_requires_internet))
        }

        return runCatching {
            val params = buildJsonObject {
                put("p_profile_id", profileIndex)
                currentPin?.let { put("p_current_pin", it) }
            }
            SupabaseProvider.client.postgrest.rpc("clear_profile_pin", params)
            pullProfiles()
            ProfilePinCacheStorage.removePayload(profileIndex)
            PinVerifyResult(unlocked = true)
        }.onFailure { e ->
            log.e(e) { "Failed to clear pin" }
        }.getOrElse {
            PinVerifyResult(unlocked = false, message = getString(Res.string.profile_pin_clear_failed))
        }
    }

    suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) {
        runCatching {
            val params = buildJsonObject {
                put("p_account_password", accountPassword)
                put("p_profile_id", profileIndex)
            }
            SupabaseProvider.client.postgrest.rpc("clear_profile_pin_with_account_password", params)
            pullProfiles()
            ProfilePinCacheStorage.removePayload(profileIndex)
        }.onFailure { e ->
            log.e(e) { "Failed to clear pin with password" }
        }
    }

    suspend fun pullProfileLocks(): List<ProfileLockState> {
        return runCatching {
            val result = SupabaseProvider.client.postgrest.rpc("sync_pull_profile_locks")
            result.decodeList<ProfileLockState>()
        }.getOrElse { e ->
            log.e(e) { "Failed to pull profile locks" }
            emptyList()
        }
    }

    private fun setProfilePinEnabledLocally(profileIndex: Int, enabled: Boolean) {
        val updatedProfiles = _state.value.profiles.map { profile ->
            if (profile.profileIndex == profileIndex) {
                profile.copy(pinEnabled = enabled)
            } else {
                profile
            }
        }
        _state.value = _state.value.copy(
            profiles = updatedProfiles,
            activeProfile = updatedProfiles.find { it.profileIndex == activeProfileIndex } ?: updatedProfiles.firstOrNull(),
        )
        persist()
    }

    private fun applyPayloadsLocally(payloads: List<ProfilePushPayload>) {
        val uid = (AuthRepository.state.value as? AuthState.Authenticated)?.userId ?: "local"
        val existingByIndex = _state.value.profiles.associateBy { it.profileIndex }
        val profiles = payloads.map { p ->
            val prev = existingByIndex[p.profileIndex]
            val safeParentalEnabled = p.profileIndex > 1 && p.parentalControlEnabled
            val safeParentalMaxAge = if (safeParentalEnabled) p.parentalMaxAge.coerceIn(0, 16) else 18
            NuvioProfile(
                id = prev?.id?.ifBlank { "local_profile_${p.profileIndex}" } ?: "local_profile_${p.profileIndex}",
                userId = uid,
                profileIndex = p.profileIndex,
                name = p.name,
                avatarColorHex = p.avatarColorHex,
                avatarId = p.avatarId,
                avatarUrl = p.avatarUrl,
                profileBackgroundId = p.profileBackgroundId,
                profileBackgroundUrl = p.profileBackgroundUrl,
                usesPrimaryAddons = p.usesPrimaryAddons,
                usesPrimaryPlugins = p.usesPrimaryPlugins,
                pinEnabled = prev?.pinEnabled == true,
                pinLockedUntil = prev?.pinLockedUntil,
                parentalControlEnabled = safeParentalEnabled,
                parentalMaxAge = safeParentalMaxAge,
                createdAt = prev?.createdAt.orEmpty(),
                updatedAt = prev?.updatedAt.orEmpty(),
            )
        }.sortedBy { it.profileIndex }
        val previousActive = _state.value.activeProfile
        val updatedActive = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull()
        _state.value = _state.value.copy(
            profiles = profiles,
            isLoaded = true,
            activeProfile = updatedActive,
        )
        if (updatedActive != null) {
            activeProfileIndex = updatedActive.profileIndex
        }
        syncPinCache(profiles)
        persist()
        val parentalChanged = previousActive?.profileIndex == updatedActive?.profileIndex && (
            previousActive?.parentalControlEnabled != updatedActive?.parentalControlEnabled ||
                previousActive?.parentalMaxAge != updatedActive?.parentalMaxAge
            )
        if (parentalChanged) {
            com.nuvio.app.bestcine.tv.BestCineTvRepository.onProfileChanged()
            HomeRepository.clear()
            HomeRepository.refresh(AddonRepository.uiState.value.addons, force = true)
            SearchRepository.reset()
        }
    }

    private fun decodeStoredPayload(): StoredProfilePayload? {
        val payload = ProfileStorage.loadPayload().orEmpty().trim()
        if (payload.isEmpty()) return null

        return runCatching {
            json.decodeFromString<StoredProfilePayload>(payload)
        }.getOrNull()
    }

    private fun applyStoredPayload(stored: StoredProfilePayload) {
        val profiles = stored.profiles.sortedBy { it.profileIndex }
        activeProfileIndex = stored.activeProfileIndex
        _state.value = ProfileState(
            profiles = profiles,
            activeProfile = profiles.find { it.profileIndex == activeProfileIndex } ?: profiles.firstOrNull(),
            isLoaded = profiles.isNotEmpty(),
            hasEverSelectedProfile = stored.hasEverSelectedProfile,
            rememberLastProfileEnabled = stored.rememberLastProfileEnabled,
        )
        _state.value.activeProfile?.let { activeProfileIndex = it.profileIndex }
        syncPinCache(profiles)
    }

    private fun rememberVerifiedPin(profileIndex: Int, pin: String) {
        val profile = _state.value.profiles.find { it.profileIndex == profileIndex }
        val salt = generateProfilePinSalt()
        val payload = CachedProfilePinPayload(
            salt = salt,
            digest = hashProfilePin(profileIndex = profileIndex, salt = salt, pin = pin),
            profileUpdatedAt = profile?.updatedAt.orEmpty(),
        )
        ProfilePinCacheStorage.savePayload(profileIndex, json.encodeToString(payload))
    }

    private fun verifyPinLocally(profileIndex: Int, pin: String): PinVerifyResult {
        val profile = _state.value.profiles.find { it.profileIndex == profileIndex }
        if (profile?.pinEnabled != true) {
            return PinVerifyResult(unlocked = true)
        }

        val payload = ProfilePinCacheStorage.loadPayload(profileIndex).orEmpty().trim()
        if (payload.isEmpty()) {
            return PinVerifyResult(
                unlocked = false,
                message = localizedString(Res.string.profile_pin_offline_verification_requires_online),
            )
        }

        val cached = runCatching {
            json.decodeFromString<CachedProfilePinPayload>(payload)
        }.getOrNull() ?: return PinVerifyResult(
            unlocked = false,
            message = localizedString(Res.string.profile_pin_offline_verification_requires_online),
        )

        if (
            cached.profileUpdatedAt.isNotBlank() &&
            profile.updatedAt.isNotBlank() &&
            cached.profileUpdatedAt != profile.updatedAt
        ) {
            ProfilePinCacheStorage.removePayload(profileIndex)
            return PinVerifyResult(
                unlocked = false,
                message = localizedString(Res.string.profile_pin_changed_requires_refresh),
            )
        }

        val digest = hashProfilePin(profileIndex = profileIndex, salt = cached.salt, pin = pin)
        return if (digest == cached.digest) {
            PinVerifyResult(unlocked = true)
        } else {
            PinVerifyResult(unlocked = false, message = localizedString(Res.string.pin_incorrect))
        }
    }

    fun clearUncachedRemotePinLocks() {
        val current = _state.value
        if (current.profiles.isEmpty()) return
        var changed = false
        val updatedProfiles = current.profiles.map { profile ->
            if (!profile.pinEnabled) {
                profile
            } else {
                val hasLocalPinCache = ProfilePinCacheStorage.loadPayload(profile.profileIndex)
                    .orEmpty()
                    .isNotBlank()
                if (hasLocalPinCache) {
                    profile
                } else {
                    changed = true
                    profile.copy(pinEnabled = false, pinLockedUntil = null)
                }
            }
        }
        if (!changed) return
        val updatedActive = updatedProfiles.find { it.profileIndex == current.activeProfile?.profileIndex }
            ?: updatedProfiles.firstOrNull()
        _state.value = current.copy(
            profiles = updatedProfiles,
            activeProfile = updatedActive,
        )
        persist()
    }

    private fun syncPinCache(profiles: List<NuvioProfile>) {
        val profilesByIndex = profiles.associateBy { it.profileIndex }
        for (profileIndex in 1..MAX_PROFILES) {
            val profile = profilesByIndex[profileIndex]
            if (profile == null || !profile.pinEnabled) {
                ProfilePinCacheStorage.removePayload(profileIndex)
                continue
            }

            val raw = ProfilePinCacheStorage.loadPayload(profileIndex).orEmpty().trim()
            if (raw.isEmpty()) continue

            val cached = runCatching {
                json.decodeFromString<CachedProfilePinPayload>(raw)
            }.getOrNull() ?: run {
                ProfilePinCacheStorage.removePayload(profileIndex)
                continue
            }

            if (
                cached.profileUpdatedAt.isNotBlank() &&
                profile.updatedAt.isNotBlank() &&
                cached.profileUpdatedAt != profile.updatedAt
            ) {
                ProfilePinCacheStorage.removePayload(profileIndex)
            }
        }
    }

    private fun persist() {
        val uid = (AuthRepository.state.value as? AuthState.Authenticated)?.userId
            ?: loadedCacheForUserId
            ?: "local"
        val state = _state.value
        ProfileStorage.savePayload(
            json.encodeToString(
                StoredProfilePayload(
                    userId = uid,
                    activeProfileIndex = activeProfileIndex,
                    hasEverSelectedProfile = state.hasEverSelectedProfile,
                    rememberLastProfileEnabled = state.rememberLastProfileEnabled,
                    profiles = state.profiles,
                ),
            ),
        )
    }
}

@kotlinx.serialization.Serializable
data class ProfileLockState(
    @kotlinx.serialization.SerialName("profile_index") val profileIndex: Int,
    @kotlinx.serialization.SerialName("pin_enabled") val pinEnabled: Boolean = false,
    @kotlinx.serialization.SerialName("pin_locked_until") val pinLockedUntil: String? = null,
)
