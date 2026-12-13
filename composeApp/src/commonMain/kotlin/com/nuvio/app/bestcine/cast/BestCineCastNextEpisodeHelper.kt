package com.nuvio.app.bestcine.cast

import com.nuvio.app.features.streams.StreamItem

/**
 * Seleciona a melhor fonte do próximo episódio para transmissão DLNA com cascata inteligente:
 *
 * 1. `EXACT_BINGE_GROUP`: mesma fonte exata via `bingeGroup` (preferindo o mesmo transporte HTTP/P2P).
 * 2. `STRICT_FINGERPRINT`: mesma fonte/servidor sem `bingeGroup` (mesmo addon, transporte e servidor).
 * 3. `SAME_RESOLUTION_FALLBACK`: na ausência da mesma fonte, busca outra fonte com a MESMA resolução
 *    e o MESMO idioma (Dublado/Dual nunca troca para Legendado, e Legendado nunca troca para Dublado).
 * 4. `LOWER_RESOLUTION_FALLBACK`: se não existir na mesma resolução, desce degrau por degrau
 *    (`4K -> 1080p -> 720p -> 480p`) mantendo rigorosamente o mesmo idioma.
 * 5. Se não houver nenhuma fonte compatível (ex.: só existe Legendado quando o usuário escolheu Dublado),
 *    retorna `null` para abrir o seletor manual de fontes.
 */
object BestCineCastNextEpisodeMatcher {

    enum class MatchKind {
        EXACT_BINGE_GROUP,
        STRICT_FINGERPRINT,
        SAME_RESOLUTION_FALLBACK,
        LOWER_RESOLUTION_FALLBACK,
    }

    data class MatchResult(
        val stream: StreamItem,
        val kind: MatchKind,
        val matchedResolutionLabel: String? = null,
    ) {
        val isFallback: Boolean
            get() = kind == MatchKind.SAME_RESOLUTION_FALLBACK || kind == MatchKind.LOWER_RESOLUTION_FALLBACK
    }

    private enum class AudioLanguageClass {
        DUBBED_OR_PT,
        SUBTITLED_OR_ORIG,
        UNKNOWN,
    }

    private enum class ResolutionTier(val rank: Int, val label: String) {
        UHD_4K(4, "4K"),
        FHD_1080(3, "1080p"),
        HD_720(2, "720p"),
        SD_480(1, "480p"),
    }

    private data class AnalyzedCandidate(
        val index: Int,
        val stream: StreamItem,
        val lang: AudioLanguageClass,
        val resolution: ResolutionTier?,
        val isP2p: Boolean,
        val sameAddon: Boolean,
    )

    fun findSameSourceStream(
        streams: List<StreamItem>,
        context: BestCineCastSeriesContext,
    ): MatchResult? {
        val playable = streams.filter { stream ->
            !stream.shouldOpenExternally &&
                stream.youTubeIdToResolve == null &&
                (stream.playableDirectUrl != null || stream.p2pInfoHash != null || stream.isDirectDebridStream)
        }
        if (playable.isEmpty()) return null

        val isOriginalBrazilian = isBrazilianProvider(context.providerAddonId, context.providerName)
        val currentText = buildSourceText(
            name = context.streamName,
            title = null,
            subtitle = context.streamSubtitle,
            filename = context.streamFilename,
            extra = context.bingeGroup,
        )
        val targetLang = detectAudioLanguageClass(currentText, isBrazilianSource = isOriginalBrazilian)
        val targetResolution = detectResolution(currentText)
        val enforceSameAddon = !context.providerAddonId.isNullOrBlank() || !context.providerName.isNullOrBlank()

        // Escopo rigoroso:
        // - Nunca salta de HTTP (ex.: BestCine) para P2P (ex.: Torrentio) nem troca de addon automaticamente.
        // - Se o usuário estava em BestCine HTTP, só considera fontes HTTP do mesmo addon;
        //   se estava em P2P, permanece no mesmo addon/transporte.
        val scopedPlayable = playable.filter { stream ->
            val candP2p = streamIsP2p(stream)
            val transportOk = candP2p == context.wasP2p
            val addonOk = !enforceSameAddon || isSameAddon(stream, context)
            transportOk && addonOk
        }
        if (scopedPlayable.isEmpty()) return null

        // 1. Mesma fonte exata por bingeGroup (validando idioma para nunca trocar Dublado <-> Legendado)
        val targetBinge = context.bingeGroup?.trim()?.takeIf { it.isNotEmpty() }
        if (targetBinge != null) {
            val exactMatches = scopedPlayable.filter { stream ->
                if (!stream.behaviorHints.bingeGroup?.trim().equals(targetBinge, ignoreCase = true)) {
                    return@filter false
                }
                if (targetLang == AudioLanguageClass.UNKNOWN) return@filter true
                val candText = buildSourceText(
                    name = stream.name,
                    title = stream.title,
                    subtitle = stream.description,
                    filename = stream.behaviorHints.filename,
                    extra = stream.behaviorHints.bingeGroup,
                )
                val candLang = detectAudioLanguageClass(
                    text = candText,
                    isBrazilianSource = isBrazilianProvider(stream.addonId, stream.addonName),
                )
                candLang == AudioLanguageClass.UNKNOWN || candLang == targetLang
            }
            if (exactMatches.isNotEmpty()) {
                val chosen = exactMatches.first()
                return MatchResult(
                    stream = chosen,
                    kind = MatchKind.EXACT_BINGE_GROUP,
                    matchedResolutionLabel = targetResolution?.label,
                )
            }
        }

        val analyzed = scopedPlayable.mapIndexed { index, stream ->
            val candText = buildSourceText(
                name = stream.name,
                title = stream.title,
                subtitle = stream.description,
                filename = stream.behaviorHints.filename,
                extra = stream.behaviorHints.bingeGroup,
            )
            AnalyzedCandidate(
                index = index,
                stream = stream,
                lang = detectAudioLanguageClass(
                    text = candText,
                    isBrazilianSource = isBrazilianProvider(stream.addonId, stream.addonName),
                ),
                resolution = detectResolution(candText),
                isP2p = streamIsP2p(stream),
                sameAddon = isSameAddon(stream, context),
            )
        }

        // 2. Mesma fonte por fingerprint de servidor no mesmo addon/transporte
        val sameAddonSameTransport = analyzed.filter { it.sameAddon && it.isP2p == context.wasP2p }
        if (sameAddonSameTransport.isNotEmpty()) {
            val targetServerTokens = extractServerTokens(context.streamName, context.streamSubtitle)
            var bestFingerprint: AnalyzedCandidate? = null
            var bestScore = 0

            for (cand in sameAddonSameTransport) {
                val candBinge = cand.stream.behaviorHints.bingeGroup?.trim()?.takeIf { it.isNotEmpty() }
                // Se ambos possuem bingeGroup diferentes, definitivamente são fontes distintas (vai para fallback 3/4)
                if (targetBinge != null && candBinge != null && !candBinge.equals(targetBinge, ignoreCase = true)) {
                    continue
                }
                if (targetLang != AudioLanguageClass.UNKNOWN &&
                    cand.lang != AudioLanguageClass.UNKNOWN &&
                    targetLang != cand.lang
                ) {
                    continue
                }

                val candServerTokens = extractServerTokens(cand.stream.name, cand.stream.description)
                var score = 0
                var matchedServer = false
                if (targetServerTokens.isNotEmpty() && candServerTokens.isNotEmpty()) {
                    val overlap = targetServerTokens.intersect(candServerTokens).size
                    val union = targetServerTokens.union(candServerTokens).size
                    val ratio = if (union > 0) overlap.toDouble() / union.toDouble() else 0.0
                    if (ratio >= 0.6) {
                        matchedServer = true
                        score += 50 + (ratio * 20).toInt()
                    } else {
                        continue
                    }
                }

                if (targetLang != AudioLanguageClass.UNKNOWN && cand.lang == targetLang) {
                    score += 20
                }
                if (targetResolution != null && cand.resolution != null) {
                    if (targetResolution == cand.resolution) {
                        score += 15
                    } else {
                        score -= 10
                    }
                }

                val strongEnough = matchedServer || (sameAddonSameTransport.size == 1 && score >= 20)
                if (strongEnough && score > bestScore) {
                    bestScore = score
                    bestFingerprint = cand
                }
            }

            if (bestFingerprint != null) {
                return MatchResult(
                    stream = bestFingerprint.stream,
                    kind = MatchKind.STRICT_FINGERPRINT,
                    matchedResolutionLabel = bestFingerprint.resolution?.label,
                )
            }
        }

        // Filtro estrito de idioma para os fallbacks de outra fonte:
        // Dublado -> só Dublado/Dual; Legendado -> só Legendado/Original.
        val langCompatible = if (targetLang != AudioLanguageClass.UNKNOWN) {
            analyzed.filter { it.lang == targetLang }
        } else {
            analyzed
        }
        if (langCompatible.isEmpty()) return null

        // 3. Outra fonte mantendo a MESMA resolução e o MESMO idioma
        if (targetResolution != null) {
            val sameResPool = langCompatible.filter { it.resolution == targetResolution }
            val sameResBest = pickPreferredFallback(sameResPool, context)
            if (sameResBest != null) {
                return MatchResult(
                    stream = sameResBest.stream,
                    kind = MatchKind.SAME_RESOLUTION_FALLBACK,
                    matchedResolutionLabel = sameResBest.resolution?.label,
                )
            }

            // 4. Desce a resolução degrau por degrau (4K -> 1080p -> 720p -> 480p) mantendo o MESMO idioma
            val lowerTiers = ResolutionTier.entries
                .filter { it.rank < targetResolution.rank }
                .sortedByDescending { it.rank }

            for (tier in lowerTiers) {
                val tierPool = langCompatible.filter { it.resolution == tier }
                val tierBest = pickPreferredFallback(tierPool, context)
                if (tierBest != null) {
                    return MatchResult(
                        stream = tierBest.stream,
                        kind = MatchKind.LOWER_RESOLUTION_FALLBACK,
                        matchedResolutionLabel = tier.label,
                    )
                }
            }

            return null
        }

        // Quando a fonte original não informava resolução mas tinha idioma claro (ex.: "Dublado"),
        // aceita outra fonte do mesmo idioma mantendo preferência por transporte e addon.
        if (targetLang != AudioLanguageClass.UNKNOWN) {
            val fallbackBest = pickPreferredFallback(langCompatible, context)
            if (fallbackBest != null) {
                return MatchResult(
                    stream = fallbackBest.stream,
                    kind = MatchKind.SAME_RESOLUTION_FALLBACK,
                    matchedResolutionLabel = fallbackBest.resolution?.label,
                )
            }
        }

        return null
    }

    private fun pickPreferredFallback(
        candidates: List<AnalyzedCandidate>,
        context: BestCineCastSeriesContext,
    ): AnalyzedCandidate? {
        if (candidates.isEmpty()) return null
        return candidates.minWithOrNull(
            compareBy<AnalyzedCandidate>(
                { if (it.isP2p == context.wasP2p) 0 else 1 },
                { if (it.sameAddon) 0 else 1 },
                { it.index },
            ),
        )
    }

    private fun streamIsP2p(stream: StreamItem): Boolean =
        stream.playableDirectUrl == null && !stream.isDirectDebridStream && stream.p2pInfoHash != null

    private fun isSameAddon(
        stream: StreamItem,
        context: BestCineCastSeriesContext,
    ): Boolean {
        val targetId = context.providerAddonId?.trim()?.takeIf { it.isNotEmpty() }
        if (targetId != null && stream.addonId.trim().equals(targetId, ignoreCase = true)) {
            return true
        }
        val targetName = context.providerName?.trim()?.takeIf { it.isNotEmpty() }
        if (targetName != null && stream.addonName.trim().equals(targetName, ignoreCase = true)) {
            return true
        }
        return targetId == null && targetName == null
    }

    private fun buildSourceText(
        name: String?,
        title: String?,
        subtitle: String?,
        filename: String?,
        extra: String? = null,
    ): String = listOfNotNull(name, title, subtitle, filename, extra)
        .joinToString("\n")
        .lowercase()

    private fun isBrazilianProvider(addonId: String?, addonName: String?): Boolean {
        val blob = "${addonId.orEmpty()} ${addonName.orEmpty()}".lowercase()
        return blob.contains("bestcine")
    }

    private fun detectAudioLanguageClass(
        text: String,
        isBrazilianSource: Boolean = false,
    ): AudioLanguageClass {
        if (text.isBlank()) return AudioLanguageClass.UNKNOWN
        val hasExplicitDub = EXPLICIT_DUB_REGEX.containsMatchIn(text)
        val hasExplicitLeg = EXPLICIT_LEG_REGEX.containsMatchIn(text)
        val hasDual = DUAL_AUDIO_REGEX.containsMatchIn(text)
        val hasPtHint = PT_HINT_REGEX.containsMatchIn(text)
        val hasOrigHint = ORIG_HINT_REGEX.containsMatchIn(text)
        return when {
            // "Legendado PT-BR" / "Leg" explícito sempre vence dicas de PT-BR
            hasExplicitLeg && !hasExplicitDub -> AudioLanguageClass.SUBTITLED_OR_ORIG
            hasExplicitDub -> AudioLanguageClass.DUBBED_OR_PT
            // "Dual Audio" em addon brasileiro ou acompanhado de PT-BR/🇧🇷 indica áudio PT-BR disponível;
            // em Torrentio/externos sem PT-BR (ex.: Dual Audio EN+JP), não é dublado PT-BR.
            hasDual && (isBrazilianSource || hasPtHint) -> AudioLanguageClass.DUBBED_OR_PT
            // Bandeira 🇧🇷 sozinha em addon brasileiro indica áudio PT-BR;
            // em addons externos (Torrentio), 🇧🇷 costuma indicar apenas legenda PT-BR.
            isBrazilianSource && hasPtHint && !hasOrigHint -> AudioLanguageClass.DUBBED_OR_PT
            hasOrigHint && !hasPtHint -> AudioLanguageClass.SUBTITLED_OR_ORIG
            else -> AudioLanguageClass.UNKNOWN
        }
    }

    private fun detectResolution(text: String): ResolutionTier? = when {
        RES_4K_REGEX.containsMatchIn(text) -> ResolutionTier.UHD_4K
        RES_1080_REGEX.containsMatchIn(text) -> ResolutionTier.FHD_1080
        RES_720_REGEX.containsMatchIn(text) -> ResolutionTier.HD_720
        RES_480_REGEX.containsMatchIn(text) -> ResolutionTier.SD_480
        else -> null
    }

    private fun extractServerTokens(name: String?, subtitle: String?): Set<String> {
        val nameFirst = name?.lines()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }.orEmpty()
        val subFirst = subtitle?.lines()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }.orEmpty()
        val combined = "$nameFirst $subFirst".trim().lowercase()
        if (combined.isBlank()) return emptySet()

        val cleaned = combined
            .replace(EPISODE_CODE_REGEX, " ")
            .replace(RES_4K_REGEX, " ")
            .replace(RES_1080_REGEX, " ")
            .replace(RES_720_REGEX, " ")
            .replace(RES_480_REGEX, " ")
            .replace(NON_ALNUM_REGEX, " ")

        return cleaned.split(' ')
            .map { it.trim() }
            .filter { it.length >= 2 && it !in NOISE_TOKENS }
            .toSet()
    }

    private val EXPLICIT_DUB_REGEX = Regex("""\b(dublado|dub|nacional|[aá]udio\s*br)\b""")
    private val DUAL_AUDIO_REGEX = Regex("""\bdual(?:\s*[aá]udio)?\b""")
    private val EXPLICIT_LEG_REGEX = Regex("""\b(legendado|leg|subbed)\b""")
    private val PT_HINT_REGEX = Regex("""\b(pt-?br|ptbr|portugu[eê]s|portuguese)\b|🇧🇷|🇵🇹""")
    private val ORIG_HINT_REGEX = Regex("""\b(english|ingl[eê]s|original)\b|🇬🇧|🇺🇸""")
    private val RES_4K_REGEX = Regex("""\b(2160p|4k|uhd)\b""")
    private val RES_1080_REGEX = Regex("""\b(1080p|full\s*hd|fhd)\b""")
    private val RES_720_REGEX = Regex("""\b(720p|hd)\b""")
    private val RES_480_REGEX = Regex("""\b(480p|sd)\b""")
    private val EPISODE_CODE_REGEX = Regex("""\b(s\d{1,2}\s*e\d{1,3}|t\d{1,2}\s*e\d{1,3}|\d{1,2}x\d{1,3})\b""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9à-ú]+""")
    private val NOISE_TOKENS = setOf(
        "hdr", "hdr10", "dv", "dolby", "vision", "hevc", "h265", "x265", "h264", "x264",
        "web", "webrip", "webdl", "bluray", "bdrip", "mkv", "mp4", "hls", "http", "p2p",
        "gb", "mb", "5.1", "7.1", "aac", "ac3", "eac3", "atmos", "sdr", "10bit",
        "dublado", "dub", "legendado", "leg", "dual", "pt", "br", "en",
        "bestcine", "servidor", "server", "fonte", "source", "stream", "player", "video",
    )
}

/**
 * Detector conservador de fim de episódio em Smart TVs DLNA.
 *
 * Só dispara o avanço automático quando TODAS as travas de segurança forem atendidas:
 * - A TV confirmou reprodução real (`PLAYING` ou avanço ≥ 5s);
 * - A duração conhecida é confiável (≥ 180 segundos / 3 minutos);
 * - A reprodução atingiu o trecho final (≥ 95% da duração ou últimos 15s estando ≥ 85%);
 * - O usuário não acabou de arrastar a barra de tempo e a TV não está em `PAUSED_PLAYBACK`;
 * - A TV sinalizou encerramento (`STOPPED` / `NO_MEDIA_PRESENT`), zerou o relógio (`<= 3s`)
 *   vindo do final, ou ficou parada exatamente no último segundo por 2 consultas seguidas.
 */
class BestCineCastCompletionDetector(
    initialDurationSec: Int = 0,
) {
    private var bestDurationSec: Int = initialDurationSec.coerceAtLeast(0)
    private var maxObservedPositionSec: Int = 0
    private var hasConfirmedPlaying: Boolean = false
    private var stuckAtEndPolls: Int = 0
    private var triggered: Boolean = false

    fun reset(initialDurationSec: Int = 0) {
        bestDurationSec = initialDurationSec.coerceAtLeast(0)
        maxObservedPositionSec = 0
        hasConfirmedPlaying = false
        stuckAtEndPolls = 0
        triggered = false
    }

    fun hasReachedNearEnd(): Boolean {
        if (bestDurationSec < MIN_VALID_DURATION_SEC) return false
        val byRatio = maxObservedPositionSec >= (bestDurationSec * NEAR_END_RATIO).toInt()
        val byTail = (bestDurationSec - maxObservedPositionSec) <= NEAR_END_REMAINING_SEC &&
            maxObservedPositionSec >= (bestDurationSec * MIN_TAIL_RATIO).toInt()
        return byRatio || byTail
    }

    fun shouldQueryTransportState(positionSec: Int, durationSec: Int): Boolean {
        val dur = maxOf(bestDurationSec, durationSec.coerceAtLeast(0))
        if (dur < MIN_VALID_DURATION_SEC) return false
        val maxPos = maxOf(maxObservedPositionSec, positionSec.coerceAtLeast(0))
        return maxPos >= (dur * 0.85).toInt() || (maxPos >= 60 && positionSec <= 3)
    }

    fun onPoll(
        positionSec: Int,
        durationSec: Int,
        transportState: String?,
        isPlayingFlag: Boolean,
        withinSeekGracePeriod: Boolean,
    ): Boolean {
        if (triggered) return false
        if (durationSec > 0) {
            bestDurationSec = maxOf(bestDurationSec, durationSec)
        }
        val normalizedState = transportState?.trim()?.uppercase()
        if (normalizedState == "PLAYING" || positionSec >= 5) {
            hasConfirmedPlaying = true
        }
        if (withinSeekGracePeriod) {
            stuckAtEndPolls = 0
            return false
        }
        if (positionSec > maxObservedPositionSec) {
            maxObservedPositionSec = positionSec
        }
        if (!hasConfirmedPlaying || !hasReachedNearEnd()) {
            stuckAtEndPolls = 0
            return false
        }
        if (normalizedState == "PAUSED_PLAYBACK" || normalizedState == "TRANSITIONING") {
            stuckAtEndPolls = 0
            return false
        }

        val stoppedAfterNearEnd = normalizedState == "STOPPED" || normalizedState == "NO_MEDIA_PRESENT"
        val wrappedToZeroAfterNearEnd = positionSec <= 3 && maxObservedPositionSec >= 60
        val atExactEnd = bestDurationSec > 0 && positionSec >= bestDurationSec - 1 && isPlayingFlag
        if (atExactEnd) {
            stuckAtEndPolls += 1
        } else {
            stuckAtEndPolls = 0
        }

        if (stoppedAfterNearEnd || wrappedToZeroAfterNearEnd || stuckAtEndPolls >= STUCK_AT_END_POLLS_REQUIRED) {
            triggered = true
            return true
        }
        return false
    }

    companion object {
        const val MIN_VALID_DURATION_SEC = 180
        const val NEAR_END_RATIO = 0.95
        const val MIN_TAIL_RATIO = 0.85
        const val NEAR_END_REMAINING_SEC = 15
        const val STUCK_AT_END_POLLS_REQUIRED = 2
    }
}
