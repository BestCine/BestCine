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
        "esport|sport|futebol|sportv|premiere|espn|caze|combate|tnt|band|globo|sbt|record|dazn|nba|ufc|disney|paramount|redetv|prime",
    )
    private val NON_SPORTS_CHANNEL_HINT_REGEX = Regex(
        "globo\\s*news|band\\s*news|cnn|noticias|jornal",
    )

    private val TEAM_NOISE_WORDS = setOf(
        "fc", "sc", "ec", "ac", "cf", "cr", "ca", "cd", "se", "aa", "ad",
        "club", "clube", "athletic", "atletico", "sport", "esporte", "real",
        "city", "united", "sao", "santa", "santo", "novo", "nova", "rb",
    )

    suspend fun fetchDailyMatches(nowEpochMs: Long = bestCineCurrentTimeMillis()): BestCineMatchesResult = coroutineScope {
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
            filterTodayOrLive = false,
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

        val state = when (extractAttr(article, "data-status")?.trim()?.lowercase()) {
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

                val rawBroadcasts = parseEspnBroadcasts(comp)
                val broadcasts = if (sportCategory == BestCineSportCategory.FUTEBOL) {
                    rawBroadcasts
                } else {
                    resolveBrBroadcastsForSport(sportCategory, rawBroadcasts)
                }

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

    private fun resolveBrBroadcastsForSport(
        sportCategory: BestCineSportCategory,
        espnBroadcasts: List<String>,
    ): List<String> {
        val defaults = when (sportCategory) {
            BestCineSportCategory.BASQUETE -> listOf("ESPN", "ESPN 2", "BandSports")
            BestCineSportCategory.LUTAS -> listOf("UFC Fight Pass", "Combate", "Band")
            BestCineSportCategory.AUTOMOBILISMO -> listOf("Band", "BandSports")
            BestCineSportCategory.FUTEBOL_AMERICANO -> listOf("ESPN", "ESPN 2", "RedeTV", "CazéTV")
            BestCineSportCategory.TENIS -> listOf("ESPN", "ESPN 2", "ESPN 3")
            BestCineSportCategory.FUTEBOL -> emptyList()
        }
        val filteredEspn = espnBroadcasts.filter { raw ->
            val lower = raw.lowercase()
            SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(lower)
        }
        val merged = linkedSetOf<String>()
        merged.addAll(defaults)
        merged.addAll(filteredEspn)
        return merged.toList()
    }

    private fun isBrtTodayOrLive(
        utcMillis: Long,
        state: BestCineMatchState,
        nowEpochMs: Long,
    ): Boolean {
        if (state == BestCineMatchState.LIVE) return true
        if (utcMillis <= 0L) return false
        return brtEpochDay(utcMillis) == brtEpochDay(nowEpochMs)
    }

    private fun brtEpochDay(utcMillis: Long): Long {
        val shifted = utcMillis - 3L * 3_600_000L
        var q = shifted / 86_400_000L
        if (shifted < 0L && q * 86_400_000L != shifted) q--
        return q
    }

    private fun parseEspnBroadcasts(comp: JsonObject): List<String> {
        val ranked = mutableListOf<Pair<Int, String>>()
        comp["broadcasts"]?.jsonArrayOrNull().orEmpty().forEach { bEl ->
            val b = bEl.jsonObjectOrNull() ?: return@forEach
            val rank = if (b["market"]?.stringOrNull() == "national") 0 else 1
            b["names"]?.jsonArrayOrNull().orEmpty().forEach { nameEl ->
                nameEl.stringOrNull()?.let { ranked += rank to it }
            }
        }
        if (ranked.isEmpty()) {
            comp["geoBroadcasts"]?.jsonArrayOrNull().orEmpty().forEach { gEl ->
                val g = gEl.jsonObjectOrNull() ?: return@forEach
                val marketType = g["market"]?.jsonObjectOrNull()?.get("type")?.stringOrNull()
                val rank = if (marketType.equals("national", ignoreCase = true)) 0 else 1
                g["media"]?.jsonObjectOrNull()?.get("shortName")?.stringOrNull()?.let {
                    ranked += rank to it
                }
            }
        }
        val seen = hashSetOf<String>()
        return ranked.sortedBy { it.first }
            .map { it.second }
            .filter { seen.add(it.lowercase()) }
    }

    fun plainChannelKey(name: String): String {
        val folded = foldPortugueseAccents(name).lowercase()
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
    ): List<BestCineTvChannel> {
        val homeName = match.home?.name ?: return emptyList()
        val awayName = match.away?.name ?: return emptyList()
        val homeTokens = significantTeamTokens(homeName)
        val awayTokens = significantTeamTokens(awayName)
        if (homeTokens.isEmpty() || awayTokens.isEmpty()) return emptyList()

        return channels.filter { ch ->
            if (ch.epgSummary.isBlank()) return@filter false
            val normChannel = foldPortugueseAccents("${ch.group} ${ch.name}").lowercase()
            if (NON_SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel)) return@filter false
            if (!SPORTS_CHANNEL_HINT_REGEX.containsMatchIn(normChannel)) return@filter false
            val normEpg = foldPortugueseAccents(ch.epgSummary).lowercase()
            homeTokens.any { normEpg.contains(it) } && awayTokens.any { normEpg.contains(it) }
        }
    }

    private fun significantTeamTokens(teamName: String): List<String> {
        val folded = foldPortugueseAccents(teamName).lowercase()
        val full = folded.trim()
        val words = folded.split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 && it !in TEAM_NOISE_WORDS }
        return (listOf(full) + words).distinct().filter { it.length >= 3 }
    }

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
