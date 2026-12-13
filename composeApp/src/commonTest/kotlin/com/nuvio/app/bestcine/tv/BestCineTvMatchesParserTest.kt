package com.nuvio.app.bestcine.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BestCineTvMatchesParserTest {

    @Test
    fun parsesFutebolNaTvArticlesAndBroadcasts() {
        val html = """
            <div>
              <article class="match" data-slot="j1" data-ts="1796155200" data-status="live">
                <a href="/aovivo/x.html" class="m-link" aria-label="Internacional x RB Bragantino"></a>
                <div class="m-head"><img src="https://static.futebolnatv.com.br/br.png" alt=""><p><b>Brasileirão Série A</b> - Rodada 37</p></div>
                <div class="m-body">
                  <div class="m-time"><strong>49&#39;</strong> <small>18:30</small></div>
                  <div class="m-teams">
                    <div class="m-team "><img src="https://static.futebolnatv.com.br/int.png" alt="Internacional"><span class="m-name">Internacional</span><span class="m-score">1</span></div>
                    <div class="m-team "><img src="https://static.futebolnatv.com.br/rbb.png" alt="RB Bragantino"><span class="m-name">RB Bragantino</span><span class="m-score">0</span></div>
                  </div>
                </div>
                <div class="m-channels">
                  <span><b>PREMIERE 2</b></span>
                  <span><b>SPORTV</b></span>
                  <span><b>YOUTUBE</b> <small>(CAZÉTV)</small></span>
                  <span><b>SPORTV</b></span>
                </div>
              </article>
              <article class="match" data-slot="j2" data-ts="1796155200" data-status="upcoming">
                <div class="m-head"><p><b>Campeonato Inglês</b></p></div>
                <div class="m-body">
                  <div class="m-time"><strong>17:00</strong></div>
                  <div class="m-teams">
                    <div class="m-team "><span class="m-name">Coventry</span></div>
                    <div class="m-team "><span class="m-name">Ipswich</span></div>
                  </div>
                </div>
                <div class="m-channels">
                  <span><b>ESPN 4</b></span>
                  <span><b>DISNEY+</b></span>
                </div>
              </article>
              <article class="match" data-slot="j3" data-ts="1796144400" data-status="final">
                <div class="m-head"><p><b>Copa</b></p></div>
                <div class="m-body">
                  <div class="m-time"><strong>14:00</strong> <small>FIM</small></div>
                  <div class="m-teams">
                    <div class="m-team "><span class="m-name">Coritiba</span><span class="m-score">2</span></div>
                    <div class="m-team "><span class="m-name">Flamengo</span><span class="m-score">2</span></div>
                  </div>
                </div>
              </article>
            </div>
        """.trimIndent()

        val matches = BestCineTvMatchesParser.parseFutebolNaTvHtml(html)
        assertEquals(3, matches.size)

        val live = matches[0]
        assertEquals("fnt/j1", live.id)
        assertEquals(BestCineMatchState.LIVE, live.state)
        assertEquals("49'", live.statusLabel)
        assertEquals("Brasileirão Série A", live.league)
        assertEquals("Internacional", live.home?.name)
        assertEquals("1", live.home?.score)
        assertEquals("RB Bragantino", live.away?.name)
        assertEquals(listOf("Premiere 2", "SporTV", "YouTube (CazéTV)"), live.broadcasts)

        val upcoming = matches[1]
        assertEquals(BestCineMatchState.UPCOMING, upcoming.state)
        assertEquals("17:00", upcoming.kickoffLabel)
        assertEquals(listOf("ESPN 4", "Disney+"), upcoming.broadcasts)

        val finished = matches[2]
        assertEquals(BestCineMatchState.FINISHED, finished.state)
        assertEquals("FIM", finished.statusLabel)
        assertEquals("2", finished.home?.score)
    }

    @Test
    fun matchesBroadcastNamesAgainstUserChannels() {
        val channels = listOf(
            BestCineTvChannel("bc_1", "ESPN 4 FHD", "Canais | Esportes", null, null, ""),
            BestCineTvChannel("bc_2", "SporTV HD", "Canais | Esportes", null, null, ""),
            BestCineTvChannel("bc_3", "Globo SP", "Canais | Abertos", null, null, ""),
            BestCineTvChannel("bc_4", "CazéTV HD", "Canais | CazéTV", null, null, ""),
        )

        assertEquals("bc_1", BestCineTvMatchesParser.findMatchingChannel(channels, "ESPN 4")?.id)
        assertEquals("bc_2", BestCineTvMatchesParser.findMatchingChannel(channels, "SporTV")?.id)
        assertEquals("bc_3", BestCineTvMatchesParser.findMatchingChannel(channels, "Globo")?.id)
        assertEquals("bc_4", BestCineTvMatchesParser.findMatchingChannel(channels, "YouTube (CazéTV)")?.id)
        assertNull(BestCineTvMatchesParser.findMatchingChannel(channels, "Disney+"))
    }

    @Test
    fun parsesEspnScoreboardAndMatchesEpgChannels() {
        val jsonPayload = """
            {
              "leagues": [{"logos": [{"href": "https://cdn.example/bra.png"}]}],
              "events": [{
                "id": "777",
                "name": "São Paulo vs Grêmio",
                "date": "2026-12-01T23:00:00Z",
                "status": {"type": {"state": "in", "shortDetail": "67'"}},
                "competitions": [{
                  "competitors": [
                    {"homeAway": "home", "score": "2", "team": {"shortDisplayName": "São Paulo", "abbreviation": "SAO", "logo": "https://cdn.example/sp.png"}},
                    {"homeAway": "away", "score": "1", "team": {"shortDisplayName": "Grêmio", "abbreviation": "GRE", "logo": "https://cdn.example/gre.png"}}
                  ],
                  "broadcasts": [{"market": "national", "names": ["Premiere"]}]
                }]
              }]
            }
        """.trimIndent()

        val matches = BestCineTvMatchesParser.parseEspnScoreboardJson("soccer/bra.1", "Brasileirão Série A", jsonPayload)
        assertEquals(1, matches.size)
        val match = matches.first()
        assertEquals("soccer/bra.1/777", match.id)
        assertEquals("20:00", match.kickoffLabel)
        assertEquals("2", match.home?.score)
        assertTrue(match.broadcasts.isEmpty()) // ESPN API não chuta canais BR sem confirmação no EPG

        val channels = listOf(
            BestCineTvChannel("bc_p", "Premiere Clube", "Canais | Premiere", null, null, "🔴 Agora (19:45–22:00): São Paulo x Grêmio"),
            BestCineTvChannel("bc_r", "ESPN 5", "Canais | Esportes", null, null, "🔴 Agora (19:45–22:00): VT - São Paulo x Grêmio"),
            BestCineTvChannel("bc_n", "Globo News", "Canais | Notícias", null, null, "🔴 Agora (19:00–21:00): São Paulo e Grêmio na política"),
        )
        val epgHits = BestCineTvMatchesParser.findEpgChannelsForMatch(channels, match)
        assertEquals(1, epgHits.size)
        assertNotNull(epgHits.firstOrNull { it.id == "bc_p" })
        assertTrue(epgHits.none { it.id == "bc_r" })
        assertTrue(epgHits.none { it.id == "bc_n" })
    }

    @Test
    fun parsesMultiSportNbaUfcAndF1FilteringByBrtTodayOrLive() {
        // 2026-12-02 15:00Z == 12:00 BRT
        val nowMs = 1796223600_000L

        val nbaPayload = """
            {
              "events": [
                {
                  "id": "nba1",
                  "name": "Pistons vs Celtics",
                  "date": "2026-12-02T23:30:00Z",
                  "status": {"type": {"state": "pre", "shortDetail": "20:30"}},
                  "competitions": [{
                    "competitors": [
                      {"homeAway": "home", "team": {"shortDisplayName": "Pistons", "abbreviation": "DET"}},
                      {"homeAway": "away", "team": {"shortDisplayName": "Celtics", "abbreviation": "BOS"}}
                    ]
                  }]
                },
                {
                  "id": "nba_tomorrow",
                  "name": "Lakers vs Heat",
                  "date": "2026-12-04T01:00:00Z",
                  "status": {"type": {"state": "pre", "shortDetail": "22:00"}},
                  "competitions": [{
                    "competitors": [
                      {"homeAway": "home", "team": {"shortDisplayName": "Lakers", "abbreviation": "LAL"}},
                      {"homeAway": "away", "team": {"shortDisplayName": "Heat", "abbreviation": "MIA"}}
                    ]
                  }]
                }
              ]
            }
        """.trimIndent()

        val nba = BestCineTvMatchesParser.parseEspnScoreboardJson(
            leaguePath = "basketball/nba",
            leagueLabel = "NBA",
            payload = nbaPayload,
            sportCategory = BestCineSportCategory.BASQUETE,
            filterTodayOrLive = true,
            nowEpochMs = nowMs,
        )
        assertEquals(1, nba.size)
        assertEquals(BestCineSportCategory.BASQUETE, nba.first().sportCategory)
        assertEquals("Pistons", nba.first().home?.name)
        assertTrue(nba.first().broadcasts.isEmpty())

        val epgNbaChannels = listOf(
            BestCineTvChannel(
                "bc_espn3",
                "ESPN 3",
                "Canais | Esportes",
                null,
                null,
                "🔴 Agora (19:00–20:30): SportsCenter\n📅 20:30–23:00 · NBA: Detroit Pistons x Boston Celtics - Ao Vivo",
            ),
            BestCineTvChannel(
                "bc_espn1",
                "ESPN",
                "Canais | Esportes",
                null,
                null,
                "🔴 Agora (20:00–22:00): Linha de Passe",
            ),
        )
        val nbaHits = BestCineTvMatchesParser.findEpgChannelHitsForMatch(epgNbaChannels, nba.first())
        assertEquals(1, nbaHits.size)
        assertEquals("bc_espn3", nbaHits.first().channel.id)

        val ufcPayload = """
            {
              "events": [{
                "id": "ufc999",
                "name": "UFC Fight Night",
                "competitions": [
                  {
                    "id": "fight1",
                    "date": "2026-12-02T22:00:00Z",
                    "status": {"type": {"state": "in", "shortDetail": "R2 3:10"}},
                    "competitors": [
                      {"athlete": {"displayName": "Charles Oliveira", "shortName": "C. Oliveira", "flag": {"href": "https://cdn.example/bra.png"}}},
                      {"athlete": {"displayName": "Max Holloway", "shortName": "M. Holloway"}}
                    ]
                  }
                ]
              }]
            }
        """.trimIndent()

        val ufc = BestCineTvMatchesParser.parseEspnScoreboardJson(
            leaguePath = "mma/ufc",
            leagueLabel = "UFC",
            payload = ufcPayload,
            sportCategory = BestCineSportCategory.LUTAS,
            filterTodayOrLive = true,
            nowEpochMs = nowMs,
        )
        assertEquals(1, ufc.size)
        assertEquals(BestCineSportCategory.LUTAS, ufc.first().sportCategory)
        assertEquals("Charles Oliveira", ufc.first().home?.name)
        assertEquals("Max Holloway", ufc.first().away?.name)
        assertTrue(ufc.first().broadcasts.isEmpty())

        val f1Payload = """
            {
              "events": [{
                "id": "f1_1",
                "name": "Grande Prêmio do Brasil",
                "shortName": "GP Brasil",
                "competitions": [
                  {
                    "id": "race1",
                    "date": "2026-12-02T17:00:00Z",
                    "type": {"abbreviation": "Race"},
                    "status": {"type": {"state": "pre", "shortDetail": "14:00"}},
                    "competitors": [
                      {"athlete": {"displayName": "Gabriel Bortoleto", "shortName": "G. Bortoleto"}}
                    ]
                  }
                ]
              }]
            }
        """.trimIndent()

        val f1 = BestCineTvMatchesParser.parseEspnScoreboardJson(
            leaguePath = "racing/f1",
            leagueLabel = "Fórmula 1",
            payload = f1Payload,
            sportCategory = BestCineSportCategory.AUTOMOBILISMO,
            filterTodayOrLive = true,
            nowEpochMs = nowMs,
        )
        assertEquals(1, f1.size)
        assertEquals(BestCineSportCategory.AUTOMOBILISMO, f1.first().sportCategory)
        assertEquals("Fórmula 1 · Corrida", f1.first().league)
        assertEquals("Grande Prêmio do Brasil", f1.first().home?.name)
        assertTrue(f1.first().broadcasts.isEmpty())

        val f1Channels = listOf(
            BestCineTvChannel("bc_band", "Band SP", "Canais | Abertos", null, null, "📅 14:00–16:00 · Fórmula 1: Grande Prêmio do Brasil - Corrida"),
            BestCineTvChannel("bc_sbt", "SBT", "Canais | Abertos", null, null, "📅 14:00–16:00 · Domingo Legal"),
        )
        val f1Hits = BestCineTvMatchesParser.findEpgChannelsForMatch(f1Channels, f1.first())
        assertEquals(1, f1Hits.size)
        assertEquals("bc_band", f1Hits.first().id)

        // Auditoria de conflito ao vivo vs EPG genérico
        val liveMatch = BestCineSportsMatch(
            id = "fnt/live1",
            league = "Brasileirão",
            title = "Flamengo x Palmeiras",
            state = BestCineMatchState.LIVE,
            home = BestCineSportsTeam("Flamengo", "FLA"),
            away = BestCineSportsTeam("Palmeiras", "PAL"),
            broadcasts = listOf("Globo", "Premiere 2"),
            broadcastsFromBrazilianGuide = true,
        )
        val globoOther = BestCineTvChannel("bc_g", "Globo SP", "Canais | Abertos", null, null, "🔴 Agora (20:30–21:30): Jornal Nacional")
        val premiereGeneric = BestCineTvChannel("bc_p2", "Premiere 2", "Canais | Esportes", null, null, "🔴 Agora (20:00–22:00): Premiere 2")
        val auditGlobo = BestCineTvMatchesParser.auditBroadcastChannelAgainstEpg(globoOther, liveMatch)
        val auditPrem2 = BestCineTvMatchesParser.auditBroadcastChannelAgainstEpg(premiereGeneric, liveMatch)
        assertTrue(auditGlobo.isConflictingNow)
        assertEquals("Jornal Nacional", auditGlobo.currentProgramTitle)
        assertTrue(!auditPrem2.isConflictingNow)

        // Só exibe jogos que possuem canal disponível na grade do usuário
        val noChannelNba = nba.first()
        assertTrue(!BestCineTvMatchesParser.hasAvailableChannelForMatch(listOf(globoOther), noChannelNba))
        assertTrue(BestCineTvMatchesParser.hasAvailableChannelForMatch(epgNbaChannels, noChannelNba))
        val disneyCh = BestCineTvChannel("bc_d1", "Disney Plus 1", "Canais | Disney Plus", null, null, "")
        assertEquals("bc_d1", BestCineTvMatchesParser.findMatchingChannel(listOf(disneyCh), "Disney+")?.id)

        // Filtro pré-indexado mantém equivalência exata com hasAvailableChannelForMatch
        val allTestChannels = epgNbaChannels + f1Channels + listOf(globoOther, premiereGeneric, disneyCh)
        val allTestMatches = listOf(noChannelNba, f1.first(), liveMatch)
        val expectedAvailable = allTestMatches.filter {
            BestCineTvMatchesParser.hasAvailableChannelForMatch(allTestChannels, it)
        }
        val indexedAvailable = BestCineTvMatchesParser.filterAvailableMatches(allTestChannels, allTestMatches)
        assertEquals(expectedAvailable.map { it.id }, indexedAvailable.map { it.id })
    }

    @Test
    fun parsesDynamicSportPillsFromServerPayload() {
        val payload = """
            {
              "ok": true,
              "categories": [
                {"id": "futebol", "label": "Futebol", "icon": "⚽"},
                {"id": "beisebol", "label": "Beisebol", "icon": "⚾"},
                {"id": "automobilismo", "label": "Corridas", "icon": "🏁"}
              ],
              "matches": [
                {
                  "id": "m1",
                  "sport": "beisebol",
                  "league": "MLB",
                  "title": "Yankees x Dodgers",
                  "state": "upcoming",
                  "kickoffLabel": "20:00",
                  "home": {"name": "Yankees", "shortName": "NYY"},
                  "away": {"name": "Dodgers", "shortName": "LAD"},
                  "broadcasts": ["ESPN 2"]
                },
                {
                  "id": "m2",
                  "sport": "esports",
                  "sportLabel": "eSports",
                  "sportIcon": "🎮",
                  "league": "CBLOL",
                  "title": "LOUD x paiN",
                  "state": "live",
                  "statusLabel": "AO VIVO",
                  "home": {"name": "LOUD", "shortName": "LOUD"},
                  "away": {"name": "paiN", "shortName": "PNG"},
                  "broadcasts": ["SporTV 3"]
                }
              ]
            }
        """.trimIndent()

        val result = BestCineTvMatchesParser.parseBestCineServerMatchesPayload(payload)
        assertTrue(result != null)
        assertEquals(BestCineMatchesSource.BESTCINE_SERVER, result.source)
        assertEquals(listOf("futebol", "beisebol", "automobilismo", "esports"), result.sportPills.map { it.id })
        assertEquals("Corridas", result.sportPills[2].label)
        assertEquals("🎮", result.sportPills[3].icon)
        assertEquals("beisebol", result.matches[0].sportKey)
        assertEquals("⚾", result.matches[0].sportIcon)
        assertEquals("esports", result.matches[1].sportKey)
        assertEquals("eSports", result.matches[1].sportLabel)
    }
}
