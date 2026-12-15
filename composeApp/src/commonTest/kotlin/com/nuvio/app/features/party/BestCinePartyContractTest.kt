package com.nuvio.app.features.party

import com.nuvio.app.core.deeplink.AppDeepLink
import com.nuvio.app.core.deeplink.parseAppDeepLink
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BestCinePartyContractTest {

    @Test
    fun sanitizeDisplayNameNeverExposesEmailAddresses() {
        assertEquals("Jeff", sanitizePartyDisplayName("Jeff"))
        assertEquals("usuario", sanitizePartyDisplayName("usuario@example.test"))
        assertEquals("Maria (maria)", sanitizePartyDisplayName("Maria (maria@example.test)"))
        assertEquals("Perfil Local", sanitizePartyDisplayName("   ", fallback = "Perfil Local"))
        assertEquals("BestCine", sanitizePartyDisplayName(null, fallback = ""))
        assertFalse(sanitizePartyDisplayName("contato@example.test").contains("@"))
    }

    @Test
    fun safeAvatarUrlAcceptsHttpsAndRejectsUnsafeSchemes() {
        assertTrue(isSafePartyAvatarUrl("https://lh3.googleusercontent.com/a/avatar-123"))
        assertFalse(isSafePartyAvatarUrl("http://api.example.test/avatar.png"))
        assertFalse(isSafePartyAvatarUrl("javascript:alert(1)"))
        assertFalse(isSafePartyAvatarUrl("https://api.example.test/bad \"quote"))
        assertFalse(isSafePartyAvatarUrl(null))
    }

    @Test
    fun partyErrorMappingCoversBestCinePlanAndAuthErrors() {
        assertEquals(PartyError.ApoiadorRequired, partyErrorOf("apoiador_required"))
        assertEquals(PartyError.ApoiadorQualityRequired, partyErrorOf("apoiador_quality_required"))
        assertEquals(PartyError.SignInRequired, partyErrorOf("sign_in_required"))
        assertEquals(PartyError.NotFound, partyErrorOf("party_not_found"))
        assertEquals(PartyError.Full, partyErrorOf("party_full"))
        assertEquals(PartyError.Removed, partyErrorOf("removed"))
        assertEquals(PartyError.Removed, partyErrorOf("not_host"))
        assertEquals(PartyError.Ended, partyErrorOf("party_ended"))
        assertEquals(PartyError.RateLimited, partyErrorOf("rate_limited"))
        assertEquals(PartyError.Unavailable, partyErrorOf("unavailable"))
        assertNull(partyErrorOf(null))
    }

    @Test
    fun buildWebSocketUrlConvertsHttpSchemesAndEncodesParameters() {
        val wss = PartyApi.buildWebSocketUrl(
            baseUrl = "https://api.example.test/",
            token = "bc_test_token_123",
            partyId = "party-1",
            memberId = "member-2",
        )
        assertEquals(
            "wss://api.example.test/ws/watch-party?token=bc_test_token_123&party_id=party-1&member_id=member-2",
            wss,
        )

        val ws = PartyApi.buildWebSocketUrl(
            baseUrl = "http://localhost:7000",
            token = "bc_local",
            partyId = "p1",
            memberId = "m1",
        )
        assertEquals(
            "ws://localhost:7000/ws/watch-party?token=bc_local&party_id=p1&member_id=m1",
            ws,
        )
    }

    @Test
    fun decodesBestCineStatusAndRestricted4kPreviewPayloads() {
        val statusJson = """
            {
              "ok": true,
              "enabled": true,
              "can_create": false,
              "mode": "apoiador",
              "max_members": 10,
              "display_name": "Carlos",
              "avatar_url": "https://api.example.test/avatar.jpg",
              "avatar_color": "#2563EB",
              "server_time_ms": 1730000000000
            }
        """.trimIndent()
        val status = PartyApi.json.decodeFromString(PartyServerStatus.serializer(), statusJson)
        assertTrue(status.ok)
        assertTrue(status.enabled)
        assertFalse(status.canCreate)
        assertEquals("apoiador", status.mode)
        assertEquals(10, status.maxMembers)
        assertEquals("Carlos", status.displayName)

        val previewJson = """
            {
              "media": {
                "type": "movie",
                "meta_id": "tt0133093",
                "meta_type": "movie",
                "title": "The Matrix",
                "source": { "name": "BestCine 4K Dublado" }
              },
              "host": {
                "id": "m-host",
                "display_name": "Ana",
                "avatar_color": "#7C3AED"
              },
              "members": 2,
              "max_members": 10,
              "required_quality": "4K",
              "can_join": false,
              "error": "apoiador_quality_required"
            }
        """.trimIndent()
        val preview = PartyApi.json.decodeFromString(PartyPreview.serializer(), previewJson)
        assertNotNull(preview.media)
        assertEquals("The Matrix", preview.media?.title)
        assertEquals("Ana", preview.host?.displayName)
        assertEquals("4K", preview.requiredQuality)
        assertFalse(preview.canJoin)
        assertEquals(PartyError.ApoiadorQualityRequired, partyErrorOf(preview.error))
    }

    @Test
    fun bestCinePartyInviteLinkAndDeepLinkRoundTrip() {
        val link = partyInviteLink("abc234")
        assertEquals("https://bestcine.github.io/party/?code=ABC234", link)
        assertEquals(AppDeepLink.Party("ABC234"), parseAppDeepLink(link))
        assertEquals(AppDeepLink.Party("ABC234"), parseAppDeepLink("https://bestcine.github.io/party/ABC234"))
        assertEquals(AppDeepLink.Party("ABC234"), parseAppDeepLink("bestcine://party/ABC234"))
    }

    @Test
    fun liveTvPartyMediaAndRestrictedGroupPreviewContract() {
        assertEquals(PartyError.ApoiadorChannelRequired, partyErrorOf("apoiador_channel_required"))

        val tvPreviewJson = """
            {
              "media": {
                "type": "tv",
                "meta_id": "bestcine_tv_42",
                "meta_type": "tv",
                "title": "Premiere Clubes",
                "tv_group": "Canais | Esportes"
              },
              "host": {
                "id": "m-host",
                "display_name": "Lucas"
              },
              "members": 1,
              "max_members": 10,
              "restricted_group": "Canais | Esportes",
              "can_join": false,
              "error": "apoiador_channel_required"
            }
        """.trimIndent()
        val preview = PartyApi.json.decodeFromString(PartyPreview.serializer(), tvPreviewJson)
        val media = preview.media
        assertNotNull(media)
        assertTrue(media.isLiveTv)
        assertEquals("Canais | Esportes", media.tvGroup)
        assertEquals("Canais | Esportes", preview.restrictedGroup)
        assertFalse(preview.canJoin)
        assertEquals(PartyError.ApoiadorChannelRequired, partyErrorOf(preview.error))

        val movieMedia = PartyMedia(type = "movie", metaId = "tt0133093", metaType = "movie", title = "Matrix")
        assertFalse(movieMedia.isLiveTv)
    }

    @Test
    fun partyAutoPlayFollowsHostSourceExactAndCascadeRespectingLanguage() {
        val dub1080 = StreamItem(
            name = "Servidor Ayla 1080p",
            description = "Dublado PT-BR",
            url = "https://stream.example.test/ayla-1080-dub.m3u8",
            addonId = "bestcine",
            addonName = "BestCine",
        )
        val leg1080 = StreamItem(
            name = "Servidor Zara 1080p",
            description = "Legendado PT-BR",
            url = "https://stream.example.test/zara-1080-leg.m3u8",
            addonId = "bestcine",
            addonName = "BestCine",
        )
        val dub720 = StreamItem(
            name = "Servidor Odin 720p",
            description = "Dublado",
            url = "https://stream.example.test/odin-720-dub.m3u8",
            addonId = "bestcine",
            addonName = "BestCine",
        )

        // 1. Exact match with enriched host source.name ("Servidor Ayla 1080p · Dublado PT-BR")
        val hostExact = PartySource(addonId = "bestcine", name = "Servidor Ayla 1080p · Dublado PT-BR")
        assertEquals(dub1080, selectPartyAutoPlayStream(hostExact, listOf(leg1080, dub720, dub1080), allowFallback = false))

        // 2. Host used a different 1080p Dublado server that isn't present -> steps down to 720p Dublado, never switches to Legendado PT-BR!
        val hostMissingDub1080 = PartySource(addonId = "bestcine", name = "Servidor Omega 1080p · Dublado")
        assertNull(selectPartyAutoPlayStream(hostMissingDub1080, listOf(leg1080, dub720), allowFallback = false))
        assertEquals(dub720, selectPartyAutoPlayStream(hostMissingDub1080, listOf(leg1080, dub720), allowFallback = true))

        // 3. Language detection never confuses "Legendado PT-BR" with Dublado
        assertEquals(PartyStreamLanguage.LEGENDADO, detectPartyStreamLanguage("1080p Legendado PT-BR"))
        assertEquals(PartyStreamLanguage.DUBLADO, detectPartyStreamLanguage("1080p Dublado PT-BR"))
    }
}
