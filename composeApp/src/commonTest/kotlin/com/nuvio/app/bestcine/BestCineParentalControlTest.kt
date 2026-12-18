package com.nuvio.app.bestcine

import com.nuvio.app.bestcine.tv.BestCineTvChannel
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.PosterShape
import com.nuvio.app.features.profiles.NuvioProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BestCineParentalControlTest {

    @Test
    fun `parses Brazilian, US Movie, US TV and European age ratings accurately`() {
        assertEquals(0, BestCineParentalControl.parseAgeRatingToMinAge("L"))
        assertEquals(0, BestCineParentalControl.parseAgeRatingToMinAge("Livre"))
        assertEquals(0, BestCineParentalControl.parseAgeRatingToMinAge("G"))
        assertEquals(0, BestCineParentalControl.parseAgeRatingToMinAge("TV-Y"))
        assertEquals(0, BestCineParentalControl.parseAgeRatingToMinAge("TV-G"))
        assertEquals(7, BestCineParentalControl.parseAgeRatingToMinAge("TV-Y7"))
        assertEquals(10, BestCineParentalControl.parseAgeRatingToMinAge("10"))
        assertEquals(10, BestCineParentalControl.parseAgeRatingToMinAge("PG"))
        assertEquals(10, BestCineParentalControl.parseAgeRatingToMinAge("TV-PG"))
        assertEquals(12, BestCineParentalControl.parseAgeRatingToMinAge("12+"))
        assertEquals(12, BestCineParentalControl.parseAgeRatingToMinAge("PG-13"))
        assertEquals(14, BestCineParentalControl.parseAgeRatingToMinAge("14"))
        assertEquals(14, BestCineParentalControl.parseAgeRatingToMinAge("TV-14"))
        assertEquals(16, BestCineParentalControl.parseAgeRatingToMinAge("16"))
        assertEquals(16, BestCineParentalControl.parseAgeRatingToMinAge("R"))
        assertEquals(18, BestCineParentalControl.parseAgeRatingToMinAge("18+"))
        assertEquals(18, BestCineParentalControl.parseAgeRatingToMinAge("TV-MA"))
        assertEquals(18, BestCineParentalControl.parseAgeRatingToMinAge("NC-17"))
        assertNull(BestCineParentalControl.parseAgeRatingToMinAge("NR"))
        assertNull(BestCineParentalControl.parseAgeRatingToMinAge(""))
    }

    @Test
    fun `primary profile is never restricted and unrestricted profiles allow all content`() {
        val primary = NuvioProfile(
            profileIndex = 1,
            name = "Pai",
            parentalControlEnabled = true,
            parentalMaxAge = 0,
        )
        assertEquals(ParentalAgeLimit.UNRESTRICTED, BestCineParentalControl.ageLimitFor(primary))
        assertFalse(BestCineParentalControl.isRestricted(primary))
        assertTrue(BestCineParentalControl.canManageAddons(primary))
        assertTrue(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.UNRESTRICTED,
                ageRating = "18",
                genres = listOf("Terror", "Crime"),
            ),
        )
    }

    @Test
    fun `secondary profile with parental control blocks addons and enforces max age`() {
        val child10 = NuvioProfile(
            profileIndex = 2,
            name = "Filho",
            parentalControlEnabled = true,
            parentalMaxAge = 10,
        )
        assertEquals(ParentalAgeLimit.AGE_10, BestCineParentalControl.ageLimitFor(child10))
        assertTrue(BestCineParentalControl.isRestricted(child10))
        assertFalse(BestCineParentalControl.canManageAddons(child10))
        assertFalse(BestCineParentalControl.canModifySensitiveSettings(child10))

        // Allowed for 10 anos
        assertTrue(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = "L",
                genres = listOf("Animação", "Família"),
            ),
        )
        assertTrue(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = "PG",
                genres = listOf("Aventura"),
            ),
        )

        // Blocked for 10 anos
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = "12",
                genres = listOf("Aventura"),
            ),
        )
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = "16",
                genres = listOf("Ação"),
            ),
        )
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = "TV-MA",
                genres = listOf("Drama"),
            ),
        )
        // Unknown rating with Horror genre must be blocked
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = null,
                genres = listOf("Terror"),
            ),
        )
        // Strict unknown rating blocks untagged titles for <= 10
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.LIVRE,
                ageRating = null,
                genres = emptyList(),
                strictUnknownRating = true,
            ),
        )
        // Strict unknown rating blocks unrated adult comedy/action/adventure (e.g., Deadpool / Violent Night / Runner)
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = null,
                genres = listOf("Comédia", "Ação"),
                strictUnknownRating = true,
            ),
        )
        assertFalse(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = null,
                genres = listOf("Aventura"),
                strictUnknownRating = true,
            ),
        )
        assertTrue(
            BestCineParentalControl.isContentAllowed(
                ageLimit = ParentalAgeLimit.AGE_10,
                ageRating = null,
                genres = listOf("Animação", "Família"),
                strictUnknownRating = true,
            ),
        )
    }

    @Test
    fun `tmdb discover filter injects BR certification and excludes mature genres`() {
        val movieQuery = linkedMapOf<String, String>()
        BestCineParentalControl.applyTmdbDiscoverFilter(
            query = movieQuery,
            isSeries = false,
            ageLimit = ParentalAgeLimit.AGE_10,
        )
        assertEquals("false", movieQuery["include_adult"])
        assertEquals("BR", movieQuery["certification_country"])
        assertEquals("10", movieQuery["certification.lte"])
        assertTrue(movieQuery["without_genres"].orEmpty().contains("27"))

        val seriesQuery = linkedMapOf<String, String>()
        BestCineParentalControl.applyTmdbDiscoverFilter(
            query = seriesQuery,
            isSeries = true,
            ageLimit = ParentalAgeLimit.AGE_10,
        )
        assertEquals("10762|10751", seriesQuery["with_genres"])

        val adultQuery = linkedMapOf<String, String>()
        BestCineParentalControl.applyTmdbDiscoverFilter(
            query = adultQuery,
            isSeries = false,
            ageLimit = ParentalAgeLimit.UNRESTRICTED,
        )
        assertNull(adultQuery["certification.lte"])
        assertNull(adultQuery["without_genres"])
    }

    @Test
    fun `live tv kids filter keeps only children channels`() {
        fun ch(id: String, name: String, group: String) = BestCineTvChannel(
            id = id,
            name = name,
            group = group,
            logoUrl = null,
            backgroundUrl = null,
            epgSummary = "",
        )
        val channels = listOf(
            ch("1", "Cartoon Network", "Infantil"),
            ch("2", "Discovery Kids", "Variedades"),
            ch("3", "Gloobinho", "Abertos"),
            ch("4", "HBO", "Filmes"),
            ch("5", "Combate UFC", "Esportes"),
            ch("6", "CNN Brasil", "Notícias"),
            ch("7", "Canal Adulto XXX", "Infantil"),
        )

        val filtered = BestCineParentalControl.filterTvChannels(channels, ParentalAgeLimit.AGE_10)
        assertEquals(listOf("Cartoon Network", "Discovery Kids", "Gloobinho"), filtered.map { it.name })

        // Adult profile keeps all channels untouched
        val adultChannels = BestCineParentalControl.filterTvChannels(channels, ParentalAgeLimit.UNRESTRICTED)
        assertEquals(channels.size, adultChannels.size)
    }

    @Test
    fun `filterMetaPreviews removes inappropriate items for kids profile`() {
        val items = listOf(
            MetaPreview(
                id = "tt1",
                type = "movie",
                name = "Toy Story",
                posterShape = PosterShape.Poster,
                ageRating = "L",
                genres = listOf("Animação", "Família"),
            ),
            MetaPreview(
                id = "tt2",
                type = "movie",
                name = "Invocação do Mal",
                posterShape = PosterShape.Poster,
                ageRating = "14",
                genres = listOf("Terror"),
            ),
            MetaPreview(
                id = "tt3",
                type = "series",
                name = "Série 18+",
                posterShape = PosterShape.Poster,
                ageRating = "18",
                genres = listOf("Crime"),
            ),
        )

        val filtered = BestCineParentalControl.filterMetaPreviews(items, ParentalAgeLimit.AGE_12)
        assertEquals(listOf("Toy Story"), filtered.map { it.name })
    }

    @Test
    fun `remote profile pull preserves local parental control and forces plugins disabled`() {
        val local = listOf(
            NuvioProfile(
                profileIndex = 1,
                name = "Principal",
                parentalControlEnabled = true,
                parentalMaxAge = 10,
            ),
            NuvioProfile(
                profileIndex = 2,
                name = "Kids",
                parentalControlEnabled = true,
                parentalMaxAge = 10,
            ),
        )
        val remote = listOf(
            NuvioProfile(
                profileIndex = 1,
                name = "Jeff",
                usesPrimaryAddons = true,
                usesPrimaryPlugins = true,
                parentalControlEnabled = false,
                parentalMaxAge = 18,
            ),
            NuvioProfile(
                profileIndex = 2,
                name = "Lucas Kids",
                usesPrimaryAddons = true,
                usesPrimaryPlugins = true,
                parentalControlEnabled = true,
                parentalMaxAge = 10,
            ),
            NuvioProfile(
                profileIndex = 3,
                name = "Convidado",
                usesPrimaryAddons = false,
                usesPrimaryPlugins = true,
            ),
        )

        val merged = com.nuvio.app.features.profiles.ProfileRepository
            .mergeRemoteProfilesPreservingLocalParental(remote, local)

        assertEquals(3, merged.size)
        // Profile 1 nunca fica restrito e nunca habilita plugins
        assertEquals("Jeff", merged[0].name)
        assertFalse(merged[0].parentalControlEnabled)
        assertEquals(18, merged[0].parentalMaxAge)
        assertFalse(merged[0].usesPrimaryPlugins)

        // Profile 2 atualiza nome da nuvem mas preserva Controle Parental local e desativa plugins
        assertEquals("Lucas Kids", merged[1].name)
        assertTrue(merged[1].parentalControlEnabled)
        assertEquals(10, merged[1].parentalMaxAge)
        assertFalse(merged[1].usesPrimaryPlugins)

        // Profile 3 novo vem livre e com plugins desativados
        assertEquals("Convidado", merged[2].name)
        assertFalse(merged[2].parentalControlEnabled)
        assertEquals(18, merged[2].parentalMaxAge)
        assertFalse(merged[2].usesPrimaryPlugins)
    }

    @Test
    fun `remote profile push converts BestCine local avatar_id into avatar_url to avoid Supabase FK 23503`() {
        val localAvatarPayload = com.nuvio.app.features.profiles.ProfilePushPayload(
            profileIndex = 2,
            name = "Teste Sync",
            avatarColorHex = "#FFB300",
            usesPrimaryAddons = true,
            usesPrimaryPlugins = true,
            avatarId = "bc_emoji_1",
            avatarUrl = null,
            parentalControlEnabled = true,
            parentalMaxAge = 10,
        )
        val remoteLocal = com.nuvio.app.features.profiles.ProfileRepository
            .toRemoteProfilePushPayload(localAvatarPayload)

        assertNull(remoteLocal.avatarId)
        assertEquals(
            "https://api.dicebear.com/9.x/fun-emoji/png?seed=Popcorn&size=256",
            remoteLocal.avatarUrl,
        )
        assertFalse(remoteLocal.usesPrimaryPlugins)
        assertTrue(remoteLocal.parentalControlEnabled)
        assertEquals(10, remoteLocal.parentalMaxAge)

        val nuvioNativePayload = com.nuvio.app.features.profiles.ProfilePushPayload(
            profileIndex = 1,
            name = "jeffz",
            avatarColorHex = "#0060F8",
            usesPrimaryAddons = false,
            usesPrimaryPlugins = true,
            avatarId = "avatar_aang",
            avatarUrl = null,
        )
        val remoteNative = com.nuvio.app.features.profiles.ProfileRepository
            .toRemoteProfilePushPayload(nuvioNativePayload)

        assertEquals("avatar_aang", remoteNative.avatarId)
        assertNull(remoteNative.avatarUrl)
        assertFalse(remoteNative.usesPrimaryPlugins)
    }
}
