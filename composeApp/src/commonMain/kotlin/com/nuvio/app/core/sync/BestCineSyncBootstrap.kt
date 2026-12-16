package com.nuvio.app.core.sync

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.collection.CollectionSyncService
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.library.sync.SupabaseLibrarySyncAdapter
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.features.watching.sync.SupabaseProgressSyncAdapter
import com.nuvio.app.features.watching.sync.SupabaseWatchedSyncAdapter
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val KEY_ANY_OWNER_MIGRATED = "bc_sync_has_any_owner_v1"
private const val BOOTSTRAP_BATCH_SIZE = 150

/**
 * Migração única e segura ao ativar o Sync Nativo da Conta BestCine:
 * 1. Zera cursores delta legados de servidores externos (evitando conflito de event_id).
 * 2. Quando o aparelho possui dados locais pré-existentes do mesmo usuário, mescla/sobe
 *    Continuar assistindo, Assistidos, Biblioteca e Perfis para o MySQL BestCine ANTES do
 *    primeiro pull, garantindo que ninguém perca histórico ou biblioteca ao atualizar o app.
 */
internal object BestCineSyncBootstrap {
    private val log = Logger.withTag("BestCineSyncBootstrap")
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun ownerKey(ownerId: String): String = "bc_sync_owner_v1_$ownerId"
    private fun profileKey(ownerId: String, profileId: Int): String = "bc_sync_migrated_v1_${ownerId}_p$profileId"

    suspend fun ensureBootstrapped(profileId: Int): Boolean {
        val auth = AuthRepository.state.value as? AuthState.Authenticated ?: return false
        if (auth.isAnonymous || !SupabaseProvider.isNativeSyncConfigured()) return false
        val ownerId = auth.userId
        val pKey = profileKey(ownerId, profileId)
        if (AuthStorage.loadFlag(pKey)) return true

        return mutex.withLock {
            if (AuthStorage.loadFlag(pKey)) return@withLock true

            val hadAnyOwner = AuthStorage.loadFlag(KEY_ANY_OWNER_MIGRATED)
            val sameOwnerAsDevice = AuthStorage.loadFlag(ownerKey(ownerId))
            val shouldSeedLocalData = !hadAnyOwner || sameOwnerAsDevice

            try {
                // Verifica se o servidor BestCine Sync está acessível antes de marcar qualquer migração
                SupabaseProvider.client.postgrest.rpc("get_sync_owner")

                // Sempre zera cursores delta antigos ao migrar para a sequência de event_id do BestCine
                WatchProgressRepository.resetDeltaCursorForAccountMigration(profileId)
                WatchedRepository.resetDeltaCursorForAccountMigration(profileId)
                LibraryRepository.resetDeltaCursorForAccountMigration(profileId)

                if (shouldSeedLocalData) {
                    seedLocalDataToBestCineServer(profileId)
                }

                AuthStorage.saveFlag(KEY_ANY_OWNER_MIGRATED, true)
                AuthStorage.saveFlag(ownerKey(ownerId), true)
                AuthStorage.saveFlag(pKey, true)
                log.i { "Bootstrap Sync Nativo BestCine concluído owner=$ownerId profile=$profileId seeded=$shouldSeedLocalData" }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                log.w(e) { "Bootstrap Sync Nativo BestCine adiado (tentará novamente na próxima sincronização)" }
                false
            }
        }
    }

    private suspend fun seedLocalDataToBestCineServer(profileId: Int) {
        // 1. Progresso (Continuar assistindo) — servidor mantém GREATEST(last_watched)
        val localProgress = WatchProgressRepository.exportLocalEntriesForBootstrap(profileId)
        if (localProgress.isNotEmpty()) {
            localProgress.chunked(BOOTSTRAP_BATCH_SIZE).forEach { chunk ->
                SupabaseProgressSyncAdapter.push(profileId = profileId, entries = chunk)
            }
        }

        // 2. Assistidos — servidor faz união mantendo GREATEST(watched_at)
        val localWatched = WatchedRepository.exportLocalNuvioItemsForBootstrap(profileId)
        if (localWatched.isNotEmpty()) {
            localWatched.chunked(BOOTSTRAP_BATCH_SIZE).forEach { chunk ->
                SupabaseWatchedSyncAdapter.push(profileId = profileId, items = chunk)
            }
        }

        // 3. Biblioteca — servidor faz união mantendo GREATEST(added_at)
        val localLibrary = LibraryRepository.exportLocalItemsForBootstrap(profileId)
        if (localLibrary.isNotEmpty()) {
            localLibrary.chunked(BOOTSTRAP_BATCH_SIZE).forEach { chunk ->
                SupabaseLibrarySyncAdapter.pushItems(profileId = profileId, items = chunk)
            }
        }

        // 4. Coleções — sobe apenas se houver coleções locais e a nuvem ainda estiver vazia
        runCatching {
            val localColsJson = CollectionRepository.exportToJson()
            if (localColsJson.isNotBlank() && localColsJson != "[]") {
                val remoteCheck = SupabaseProvider.client.postgrest.rpc(
                    "sync_pull_collections",
                    buildJsonObject { put("p_profile_id", profileId) },
                ).data
                if (remoteCheck.trim() == "[]") {
                    CollectionSyncService.pushToServer(profileId)
                }
            }
        }

        // 5. Perfis extras locais — preserva se o usuário já havia criado perfis locais
        runCatching {
            val localProfiles = ProfileRepository.state.value.profiles
            if (localProfiles.size > 1) {
                ProfileRepository.pushProfilesNow()
            }
        }

        // 6. Addons externos permitidos (catálogos/legendas/Torrentio) — AddonRepository já bloqueia /bc_
        runCatching {
            AddonRepository.ensureExternalAddonsSeededIfRemoteEmpty(profileId)
        }
    }
}
