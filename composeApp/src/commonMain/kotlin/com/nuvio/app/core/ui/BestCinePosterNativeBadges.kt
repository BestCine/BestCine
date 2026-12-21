package com.nuvio.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.watchprogress.CurrentDateProvider
import kotlin.math.roundToInt

@Immutable
data class BestCinePosterBadgeSpec(
    val topLabel: String? = null,
    val isAccentTop: Boolean = false,
    val genreLabel: String? = null,
    val ratingLabel: String? = null,
) {
    val hasTop: Boolean get() = !topLabel.isNullOrBlank()
    val hasBottom: Boolean get() = !genreLabel.isNullOrBlank() || !ratingLabel.isNullOrBlank()
    val hasAny: Boolean get() = hasTop || hasBottom
}

private val GENRE_TRANSLATIONS_PT = mapOf(
    "action" to "Ação",
    "adventure" to "Aventura",
    "animation" to "Animação",
    "comedy" to "Comédia",
    "crime" to "Crime",
    "documentary" to "Documentário",
    "drama" to "Drama",
    "family" to "Família",
    "fantasy" to "Fantasia",
    "history" to "História",
    "horror" to "Terror",
    "music" to "Música",
    "mystery" to "Mistério",
    "romance" to "Romance",
    "sci-fi" to "Sci-Fi",
    "science fiction" to "Sci-Fi",
    "ficção científica" to "Sci-Fi",
    "ficcao cientifica" to "Sci-Fi",
    "sci-fi & fantasy" to "Sci-Fi",
    "action & adventure" to "Ação",
    "thriller" to "Suspense",
    "war" to "Guerra",
    "war & politics" to "Guerra",
    "western" to "Faroeste",
    "tv movie" to "Filme TV",
    "kids" to "Infantil",
    "reality" to "Reality",
)

private val RANKED_SHELF_KEYWORDS = arrayOf(
    "em alta",
    "populares",
    "popular",
    "trending",
    "tendência",
    "tendencia",
    "top ",
    "mais assistidos",
    "sessão do momento",
    "sessao do momento",
    "destaque",
)

private val CINEMA_SHELF_KEYWORDS = arrayOf(
    "no cinema",
    "nos cinemas",
    "em cartaz",
    "estreia",
    "lançamento",
    "lancamento",
)

private val cachedCurrentYear: Int? by lazy {
    CurrentDateProvider.todayIsoDate().take(4).toIntOrNull()
}

internal fun resolveBestCinePosterBadges(
    type: String,
    genres: List<String>,
    imdbRating: String?,
    releaseInfo: String?,
    rawReleaseDate: String?,
    sectionTitle: String? = null,
    rankPosition: Int? = null,
): BestCinePosterBadgeSpec? {
    val primaryGenre = genres.firstOrNull { it.isNotBlank() }?.let(::normalizePosterGenrePt)
    val formattedRating = formatPosterRating(imdbRating)

    val currentYear = cachedCurrentYear
    val releaseYear = extractReleaseYear(rawReleaseDate) ?: extractReleaseYear(releaseInfo)
    val normalizedSection = sectionTitle?.lowercase().orEmpty()
    val isMovie = type.equals("movie", ignoreCase = true)

    val isRankedShelf = rankPosition != null &&
        rankPosition in 1..20 &&
        normalizedSection.isNotEmpty() &&
        RANKED_SHELF_KEYWORDS.any { it in normalizedSection }

    val isCinemaShelf = normalizedSection.isNotEmpty() &&
        CINEMA_SHELF_KEYWORDS.any { it in normalizedSection }

    val isCurrentYearRelease = currentYear != null && releaseYear != null && releaseYear >= currentYear

    val topLabel: String?
    val isAccentTop: Boolean
    when {
        isRankedShelf -> {
            topLabel = "#$rankPosition Hoje"
            isAccentTop = rankPosition!! <= 3
        }
        isMovie && isCurrentYearRelease && isCinemaShelf -> {
            topLabel = "No Cinema"
            isAccentTop = true
        }
        isCurrentYearRelease -> {
            topLabel = if (isMovie) "Novo Filme" else "Nova Série"
            isAccentTop = false
        }
        else -> {
            topLabel = null
            isAccentTop = false
        }
    }

    if (topLabel == null && primaryGenre == null && formattedRating == null) return null

    return BestCinePosterBadgeSpec(
        topLabel = topLabel,
        isAccentTop = isAccentTop,
        genreLabel = primaryGenre,
        ratingLabel = formattedRating,
    )
}

private fun normalizePosterGenrePt(raw: String): String? {
    val cleaned = raw.trim().takeIf { it.isNotEmpty() } ?: return null
    return GENRE_TRANSLATIONS_PT[cleaned.lowercase()] ?: cleaned
}

private fun formatPosterRating(raw: String?): String? {
    val value = raw?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: return null
    if (value <= 0.0 || value > 10.0) return null
    val roundedTenths = (value * 10.0).roundToInt()
    val whole = roundedTenths / 10
    val frac = roundedTenths % 10
    return "$whole.$frac"
}

private fun extractReleaseYear(raw: String?): Int? {
    val text = raw?.trim() ?: return null
    if (text.length < 4) return null
    val firstFour = text.substring(0, 4).toIntOrNull()
    if (firstFour != null && firstFour in 1900..2100) return firstFour
    var digits = 0
    for (i in text.indices) {
        if (text[i] in '0'..'9') {
            digits++
            if (digits == 4) {
                val candidate = text.substring(i - 3, i + 1).toIntOrNull()
                if (candidate != null && candidate in 1900..2100) return candidate
            }
        } else {
            digits = 0
        }
    }
    return null
}

private val TopBadgeShape = RoundedCornerShape(bottomStart = 7.dp, bottomEnd = 7.dp)
private val TopBadgeAccentBg = Color(0xE8EEF4FF)
private val TopBadgeDarkBg = Color(0xD90E1626)
private val TopBadgeAccentBorder = Color.White.copy(alpha = 0.55f)
private val TopBadgeDarkBorder = Color.White.copy(alpha = 0.18f)
private val TopBadgeAccentText = Color(0xFF0A1020)
private val TopBadgeDarkText = Color(0xFFF1F5F9)
private val GenreSpanStyle = SpanStyle(color = Color(0xFFE2E8F0), fontWeight = FontWeight.Medium)
private val DotSpanStyle = SpanStyle(color = Color(0xFF94A3B8))
private val StarSpanStyle = SpanStyle(color = Color(0xFFFFCA28), fontWeight = FontWeight.Bold)
private val RatingSpanStyle = SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)

private val TopBadgeTextStyleCompact = TextStyle(
    fontSize = 9.sp,
    lineHeight = 11.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.1.sp,
)
private val TopBadgeTextStyleNormal = TextStyle(
    fontSize = 10.sp,
    lineHeight = 12.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.1.sp,
)
private val BottomBadgeTextStyleCompact = TextStyle(
    fontSize = 9.5.sp,
    lineHeight = 11.sp,
    textAlign = TextAlign.Center,
)
private val BottomBadgeTextStyleNormal = TextStyle(
    fontSize = 10.5.sp,
    lineHeight = 12.5.sp,
    textAlign = TextAlign.Center,
)

@Composable
internal fun BoxScope.BestCinePosterNativeOverlay(
    badge: BestCinePosterBadgeSpec?,
    isCompactCard: Boolean = false,
) {
    if (badge == null || !badge.hasAny) return

    if (badge.hasTop) {
        val bgColor = if (badge.isAccentTop) TopBadgeAccentBg else TopBadgeDarkBg
        val borderColor = if (badge.isAccentTop) TopBadgeAccentBorder else TopBadgeDarkBorder
        val textColor = if (badge.isAccentTop) TopBadgeAccentText else TopBadgeDarkText
        Text(
            text = badge.topLabel.orEmpty(),
            color = textColor,
            style = if (isCompactCard) TopBadgeTextStyleCompact else TopBadgeTextStyleNormal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .clip(TopBadgeShape)
                .background(bgColor)
                .border(width = 0.75.dp, color = borderColor, shape = TopBadgeShape)
                .padding(
                    horizontal = if (isCompactCard) 7.dp else 9.dp,
                    vertical = if (isCompactCard) 2.dp else 2.5.dp,
                ),
        )
    }

    if (badge.hasBottom) {
        val bottomAnnotated = remember(badge.genreLabel, badge.ratingLabel) {
            buildAnnotatedString {
                val genre = badge.genreLabel?.takeIf { it.isNotBlank() }
                val rating = badge.ratingLabel?.takeIf { it.isNotBlank() }
                if (genre != null) {
                    withStyle(GenreSpanStyle) { append(genre) }
                }
                if (genre != null && rating != null) {
                    withStyle(DotSpanStyle) { append(" • ") }
                }
                if (rating != null) {
                    withStyle(StarSpanStyle) { append("★ ") }
                    withStyle(RatingSpanStyle) { append(rating) }
                }
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .drawWithCache {
                    val scrim = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.42f to Color(0xB8060A14),
                            1.0f to Color(0xEE060A14),
                        ),
                    )
                    onDrawBehind { drawRect(scrim) }
                }
                .padding(
                    start = if (isCompactCard) 5.dp else 7.dp,
                    end = if (isCompactCard) 5.dp else 7.dp,
                    top = if (isCompactCard) 14.dp else 18.dp,
                    bottom = if (isCompactCard) 4.dp else 5.dp,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Text(
                text = bottomAnnotated,
                style = if (isCompactCard) BottomBadgeTextStyleCompact else BottomBadgeTextStyleNormal,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
