package com.nuvio.app.bestcine.catalog

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import com.nuvio.app.features.addons.httpPostJsonWithHeaders
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.profiles.ProfileRepository
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BestCineSmartCatalogsConfigDto(
    val defaultHomeCatalogs: Boolean = true,
    val lancamentos: Boolean = true,
    val momento: Boolean = true,
    val sazonal: Boolean = true,
    val tempoAtivo: Boolean = false,
    val tempoRapidos: Boolean = true,
    val tempoMini: Boolean = true,
    val tempoEpicos: Boolean = true,
    val streamingAtivo: Boolean = false,
    val streamingMovies: Boolean = true,
    val streamingSeries: Boolean = true,
    val streamingPlatforms: List<String> = BestCineStreamingCatalogs.defaultStarterProviderIds,
    val tvRowLimit: Int? = null,
    val updatedAt: Long = 0L,
)

/**
 * Payload de envio do BestCine (PC/Mobile): omite propositalmente `tvRowLimit`
 * para que o servidor preserve sempre o limite de fileiras configurado na Smart TV
 * ou no painel /sync.
 */
@Serializable
data class BestCineSmartCatalogsPushConfigDto(
    val defaultHomeCatalogs: Boolean = true,
    val lancamentos: Boolean = true,
    val momento: Boolean = true,
    val sazonal: Boolean = true,
    val tempoAtivo: Boolean = false,
    val tempoRapidos: Boolean = true,
    val tempoMini: Boolean = true,
    val tempoEpicos: Boolean = true,
    val streamingAtivo: Boolean = false,
    val streamingMovies: Boolean = true,
    val streamingSeries: Boolean = true,
    val streamingPlatforms: List<String> = BestCineStreamingCatalogs.defaultStarterProviderIds,
    val updatedAt: Long = 0L,
)

@Serializable
private data class BestCineSmartCatalogsPushRequestDto(
    @SerialName("profile_id") val profileId: Int = 1,
    val config: BestCineSmartCatalogsPushConfigDto,
)

@Serializable
private data class BestCineSmartCatalogsResponseDto(
    val ok: Boolean = false,
    @SerialName("profile_id") val profileId: Int = 1,
    @SerialName("has_saved") val hasSaved: Boolean = false,
    val config: BestCineSmartCatalogsConfigDto? = null,
    @SerialName("updated_at") val updatedAt: Long = 0L,
    @SerialName("ignored_stale") val ignoredStale: Boolean = false,
)

/**
 * Sincronização bidirecional dos Catálogos Inteligentes (Brasil) por perfil
 * entre BestCine (Windows/macOS/Linux/Android/iOS), BestCine-TV e o painel web `/sync`.
 */
object BestCineSmartCatalogsSync {
    private val log = Logger.withTag("BestCineSmartCatalogsSync")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val pullMutex = Mutex()
    private const val PULL_COOLDOWN_MS = 15_000L
    private const val PUSH_DEBOUNCE_MS = 500L

    @Volatile
    private var isApplyingRemote: Boolean = false

    @Volatile
    private var lastPullKey: String? = null

    @Volatile
    private var lastPullAtMs: Long = 0L

    private var pushJob: Job? = null

    fun onProfileChanged() {
        pushJob?.cancel()
        pushJob = null
        lastPullKey = null
        lastPullAtMs = 0L
    }

    fun schedulePush(profileId: Int = ProfileRepository.activeProfileId.coerceIn(1, 6)) {
        if (isApplyingRemote) return
        BestCineAccountRepository.ensureLoaded()
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (token.isBlank()) return
        val safeProfileId = profileId.coerceIn(1, 6)

        pushJob?.cancel()
        pushJob = scope.launch {
            delay(PUSH_DEBOUNCE_MS)
            if (isApplyingRemote) return@launch
            if (ProfileRepository.activeProfileId.coerceIn(1, 6) != safeProfileId) return@launch
            pushNow(safeProfileId)
        }
    }

    suspend fun pullFromServer(
        profileId: Int = ProfileRepository.activeProfileId.coerceIn(1, 6),
        force: Boolean = false,
    ) {
        BestCineAccountRepository.ensureLoaded()
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (token.isBlank()) return

        val safeProfileId = profileId.coerceIn(1, 6)
        val pullKey = "$token:$safeProfileId"
        val nowMs = bestCineCurrentTimeMillis()
        if (!force && lastPullKey == pullKey && (nowMs - lastPullAtMs) < PULL_COOLDOWN_MS) {
            return
        }

        pullMutex.withLock {
            val activeNow = ProfileRepository.activeProfileId.coerceIn(1, 6)
            if (activeNow != safeProfileId) return@withLock

            val url = "${session.normalizedBaseUrl}/api/app/sync/catalogos?profile_id=$safeProfileId"
            val parsed = try {
                withContext(Dispatchers.Default) {
                    val raw = httpGetTextWithHeaders(
                        url = url,
                        headers = mapOf(
                            "Authorization" to "Bearer $token",
                            "Accept" to "application/json",
                            "Cache-Control" to "no-store, no-cache",
                        ),
                    )
                    json.decodeFromString<BestCineSmartCatalogsResponseDto>(raw)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                log.w(e) { "Falha silenciosa ao buscar Catálogos Inteligentes da nuvem (profile=$safeProfileId)" }
                return@withLock
            }

            if (!parsed.ok) return@withLock
            if (ProfileRepository.activeProfileId.coerceIn(1, 6) != safeProfileId) return@withLock

            lastPullKey = pullKey
            lastPullAtMs = bestCineCurrentTimeMillis()

            val remoteCfg = parsed.config
            val remoteTs = maxOf(parsed.updatedAt, remoteCfg?.updatedAt ?: 0L)
            val localTs = HomeCatalogSettingsRepository.smartCatalogsUpdatedAtMs()

            when {
                parsed.hasSaved && remoteCfg != null && (remoteTs > localTs || localTs <= 0L) -> {
                    isApplyingRemote = true
                    try {
                        val changed = HomeCatalogSettingsRepository.applyRemoteSmartCatalogsConfig(
                            remote = remoteCfg,
                            remoteUpdatedAtMs = remoteTs,
                        )
                        log.i {
                            "Catálogos Inteligentes aplicados da nuvem profile=$safeProfileId changed=$changed ts=$remoteTs"
                        }
                    } finally {
                        isApplyingRemote = false
                    }
                }

                !parsed.hasSaved && (localTs > 0L || HomeCatalogSettingsRepository.hasNonDefaultSmartCatalogsConfig()) -> {
                    pushNow(safeProfileId)
                }

                parsed.hasSaved && localTs > remoteTs -> {
                    pushNow(safeProfileId)
                }
            }
        }
    }

    suspend fun pushNow(profileId: Int = ProfileRepository.activeProfileId.coerceIn(1, 6)) {
        if (isApplyingRemote) return
        BestCineAccountRepository.ensureLoaded()
        val session = BestCineAccountRepository.state.value.session ?: return
        val token = session.user.tokenInstalacao.trim()
        if (token.isBlank()) return

        val safeProfileId = profileId.coerceIn(1, 6)
        if (ProfileRepository.activeProfileId.coerceIn(1, 6) != safeProfileId) return

        val payload = HomeCatalogSettingsRepository.exportSmartCatalogsForSync()
        val body = json.encodeToString(
            BestCineSmartCatalogsPushRequestDto(
                profileId = safeProfileId,
                config = payload,
            ),
        )
        val url = "${session.normalizedBaseUrl}/api/app/sync/catalogos"
        try {
            val raw = withContext(Dispatchers.Default) {
                httpPostJsonWithHeaders(
                    url = url,
                    body = body,
                    headers = mapOf(
                        "Authorization" to "Bearer $token",
                        "Accept" to "application/json",
                        "Cache-Control" to "no-store",
                    ),
                )
            }
            val resp = runCatching { json.decodeFromString<BestCineSmartCatalogsResponseDto>(raw) }.getOrNull()
            if (resp != null && resp.ok && ProfileRepository.activeProfileId.coerceIn(1, 6) == safeProfileId) {
                val remoteCfg = resp.config
                val remoteTs = maxOf(resp.updatedAt, remoteCfg?.updatedAt ?: 0L)
                if (resp.ignoredStale && remoteCfg != null && remoteTs > 0L) {
                    isApplyingRemote = true
                    try {
                        HomeCatalogSettingsRepository.applyRemoteSmartCatalogsConfig(
                            remote = remoteCfg,
                            remoteUpdatedAtMs = remoteTs,
                        )
                    } finally {
                        isApplyingRemote = false
                    }
                } else if (remoteTs > 0L) {
                    HomeCatalogSettingsRepository.recordSyncedSmartCatalogsTimestamp(remoteTs)
                }
                lastPullKey = "$token:$safeProfileId"
                lastPullAtMs = bestCineCurrentTimeMillis()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            log.w(e) { "Falha silenciosa ao enviar Catálogos Inteligentes para a nuvem (profile=$safeProfileId)" }
        }
    }
}
