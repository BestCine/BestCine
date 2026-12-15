package com.nuvio.app.features.party

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.createApiHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.concurrent.Volatile

internal class PartyChannel(
    private val partyId: String,
    private val memberId: String,
    private val events: List<String> = PARTY_EVENTS,
) {
    private val log = Logger.withTag("PartyChannel")
    private val sendMutex = Mutex()
    private val allowedEvents = events.toSet() + "presence_sync"

    @Volatile
    private var closed = false

    @Volatile
    private var connected = false

    @Volatile
    private var activeSession: DefaultClientWebSocketSession? = null

    private var client: HttpClient? = null
    private var loopJob: Job? = null

    val isConnected: Boolean
        get() = connected && activeSession != null

    suspend fun open(
        scope: CoroutineScope,
        onMessage: (String, JsonObject) -> Unit,
        onConnected: (Boolean) -> Unit,
    ) {
        closed = false
        val wsClient = createApiHttpClient().config {
            install(WebSockets) {
                pingIntervalMillis = WS_PING_INTERVAL_MS
            }
            install(HttpTimeout) {
                connectTimeoutMillis = 15_000L
                requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            }
        }
        client = wsClient
        loopJob = scope.launch {
            var backoffMs = INITIAL_RECONNECT_MS
            while (isActive && !closed) {
                val session = PartyApi.activeSession()
                if (session == null) {
                    if (connected) {
                        connected = false
                        onConnected(false)
                    }
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2L).coerceAtMost(MAX_RECONNECT_MS)
                    continue
                }
                val token = session.user.tokenInstalacao.trim()
                val wsUrl = PartyApi.buildWebSocketUrl(
                    baseUrl = session.normalizedBaseUrl,
                    token = token,
                    partyId = partyId,
                    memberId = memberId,
                )
                try {
                    wsClient.webSocket(
                        urlString = wsUrl,
                        request = {
                            header("Authorization", "Bearer $token")
                        },
                    ) {
                        activeSession = this
                        connected = true
                        backoffMs = INITIAL_RECONNECT_MS
                        onConnected(true)
                        for (frame in incoming) {
                            if (frame is Frame.Text) {
                                handleIncomingFrame(frame.readText(), onMessage)
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (!closed) {
                        log.w(error) { "Watch party websocket disconnected; retrying in ${backoffMs}ms" }
                    }
                } finally {
                    activeSession = null
                    if (connected) {
                        connected = false
                        if (!closed) onConnected(false)
                    }
                }
                if (!closed && isActive) {
                    delay(backoffMs)
                    backoffMs = (backoffMs * 2L).coerceAtMost(MAX_RECONNECT_MS)
                }
            }
        }
    }

    suspend fun send(event: String, payload: JsonObject) {
        val current = activeSession ?: return
        if (!connected || closed) return
        val envelope = buildJsonObject {
            put("event", event)
            put("payload", payload)
        }.toString()
        sendMutex.withLock {
            runCatching { current.send(Frame.Text(envelope)) }
        }
    }

    suspend fun track(payload: JsonObject) {
        send("status", payload)
    }

    suspend fun close() {
        closed = true
        connected = false
        val session = activeSession
        activeSession = null
        runCatching { session?.close(CloseReason(CloseReason.Codes.NORMAL, "leave")) }
        loopJob?.cancel()
        loopJob = null
        val currentClient = client
        client = null
        runCatching { currentClient?.close() }
    }

    private fun handleIncomingFrame(raw: String, onMessage: (String, JsonObject) -> Unit) {
        val parsed = runCatching { PartyApi.json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        val event = (parsed["event"] as? JsonPrimitive)?.contentOrNull ?: return
        if (event == "pong") return
        if (event !in allowedEvents) return
        val payload = parsed["payload"] as? JsonObject ?: buildJsonObject {}
        onMessage(event, payload)
    }

    companion object {
        private const val WS_PING_INTERVAL_MS = 20_000L
        private const val INITIAL_RECONNECT_MS = 1_000L
        private const val MAX_RECONNECT_MS = 15_000L

        val PARTY_EVENTS = listOf(
            "state",
            "state_request",
            "status",
            "control",
            "member_joined",
            "member_left",
            "ended",
            "media",
            "chat",
            "presence_sync",
        )
        val COMPANION_EVENTS = listOf("chat", "media", "member_left", "ended")
    }
}
