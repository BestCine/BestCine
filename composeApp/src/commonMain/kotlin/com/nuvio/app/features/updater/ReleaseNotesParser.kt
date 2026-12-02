package com.nuvio.app.features.updater

internal data class ChangelogTextSpan(
    val text: String,
    val isBold: Boolean = false,
)

internal data class ChangelogCardItem(
    val icon: String,
    val title: String?,
    val bodySpans: List<ChangelogTextSpan>,
    val subItems: List<List<ChangelogTextSpan>> = emptyList(),
)

internal data class ParsedReleaseNotes(
    val cleanTitle: String,
    val items: List<ChangelogCardItem>,
    val creditFooter: String?,
)

internal object ReleaseNotesParser {
    private val markdownLinkRegex = Regex("""\[([^\]]+)]\(([^)]+)\)""")
    private val markdownImageRegex = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val htmlTagRegex = Regex("""<[^>]+>""")
    private val dividerLineRegex = Regex("""^\s*([-*_])\1{2,}\s*$""")
    private val boldColonPrefixRegex = Regex("""^\*\*([^*]+?)\*\*\s*:?\s*(.*)$""")

    private val skippedSectionKeywords = listOf(
        "portal oficial",
        "instaladores desta versão",
        "instaladores desta versao",
        "downloads",
        "checksums",
        "sha256",
        "notas de instalação",
        "notas de instalacao",
    )

    private val genericChangelogSectionKeywords = listOf(
        "novidades",
        "melhorias",
        "correções",
        "correcoes",
        "what's new",
        "changelog",
        "release notes",
    )

    fun parse(
        rawNotes: String,
        fallbackTitle: String,
        fallbackTag: String,
    ): ParsedReleaseNotes {
        val cleanTitle = formatHeaderTitle(fallbackTitle, fallbackTag)
        if (rawNotes.isBlank()) {
            return ParsedReleaseNotes(
                cleanTitle = cleanTitle,
                items = emptyList(),
                creditFooter = null,
            )
        }

        val lines = rawNotes.replace("\r\n", "\n").replace('\r', '\n').lines()
        val rawItems = mutableListOf<ChangelogCardItem>()
        var creditFooter: String? = null
        var skippingSection = false
        var insideFeatureSection = false

        var activeGroupTitle: String? = null
        var activeGroupIcon: String? = null
        var activeSubItems = mutableListOf<String>()

        fun flushActiveGroup() {
            val title = activeGroupTitle ?: return
            val icon = activeGroupIcon ?: inferIcon(title, activeSubItems.joinToString(" "))
            if (activeSubItems.size == 1) {
                rawItems += ChangelogCardItem(
                    icon = icon,
                    title = title,
                    bodySpans = parseInlineSpans(activeSubItems.first()),
                )
            } else if (activeSubItems.isNotEmpty()) {
                rawItems += ChangelogCardItem(
                    icon = icon,
                    title = title,
                    bodySpans = emptyList(),
                    subItems = activeSubItems.map(::parseInlineSpans),
                )
            } else {
                rawItems += ChangelogCardItem(
                    icon = icon,
                    title = null,
                    bodySpans = parseInlineSpans("**$title**"),
                )
            }
            activeGroupTitle = null
            activeGroupIcon = null
            activeSubItems = mutableListOf()
        }

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (dividerLineRegex.matches(trimmed)) {
                flushActiveGroup()
                continue
            }
            if (trimmed.startsWith("![") || trimmed.startsWith("<img", ignoreCase = true) || trimmed.startsWith("<p", ignoreCase = true)) {
                continue
            }

            // Credit blockquote (e.g. > **Créditos (GPL-3.0):** ...)
            if (trimmed.startsWith(">")) {
                flushActiveGroup()
                val cleanedCredit = stripToPlainText(trimmed.removePrefix(">").trim())
                if (cleanedCredit.contains("gpl", ignoreCase = true) ||
                    cleanedCredit.contains("crédit", ignoreCase = true) ||
                    cleanedCredit.contains("credit", ignoreCase = true) ||
                    cleanedCredit.contains("nuviomedia", ignoreCase = true)
                ) {
                    creditFooter = cleanedCredit
                }
                continue
            }

            // Markdown headings (#, ##, ###)
            if (trimmed.startsWith("#")) {
                flushActiveGroup()
                val headingText = stripToPlainText(trimmed.dropWhile { it == '#' }.trim())
                val lower = headingText.lowercase()
                skippingSection = when {
                    skippedSectionKeywords.any { lower.contains(it) } -> true
                    headingText.contains("bestcine", ignoreCase = true) && trimmed.startsWith("## ") -> {
                        // Top banner title line (already rendered in header)
                        false
                    }
                    lower == "notes" || lower == "notas" -> true
                    else -> false
                }
                if (!skippingSection && genericChangelogSectionKeywords.any { lower.contains(it) }) {
                    insideFeatureSection = true
                }
                continue
            }

            if (skippingSection) continue

            // Skip generic top intro/portal URL lines when they duplicate footer credit or portal URL
            val plainTrimmed = stripToPlainText(trimmed)
            val lowerPlain = plainTrimmed.lowercase()
            if (!insideFeatureSection &&
                (lowerPlain.contains("bestcine.github.io") ||
                    (lowerPlain.contains("player e cliente de mídia") && lowerPlain.contains("gpl-3.0")))
            ) {
                if (lowerPlain.contains("gpl-3.0") && creditFooter == null) {
                    creditFooter = "Baseado em NuvioMedia / NuvioDesktop · Licença GPL-3.0"
                }
                continue
            }

            val leadingSpaces = rawLine.takeWhile { it == ' ' || it == '\t' }.length
            val isBullet = trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")
            val isNestedBullet = isBullet && leadingSpaces >= 2 && activeGroupTitle != null

            if (isNestedBullet) {
                val content = trimmed.drop(2).trim()
                if (content.isNotEmpty()) {
                    activeSubItems += content
                }
                continue
            }

            if (isBullet) {
                flushActiveGroup()
                val content = trimmed.drop(2).trim()
                val boldPrefixMatch = boldColonPrefixRegex.matchEntire(content)
                if (boldPrefixMatch != null) {
                    val rawTitle = boldPrefixMatch.groupValues[1].trim().trimEnd(':')
                    val rest = boldPrefixMatch.groupValues[2].trim()
                    val (extractedEmoji, cleanGroupTitle) = extractLeadingEmoji(stripToPlainText(rawTitle))
                    if (rest.isEmpty()) {
                        // Category header bullet expecting sub-bullets below
                        activeGroupTitle = cleanGroupTitle
                        activeGroupIcon = extractedEmoji ?: inferIcon(cleanGroupTitle, "")
                    } else {
                        val icon = extractedEmoji ?: inferIcon(cleanGroupTitle, rest)
                        rawItems += ChangelogCardItem(
                            icon = icon,
                            title = cleanGroupTitle,
                            bodySpans = parseInlineSpans(rest),
                        )
                    }
                } else {
                    val (extractedEmoji, cleanContent) = extractLeadingEmoji(content)
                    val icon = extractedEmoji ?: inferIcon(cleanContent, "")
                    rawItems += ChangelogCardItem(
                        icon = icon,
                        title = null,
                        bodySpans = parseInlineSpans(cleanContent),
                    )
                }
                continue
            }

            // Plain non-bullet paragraph inside changelog section
            flushActiveGroup()
            if (lowerPlain.startsWith("👉") || lowerPlain == "https://bestcine.github.io") {
                continue
            }
            val (extractedEmoji, cleanParagraph) = extractLeadingEmoji(trimmed)
            val icon = extractedEmoji ?: inferIcon(cleanParagraph, "")
            rawItems += ChangelogCardItem(
                icon = icon,
                title = null,
                bodySpans = parseInlineSpans(cleanParagraph),
            )
        }

        flushActiveGroup()

        return ParsedReleaseNotes(
            cleanTitle = cleanTitle,
            items = rawItems,
            creditFooter = creditFooter,
        )
    }

    internal fun formatHeaderTitle(
        releaseTitle: String,
        tag: String,
    ): String {
        val plain = stripToPlainText(releaseTitle)
        val (_, withoutEmoji) = extractLeadingEmoji(plain)
        val cleaned = withoutEmoji
            .substringBefore(" — ")
            .substringBefore(" - Windows")
            .trim()
        if (cleaned.isNotBlank()) return cleaned
        val normalizedTag = tag.trim()
        return if (normalizedTag.startsWith("bestcine", ignoreCase = true)) {
            normalizedTag
        } else {
            "BestCine $normalizedTag"
        }
    }

    internal fun parseInlineSpans(markdown: String): List<ChangelogTextSpan> {
        val normalized = stripImagesLinksAndCode(markdown)
        if (normalized.isEmpty()) return emptyList()

        val spans = mutableListOf<ChangelogTextSpan>()
        var index = 0
        val buffer = StringBuilder()

        fun flushNormal() {
            if (buffer.isNotEmpty()) {
                spans += ChangelogTextSpan(buffer.toString(), isBold = false)
                buffer.clear()
            }
        }

        while (index < normalized.length) {
            if (normalized.startsWith("**", index)) {
                val endIndex = normalized.indexOf("**", index + 2)
                if (endIndex > index + 2) {
                    flushNormal()
                    val boldText = normalized.substring(index + 2, endIndex)
                    if (boldText.isNotEmpty()) {
                        spans += ChangelogTextSpan(boldText, isBold = true)
                    }
                    index = endIndex + 2
                    continue
                }
            }
            buffer.append(normalized[index])
            index++
        }
        flushNormal()
        return spans
    }

    internal fun stripToPlainText(markdown: String): String =
        parseInlineSpans(markdown).joinToString("") { it.text }.trim()

    private fun stripImagesLinksAndCode(input: String): String {
        var text = input.trim()
        text = markdownImageRegex.replace(text, "")
        text = markdownLinkRegex.replace(text) { it.groupValues[1] }
        text = text.replace("`", "")
        text = htmlTagRegex.replace(text, "")
        // Clean trailing/leading stray single-asterisk emphasis around words, without harming math/wildcards
        text = text.replace(Regex("""(?<!\*)\*([^*\n]+?)\*(?!\*)""")) { it.groupValues[1] }
        return text.trim()
    }

    private fun extractLeadingEmoji(text: String): Pair<String?, String> {
        val trimmed = text.trim()
        val directLength = leadingEmojiLength(trimmed)
        if (directLength > 0) {
            val icon = trimmed.substring(0, directLength).trim()
            val rest = trimmed.substring(directLength).trim()
            return icon to rest
        }
        // Also extract emoji placed inside quotes in titles like `Nova aba "⚽ Jogos de hoje"`
        val afterAba = trimmed.replace("\"", "").substringAfter("aba ", "").trim()
        val quotedLength = leadingEmojiLength(afterAba)
        if (quotedLength > 0) {
            val icon = afterAba.substring(0, quotedLength).trim()
            val cleaned = trimmed.replace("$icon ", "").replace(icon, "").replace("  ", " ").trim()
            return icon to cleaned
        }
        return null to trimmed
    }

    private fun leadingEmojiLength(text: String): Int {
        if (text.isEmpty()) return 0
        var end = 0
        val first = text[0]
        if (first.isHighSurrogate() && text.length >= 2 && text[1].isLowSurrogate()) {
            val lead = first.code
            if (lead in 0xD83C..0xD83E) {
                end = 2
            }
        } else if (first.code in 0x2600..0x27BF || first.code in 0x2B00..0x2BFF) {
            end = 1
        }
        if (end == 0) return 0
        while (end < text.length && (text[end] == '\uFE0F' || text[end] == '\uFE0E')) {
            end++
        }
        return end
    }

    private fun inferIcon(title: String, body: String): String {
        val text = "$title $body".lowercase()
        return when {
            text.contains("jogos") || text.contains("futebol") || text.contains("esport") -> "⚽"
            text.contains("pip") || text.contains("picture-in-picture") || text.contains("flutuante") -> "📺"
            text.contains("ios") || text.contains("iphone") || text.contains("ipad") || text.contains("android") -> "📱"
            text.contains("computador") || text.contains("windows") || text.contains("macos") || text.contains("linux") || text.contains("mouse") -> "💻"
            text.contains("login") || text.contains("conta nuvio") || text.contains("persistência") || text.contains("persistencia") || text.contains("sess") -> "🔐"
            text.contains("addon") || text.contains("torrentio") || text.contains("extens") -> "🧩"
            text.contains("tv ao vivo") || text.contains("canais") || text.contains("guia") -> "📡"
            text.contains("player") || text.contains("vídeo") || text.contains("video") || text.contains("legenda") -> "🎬"
            text.contains("corrig") || text.contains("ajuste") || text.contains("proteção") || text.contains("bug") -> "🛠️"
            text.contains("desempenho") || text.contains("velocidade") || text.contains("cache") -> "⚡"
            else -> "✨"
        }
    }
}
