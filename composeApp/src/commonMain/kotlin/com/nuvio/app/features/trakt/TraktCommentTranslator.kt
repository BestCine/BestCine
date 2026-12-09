package com.nuvio.app.features.trakt

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.createApiHttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal fun parseGoogleTranslateJson(rawJson: String): String? {
    if (rawJson.isBlank()) return null
    val root = runCatching { Json.parseToJsonElement(rawJson) }.getOrNull() as? JsonArray ?: return null
    val segments = root.firstOrNull() as? JsonArray ?: return null
    val out = StringBuilder()
    for (entry in segments) {
        val pair = entry as? JsonArray ?: continue
        val translatedPart = (pair.firstOrNull() as? JsonPrimitive)?.contentOrNull
        if (!translatedPart.isNullOrEmpty()) {
            out.append(translatedPart)
        }
    }
    return out.toString().trim().takeIf { it.isNotEmpty() }
}

internal fun splitTextForTranslation(text: String, maxChunkChars: Int = 1400): List<String> {
    val clean = text.trim()
    if (clean.length <= maxChunkChars) return listOf(clean)
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    for (paragraph in clean.split("\n")) {
        if (current.isNotEmpty() && current.length + paragraph.length + 1 > maxChunkChars) {
            chunks += current.toString()
            current.clear()
        }
        if (paragraph.length <= maxChunkChars) {
            if (current.isNotEmpty()) current.append('\n')
            current.append(paragraph)
        } else {
            var start = 0
            while (start < paragraph.length) {
                var end = (start + maxChunkChars).coerceAtMost(paragraph.length)
                if (end < paragraph.length) {
                    val lastSpace = paragraph.lastIndexOf(' ', end)
                    if (lastSpace > start + maxChunkChars / 2) end = lastSpace
                }
                val part = paragraph.substring(start, end).trim()
                if (part.isNotEmpty()) chunks += part
                start = end
                while (start < paragraph.length && paragraph[start] == ' ') start++
            }
        }
    }
    if (current.isNotEmpty()) chunks += current.toString()
    return chunks.ifEmpty { listOf(clean) }
}

object TraktCommentTranslator {
    private val log = Logger.withTag("TraktCommentTranslator")
    private val httpClient by lazy { createApiHttpClient() }
    private val cacheMutex = Mutex()
    private val cache = linkedMapOf<Long, String>()
    private val _translations = MutableStateFlow<Map<Long, String>>(emptyMap())
    val translations: StateFlow<Map<Long, String>> = _translations.asStateFlow()

    private const val MAX_CACHED_COMMENTS = 200

    fun getCached(commentId: Long): String? = _translations.value[commentId]

    suspend fun translateToPtBr(commentId: Long, originalText: String): Result<String> {
        val clean = originalText.trim()
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Comentário vazio"))

        cacheMutex.withLock {
            cache[commentId]?.let { return Result.success(it) }
        }

        return runCatching {
            val translated = withContext(Dispatchers.Default) {
                val chunks = splitTextForTranslation(clean)
                val parts = mutableListOf<String>()
                for (chunk in chunks) {
                    val encoded = chunk.encodeURLQueryComponent()
                    val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=pt-BR&dt=t&q=$encoded"
                    val resp = httpClient.get(url) {
                        header("Accept", "application/json")
                        header("User-Agent", "Mozilla/5.0")
                    }
                    if (!resp.status.isSuccess()) {
                        error("HTTP ${resp.status.value}")
                    }
                    val body = resp.bodyAsText()
                    val parsed = parseGoogleTranslateJson(body) ?: error("Resposta de tradução inválida")
                    parts += parsed
                }
                parts.joinToString("\n").trim().ifEmpty { error("Tradução vazia") }
            }

            cacheMutex.withLock {
                if (cache.size >= MAX_CACHED_COMMENTS) {
                    val oldestKey = cache.keys.firstOrNull()
                    if (oldestKey != null) cache.remove(oldestKey)
                }
                cache[commentId] = translated
                _translations.value = cache.toMap()
            }
            translated
        }.onFailure { err ->
            log.w(err) { "Falha ao traduzir comentário Trakt #$commentId" }
        }
    }
}
