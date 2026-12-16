package com.nuvio.app.core.network

import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineBranding
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.build.AppVersionConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.annotations.SupabaseInternal
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.functions.Functions
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.websocket.KtorRealtimeWebsocketFactory
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.supabaseJson
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.http.HttpHeaders
import io.ktor.serialization.kotlinx.KotlinxWebsocketSerializationConverter
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.time.Duration.Companion.seconds

object SupabaseProvider {
    private val clientLock = SynchronizedObject()
    private var cachedClient: SupabaseClient? = null
    private var cachedKeySignature: String = ""
    private val rateLimitCoordinator = BackendRateLimitCoordinator()

    internal fun currentSyncBaseUrl(): String {
        BestCineAccountRepository.ensureLoaded()
        val sessionBase = BestCineAccountRepository.state.value.session?.normalizedBaseUrl
            ?.takeIf { it.isNotBlank() }
        val defaultBase = BestCineBranding.PRODUCTION_BASE_URL.trim().trimEnd('/')
        return (sessionBase ?: defaultBase).trimEnd('/')
    }

    internal fun currentSyncToken(): String {
        BestCineAccountRepository.ensureLoaded()
        return BestCineAccountRepository.state.value.session?.user?.tokenInstalacao
            ?.trim()
            .orEmpty()
    }

    internal fun isNativeSyncConfigured(): Boolean =
        currentSyncBaseUrl().isNotBlank() && currentSyncToken().startsWith("bc_")

    @OptIn(SupabaseInternal::class)
    val client: SupabaseClient
        get() = synchronized(clientLock) {
            val baseUrl = currentSyncBaseUrl()
            val token = currentSyncToken()
            val sig = "$baseUrl|$token"
            val existing = cachedClient
            if (existing != null && cachedKeySignature == sig) {
                existing
            } else {
                createClient(baseUrl = baseUrl, token = token).also {
                    cachedClient = it
                    cachedKeySignature = sig
                }
            }
        }

    fun invalidateClient() {
        synchronized(clientLock) {
            cachedClient = null
            cachedKeySignature = ""
            rateLimitCoordinator.clear()
        }
    }

    @OptIn(SupabaseInternal::class)
    private fun createClient(baseUrl: String, token: String): SupabaseClient {
        val safeBase = baseUrl.ifBlank { "https://localhost" }.trimEnd('/')
        val safeToken = token.ifBlank { "bestcine-unauthenticated" }
        val userAgent = "BestCine/${AppVersionConfig.VERSION_NAME.ifBlank { "dev" }}"
        lateinit var client: SupabaseClient
        client = createSupabaseClient(
            supabaseUrl = safeBase,
            supabaseKey = safeToken,
        ) {
            httpConfig {
                install(HttpTimeout) {
                    requestTimeoutMillis = 20_000
                    connectTimeoutMillis = 10_000
                    socketTimeoutMillis = 20_000
                }
                install(BackendRateLimitPlugin) {
                    coordinator = rateLimitCoordinator
                }
                install(HttpRequestRetry) {
                    retryIf(maxRetries = 1) { request, response ->
                        val safeToRetry = isSafeBackendRetryRequest(
                            method = request.method.value,
                            encodedPath = request.url.encodedPath,
                        )
                        safeToRetry && isRetryableBackendResponse(response.status.value)
                    }
                    delayMillis(respectRetryAfterHeader = false) { retryCount ->
                        val retryResponse = response
                        if (retryResponse != null && isRetryableBackendResponse(retryResponse.status.value)) {
                            backendRetryDelayMillis(
                                retryCount = retryCount,
                                retryAfterHeader = retryResponse.headers[HttpHeaders.RetryAfter],
                            )
                        } else {
                            200L
                        }
                    }
                }
                defaultRequest {
                    headers.append(HttpHeaders.UserAgent, userAgent)
                    val liveToken = currentSyncToken().ifBlank { safeToken }
                    headers.remove(HttpHeaders.Authorization)
                    headers.append(HttpHeaders.Authorization, "Bearer $liveToken")
                    headers.remove("apikey")
                    headers.append("apikey", liveToken)
                }
                install(WebSockets) {
                    contentConverter = KotlinxWebsocketSerializationConverter(supabaseJson)
                }
            }
            install(Auth) {
                sessionManager = BestCineNoOpSessionManager
                autoLoadFromStorage = true
                autoSaveToStorage = false
                alwaysAutoRefresh = false
            }
            install(Postgrest) {
                customUrl = "$safeBase/api/app/sync/rest/v1"
            }
            install(Functions)
            install(Storage)
            install(Realtime) {
                customUrl = SupabaseEndpointConfig.realtimeUrl(safeBase)
                reconnectDelay = 30.seconds
                websocketFactory = RealtimeSocketFactory { url ->
                    KtorRealtimeWebsocketFactory(client.httpClient.httpClient).create(url)
                }
            }
        }
        return client
    }

    suspend fun reset() {
        val previous = synchronized(clientLock) {
            cachedClient.also {
                cachedClient = null
                cachedKeySignature = ""
                rateLimitCoordinator.clear()
            }
        }
        previous?.close()
    }
}

internal object BestCineNoOpSessionManager : SessionManager {
    override suspend fun saveSession(session: UserSession) = Unit
    override suspend fun loadSession(): UserSession? = null
    override suspend fun deleteSession() = Unit
}

internal object PersistentAuthSessionManager : SessionManager {
    private val json = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override suspend fun saveSession(session: UserSession) {
        runCatching {
            AuthStorage.saveSupabaseSessionJson(json.encodeToString(UserSession.serializer(), session))
        }
    }

    override suspend fun loadSession(): UserSession? =
        runCatching {
            val raw = AuthStorage.loadSupabaseSessionJson()?.takeIf(String::isNotBlank) ?: return null
            json.decodeFromString(UserSession.serializer(), raw)
        }.getOrNull()

    override suspend fun deleteSession() {
        runCatching {
            AuthStorage.clearSupabaseSessionJson()
        }
    }

    fun peekStoredSession(): UserSession? =
        runCatching {
            val raw = AuthStorage.loadSupabaseSessionJson()?.takeIf(String::isNotBlank) ?: return null
            json.decodeFromString(UserSession.serializer(), raw)
        }.getOrNull()
}
