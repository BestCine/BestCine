package com.nuvio.app.bestcine.tv

import com.nuvio.app.bestcine.bestCineCurrentTimeMillis
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val FUTEBOL_NA_TV_URL = "https://www.futebolnatv.com.br/"
private const val ESPN_SCOREBOARD_BASE_URL = "https://site.api.espn.com/apis/site/v2/sports"

private data class EspnLeagueSpec(
    val path: String,
    val label: String,
    val category: BestCineSportCategory = BestCineSportCategory.FUTEBOL,
)

private val ESPN_SOCCER_LEAGUES = listOf(
    EspnLeagueSpec("soccer/bra.1", "Brasileirão Série A"),
    EspnLeagueSpec("soccer/bra.2", "Brasileirão Série B"),
    EspnLeagueSpec("soccer/bra.copa_do_brazil", "Copa do Brasil"),
    EspnLeagueSpec("soccer/conmebol.libertadores", "Libertadores"),
    EspnLeagueSpec("soccer/conmebol.sudamericana", "Sul-Americana"),
    EspnLeagueSpec("soccer/uefa.champions", "Champions League"),
    EspnLeagueSpec("soccer/uefa.europa", "Europa League"),
    EspnLeagueSpec("soccer/eng.1", "Premier League"),
    EspnLeagueSpec("soccer/esp.1", "LaLiga"),
    EspnLeagueSpec("soccer/ita.1", "Serie A"),
    EspnLeagueSpec("soccer/ger.1", "Bundesliga"),
    EspnLeagueSpec("soccer/fra.1", "Ligue 1"),
    EspnLeagueSpec("soccer/ksa.1", "Saudi Pro League"),
)

private val ESPN_MULTI_SPORT_LEAGUES = listOf(
    EspnLeagueSpec("basketball/nba", "NBA", BestCineSportCategory.BASQUETE),
    EspnLeagueSpec("basketball/wnba", "WNBA", BestCineSportCategory.BASQUETE),
    EspnLeagueSpec("mma/ufc", "UFC", BestCineSportCategory.LUTAS),
    EspnLeagueSpec("racing/f1", "Fórmula 1", BestCineSportCategory.AUTOMOBILISMO),
    EspnLeagueSpec("football/nfl", "NFL", BestCineSportCategory.FUTEBOL_AMERICANO),
    EspnLeagueSpec("tennis/atp", "ATP Tênis", BestCineSportCategory.TENIS),
    EspnLeagueSpec("tennis/wta", "WTA Tênis", BestCineSportCategory.TENIS),
)

internal object BestCineTvMatchesParser {
    private val json = Json { ignoreUnknownKeys = true }

    private val UPPERCASE_WORDS = setOf(
        "ESPN", "TNT", "HBO", "SBT", "TV", "GE", "CNN", "DAZN",
        "UFC", "NBA", "TV5", "RTP", "N1", "FC", "PPV", "BR",
    )

    private val SPECIAL_CHANNEL_NAMES = mapOf(
        "sportv" to "SporTV",
        "youtube" to "YouTube",
        "cazétv" to "CazéTV",
        "cazetv" to "CazéTV",
        "onefootball" to "OneFootball",
        "bandsports" to "BandSports",
        "xsports" to "XSports",
    )

    private val CHANNEL_QUALITY_TAG_REGEX = Regex("\\b(fhd|uhd|hd|sd|4k|h265|hevc)\\b")
    private val PAREN_INNER_REGEX = Regex("\\(([^)]+)\\)")
    private val CHANNEL_VARIANT_SUFFIX_REGEX = Regex(
        "^(1|br|brasil|sp|rj|mg|rs|pr|sc|ba|pe|ce|df|go|es|am|pa|nordeste|minas|nacional|saopaulo|riodejaneiro|tv|oficial)$",
    )
    private val SPORTS_CHANNEL_HINT_REGEX = Regex(
        "esport|sport|futebol|sportv|premiere|espn|caze|combate|tnt|space|band|globo|sbt|record|dazn|nba|ufc|disney|paramount|redetv|prime|max|apple|ge\\s*tv|aberto",
    )
    private val NON_SPORTS_CHANNEL_HINT_REGEX = Regex(
        "globo\\s*news|band\\s*news|record\\s*news|cnn|noticias|jornal|jovem\\s*pan",
    )
    private val REPLAY_EPG_REGEX = Regex(
        "(^|\\b)(vt|reprise|compacto|melhores\\s+momentos|melhores\\s+lances|pos[\\s-]*jogo|pre[\\s-]*jogo|countdown)(\\b|$)",
    )
    private val CANCELED_STATUS_REGEX = Regex(
        "postponed|canceled|cancelled|suspended|abandoned|adiado|cancelado|suspenso|tbd",
    )
    private val EPG_LINE_TIME_REGEX = Regex(
        "(\\d{2}):(\\d{2})\\s*[–—-]\\s*(\\d{2}):(\\d{2})",
    )
    private val GENERIC_EPG_TITLE_REGEX = Regex(
        "^(ao\\s*vivo|programacao|sem\\s+informac|canal\\s+ao\\s+vivo|transmissao\\s+ao\\s+vivo|em\\s+breve)",
    )
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val F1_WORD_REGEX = Regex("\\bf1\\b")
    private val UFC_EVENT_NUM_REGEX = Regex("\\bufc\\s+(\\d{2,4})\\b")

    private val TEAM_NOISE_WORDS = setOf(
        "fc", "sc", "ec", "ac", "cf", "cr", "ca", "cd", "se", "aa", "ad", "afc",
        "club", "clube", "athletic", "atletico", "sport", "esporte", "real",
        "city", "united", "sao", "santa", "santo", "novo", "nova", "rb", "de", "da", "do",
        "los", "las", "san", "new", "the", "grand", "prix", "grande", "premio", "formula",
    )

    private val TEAM_EN_PT_ALIASES = mapOf(
        "bayern munich" to listOf("bayern", "munique"),
        "inter milan" to listOf("internazionale", "inter"),
        "ac milan" to listOf("milan"),
        "manchester city" to listOf("man city", "manchester city"),
        "manchester united" to listOf("man united", "manchester united", "man utd"),
        "paris saint germain" to listOf("psg", "paris"),
        "atletico madrid" to listOf("atletico de madrid", "atletico madrid"),
        "atletico mineiro" to listOf("atletico mg", "atletico-mg", "mineiro"),
        "athletico paranaense" to listOf("athletico pr", "athletico-pr", "paranaense"),
        "brazil" to listOf("brasil"),
        "germany" to listOf("alemanha"),
        "spain" to listOf("espanha"),
        "france" to listOf("franca"),
        "england" to listOf("inglaterra"),
        "italy" to listOf("italia"),
        "netherlands" to listOf("holanda", "paises baixos"),
        "uruguay" to listOf("uruguai"),
        "paraguay" to listOf("paraguai"),
        "switzerland" to listOf("suica"),
        "belgium" to listOf("belgica"),
        "croatia" to listOf("croacia"),
        "poland" to listOf("polonia"),
        "japan" to listOf("japao"),
        "morocco" to listOf("marrocos"),
        "united states" to listOf("estados unidos", "eua"),
        "qatar" to listOf("catar"),
    )

    suspend fun fetchDailyMatches(
        nowEpochMs: Long = bestCineCurrentTimeMillis(),
        serverBaseUrl: String? = null,
    ): BestCineMatchesResult = coroutineScope {
        val cleanBase = serverBaseUrl?.trim()?.trimEnd('/')
        if (!cleanBase.isNullOrEmpty()) {
            val serverResult = runCatching {
                val payload = httpGetText("$cleanBase/api/jogos-hoje")
                parseBestCineServerMatchesPayload(payload)
            }.getOrNull()
            if (serverResult != null && serverResult.matches.isNotEmpty()) {
                return@coroutineScope serverResult.copy(
                    matches = sortMatches(serverResult.matches),
                )
            }
        }

        val fntDeferred = async {
            runCatching {
                val html = httpGetTextWithHeaders(
                    url = FUTEBOL_NA_TV_URL,
                    headers = mapOf(
                        "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                        "Accept-Language" to "pt-BR,pt;q=0.9,en;q=0.8",
                        "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36 BestCine/1.0",
                    ),
                )
                parseFutebolNaTvHtml(html)
            }.getOrNull().orEmpty()
        }
        val multiSportDeferred = async {
            fetchEspnLeagues(
                leagues = ESPN_MULTI_SPORT_LEAGUES,
                filterTodayOrLive = true,
                nowEpochMs = nowEpochMs,
            )
        }

        val fntMatches = fntDeferred.await()
        val multiSportMatches = multiSportDeferred.await()

        if (fntMatches.isNotEmpty()) {
            val combined = sortMatches(fntMatches + multiSportMatches)
            val source = if (multiSportMatches.isNotEmpty()) {
                BestCineMatchesSource.FUTEBOL_NA_TV_AND_ESPN
            } else {
                BestCineMatchesSource.FUTEBOL_NA_TV
            }
            return@coroutineScope BestCineMatchesResult(
                matches = combined,
                source = source,
            )
        }

        val espnSoccerMatches = fetchEspnLeagues(
            leagues = ESPN_SOCCER_LEAGUES,
            filterTodayOrLive = true,
            nowEpochMs = nowEpochMs,
        )
        val combinedFallback = sortMatches(espnSoccerMatches + multiSportMatches)
        if (combinedFallback.isNotEmpty()) {
            return@coroutineScope BestCineMatchesResult(
                matches = combinedFallback,
                source = BestCineMatchesSource.ESPN,
            )
        }

        throw IllegalStateException("Não foi possível carregar os jogos de hoje no momento.")
    }

    private suspend fun fetchEspnLeagues(
        leagues: List<EspnLeagueSpec>,
        filterTodayOrLive: Boolean,
        nowEpochMs: Long,
    ): List<BestCineSportsMatch> = coroutineScope {
        leagues.map { spec ->
            async {
                runCatching {
                    val payload = httpGetText("$ESPN_SCOREBOARD_BASE_URL/${spec.path}/scoreboard")
                    parseEspnScoreboardJson(
                        leaguePath = spec.path,
                        leagueLabel = spec.label,
                        payload = payload,
                        sportCategory = spec.category,
                        filterTodayOrLive = filterTodayOrLive,
                        nowEpochMs = nowEpochMs,
                    )
                }.getOrDefault(emptyList())
            }
        }.awaitAll().flatten()
    }

    private fun sortMatches(matches: List<BestCineSportsMatch>): List<BestCineSportsMatch> =
        matches.sortedWith(
            compareBy<BestCineSportsMatch>(
                {
                    when (it.state) {
                        BestCineMatchState.LIVE -> 0
                        BestCineMatchState.UPCOMING -> 1
                        BestCineMatchState.FINISHED -> 2
                    }
                },
                { it.kickoffMs },
                { it.title },
            ),
        )

    internal fun parseBestCineServerMatchesJson(payload: String): List<BestCineSportsMatch> =
        parseBestCineServerMatchesPayload(payload)?.matches.orEmpty()

    internal fun parseBestCineServerMatchesPayload(payload: String): BestCineMatchesResult? {
        if (payload.isBlank()) return null
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val items = root["matches"]?.jsonArrayOrNull() ?: return null

        val pillsById = LinkedHashMap<String, BestCineSportPill>()
        val rawCategories = root["categories"]?.jsonArrayOrNull().orEmpty()
        for (catEl in rawCategories) {
            val catObj = catEl.jsonObjectOrNull() ?: continue
            val id = catObj["id"]?.stringOrNull()?.lowercase()?.trim().orEmpty()
            if (id.isEmpty() || id in pillsById) continue
            val fallbackEnum = BestCineSportCategory.entries.firstOrNull { it.key == id }
            val label = catObj["label"]?.stringOrNull()
                ?: fallbackEnum?.label
                ?: formatSportIdAsLabel(id)
            val icon = catObj["icon"]?.stringOrNull()
                ?: fallbackEnum?.icon
                ?: "🏆"
            pillsById[id] = BestCineSportPill(id = id, label = label, icon = icon)
        }
        if (pillsById.isEmpty()) {
            defaultBestCineSportPills().forEach { pillsById[it.id] = it }
        }

        val parsed = mutableListOf<BestCineSportsMatch>()

        for (el in items) {
            val obj = el.jsonObjectOrNull() ?: continue
            val id = obj["id"]?.stringOrNull() ?: continue
            val title = obj["title"]?.stringOrNull().orEmpty()
            val league = obj["league"]?.stringOrNull()?.ifBlank { "Esportes" } ?: "Esportes"
            val leagueLogoUrl = obj["leagueLogo"]?.stringOrNull()
            val kickoffMs = obj["kickoffMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
            val kickoffLabel = obj["kickoffLabel"]?.stringOrNull()
                ?: if (kickoffMs > 0L) formatBrtHourMinute(kickoffMs) else ""
            val state = when (obj["state"]?.stringOrNull()?.lowercase()) {
                "live" -> BestCineMatchState.LIVE
                "finished" -> BestCineMatchState.FINISHED
                else -> BestCineMatchState.UPCOMING
            }
            val statusLabel = obj["statusLabel"]?.stringOrNull().orEmpty()
            val rawSportKey = obj["sport"]?.stringOrNull()?.lowercase()?.trim()?.ifEmpty { "futebol" } ?: "futebol"
            val sportCategory = BestCineSportCategory.entries.firstOrNull { it.key == rawSportKey }
                ?: BestCineSportCategory.FUTEBOL
            val pill = pillsById.getOrPut(rawSportKey) {
                BestCineSportPill(
                    id = rawSportKey,
                    label = obj["sportLabel"]?.stringOrNull()
                        ?: BestCineSportCategory.entries.firstOrNull { it.key == rawSportKey }?.label
                        ?: formatSportIdAsLabel(rawSportKey),
                    icon = obj["sportIcon"]?.stringOrNull()
                        ?: BestCineSportCategory.entries.firstOrNull { it.key == rawSportKey }?.icon
                        ?: "🏆",
                )
            }

            fun parseTeam(key: String): BestCineSportsTeam? {
                val t = obj[key]?.jsonObjectOrNull() ?: return null
                val name = t["name"]?.stringOrNull() ?: return null
                return BestCineSportsTeam(
                    name = name,
                    shortName = t["shortName"]?.stringOrNull() ?: name,
                    logoUrl = t["logo"]?.stringOrNull(),
                    score = t["score"]?.stringOrNull(),
                )
            }

            val home = parseTeam("home")
            val away = parseTeam("away")
            if (home == null && away == null && title.isBlank()) continue

            val broadcasts = obj["broadcasts"]?.jsonArrayOrNull()
                ?.mapNotNull { it.stringOrNull() }
                ?.distinct()
                .orEmpty()
            val fromBrazilianGuide = obj["broadcastsFromBrazilianGuide"]?.jsonPrimitive?.contentOrNull
                ?.equals("true", ignoreCase = true) == true

            parsed += BestCineSportsMatch(
                id = id,
                league = league,
                leagueLogoUrl = leagueLogoUrl,
                title = title.ifBlank { listOfNotNull(home?.name, away?.name).joinToString(" x ") },
                kickoffMs = kickoffMs,
                kickoffLabel = kickoffLabel,
                state = state,
                statusLabel = statusLabel,
                home = home,
                away = away,
                broadcasts = broadcasts,
                sportCategory = sportCategory,
                sportKey = pill.id,
                sportLabel = pill.label,
                sportIcon = pill.icon,
                broadcastsFromBrazilianGuide = fromBrazilianGuide,
            )
        }

        return BestCineMatchesResult(
            matches = parsed,
            source = BestCineMatchesSource.BESTCINE_SERVER,
            sportPills = pillsById.values.toList(),
        )
    }

    private fun formatSportIdAsLabel(sportId: String): String =
        sportId.replace('_', ' ')
            .replace('-', ' ')
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            .ifBlank { "Esportes" }

    internal fun parseFutebolNaTvHtml(html: String): List<BestCineSportsMatch> {
        if (html.isBlank()) return emptyList()
        val parts = html.split("<article class=\"match")
        if (parts.size <= 1) return emptyList()

        return parts.drop(1).mapNotNull { chunk ->
            val article = chunk.substringBefore("</article>")
            parseFutebolNaTvArticle(article)
        }
    }

    private fun parseFutebolNaTvArticle(article: String): BestCineSportsMatch? {
        val slot = extractAttr(article, "data-slot")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val startSec = extractAttr(article, "data-ts")?.trim()?.toLongOrNull() ?: return null
        val startMs = startSec * 1000L

        val rawStatus = extractAttr(article, "data-status")?.trim()?.lowercase().orEmpty()
        if (CANCELED_STATUS_REGEX.containsMatchIn(rawStatus)) return null
        val state = when (rawStatus) {
            "live" -> BestCineMatchState.LIVE
            "final", "finished", "ft" -> BestCineMatchState.FINISHED
            else -> BestCineMatchState.UPCOMING
        }

        val headHtml = sliceBetween(article, "class=\"m-head\">", "</div>").orEmpty()
        val league = sliceBetween(headHtml, "<b>", "</b>")?.let(::plainText).orEmpty()
        val leagueLogoUrl = extractFirstImgSrc(headHtml)

        val timeHtml = sliceBetween(article, "class=\"m-time\">", "</div>").orEmpty()
        val strong = sliceBetween(timeHtml, "<strong>", "</strong>")?.let(::plainText).orEmpty()
        val small = sliceBetween(timeHtml, "<small>", "</small>")?.let(::plainText).orEmpty()

        val statusLabel = when (state) {
            BestCineMatchState.LIVE -> if (strong.equals("INT", ignoreCase = true)) "Intervalo" else strong.ifBlank { "AO VIVO" }
            BestCineMatchState.FINISHED -> small.ifBlank { strong }.ifBlank { "FIM" }
            BestCineMatchState.UPCOMING -> ""
        }
        val kickoffLabel = when (state) {
            BestCineMatchState.UPCOMING -> strong.ifBlank { formatBrtHourMinute(startMs) }
            BestCineMatchState.LIVE -> small.ifBlank { formatBrtHourMinute(startMs) }
            BestCineMatchState.FINISHED -> strong.ifBlank { formatBrtHourMinute(startMs) }
        }

        val teamsHtml = sliceBetween(article, "class=\"m-teams\">", "class=\"m-channels")
            ?: article.substringAfter("class=\"m-teams\">", "")
        val teams = teamsHtml.split("class=\"m-team")
            .drop(1)
            .mapNotNull(::parseFutebolNaTvTeam)

        val broadcasts = linkedSetOf<String>()
        val channelsIdx = article.indexOf("class=\"m-channels")
        if (channelsIdx >= 0) {
            article.substring(channelsIdx)
                .split("<span")
                .drop(1)
                .forEach { span ->
                    val rawBroadcast = sliceBetween(span, "<b>", "</b>")?.let(::plainText)?.trim().orEmpty()
                    if (rawBroadcast.isEmpty()) return@forEach
                    val extra = sliceBetween(span, "<small>", "</small>")
                        ?.let(::plainText)
                        ?.trim()
                        ?.trim('(', ')')
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                    val formatted = if (extra != null) {
                        "${formatChannelDisplayName(rawBroadcast)} (${formatChannelDisplayName(extra)})"
                    } else {
                        formatChannelDisplayName(rawBroadcast)
                    }
                    broadcasts += formatted
                }
        }

        val home = teams.getOrNull(0)
        val away = teams.getOrNull(1)
        val title = extractAttr(article, "aria-label")?.let(::plainText)?.takeIf { it.isNotEmpty() }
            ?: teams.joinToString(" x ") { it.name }

        return BestCineSportsMatch(
            id = "fnt/$slot",
            league = league.ifBlank { "Futebol" },
            leagueLogoUrl = leagueLogoUrl,
            title = title,
            kickoffMs = startMs,
            kickoffLabel = kickoffLabel,
            state = state,
            statusLabel = statusLabel,
            home = home,
            away = away,
            broadcasts = broadcasts.toList(),
            broadcastsFromBrazilianGuide = true,
        )
    }

    private fun parseFutebolNaTvTeam(block: String): BestCineSportsTeam? {
        val name = sliceBetween(block, "class=\"m-name\">", "</span>")?.let(::plainText)?.takeIf { it.isNotEmpty() }
            ?: return null
        val logoUrl = extractFirstImgSrc(block)
        val score = sliceBetween(block, "class=\"m-score\">", "</span>")
            ?.let(::plainText)
            ?.takeIf { it.isNotEmpty() }
        return BestCineSportsTeam(
            name = name,
            shortName = name,
            logoUrl = logoUrl,
            score = score,
        )
    }

    internal fun parseEspnScoreboardJson(
        leaguePath: String,
        leagueLabel: String,
        payload: String,
        sportCategory: BestCineSportCategory = BestCineSportCategory.FUTEBOL,
        filterTodayOrLive: Boolean = false,
        nowEpochMs: Long = bestCineCurrentTimeMillis(),
    ): List<BestCineSportsMatch> {
        val root = json.parseToJsonElement(payload).jsonObject
        val leagueLogo = root["leagues"]
            ?.jsonArrayOrNull()
            ?.firstOrNull()
            ?.jsonObjectOrNull()
            ?.get("logos")
            ?.jsonArrayOrNull()
            ?.firstOrNull()
            ?.jsonObjectOrNull()
            ?.get("href")
            ?.stringOrNull()

        val events = root["events"]?.jsonArrayOrNull().orEmpty()
        val parsed = mutableListOf<BestCineSportsMatch>()

        for (eventEl in events) {
            val event = eventEl.jsonObjectOrNull() ?: continue
            val directComps = event["competitions"]?.jsonArrayOrNull().orEmpty()
                .mapNotNull { it.jsonObjectOrNull() }
            val groupedComps = event["groupings"]?.jsonArrayOrNull().orEmpty()
                .flatMap { grpEl ->
                    grpEl.jsonObjectOrNull()?.get("competitions")?.jsonArrayOrNull().orEmpty()
                        .mapNotNull { it.jsonObjectOrNull() }
                }
            val competitions = when {
                sportCategory == BestCineSportCategory.LUTAS ||
                    sportCategory == BestCineSportCategory.AUTOMOBILISMO -> directComps
                directComps.isNotEmpty() -> listOf(directComps.first())
                groupedComps.isNotEmpty() -> groupedComps
                else -> emptyList()
            }

            for (comp in competitions) {
                val statusType = (comp["status"]?.jsonObjectOrNull() ?: event["status"]?.jsonObjectOrNull())
                    ?.get("type")
                    ?.jsonObjectOrNull()
                    ?: continue

                val statusBlob = listOfNotNull(
                    statusType["name"]?.stringOrNull(),
                    statusType["description"]?.stringOrNull(),
                    statusType["shortDetail"]?.stringOrNull(),
                    statusType["detail"]?.stringOrNull(),
                ).joinToString(" ").lowercase()
                if (CANCELED_STATUS_REGEX.containsMatchIn(statusBlob)) {
                    continue
                }

                val state = when (statusType["state"]?.stringOrNull()?.lowercase()) {
                    "in" -> BestCineMatchState.LIVE
                    "post" -> BestCineMatchState.FINISHED
                    else -> BestCineMatchState.UPCOMING
                }
                val startMs = (comp["date"]?.stringOrNull() ?: event["date"]?.stringOrNull())
                    ?.let(::parseIsoUtcMillis) ?: 0L
                if (filterTodayOrLive && !isBrtTodayOrLive(startMs, state, nowEpochMs)) {
                    continue
                }

                val statusLabel = statusType["shortDetail"]?.stringOrNull()
                    ?: statusType["detail"]?.stringOrNull()
                    ?: ""

                val competitors = comp["competitors"]?.jsonArrayOrNull().orEmpty()
                    .mapNotNull { it.jsonObjectOrNull() }

                val (home, away, resolvedTitle) = resolveEspnSidesAndTitle(
                    sportCategory = sportCategory,
                    event = event,
                    comp = comp,
                    competitors = competitors,
                    state = state,
                )
                if (home == null && away == null && resolvedTitle.isBlank()) continue

                // A API da ESPN informa emissoras americanas (NBC, ABC, ESPN EUA, TNT EUA, etc.)
                // que não refletem os direitos de transmissão no Brasil. Em vez de chutar canais
                // fixos ou casar emissoras gringas com canais BR, deixamos a confirmação real para
                // a varredura de EPG nos canais do usuário.
                val broadcasts = emptyList<String>()

                val eventId = event["id"]?.stringOrNull().orEmpty()
                val compId = comp["id"]?.stringOrNull().orEmpty()
                val matchId = if (compId.isNotEmpty() && compId != eventId) {
                    "$leaguePath/$eventId/$compId"
                } else {
                    "$leaguePath/$eventId"
                }
                val sessionSuffix = if (sportCategory == BestCineSportCategory.AUTOMOBILISMO) {
                    localizeF1SessionLabel(comp["type"]?.jsonObjectOrNull()?.get("abbreviation")?.stringOrNull())
                } else {
                    null
                }
                val finalLeague = if (!sessionSuffix.isNullOrBlank()) {
                    "$leagueLabel · $sessionSuffix"
                } else {
                    leagueLabel
                }

                parsed += BestCineSportsMatch(
                    id = matchId,
                    league = finalLeague,
                    leagueLogoUrl = leagueLogo,
                    title = resolvedTitle,
                    kickoffMs = startMs,
                    kickoffLabel = if (startMs > 0L) formatBrtHourMinute(startMs) else "",
                    state = state,
                    statusLabel = statusLabel,
                    home = home,
                    away = away,
                    broadcasts = broadcasts,
                    sportCategory = sportCategory,
                    broadcastsFromBrazilianGuide = false,
                )
            }
        }
        return parsed
    }

    private fun resolveEspnSidesAndTitle(
        sportCategory: BestCineSportCategory,
        event: JsonObject,
        comp: JsonObject,
        competitors: List<JsonObject>,
        state: BestCineMatchState,
    ): Triple<BestCineSportsTeam?, BestCineSportsTeam?, String> {
        val baseTitle = event["shortName"]?.stringOrNull()
            ?: event["name"]?.stringOrNull()
            ?: ""

        if (sportCategory == BestCineSportCategory.AUTOMOBILISMO) {
            val eventLabel = event["name"]?.stringOrNull() ?: baseTitle
            val leader = competitors.firstOrNull()?.let { parseEspnCompetitor(it, state) }
            val gpRow = BestCineSportsTeam(
                name = eventLabel.ifBlank { "Fórmula 1" },
                shortName = baseTitle.ifBlank { "F1" },
                logoUrl = leader?.logoUrl,
                score = if (state != BestCineMatchState.UPCOMING && leader != null) "Líder: ${leader.shortName}" else null,
            )
            return Triple(gpRow, null, eventLabel)
        }

        val homeEntry = competitors.firstOrNull { it["homeAway"]?.stringOrNull() == "home" }
            ?: competitors.getOrNull(0)
        val awayEntry = competitors.firstOrNull { it["homeAway"]?.stringOrNull() == "away" }
            ?: competitors.getOrNull(1)?.takeIf { it != homeEntry }

        val home = homeEntry?.let { parseEspnCompetitor(it, state) }
        val away = awayEntry?.let { parseEspnCompetitor(it, state) }
        val title = when {
            home != null && away != null -> "${home.name} vs ${away.name}"
            baseTitle.isNotBlank() -> baseTitle
            else -> comp["type"]?.jsonObjectOrNull()?.get("text")?.stringOrNull().orEmpty()
        }
        return Triple(home, away, title)
    }

    private fun parseEspnCompetitor(
        entry: JsonObject,
        state: BestCineMatchState,
    ): BestCineSportsTeam? {
        val teamObj = entry["team"]?.jsonObjectOrNull()
        if (teamObj != null) {
            val name = teamObj["shortDisplayName"]?.stringOrNull()
                ?: teamObj["displayName"]?.stringOrNull()
                ?: teamObj["name"]?.stringOrNull()
                ?: return null
            val short = teamObj["abbreviation"]?.stringOrNull() ?: name
            val logo = teamObj["logo"]?.stringOrNull()
                ?: teamObj["logos"]?.jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull()?.get("href")?.stringOrNull()
            val score = if (state != BestCineMatchState.UPCOMING) {
                entry["score"]?.stringOrNull()
            } else {
                null
            }
            return BestCineSportsTeam(name = name, shortName = short, logoUrl = logo, score = score)
        }

        val athleteObj = entry["athlete"]?.jsonObjectOrNull() ?: return null
        val name = athleteObj["displayName"]?.stringOrNull()
            ?: athleteObj["shortName"]?.stringOrNull()
            ?: return null
        val short = athleteObj["shortName"]?.stringOrNull() ?: name
        val logo = athleteObj["flag"]?.jsonObjectOrNull()?.get("href")?.stringOrNull()
            ?: athleteObj["headshot"]?.jsonObjectOrNull()?.get("href")?.stringOrNull()
        val score = when {
            state == BestCineMatchState.UPCOMING -> null
            entry["winner"]?.jsonPrimitive?.contentOrNull == "true" -> "V"
            else -> entry["score"]?.stringOrNull()
        }
        return BestCineSportsTeam(name = name, shortName = short, logoUrl = logo, score = score)
    }

    private fun localizeF1SessionLabel(abbr: String?): String? = when (abbr?.uppercase()) {
        "FP1" -> "Treino Livre 1"
        "FP2" -> "Treino Livre 2"
        "FP3" -> "Treino Livre 3"
        "QUAL", "QUALI", "Q" -> "Classificação"
        "SR", "SPRINT" -> "Sprint"
        "RACE" -> "Corrida"
        else -> abbr?.takeIf { it.isNotBlank() }
    }

    private fun isBrtTodayOrLive(
        utcMillis: Long,
        state: BestCineMatchState,
        nowEpochMs: Long,
    ): Boolean {
        if (utcMillis <= 0L) return state == BestCineMatchState.LIVE
        if (brtEpochDay(utcMillis) == brtEpochDay(nowEpochMs)) {
            return state != BestCineMatchState.LIVE || (nowEpochMs - utcMillis) <= 6L * 3_600_000L
        }
        return state == BestCineMatchState.LIVE && (nowEpochMs - utcMillis) in 0L..(6L * 3_600_000L)
    }

    private fun brtEpochDay(utcMillis: Long): Long {
        val shifted = utcMillis - 3L * 3_600_000L
        var q = shifted / 86_400_000L
        if (shifted < 0L && q * 86_400_000L != shifted) q--
        return q
    }

    fun plainChannelKey(name: String): String {
        val folded = foldPortugueseAccents(name).lowercase()
            .replace("+", " plus ")
        val withoutQuality = CHANNEL_QUALITY_TAG_REGEX.replace(folded, " ")
        return buildString(withoutQuality.length) {
            for (ch in withoutQuality) {
                if (ch in 'a'..'z' || ch in '0'..'9') append(ch)
            }
        }
    }

    fun cleanBroadcastSearchTerm(broadcastName: String): String {
        val inner = PAREN_INNER_REGEX.find(broadcastName)?.groupValues?.getOrNull(1)?.trim()
        return inner?.takeIf { it.isNotEmpty() } ?: broadcastName.trim()
    }

    fun findMatchingChannel(
        channels: List<BestCineTvChannel>,
        broadcastName: String,
    ): BestCineTvChannel? {
        if (channels.isEmpty() || broadcastName.isBlank()) return null

        val inner = PAREN_INNER_REGEX.find(broadcastName)?.groupValues?.getOrNull(1)?.trim()
        if (!inner.isNullOrEmpty()) {
            findMatchingChannel(channels, inner)?.let { return it }
            val outer = PAREN_INNER_REGEX.replace(broadcastName, "").trim()
            if (outer.isNotEmpty()) {
                findMatchingChannel(channels, outer)?.let { return it }
            }
        }

        val wanted = plainChannelKey(broadcastName)
        if (wanted.isEmpty()) return null

        channels.firstOrNull { plainChannelKey(it.name) == wanted }?.let { return it }

        return channels.firstOrNull { ch ->
            val candidate = plainChannelKey(ch.name)
            candidate.startsWith(wanted) &&
                CHANNEL_VARIANT_SUFFIX_REGEX.matches(candidate.removePrefix(wanted))
        }
    }

    fun findEpgChannelsForMatch(
        channels: List<BestCineTvChannel>,
        match: BestCineSportsMatch,
    ): List<BestCineTvChannel> = findEpgChannelHitsForMatch(channels, match).map { it.channel }

    fun findEpgChannelHitsForMatch(
        channels: List<BestCineTvChannel>,
        match: BestCineSportsMatch,
    ): List<BestCineEpgChannelHit> {
        if (channels.isEmpty()) return emptyList()
        val kickoffBrtMin = if (match.kickoffMs > 0L) brtMinuteOfDay(match.kickoffMs) else null
        val hits = mutableListOf<BestCineEpgChannelHit>()

        for (ch in channels) {
            if (ch.epgSummary.isBlank()) continue
            val normChannel = foldPortugueseAccents("${ch.group} ${ch.name}").lowercase()
            if (NON_SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel)) continue
            if (!SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel)) continue

            val matchedLine = findMatchingEpgLineForMatch(ch.epgSummary, match, kickoffBrtMin) ?: continue
            val isLiveLine = matchedLine.contains("agora", ignoreCase = true)
            hits += BestCineEpgChannelHit(
                channel = ch,
                matchedProgramLine = matchedLine,
                isLiveNow = isLiveLine,
            )
        }

        return hits.sortedWith(
            compareByDescending<BestCineEpgChannelHit> { it.isLiveNow }
                .thenBy { it.channel.name.lowercase() },
        )
    }

    fun hasAvailableChannelForMatch(
        channels: List<BestCineTvChannel>,
        match: BestCineSportsMatch,
    ): Boolean {
        if (channels.isEmpty()) return true
        if (findEpgChannelHitsForMatch(channels, match).isNotEmpty()) return true
        return match.broadcasts.any { broadcastName ->
            val matched = findMatchingChannel(channels, broadcastName) ?: return@any false
            !auditBroadcastChannelAgainstEpg(matched, match).isConflictingNow
        }
    }

    private data class IndexedEpgLine(
        val rawLine: String,
        val normLine: String,
        val isNowLine: Boolean,
    )

    private data class IndexedSportsEpgChannel(
        val channel: BestCineTvChannel,
        val lines: List<IndexedEpgLine>,
    )

    private data class IndexedMatchTokens(
        val kickoffBrtMin: Int?,
        val homeTokens: List<String>,
        val awayTokens: List<String>,
        val f1Keywords: List<String>,
        val ufcFighterTokens: List<String>,
        val ufcEventTag: String?,
    )

    private fun indexMatchTokens(match: BestCineSportsMatch): IndexedMatchTokens {
        val kickoffBrtMin = if (match.kickoffMs > 0L) brtMinuteOfDay(match.kickoffMs) else null
        val homeTokens = significantTeamTokens(match.home?.name.orEmpty())
        val awayTokens = significantTeamTokens(match.away?.name.orEmpty())
        val f1Keywords = if (match.sportCategory == BestCineSportCategory.AUTOMOBILISMO) {
            significantTeamTokens("${match.title} ${match.league}")
        } else {
            emptyList()
        }
        val ufcFighterTokens = if (match.sportCategory == BestCineSportCategory.LUTAS) {
            (homeTokens + awayTokens).distinct()
        } else {
            emptyList()
        }
        val ufcEventTag = if (match.sportCategory == BestCineSportCategory.LUTAS) {
            UFC_EVENT_NUM_REGEX.find(foldPortugueseAccents(match.title).lowercase())
                ?.groupValues?.getOrNull(1)
                ?.let { "ufc $it" }
        } else {
            null
        }
        return IndexedMatchTokens(
            kickoffBrtMin = kickoffBrtMin,
            homeTokens = homeTokens,
            awayTokens = awayTokens,
            f1Keywords = f1Keywords,
            ufcFighterTokens = ufcFighterTokens,
            ufcEventTag = ufcEventTag,
        )
    }

    private fun matchesIndexedEpgLineContent(
        normLine: String,
        match: BestCineSportsMatch,
        tokens: IndexedMatchTokens,
    ): Boolean {
        if (match.sportCategory == BestCineSportCategory.AUTOMOBILISMO) {
            val hasF1 = normLine.contains("formula 1") ||
                F1_WORD_REGEX.containsMatchIn(normLine) ||
                normLine.contains("grande premio")
            if (!hasF1) return false
            return tokens.f1Keywords.isEmpty() || tokens.f1Keywords.any { containsTokenBoundary(normLine, it) }
        }
        if (tokens.homeTokens.isNotEmpty() && tokens.awayTokens.isNotEmpty()) {
            val hasHome = tokens.homeTokens.any { containsTokenBoundary(normLine, it) }
            val hasAway = tokens.awayTokens.any { containsTokenBoundary(normLine, it) }
            if (hasHome && hasAway) return true
        }
        if (match.sportCategory == BestCineSportCategory.LUTAS) {
            val hasUfc = normLine.contains("ufc") || normLine.contains("mma")
            if (hasUfc) {
                if (tokens.ufcFighterTokens.any { containsTokenBoundary(normLine, it) }) return true
                if (tokens.ufcEventTag != null && normLine.contains(tokens.ufcEventTag)) return true
            }
        }
        return false
    }

    private fun hasMatchingIndexedEpgLine(
        lines: List<IndexedEpgLine>,
        match: BestCineSportsMatch,
        tokens: IndexedMatchTokens,
    ): Boolean {
        for (entry in lines) {
            if (!matchesIndexedEpgLineContent(entry.normLine, match, tokens)) continue
            if (scoreEpgLineTime(entry.rawLine, entry.isNowLine, match.state, tokens.kickoffBrtMin) >= 0) {
                return true
            }
        }
        return false
    }

    /**
     * Filtra os jogos disponíveis pré-indexando os canais e linhas de EPG uma única vez,
     * evitando dezenas de milhares de regex/normalizações repetidas por frame no Android.
     * Mantém equivalência exata com `matches.filter { hasAvailableChannelForMatch(channels, it) }`.
     */
    fun filterAvailableMatches(
        channels: List<BestCineTvChannel>,
        matches: List<BestCineSportsMatch>,
    ): List<BestCineSportsMatch> {
        if (matches.isEmpty() || channels.isEmpty()) return matches

        val byExactKey = HashMap<String, BestCineTvChannel>(channels.size * 2)
        val keyedChannels = ArrayList<Pair<String, BestCineTvChannel>>(channels.size)
        val sportsEpgEntries = ArrayList<IndexedSportsEpgChannel>(channels.size / 4)

        for (ch in channels) {
            val key = plainChannelKey(ch.name)
            if (key.isNotEmpty()) {
                if (!byExactKey.containsKey(key)) {
                    byExactKey[key] = ch
                }
                keyedChannels += key to ch
            }
            if (ch.epgSummary.isNotBlank()) {
                val normChannel = foldPortugueseAccents("${ch.group} ${ch.name}").lowercase()
                if (!NON_SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel) &&
                    SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel)
                ) {
                    val lines = ch.epgSummary.lineSequence()
                        .map(String::trim)
                        .filter { line ->
                            line.isNotEmpty() &&
                                !line.startsWith("📺") &&
                                !line.startsWith("Canal ao vivo", ignoreCase = true)
                        }
                        .mapNotNull { line ->
                            val norm = foldPortugueseAccents(line).lowercase()
                            if (REPLAY_EPG_REGEX.containsMatchIn(norm)) null
                            else IndexedEpgLine(rawLine = line, normLine = norm, isNowLine = norm.contains("agora"))
                        }
                        .toList()
                    if (lines.isNotEmpty()) {
                        sportsEpgEntries += IndexedSportsEpgChannel(channel = ch, lines = lines)
                    }
                }
            }
        }

        val broadcastCache = HashMap<String, BestCineTvChannel?>()
        fun findIndexedBroadcast(broadcastName: String): BestCineTvChannel? {
            if (broadcastName.isBlank()) return null
            if (broadcastCache.containsKey(broadcastName)) return broadcastCache[broadcastName]

            val inner = PAREN_INNER_REGEX.find(broadcastName)?.groupValues?.getOrNull(1)?.trim()
            if (!inner.isNullOrEmpty()) {
                findIndexedBroadcast(inner)?.let {
                    broadcastCache[broadcastName] = it
                    return it
                }
                val outer = PAREN_INNER_REGEX.replace(broadcastName, "").trim()
                if (outer.isNotEmpty()) {
                    findIndexedBroadcast(outer)?.let {
                        broadcastCache[broadcastName] = it
                        return it
                    }
                }
            }

            val wanted = plainChannelKey(broadcastName)
            val resolved = if (wanted.isEmpty()) {
                null
            } else {
                byExactKey[wanted] ?: keyedChannels.firstOrNull { (candKey, _) ->
                    candKey.startsWith(wanted) &&
                        CHANNEL_VARIANT_SUFFIX_REGEX.matches(candKey.removePrefix(wanted))
                }?.second
            }
            broadcastCache[broadcastName] = resolved
            return resolved
        }

        return matches.filter { match ->
            val tokens = indexMatchTokens(match)
            if (sportsEpgEntries.any { hasMatchingIndexedEpgLine(it.lines, match, tokens) }) {
                return@filter true
            }
            match.broadcasts.any { broadcastName ->
                val matched = findIndexedBroadcast(broadcastName) ?: return@any false
                !auditBroadcastChannelAgainstEpg(matched, match).isConflictingNow
            }
        }
    }

    fun auditBroadcastChannelAgainstEpg(
        channel: BestCineTvChannel?,
        match: BestCineSportsMatch,
    ): BestCineBroadcastEpgAudit {
        if (channel == null || channel.epgSummary.isBlank()) {
            return BestCineBroadcastEpgAudit()
        }
        val kickoffBrtMin = if (match.kickoffMs > 0L) brtMinuteOfDay(match.kickoffMs) else null
        val hitLine = findMatchingEpgLineForMatch(channel.epgSummary, match, kickoffBrtMin)
        if (hitLine != null) {
            return BestCineBroadcastEpgAudit(isConfirmedByEpg = true)
        }
        if (match.state != BestCineMatchState.LIVE) {
            return BestCineBroadcastEpgAudit()
        }
        val currentTitle = extractCurrentEpgTitle(channel) ?: return BestCineBroadcastEpgAudit()
        if (isGenericEpgTitle(currentTitle, channel.name)) {
            return BestCineBroadcastEpgAudit()
        }
        return BestCineBroadcastEpgAudit(
            isConfirmedByEpg = false,
            isConflictingNow = true,
            currentProgramTitle = currentTitle,
        )
    }

    private fun extractCurrentEpgTitle(channel: BestCineTvChannel): String? {
        channel.epgWindow?.title?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val nowLine = channel.epgSummary.lineSequence()
            .map(String::trim)
            .firstOrNull { it.contains("agora", ignoreCase = true) }
            ?: return null
        val closeParenIdx = nowLine.indexOf(')')
        val colonIdx = if (closeParenIdx >= 0) {
            nowLine.indexOf(':', startIndex = closeParenIdx + 1)
        } else {
            nowLine.indexOf(':')
        }
        if (colonIdx < 0) return null
        return nowLine.substring(colonIdx + 1).trim().takeIf { it.isNotEmpty() }
    }

    private fun isGenericEpgTitle(title: String, channelName: String): Boolean {
        val normTitle = foldPortugueseAccents(title).lowercase().trim()
        if (normTitle.length < 3 || GENERIC_EPG_TITLE_REGEX.containsMatchIn(normTitle)) return true
        val titleKey = plainChannelKey(title)
        val chKey = plainChannelKey(channelName)
        if (titleKey.isNotEmpty() && chKey.isNotEmpty()) {
            if (titleKey == chKey) return true
            if (chKey.startsWith(titleKey) && CHANNEL_VARIANT_SUFFIX_REGEX.matches(chKey.removePrefix(titleKey))) return true
            if (titleKey.startsWith(chKey) && CHANNEL_VARIANT_SUFFIX_REGEX.matches(titleKey.removePrefix(chKey))) return true
        }
        return false
    }

    private fun findMatchingEpgLineForMatch(
        epgSummary: String,
        match: BestCineSportsMatch,
        kickoffBrtMin: Int?,
    ): String? {
        val lines = epgSummary.lineSequence()
            .map(String::trim)
            .filter { line ->
                line.isNotEmpty() &&
                    !line.startsWith("📺") &&
                    !line.startsWith("Canal ao vivo", ignoreCase = true)
            }
            .toList()
        if (lines.isEmpty()) return null

        var bestLine: String? = null
        var bestScore = -1
        for (line in lines) {
            val normLine = foldPortugueseAccents(line).lowercase()
            if (REPLAY_EPG_REGEX.containsMatchIn(normLine)) continue
            if (!matchesEpgLineContent(normLine, match)) continue

            val isNowLine = normLine.contains("agora")
            val timeScore = scoreEpgLineTime(line, isNowLine, match.state, kickoffBrtMin)
            if (timeScore < 0) continue

            val score = timeScore + if (isNowLine && match.state == BestCineMatchState.LIVE) 50 else 0
            if (score > bestScore) {
                bestScore = score
                bestLine = line
            }
        }
        return bestLine
    }

    private fun scoreEpgLineTime(
        line: String,
        isNowLine: Boolean,
        state: BestCineMatchState,
        kickoffBrtMin: Int?,
    ): Int {
        if (isNowLine && state == BestCineMatchState.LIVE) return 100
        if (kickoffBrtMin == null) return 10
        val m = EPG_LINE_TIME_REGEX.find(line) ?: return 10
        val sh = m.groupValues[1].toIntOrNull() ?: return 10
        val sm = m.groupValues[2].toIntOrNull() ?: return 10
        val eh = m.groupValues[3].toIntOrNull() ?: return 10
        val em = m.groupValues[4].toIntOrNull() ?: return 10
        if (sh !in 0..23 || sm !in 0..59 || eh !in 0..23 || em !in 0..59) return 10
        val startMin = sh * 60 + sm
        val endMin = eh * 60 + em
        val diffStart = signedMinuteDiff(startMin, kickoffBrtMin)
        val inWindow = isMinuteInWindow(kickoffBrtMin, startMin, endMin)
        if (inWindow || diffStart in -90..90) return 80
        if (diffStart in -150..240) return 30
        return -1
    }

    private fun signedMinuteDiff(a: Int, b: Int): Int {
        var d = (a - b) % 1440
        if (d > 720) d -= 1440
        if (d < -720) d += 1440
        return d
    }

    private fun isMinuteInWindow(target: Int, start: Int, end: Int): Boolean {
        val adjStart = (start - 30 + 1440) % 1440
        return if (end >= adjStart) {
            target in adjStart..end
        } else {
            target >= adjStart || target <= end
        }
    }

    private fun matchesEpgLineContent(
        normLine: String,
        match: BestCineSportsMatch,
    ): Boolean {
        if (match.sportCategory == BestCineSportCategory.AUTOMOBILISMO) {
            val hasF1 = normLine.contains("formula 1") || F1_WORD_REGEX.containsMatchIn(normLine) ||
                normLine.contains("grande premio")
            if (!hasF1) return false
            val keywords = significantTeamTokens("${match.title} ${match.league}")
            return keywords.isEmpty() || keywords.any { containsTokenBoundary(normLine, it) }
        }

        val homeName = match.home?.name.orEmpty()
        val awayName = match.away?.name.orEmpty()
        val homeTokens = significantTeamTokens(homeName)
        val awayTokens = significantTeamTokens(awayName)

        if (homeTokens.isNotEmpty() && awayTokens.isNotEmpty()) {
            val hasHome = homeTokens.any { containsTokenBoundary(normLine, it) }
            val hasAway = awayTokens.any { containsTokenBoundary(normLine, it) }
            if (hasHome && hasAway) return true
        }

        if (match.sportCategory == BestCineSportCategory.LUTAS) {
            val hasUfc = normLine.contains("ufc") || normLine.contains("mma")
            if (hasUfc) {
                val fighterTokens = (homeTokens + awayTokens).distinct()
                if (fighterTokens.any { containsTokenBoundary(normLine, it) }) return true
                val eventNum = UFC_EVENT_NUM_REGEX.find(foldPortugueseAccents(match.title).lowercase())
                if (eventNum != null && normLine.contains("ufc ${eventNum.groupValues[1]}")) return true
            }
        }

        return false
    }

    private fun containsTokenBoundary(haystack: String, needle: String): Boolean {
        if (needle.isEmpty()) return false
        var idx = haystack.indexOf(needle)
        while (idx >= 0) {
            val leftOk = idx == 0 || !haystack[idx - 1].isLetterOrDigit()
            val end = idx + needle.length
            val rightOk = end == haystack.length || !haystack[end].isLetterOrDigit()
            if (leftOk && rightOk) return true
            idx = haystack.indexOf(needle, idx + 1)
        }
        return false
    }

    private fun significantTeamTokens(teamName: String): List<String> {
        val folded = foldPortugueseAccents(teamName).lowercase().trim()
        if (folded.isEmpty()) return emptyList()
        val cleaned = folded.replace(NON_ALNUM_REGEX, " ").trim()
        val tokens = linkedSetOf<String>()
        if (cleaned.length >= 3) tokens += cleaned
        TEAM_EN_PT_ALIASES[cleaned]?.forEach { alias ->
            if (alias.length >= 3) tokens += alias
        }
        cleaned.split(' ')
            .filter { it.length >= 4 && it !in TEAM_NOISE_WORDS }
            .forEach { tokens += it }
        return tokens.toList()
    }

    private fun brtMinuteOfDay(utcMillis: Long): Int =
        ((((utcMillis / 60_000L) - 180L) % 1440L) + 1440L).toInt() % 1440

    internal fun formatChannelDisplayName(raw: String): String {
        return raw.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .joinToString(" ") { word ->
                val special = SPECIAL_CHANNEL_NAMES[word.lowercase()]
                when {
                    special != null -> special
                    word.uppercase() in UPPERCASE_WORDS || (word.length <= 3 && word.any { it.isDigit() }) -> word.uppercase()
                    else -> word.lowercase().replaceFirstChar { it.uppercase() }
                }
            }
    }

    internal fun foldPortugueseAccents(input: String): String = buildString(input.length) {
        for (ch in input) {
            append(
                when (ch) {
                    'á', 'à', 'â', 'ã', 'ä', 'å' -> 'a'
                    'Á', 'À', 'Â', 'Ã', 'Ä', 'Å' -> 'A'
                    'é', 'è', 'ê', 'ë' -> 'e'
                    'É', 'È', 'Ê', 'Ë' -> 'E'
                    'í', 'ì', 'î', 'ï' -> 'i'
                    'Í', 'Ì', 'Î', 'Ï' -> 'I'
                    'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
                    'Ó', 'Ò', 'Ô', 'Õ', 'Ö' -> 'O'
                    'ú', 'ù', 'û', 'ü' -> 'u'
                    'Ú', 'Ù', 'Û', 'Ü' -> 'U'
                    'ç' -> 'c'
                    'Ç' -> 'C'
                    'ñ' -> 'n'
                    'Ñ' -> 'N'
                    else -> ch
                },
            )
        }
    }

    private fun formatBrtHourMinute(utcMillis: Long): String {
        val totalMinutes = ((((utcMillis / 60_000L) - 180L) % 1440L) + 1440L) % 1440L
        val hh = (totalMinutes / 60L).toInt()
        val mm = (totalMinutes % 60L).toInt()
        return "${hh.toString().padStart(2, '0')}:${mm.toString().padStart(2, '0')}"
    }

    private fun parseIsoUtcMillis(text: String): Long? {
        if (text.length < 16) return null
        val y = text.substring(0, 4).toLongOrNull() ?: return null
        val m = text.substring(5, 7).toLongOrNull() ?: return null
        val d = text.substring(8, 10).toLongOrNull() ?: return null
        val hh = text.substring(11, 13).toLongOrNull() ?: return null
        val mm = text.substring(14, 16).toLongOrNull() ?: return null
        val ss = if (text.length >= 19 && text[16] == ':') text.substring(17, 19).toLongOrNull() ?: 0L else 0L
        val days = daysFromCivil(y, m, d)
        return days * 86_400_000L + (hh * 3600L + mm * 60L + ss) * 1000L
    }

    private fun daysFromCivil(year: Long, month: Long, day: Long): Long {
        val y = year - if (month <= 2) 1L else 0L
        val era = (if (y >= 0) y else y - 399L) / 400L
        val yoe = y - era * 400L
        val mp = month + if (month > 2) -3L else 9L
        val doy = (153L * mp + 2L) / 5L + day - 1L
        val doe = yoe * 365L + yoe / 4L - yoe / 100L + doy
        return era * 146_097L + doe - 719_468L
    }

    private fun extractFirstImgSrc(html: String): String? {
        val imgIdx = html.indexOf("<img")
        if (imgIdx < 0) return null
        return extractAttr(html.substring(imgIdx), "src")?.trim()?.takeIf { it.startsWith("http") }
    }

    private fun extractAttr(html: String, name: String): String? =
        sliceBetween(html, "$name=\"", "\"")

    private fun sliceBetween(text: String, start: String, end: String): String? {
        val fromIdx = text.indexOf(start)
        if (fromIdx < 0) return null
        val contentStart = fromIdx + start.length
        val toIdx = text.indexOf(end, contentStart)
        if (toIdx < 0) return null
        return text.substring(contentStart, toIdx)
    }

    private fun plainText(html: String): String {
        val stripped = buildString(html.length) {
            var inTag = false
            for (ch in html) {
                when {
                    ch == '<' -> inTag = true
                    ch == '>' -> inTag = false
                    !inTag -> append(ch)
                }
            }
        }
        return stripped
            .replace("&#39;", "'")
            .replace("&#039;", "'")
            .replace("&quot;", "\"")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    private fun JsonElement.jsonObjectOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.jsonArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement.stringOrNull(): String? = runCatching { this.jsonPrimitive.contentOrNull }.getOrNull()
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
}
