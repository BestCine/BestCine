package com.nuvio.app.features.tmdb

import co.touchlab.kermit.Logger
import com.nuvio.app.bestcine.BestCineParentalControl
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.search.SearchSuggestion
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object TmdbService {
    private val log = Logger.withTag("TmdbService")
    private val json = Json { ignoreUnknownKeys = true }
    private val imdbToTmdbCache = linkedMapOf<String, String>()
    private val tmdbToImdbCache = linkedMapOf<String, String>()
    private val searchSuggestionsCache = linkedMapOf<String, List<SearchSuggestion>>()
    private val cacheMutex = Mutex()
    private const val MAX_SUGGESTION_CACHE_ENTRIES = 60

    suspend fun ensureTmdbId(videoId: String, mediaType: String, fallbackImdbId: String? = null): String? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey()

        val normalized = videoId
            .removePrefix("tmdb:")
            .removePrefix("movie:")
            .removePrefix("series:")
            .substringBefore(':')
            .substringBefore('/')
            .trim()

        if (normalized.isBlank()) return null
        if (normalized.all(Char::isDigit)) return normalized
        if (normalized.startsWith("tt", ignoreCase = true)) {
            return imdbToTmdb(imdbId = normalized, mediaType = mediaType, apiKey = apiKey)
        }

        // Fallback: use the IMDB ID supplied by the addon's meta response
        val normalizedFallback = fallbackImdbId
            ?.trim()
            ?.substringBefore(':')
            ?.takeIf { it.startsWith("tt", ignoreCase = true) }
        if (normalizedFallback != null) {
            return imdbToTmdb(imdbId = normalizedFallback, mediaType = mediaType, apiKey = apiKey)
        }

        return null
    }

    suspend fun tmdbToImdb(tmdbId: Int, mediaType: String): String? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey()

        val cacheKey = "$tmdbId:${normalizeMediaType(mediaType)}"
        cacheMutex.withLock {
            tmdbToImdbCache[cacheKey]?.let { return it }
        }

        val endpoint = when (normalizeMediaType(mediaType)) {
            "tv" -> "tv/$tmdbId/external_ids"
            else -> "movie/$tmdbId/external_ids"
        }
        val body = fetch<TmdbExternalIdsResponse>(endpoint = endpoint, apiKey = apiKey) ?: return null
        val imdbId = body.imdbId?.trim()?.takeIf(String::isNotBlank) ?: return null

        cacheMutex.withLock {
            tmdbToImdbCache[cacheKey] = imdbId
            imdbToTmdbCache["$imdbId:${normalizeMediaType(mediaType)}"] = tmdbId.toString()
        }
        return imdbId
    }

    suspend fun fetchSearchSuggestions(
        query: String,
        limit: Int = 6,
    ): List<SearchSuggestion> {
        val cleanQuery = query.trim()
        if (cleanQuery.length < 2 || limit <= 0) return emptyList()
        val apiKey = TmdbSettingsRepository.effectiveApiKey().trim()
        if (apiKey.isEmpty()) return emptyList()

        val language = normalizeTmdbLanguage(TmdbSettingsRepository.snapshot().language)
        val isRestricted = BestCineParentalControl.isRestricted()
        val cacheKey = "${cleanQuery.lowercase()}|$language|$isRestricted|$limit"
        cacheMutex.withLock {
            searchSuggestionsCache[cacheKey]?.let { return it }
        }

        val url = buildTmdbUrl(
            endpoint = "search/multi",
            apiKey = apiKey,
            query = mapOf(
                "query" to cleanQuery.encodeURLQueryComponent(),
                "language" to language,
                "include_adult" to "false",
                "page" to "1",
            ),
        )
        val raw = runCatching { httpGetText(url) }.getOrNull() ?: return emptyList()
        val parsed = parseTmdbMultiSuggestionsJson(
            rawJson = raw,
            limit = limit,
            kidsOnly = isRestricted,
        )
        if (parsed.isNotEmpty()) {
            cacheMutex.withLock {
                if (searchSuggestionsCache.size >= MAX_SUGGESTION_CACHE_ENTRIES) {
                    searchSuggestionsCache.keys.firstOrNull()?.let(searchSuggestionsCache::remove)
                }
                searchSuggestionsCache[cacheKey] = parsed
            }
        }
        return parsed
    }

    internal fun parseTmdbMultiSuggestionsJson(
        rawJson: String,
        limit: Int = 6,
        kidsOnly: Boolean = false,
    ): List<SearchSuggestion> {
        if (rawJson.isBlank() || limit <= 0) return emptyList()
        val dto = runCatching { json.decodeFromString<TmdbMultiSearchResponse>(rawJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SearchSuggestion>()
        val seen = hashSetOf<String>()
        for (item in dto.results) {
            if (out.size >= limit) break
            val mediaType = when (item.mediaType.lowercase()) {
                "movie" -> "movie"
                "tv" -> "series"
                else -> continue
            }
            if (item.adult) continue
            if (kidsOnly && item.genreIds.none { it in KIDS_ALLOWED_TMDB_GENRE_IDS }) continue
            val title = (if (mediaType == "movie") item.title else item.name)?.trim().orEmpty()
            if (title.isEmpty()) continue
            val dedupKey = "$mediaType:${title.lowercase()}"
            if (!seen.add(dedupKey)) continue
            val year = (if (mediaType == "movie") item.releaseDate else item.firstAirDate)
                ?.take(4)
                ?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            val typeLabel = if (mediaType == "movie") "Filme" else "Série"
            val subtitle = if (year != null) "$typeLabel • $year" else typeLabel
            out += SearchSuggestion(
                title = title,
                subtitle = subtitle,
                mediaType = mediaType,
                fromHistory = false,
            )
        }
        return out
    }

    private val KIDS_ALLOWED_TMDB_GENRE_IDS = setOf(16, 10751, 10762)

    private suspend fun imdbToTmdb(imdbId: String, mediaType: String, apiKey: String): String? {
        val normalizedType = normalizeMediaType(mediaType)
        val cacheKey = "$imdbId:$normalizedType"
        cacheMutex.withLock {
            imdbToTmdbCache[cacheKey]?.let { return it }
        }

        val body = fetch<TmdbFindResponse>(
            endpoint = "find/$imdbId",
            apiKey = apiKey,
            query = mapOf("external_source" to "imdb_id"),
        ) ?: return null

        val resultId = when (normalizedType) {
            "movie" -> body.movieResults.firstOrNull()?.id
            "tv" -> body.tvResults.firstOrNull()?.id
            else -> body.movieResults.firstOrNull()?.id ?: body.tvResults.firstOrNull()?.id
        }?.takeIf { it > 0 }?.toString()

        if (resultId != null) {
            cacheMutex.withLock {
                imdbToTmdbCache[cacheKey] = resultId
                tmdbToImdbCache["$resultId:$normalizedType"] = imdbId
            }
        } else {
            log.d { "No TMDB ID found for $imdbId ($normalizedType)" }
        }

        return resultId
    }

    private suspend inline fun <reified T> fetch(
        endpoint: String,
        apiKey: String,
        query: Map<String, String> = emptyMap(),
    ): T? {
        val url = buildTmdbUrl(endpoint = endpoint, apiKey = apiKey, query = query)
        return runCatching {
            json.decodeFromString<T>(httpGetText(url))
        }.onFailure { error ->
            log.w { "TMDB request failed for $endpoint: ${error.message}" }
        }.getOrNull()
    }

    internal fun normalizeMediaType(mediaType: String): String =
        when (mediaType.trim().lowercase()) {
            "movie", "film" -> "movie"
            "tv", "series", "show", "tvshow" -> "tv"
            else -> mediaType.trim().lowercase()
        }
}

internal fun buildTmdbUrl(
    endpoint: String,
    apiKey: String,
    query: Map<String, String> = emptyMap(),
): String {
    val params = linkedMapOf("api_key" to apiKey)
    query.forEach { (key, value) ->
        if (value.isNotBlank()) {
            params[key] = value
        }
    }
    return buildString {
        append("https://api.themoviedb.org/3/")
        append(endpoint.removePrefix("/"))
        if (params.isNotEmpty()) {
            append("?")
            append(params.entries.joinToString("&") { (key, value) -> "$key=$value" })
        }
    }
}

@Serializable
private data class TmdbFindResponse(
    @SerialName("movie_results") val movieResults: List<TmdbExternalResult> = emptyList(),
    @SerialName("tv_results") val tvResults: List<TmdbExternalResult> = emptyList(),
)

@Serializable
private data class TmdbExternalResult(
    val id: Int,
)

@Serializable
private data class TmdbExternalIdsResponse(
    @SerialName("imdb_id") val imdbId: String? = null,
)

@Serializable
private data class TmdbMultiSearchResponse(
    val results: List<TmdbMultiSearchItem> = emptyList(),
)

@Serializable
private data class TmdbMultiSearchItem(
    @SerialName("media_type") val mediaType: String = "",
    val title: String? = null,
    val name: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val adult: Boolean = false,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
)
