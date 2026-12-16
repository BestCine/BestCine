package com.nuvio.app.features.party

import com.nuvio.app.bestcine.BestCineAccountRepository
import com.nuvio.app.bestcine.BestCineHmacSigner
import com.nuvio.app.bestcine.BestCineSession
import com.nuvio.app.features.addons.httpRequestRaw
import io.ktor.http.encodeURLQueryComponent
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

internal data class PartyIdentity(
    val deviceId: String,
    val displayName: String,
    val avatarUrl: String?,
    val avatarColor: String?,
    val profileIndex: Int?,
    val profileName: String? = null,
    val parentalRestricted: Boolean = false,
)

internal object PartyApi {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    suspend fun status(): PartyServerStatus {
        val session = activeSession() ?: return PartyServerStatus(ok = false, enabled = false, error = "sign_in_required")
        return getJson(
            session = session,
            path = "/api/watch-party/status",
            deserializer = PartyServerStatus.serializer(),
            fallbackError = { PartyServerStatus(ok = false, enabled = false, error = it) },
        )
    }

    suspend fun create(
        identity: PartyIdentity,
        media: PartyMedia,
        playback: PartyPlayback?,
        isPublic: Boolean = false,
    ): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/create", buildJsonObject {
            putIdentity(identity)
            put("media", json.encodeToJsonElement(media))
            put("playback", playback?.let { json.encodeToJsonElement(it) } ?: JsonNull)
            put("is_public", isPublic)
        })
    }

    suspend fun join(code: String, identity: PartyIdentity): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/join", buildJsonObject {
            put("code", code)
            putIdentity(identity)
        })
    }

    suspend fun linkProfile(deviceId: String, profileIndex: Int, memberId: String?): PartySnapshot =
        PartySnapshot(error = "unavailable")

    suspend fun preview(code: String): PartyPreview {
        val session = activeSession() ?: return PartyPreview(error = "sign_in_required")
        val encoded = code.encodeURLQueryComponent()
        return getJson(
            session = session,
            path = "/api/watch-party/preview?code=$encoded",
            deserializer = PartyPreview.serializer(),
            fallbackError = { PartyPreview(error = it) },
        )
    }

    suspend fun heartbeat(partyId: String, deviceId: String): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/heartbeat", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
        })
    }

    suspend fun update(partyId: String, deviceId: String, media: PartyMedia?, playback: PartyPlayback?): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/update", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
            media?.let { put("media", json.encodeToJsonElement(it)) }
            playback?.let { put("playback", json.encodeToJsonElement(it)) }
        })
    }

    suspend fun leave(partyId: String, deviceId: String): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(ok = true)
        return postSnapshot(session, "/api/watch-party/leave", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
        })
    }

    suspend fun end(partyId: String, deviceId: String): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/end", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
        })
    }

    suspend fun setHostOnly(partyId: String, deviceId: String, hostOnly: Boolean): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/host-only", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
            put("host_only", hostOnly)
        })
    }

    suspend fun setVisibility(partyId: String, deviceId: String, isPublic: Boolean): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/visibility", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
            put("is_public", isPublic)
        })
    }

    suspend fun listPublic(): PublicPartiesResponse {
        val session = activeSession() ?: return PublicPartiesResponse(ok = false, error = "sign_in_required")
        return getJson(
            session = session,
            path = "/api/watch-party/public",
            deserializer = PublicPartiesResponse.serializer(),
            fallbackError = { PublicPartiesResponse(ok = false, error = it) },
        )
    }

    suspend fun removeMember(partyId: String, deviceId: String, memberId: String): PartySnapshot {
        val session = activeSession() ?: return PartySnapshot(error = "sign_in_required")
        return postSnapshot(session, "/api/watch-party/remove-member", buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
            put("member_id", memberId)
        })
    }

    suspend fun sendMessage(partyId: String, deviceId: String, body: String, clientId: String): PartyChatSendResult {
        val session = activeSession() ?: return PartyChatSendResult(error = "sign_in_required")
        val payload = buildJsonObject {
            put("party_id", partyId)
            put("device_id", deviceId)
            put("body", body)
            put("client_id", clientId)
        }
        return postJson(
            session = session,
            path = "/api/watch-party/chat/send",
            body = payload,
            deserializer = PartyChatSendResult.serializer(),
            fallbackError = { PartyChatSendResult(error = it) },
        )
    }

    suspend fun listMessages(partyId: String, deviceId: String, after: Long?): PartyChatHistory {
        val session = activeSession() ?: return PartyChatHistory(error = "sign_in_required")
        val query = buildString {
            append("party_id=").append(partyId.encodeURLQueryComponent())
            append("&device_id=").append(deviceId.encodeURLQueryComponent())
            if (after != null && after > 0L) append("&after=").append(after)
        }
        return getJson(
            session = session,
            path = "/api/watch-party/chat/list?$query",
            deserializer = PartyChatHistory.serializer(),
            fallbackError = { PartyChatHistory(error = it) },
        )
    }

    suspend fun clock(): Long? {
        val session = activeSession() ?: return null
        val result = getJson(
            session = session,
            path = "/api/watch-party/clock",
            deserializer = PartyClockResponse.serializer(),
            fallbackError = { PartyClockResponse(ok = false, serverTimeMs = null) },
        )
        return result.serverTimeMs
    }

    internal fun activeSession(): BestCineSession? {
        BestCineAccountRepository.ensureLoaded()
        return BestCineAccountRepository.state.value.session
            ?.takeIf { it.user.tokenInstalacao.isNotBlank() && it.normalizedBaseUrl.isNotBlank() }
    }

    internal fun buildWebSocketUrl(
        baseUrl: String,
        token: String,
        partyId: String,
        memberId: String,
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        val wsBase = when {
            cleanBase.startsWith("https://", ignoreCase = true) -> "wss://" + cleanBase.substring(8)
            cleanBase.startsWith("http://", ignoreCase = true) -> "ws://" + cleanBase.substring(7)
            cleanBase.startsWith("wss://", ignoreCase = true) || cleanBase.startsWith("ws://", ignoreCase = true) -> cleanBase
            else -> "wss://$cleanBase"
        }
        val qToken = token.trim().encodeURLQueryComponent()
        val qParty = partyId.trim().encodeURLQueryComponent()
        val qMember = memberId.trim().encodeURLQueryComponent()
        return "$wsBase/ws/watch-party?token=$qToken&party_id=$qParty&member_id=$qMember"
    }

    private suspend fun postSnapshot(session: BestCineSession, path: String, body: JsonObject): PartySnapshot =
        postJson(
            session = session,
            path = path,
            body = body,
            deserializer = PartySnapshot.serializer(),
            fallbackError = { PartySnapshot(error = it) },
        )

    private suspend fun <T> getJson(
        session: BestCineSession,
        path: String,
        deserializer: DeserializationStrategy<T>,
        fallbackError: (String) -> T,
    ): T {
        val url = "${session.normalizedBaseUrl}$path"
        val headers = authHeaders(session, url, isPost = false)
        val response = httpRequestRaw(
            method = "GET",
            url = url,
            headers = headers,
            body = "",
        )
        return decodeResponse(response.status, response.body, deserializer, fallbackError)
    }

    private suspend fun <T> postJson(
        session: BestCineSession,
        path: String,
        body: JsonObject,
        deserializer: DeserializationStrategy<T>,
        fallbackError: (String) -> T,
    ): T {
        val url = "${session.normalizedBaseUrl}$path"
        val headers = authHeaders(session, url, isPost = true)
        val response = httpRequestRaw(
            method = "POST",
            url = url,
            headers = headers,
            body = body.toString(),
        )
        return decodeResponse(response.status, response.body, deserializer, fallbackError)
    }

    private fun <T> decodeResponse(
        statusCode: Int,
        rawBody: String,
        deserializer: DeserializationStrategy<T>,
        fallbackError: (String) -> T,
    ): T {
        val trimmed = rawBody.trim()
        if (trimmed.isNotEmpty()) {
            val decoded = runCatching { json.decodeFromString(deserializer, trimmed) }.getOrNull()
            if (decoded != null) return decoded
        }
        return when (statusCode) {
            401 -> fallbackError("sign_in_required")
            403 -> fallbackError("unavailable")
            429 -> fallbackError("rate_limited")
            else -> fallbackError("network")
        }
    }

    private fun authHeaders(session: BestCineSession, url: String, isPost: Boolean): Map<String, String> =
        buildMap {
            put("Accept", "application/json")
            put("Authorization", "Bearer ${session.user.tokenInstalacao.trim()}")
            put("Cache-Control", "no-cache")
            if (isPost) put("Content-Type", "application/json; charset=utf-8")
            putAll(BestCineHmacSigner.buildHeadersForUrl(url))
        }

    private fun JsonObjectBuilder.putIdentity(identity: PartyIdentity) {
        put("device_id", identity.deviceId)
        put("display_name", sanitizePartyDisplayName(identity.displayName))
        identity.avatarUrl?.takeIf(::isSafePartyAvatarUrl)?.let { put("avatar_url", it) }
        identity.avatarColor?.let { put("avatar_color", it) }
        identity.profileIndex?.let { put("profile_index", it.coerceIn(1, 6)) }
        identity.profileName?.trim()?.takeIf { it.isNotEmpty() }?.let {
            put("profile_name", sanitizePartyDisplayName(it))
        }
        if (identity.parentalRestricted) {
            put("parental_restricted", true)
        }
    }
}
