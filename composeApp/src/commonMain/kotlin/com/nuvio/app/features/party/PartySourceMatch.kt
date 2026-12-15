package com.nuvio.app.features.party

import com.nuvio.app.features.streams.StreamItem

internal enum class PartyStreamLanguage {
    DUBLADO,
    LEGENDADO,
    UNKNOWN,
}

internal fun PartySource.matches(stream: StreamItem): Boolean {
    val hash = infoHash?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    val streamHash = stream.p2pInfoHash?.lowercase()
    if (hash != null && streamHash != null) {
        val index = fileIdx
        val streamIndex = stream.p2pFileIdx
        return hash == streamHash && (index == null || streamIndex == null || index == streamIndex)
    }
    val file = filename?.trim()?.takeIf { it.isNotEmpty() }
    val streamFile = (stream.behaviorHints.filename ?: stream.clientResolve?.filename)?.trim()
    if (file != null && !streamFile.isNullOrEmpty()) return file.equals(streamFile, ignoreCase = true)

    val targetBinge = bingeGroup?.trim()?.takeIf { it.isNotEmpty() }
    val streamBinge = stream.behaviorHints.bingeGroup?.trim()?.takeIf { it.isNotEmpty() }
    if (targetBinge != null && streamBinge != null && targetBinge.equals(streamBinge, ignoreCase = true)) {
        return true
    }

    val rawLabel = name?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    val candidateLabel = stream.streamLabel.trim()
    if (candidateLabel.isEmpty()) return false

    val sameAddon = addonId.isNullOrBlank() || stream.addonId.equals(addonId, ignoreCase = true)
    if (!sameAddon) return false

    if (candidateLabel.equals(rawLabel, ignoreCase = true)) return true
    val firstSegment = rawLabel.substringBefore(" · ").trim()
    if (firstSegment.isNotEmpty() && candidateLabel.equals(firstSegment, ignoreCase = true)) return true

    val candidateCombined = buildPartyCandidateText(stream)
    return rawLabel.equals(candidateCombined, ignoreCase = true)
}

internal fun selectPartyAutoPlayStream(
    partySource: PartySource?,
    streams: List<StreamItem>,
    allowFallback: Boolean,
): StreamItem? {
    val playable = streams.filter { stream ->
        !stream.playableDirectUrl.isNullOrBlank() &&
            !stream.shouldOpenExternally &&
            stream.youTubeIdToResolve == null
    }
    if (playable.isEmpty()) return null

    if (partySource != null) {
        playable.firstOrNull { partySource.matches(it) }?.let { return it }
    }
    if (!allowFallback) return null

    if (partySource == null) {
        return playable.firstOrNull()
    }

    val hostText = listOfNotNull(
        partySource.name,
        partySource.filename,
        partySource.bingeGroup,
    ).joinToString(" ")
    val hostLang = detectPartyStreamLanguage(hostText)
    val hostRes = detectPartyResolutionRank(hostText)
    val hostAddonId = partySource.addonId?.trim()?.takeIf { it.isNotEmpty() }

    val languagePool = when (hostLang) {
        PartyStreamLanguage.UNKNOWN -> playable
        else -> {
            val sameLang = playable.filter { detectPartyStreamLanguage(buildPartyCandidateText(it)) == hostLang }
            sameLang.ifEmpty { playable }
        }
    }

    return languagePool.maxWithOrNull(
        compareBy<StreamItem>(
            { candidate ->
                val sameAddon = hostAddonId != null && candidate.addonId.equals(hostAddonId, ignoreCase = true)
                if (sameAddon) 1 else 0
            },
            { candidate ->
                val res = detectPartyResolutionRank(buildPartyCandidateText(candidate))
                resolutionProximityScore(hostRes, res)
            },
            { candidate ->
                val text = buildPartyCandidateText(candidate).lowercase()
                val hostFirst = partySource.name?.substringBefore(" · ")?.trim()?.lowercase().orEmpty()
                if (hostFirst.length >= 4 && text.contains(hostFirst)) 1 else 0
            },
        ),
    )
}

internal fun detectPartyStreamLanguage(text: String): PartyStreamLanguage {
    val normalized = text.lowercase()
    if (normalized.isBlank()) return PartyStreamLanguage.UNKNOWN
    if (LEGENDADO_REGEX.containsMatchIn(normalized)) return PartyStreamLanguage.LEGENDADO
    if (DUBLADO_REGEX.containsMatchIn(normalized)) return PartyStreamLanguage.DUBLADO
    return PartyStreamLanguage.UNKNOWN
}

internal fun detectPartyResolutionRank(text: String): Int {
    val normalized = text.lowercase()
    if (normalized.isBlank()) return 0
    return when {
        RES_4K_REGEX.containsMatchIn(normalized) -> 4
        RES_1080_REGEX.containsMatchIn(normalized) -> 3
        RES_720_REGEX.containsMatchIn(normalized) -> 2
        RES_480_REGEX.containsMatchIn(normalized) -> 1
        else -> 0
    }
}

private fun resolutionProximityScore(hostRes: Int, candidateRes: Int): Int {
    if (hostRes == 0) return candidateRes * 10
    if (candidateRes == hostRes) return 100
    if (candidateRes in 1 until hostRes) {
        // Step down gracefully: 4K -> 1080p -> 720p -> 480p
        return 80 - (hostRes - candidateRes) * 10
    }
    if (candidateRes > hostRes) {
        return 40 - (candidateRes - hostRes) * 10
    }
    return 10
}

private fun buildPartyCandidateText(stream: StreamItem): String =
    listOfNotNull(
        stream.streamLabel.takeIf { it.isNotBlank() },
        stream.streamSubtitle?.takeIf { it.isNotBlank() },
        stream.behaviorHints.filename?.takeIf { it.isNotBlank() },
        stream.behaviorHints.bingeGroup?.takeIf { it.isNotBlank() },
        stream.badges.joinToString(" ") { it.name }.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

private val LEGENDADO_REGEX = Regex(
    "(^|[^a-z0-9])(legendado|legendada|leg|subtitled|sub\\s*pt|pt[-\\s]?br\\s*sub)([^a-z0-9]|$)",
    RegexOption.IGNORE_CASE,
)
private val DUBLADO_REGEX = Regex(
    "(^|[^a-z0-9])(dublado|dublada|dub|dual\\s*audio|dual\\s*áudio|dual|nacional|portugu[eê]s|pt[-\\s]?br)([^a-z0-9]|$)",
    RegexOption.IGNORE_CASE,
)
private val RES_4K_REGEX = Regex("(^|[^a-z0-9])(4k|2160p?|uhd)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
private val RES_1080_REGEX = Regex("(^|[^a-z0-9])(1080p?|fhd|full\\s*hd)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
private val RES_720_REGEX = Regex("(^|[^a-z0-9])(720p?|hd)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
private val RES_480_REGEX = Regex("(^|[^a-z0-9])(480p?|360p?|sd)([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
