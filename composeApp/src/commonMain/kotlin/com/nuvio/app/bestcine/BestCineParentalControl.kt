package com.nuvio.app.bestcine

import com.nuvio.app.bestcine.tv.BestCineTvChannel
import com.nuvio.app.features.catalog.CatalogTarget
import com.nuvio.app.features.home.BUILTIN_CINEMETA_MANIFEST_URL
import com.nuvio.app.features.home.HomeCatalogSection
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tmdb.TmdbSettingsRepository

enum class ParentalAgeLimit(
    val maxAge: Int,
    val badge: String,
    val label: String,
    val shortLabel: String,
    val description: String,
    val tmdbBrCert: String?,
) {
    LIVRE(
        maxAge = 0,
        badge = "L",
        label = "Livre (L)",
        shortLabel = "Livre",
        description = "Apenas filmes e séries livres para todas as idades + canais infantis.",
        tmdbBrCert = "L",
    ),
    AGE_10(
        maxAge = 10,
        badge = "10",
        label = "Até 10 anos",
        shortLabel = "10 anos",
        description = "Conteúdo classificado até 10 anos + canais infantis.",
        tmdbBrCert = "10",
    ),
    AGE_12(
        maxAge = 12,
        badge = "12",
        label = "Até 12 anos",
        shortLabel = "12 anos",
        description = "Conteúdo classificado até 12 anos + canais infantis.",
        tmdbBrCert = "12",
    ),
    AGE_14(
        maxAge = 14,
        badge = "14",
        label = "Até 14 anos",
        shortLabel = "14 anos",
        description = "Conteúdo classificado até 14 anos + canais infantis.",
        tmdbBrCert = "14",
    ),
    AGE_16(
        maxAge = 16,
        badge = "16",
        label = "Até 16 anos",
        shortLabel = "16 anos",
        description = "Conteúdo classificado até 16 anos + canais infantis.",
        tmdbBrCert = "16",
    ),
    UNRESTRICTED(
        maxAge = 18,
        badge = "18+",
        label = "Sem restrição (18+)",
        shortLabel = "Adulto",
        description = "Acesso livre a todo o catálogo, TV ao vivo e gerenciamento de addons.",
        tmdbBrCert = null,
    ),
    ;

    val isRestricted: Boolean
        get() = this != UNRESTRICTED

    companion object {
        val restrictedChoices: List<ParentalAgeLimit> = listOf(
            LIVRE,
            AGE_10,
            AGE_12,
            AGE_14,
            AGE_16,
        )

        fun fromMaxAge(maxAge: Int?): ParentalAgeLimit =
            when {
                maxAge == null || maxAge >= 18 -> UNRESTRICTED
                maxAge <= 0 -> LIVRE
                maxAge <= 10 -> AGE_10
                maxAge <= 12 -> AGE_12
                maxAge <= 14 -> AGE_14
                else -> AGE_16
            }
    }
}

object BestCineParentalControl {
    private val adultKeywords = listOf(
        "adult", "adulto", "erotic", "erotica", "erotico", "porn", "xxx", "hentai",
        "sexo", "sexy", "playboy", "softcore", "hardcore", "nsfw",
    )

    private val kidsChannelGroupKeywords = listOf(
        "infantil", "kids", "desenho", "desenhos", "crianca", "criancas",
        "junior", "baby", "animacao", "cartoon", "infanto",
    )

    private val kidsChannelNameKeywords = listOf(
        "cartoon", "nickelodeon", "nick jr", "nickjr", "nick ", "disney",
        "gloob", "gloobinho", "discovery kids", "boomerang", "tooncast",
        "cartoonito", "zoomoo", "babytv", "baby tv", "baby shark",
        "pluto tv kids", "pluto tv junior", "desenhos", "infantil", "kids",
        "ra-tim-bum", "ratimbum", "dreamworks", "moonbug", "cocomelon",
        "cocorico", "moranguinho", "mr bean", "chaves", "pica-pau", "picapau",
        "bob esponja", "turma da monica", "galinha pintadinha", "mundo bita",
        "peppa", "patrulha canina", "paw patrol", "smurfs", "dora", "barbie",
        "looney tunes", "tom e jerry", "scooby", "pokemon", "pokémon",
        "bluey", "pj masks", "miraculous", "ben 10", "teen titans",
        "masha", "pocoyo", "show da luna", "3 palavrinhas", "bolofofos",
    )

    private val blockedKidsChannelKeywords = listOf(
        "adult", "adulto", "adult swim", "adultswim", "xxx", "18+", "sexy",
        "playboy", "hot", "privado", "terror", "horror", "crime", "ufc",
        "combate", "luta", "mma", "news", "noticia", "jornal", "politica",
        "cnn", "globonews", "bandnews", "comedy central", "multishow",
        "hbo", "telecine", "megapix", "cinemax", "amc", "axn", "warner",
        "tnt", "space", "sony", "universal", "espn", "sportv", "premiere",
        "caze", "futebol", "nba", "nfl", "a&e", "history", "bbb", "a fazenda",
    )

    private val safeKidsGenres = setOf(
        "animacao", "animation", "familia", "family", "infantil", "kids",
        "crianca", "musica", "music", "musical",
    )

    private val blockedGenresLivre = setOf(
        "terror", "horror", "crime", "suspense", "thriller", "guerra", "war",
        "misterio", "mystery", "drama", "romance", "faroeste", "western",
        "adult", "adulto", "erotica", "erotico", "hentai", "war & politics",
    )

    private val blockedGenresAge10 = setOf(
        "terror", "horror", "crime", "suspense", "thriller", "guerra", "war",
        "adult", "adulto", "erotica", "erotico", "hentai", "war & politics",
    )

    private val blockedGenresAge12 = setOf(
        "terror", "horror", "crime", "guerra", "war",
        "adult", "adulto", "erotica", "erotico", "hentai", "war & politics",
    )

    private val blockedGenresAge14 = setOf(
        "terror", "horror",
        "adult", "adulto", "erotica", "erotico", "hentai",
    )

    private val blockedGenresAge16 = setOf(
        "adult", "adulto", "erotica", "erotico", "hentai",
    )

    fun activeProfile(): NuvioProfile? = ProfileRepository.state.value.activeProfile

    fun primaryProfile(): NuvioProfile? =
        ProfileRepository.state.value.profiles.firstOrNull { it.profileIndex == 1 }

    fun ageLimitFor(profile: NuvioProfile?): ParentalAgeLimit {
        if (profile == null || profile.profileIndex <= 1 || !profile.parentalControlEnabled) {
            return ParentalAgeLimit.UNRESTRICTED
        }
        return ParentalAgeLimit.fromMaxAge(profile.parentalMaxAge)
    }

    fun activeAgeLimit(): ParentalAgeLimit = ageLimitFor(activeProfile())

    fun isRestricted(profile: NuvioProfile? = activeProfile()): Boolean =
        ageLimitFor(profile).isRestricted

    fun canManageAddons(profile: NuvioProfile? = activeProfile()): Boolean =
        !isRestricted(profile)

    fun canModifySensitiveSettings(profile: NuvioProfile? = activeProfile()): Boolean =
        !isRestricted(profile)

    fun isGuardianPinConfigured(): Boolean =
        primaryProfile()?.pinEnabled == true

    /**
     * Exige o PIN do Perfil Principal quando a criança está em um perfil restrito
     * e tenta acessar um perfil adulto ou editar/gerenciar perfis.
     */
    fun requiresGuardianPinForProfileAction(
        targetProfile: NuvioProfile? = null,
        isManagingProfiles: Boolean = false,
    ): Boolean {
        if (!isGuardianPinConfigured()) return false
        val current = activeProfile()
        if (isManagingProfiles && isRestricted(current)) return true
        if (isRestricted(current) && targetProfile != null && !isRestricted(targetProfile)) {
            return true
        }
        return false
    }

    /**
     * Converte classificações indicativas do Brasil, EUA, Reino Unido e Europa
     * para a idade mínima equivalente em anos (0 = Livre, 10, 12, 14, 16, 18).
     */
    fun parseAgeRatingToMinAge(rawRating: String?): Int? {
        val raw = rawRating?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        val cleaned = raw
            .removePrefix("BR:")
            .removePrefix("US:")
            .removePrefix("GB:")
            .removePrefix("UK:")
            .removePrefix("DE:")
            .removePrefix("FSK ")
            .removePrefix("FSK")
            .trim()
        if (cleaned.isEmpty()) return null

        return when (cleaned) {
            "L", "AL", "ER", "LIVRE", "G", "U", "TV-Y", "TV-G", "0", "0+", "ALL", "FREE" -> 0
            "6", "6+", "7", "7+", "TV-Y7", "TV-Y7-FV" -> 7
            "10", "10+", "A10", "PG", "TV-PG" -> 10
            "12", "12+", "A12", "12A", "PG-13", "PG13" -> 12
            "13", "13+" -> 13
            "14", "14+", "A14", "TV-14", "TV14" -> 14
            "15", "15+" -> 15
            "16", "16+", "A16", "R", "M", "MA15+" -> 16
            "17", "17+" -> 17
            "18", "18+", "A18", "NC-17", "NC17", "TV-MA", "TVMA", "R18", "X", "XXX", "ADULT", "ADULTO" -> 18
            "NR", "UNRATED", "NOT RATED", "N/A", "NONE", "-" -> null
            else -> {
                val digits = Regex("""\b(\d{1,2})\b""").find(cleaned)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (digits != null && digits in 0..21) {
                    digits.coerceAtMost(18)
                } else {
                    null
                }
            }
        }
    }

    fun isContentAllowed(
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
        ageRating: String? = null,
        genres: List<String> = emptyList(),
        title: String? = null,
        description: String? = null,
        strictUnknownRating: Boolean = false,
    ): Boolean {
        if (!ageLimit.isRestricted) return true

        val normalizedGenres = genres.map(::normalizeText).filter { it.isNotEmpty() }
        val textBlob = buildString {
            if (!title.isNullOrBlank()) {
                append(normalizeText(title))
                append(' ')
            }
            if (!description.isNullOrBlank()) {
                append(normalizeText(description).take(240))
            }
        }
        if (normalizedGenres.any { g -> adultKeywords.any { g.contains(it) } }) return false
        if (textBlob.isNotBlank() && containsAdultWord(textBlob)) return false

        val minAge = parseAgeRatingToMinAge(ageRating)
        if (minAge != null) {
            return minAge <= ageLimit.maxAge
        }

        val hasSafeKidsGenre = normalizedGenres.any { it in safeKidsGenres }
        val blockedSet = when (ageLimit) {
            ParentalAgeLimit.LIVRE -> blockedGenresLivre
            ParentalAgeLimit.AGE_10 -> blockedGenresAge10
            ParentalAgeLimit.AGE_12 -> blockedGenresAge12
            ParentalAgeLimit.AGE_14 -> blockedGenresAge14
            ParentalAgeLimit.AGE_16 -> blockedGenresAge16
            ParentalAgeLimit.UNRESTRICTED -> emptySet()
        }

        if (normalizedGenres.any { it in blockedSet }) {
            // Para Livre/10 anos, permite Aventura/Família/Animação mesmo se vier com subgênero leve,
            // mas nunca permite Terror, Crime, Guerra ou Adulto.
            val hardBlocked = normalizedGenres.any {
                it in setOf("terror", "horror", "crime", "guerra", "war", "adult", "adulto", "erotica", "erotico", "hentai")
            }
            if (hardBlocked || !hasSafeKidsGenre || ageLimit == ParentalAgeLimit.LIVRE) {
                return false
            }
        }

        if (strictUnknownRating && ageLimit.maxAge <= 10) {
            if (normalizedGenres.isEmpty()) return false
            return hasSafeKidsGenre
        }

        return true
    }

    fun filterMetaPreviews(
        items: List<MetaPreview>,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
        strictUnknownRating: Boolean = false,
    ): List<MetaPreview> {
        if (!ageLimit.isRestricted || items.isEmpty()) return items
        return items.filter { item ->
            if (item.type.equals("tv", ignoreCase = true) || item.type.equals("channel", ignoreCase = true)) {
                isKidsTvChannel(
                    group = item.genres.joinToString(" "),
                    name = item.name,
                )
            } else {
                isContentAllowed(
                    ageLimit = ageLimit,
                    ageRating = item.ageRating,
                    genres = item.genres,
                    title = item.name,
                    description = item.description,
                    strictUnknownRating = strictUnknownRating,
                )
            }
        }
    }

    fun filterHomeSections(
        sections: List<HomeCatalogSection>,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
    ): List<HomeCatalogSection> {
        if (!ageLimit.isRestricted || sections.isEmpty()) return sections
        return sections.mapNotNull { section ->
            val addonTarget = section.target as? CatalogTarget.Addon
            val sectionCatalogId = addonTarget?.catalogId ?: section.key
            if (!isCatalogSectionAllowed(sectionCatalogId, section.title, ageLimit)) {
                return@mapNotNull null
            }
            val manifest = addonTarget?.manifestUrl.orEmpty()
            val isBuiltinLocalizedPopular = manifest == BUILTIN_CINEMETA_MANIFEST_URL &&
                addonTarget?.catalogId.equals("top", ignoreCase = true) &&
                TmdbSettingsRepository.snapshot().enabled &&
                TmdbSettingsRepository.effectiveApiKey().isNotBlank()
            val isTmdbFilteredSource = manifest.startsWith("bestcine://") || isBuiltinLocalizedPopular
            val strictUnknown = ageLimit.maxAge <= 10 && !isTmdbFilteredSource
            val filtered = filterMetaPreviews(
                items = section.items,
                ageLimit = ageLimit,
                strictUnknownRating = strictUnknown,
            )
            if (filtered.isEmpty()) null else section.copy(items = filtered)
        }
    }

    fun isCatalogSectionAllowed(
        catalogId: String,
        title: String,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
    ): Boolean {
        if (!ageLimit.isRestricted) return true
        val normId = normalizeText(catalogId)
        val normTitle = normalizeText(title)
        if (adultKeywords.any { normId.contains(it) || normTitle.contains(it) }) return false
        if (ageLimit.maxAge <= 14) {
            if (normId.contains("madrugada") || normTitle.contains("madrugada") ||
                normTitle.contains("terror") || normTitle.contains("horror") ||
                normId.contains("halloween") || normTitle.contains("halloween")
            ) {
                return false
            }
        }
        if (ageLimit.maxAge <= 10) {
            if (normId.contains("namorados") || normTitle.contains("namorados") ||
                normId.contains("dorama") || normTitle.contains("dorama")
            ) {
                return false
            }
        }
        return true
    }

    /**
     * Aplica filtro nativo de faixa etária diretamente na consulta TMDB Discover.
     * Custo extra = 0ms (parâmetros enviados na mesma requisição).
     */
    fun applyTmdbDiscoverFilter(
        query: MutableMap<String, String>,
        isSeries: Boolean,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
    ) {
        query["include_adult"] = "false"
        if (!ageLimit.isRestricted) return

        if (!isSeries) {
            ageLimit.tmdbBrCert?.let { cert ->
                query["certification_country"] = "BR"
                query["certification.lte"] = cert
            }
            val excludeGenres = when (ageLimit) {
                ParentalAgeLimit.LIVRE -> "27,53,80,10752,18,10749"
                ParentalAgeLimit.AGE_10 -> "27,53,80,10752"
                ParentalAgeLimit.AGE_12 -> "27,80,10752"
                ParentalAgeLimit.AGE_14 -> "27"
                ParentalAgeLimit.AGE_16 -> ""
                ParentalAgeLimit.UNRESTRICTED -> ""
            }
            if (excludeGenres.isNotEmpty()) {
                val existing = query["without_genres"]
                query["without_genres"] = if (existing.isNullOrBlank()) excludeGenres else "$existing,$excludeGenres"
            }
            if (ageLimit == ParentalAgeLimit.LIVRE && query["with_genres"].isNullOrBlank()) {
                query["with_genres"] = "16|10751"
            }
        } else {
            val excludeGenres = when (ageLimit) {
                ParentalAgeLimit.LIVRE -> "80,10768,10766,10764,9648"
                ParentalAgeLimit.AGE_10 -> "80,10768,10766"
                ParentalAgeLimit.AGE_12 -> "80,10768"
                ParentalAgeLimit.AGE_14 -> "80"
                ParentalAgeLimit.AGE_16 -> ""
                ParentalAgeLimit.UNRESTRICTED -> ""
            }
            if (excludeGenres.isNotEmpty()) {
                val existing = query["without_genres"]
                query["without_genres"] = if (existing.isNullOrBlank()) excludeGenres else "$existing,$excludeGenres"
            }
            if (ageLimit.maxAge <= 10 && query["with_genres"].isNullOrBlank()) {
                // Para séries <= 10 anos, usa apenas Kids (10762) e Família (10751) — evita animações
                // adultas (ex.: Family Guy / Rick and Morty) que entram quando Animação (16) fica solta.
                query["with_genres"] = "10762|10751"
            }
        }
    }

    fun isDiscoverGenreAllowed(
        genreLabel: String,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
    ): Boolean {
        if (!ageLimit.isRestricted) return true
        val norm = normalizeText(genreLabel)
        val blocked = when (ageLimit) {
            ParentalAgeLimit.LIVRE -> blockedGenresLivre
            ParentalAgeLimit.AGE_10 -> blockedGenresAge10
            ParentalAgeLimit.AGE_12 -> blockedGenresAge12
            ParentalAgeLimit.AGE_14 -> blockedGenresAge14
            ParentalAgeLimit.AGE_16 -> blockedGenresAge16
            ParentalAgeLimit.UNRESTRICTED -> emptySet()
        }
        return norm !in blocked
    }

    /**
     * TV ao Vivo em perfil infantil: libera APENAS canais infantis/desenhos.
     */
    fun isKidsTvChannel(group: String, name: String): Boolean {
        val normGroup = normalizeText(group)
        val normName = normalizeText(name)
        if (blockedKidsChannelKeywords.any { normGroup.contains(it) || normName.contains(it) }) {
            return false
        }
        if (kidsChannelGroupKeywords.any { normGroup.contains(it) }) {
            return true
        }
        return kidsChannelNameKeywords.any { normName.contains(it) }
    }

    fun isKidsTvChannel(channel: BestCineTvChannel): Boolean =
        isKidsTvChannel(group = channel.group, name = channel.name)

    fun filterTvChannels(
        channels: List<BestCineTvChannel>,
        ageLimit: ParentalAgeLimit = activeAgeLimit(),
    ): List<BestCineTvChannel> {
        if (!ageLimit.isRestricted) return channels
        return channels.filter(::isKidsTvChannel)
    }

    private fun containsAdultWord(normalizedText: String): Boolean {
        val words = normalizedText.split(Regex("[^a-z0-9]+"))
        return words.any { w -> w in setOf("xxx", "porn", "porno", "hentai", "erotico", "erotica", "nsfw") }
    }

    private fun normalizeText(input: String): String {
        val lower = input.trim().lowercase()
        val sb = StringBuilder(lower.length)
        for (c in lower) {
            sb.append(
                when (c) {
                    'á', 'à', 'â', 'ã', 'ä' -> 'a'
                    'é', 'è', 'ê', 'ë' -> 'e'
                    'í', 'ì', 'î', 'ï' -> 'i'
                    'ó', 'ò', 'ô', 'õ', 'ö' -> 'o'
                    'ú', 'ù', 'û', 'ü' -> 'u'
                    'ç' -> 'c'
                    'ñ' -> 'n'
                    else -> c
                },
            )
        }
        return sb.toString()
    }
}
