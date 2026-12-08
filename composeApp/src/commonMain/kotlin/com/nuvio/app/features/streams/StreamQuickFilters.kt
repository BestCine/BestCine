package com.nuvio.app.features.streams

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.nuvio.app.core.ui.nuvio
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

@Serializable
enum class StreamQuickQuality(val label: String) {
    UHD_4K("4k"),
    FHD_1080("1080p"),
    HD_720("720p"),
    SD_480("480p"),
}

@Serializable
enum class StreamQuickLanguage(val label: String) {
    PORTUGUESE("PORTUGUÊS"),
    ENGLISH("INGLÊS"),
    SPANISH("ESPANHOL"),
}

@Serializable
enum class StreamQuickFileType(val label: String) {
    HTTP("HTTP"),
    P2P("P2P"),
}

@Serializable
data class StreamQuickFilters(
    val qualities: Set<StreamQuickQuality> = emptySet(),
    val languages: Set<StreamQuickLanguage> = emptySet(),
    val fileTypes: Set<StreamQuickFileType> = emptySet(),
    val maxSizesGb: Set<Int> = emptySet(),
) {
    val isActive: Boolean
        get() = qualities.isNotEmpty() ||
            languages.isNotEmpty() ||
            fileTypes.isNotEmpty() ||
            maxSizesGb.isNotEmpty()

    fun matches(stream: StreamItem): Boolean {
        if (!isActive) return true
        if (qualities.isNotEmpty()) {
            val detected = detectQuality(stream) ?: return false
            if (detected !in qualities) return false
        }
        if (languages.isNotEmpty()) {
            val detected = detectLanguages(stream)
            if (detected.none { it in languages }) return false
        }
        if (fileTypes.isNotEmpty()) {
            val detected = detectFileTypes(stream)
            if (detected.none { it in fileTypes }) return false
        }
        if (maxSizesGb.isNotEmpty()) {
            val sizeBytes = extractSizeBytes(stream)
            // Streams without declared size continue visible so unknown-size sources are not dropped.
            if (sizeBytes != null && sizeBytes > 0L) {
                val ceilingGb = maxSizesGb.maxOrNull() ?: return true
                val ceilingBytes = ceilingGb.toLong() * GIB_BYTES
                if (sizeBytes > ceilingBytes) return false
            }
        }
        return true
    }

    companion object {
        private const val GIB_BYTES = 1024L * 1024L * 1024L
        private const val MIB_BYTES = 1024L * 1024L
        private const val KIB_BYTES = 1024L
        private const val TIB_BYTES = 1024L * GIB_BYTES

        private val sizeRegex = Regex("""\b(\d+(?:[.,]\d+)?)\s*(tb|tib|gb|gib|mb|mib)\b""", RegexOption.IGNORE_CASE)
        private val res4kRegex = Regex("""\b(?:2160p?|4k|uhd)\b""", RegexOption.IGNORE_CASE)
        private val res1080Regex = Regex("""\b(?:1080p?|fhd|full\s*hd)\b""", RegexOption.IGNORE_CASE)
        private val res720Regex = Regex("""\b(?:720p?|hd)\b""", RegexOption.IGNORE_CASE)
        private val res480Regex = Regex("""\b(?:480p?|360p?|576p?|sd)\b""", RegexOption.IGNORE_CASE)

        private val ptTokenRegex = Regex("""\b(?:pt|por|pob|pt-br|ptbr|portugu[eê]s|portuguese|dublado|dub|dual(?:\s*[aá]udio)?|multi)\b|🇧🇷|🇵🇹""", RegexOption.IGNORE_CASE)
        private val enTokenRegex = Regex("""\b(?:en|eng|english|ingl[eê]s|dual(?:\s*[aá]udio)?|multi)\b|🇺🇸|🇬🇧""", RegexOption.IGNORE_CASE)
        private val esTokenRegex = Regex("""\b(?:es|spa|esp|spanish|espanhol|espa[nñ]ol|latino|castellano|multi)\b|🇪🇸""", RegexOption.IGNORE_CASE)

        internal fun detectQuality(stream: StreamItem): StreamQuickQuality? {
            val parsedRes = stream.clientResolve?.stream?.raw?.parsed?.resolution?.trim().orEmpty()
            val badgeText = stream.badges.joinToString(" ") { it.name }
            val text = listOfNotNull(
                parsedRes.takeIf { it.isNotEmpty() },
                stream.name,
                stream.title,
                stream.description,
                stream.behaviorHints.filename,
                badgeText.takeIf { it.isNotBlank() },
            ).joinToString(" ")

            return when {
                res4kRegex.containsMatchIn(text) -> StreamQuickQuality.UHD_4K
                res1080Regex.containsMatchIn(text) -> StreamQuickQuality.FHD_1080
                res720Regex.containsMatchIn(text) -> StreamQuickQuality.HD_720
                res480Regex.containsMatchIn(text) -> StreamQuickQuality.SD_480
                else -> null
            }
        }

        internal fun detectLanguages(stream: StreamItem): Set<StreamQuickLanguage> {
            val out = mutableSetOf<StreamQuickLanguage>()
            val parsedLangs = stream.clientResolve?.stream?.raw?.parsed?.languages.orEmpty()
            val badgeText = stream.badges.joinToString(" ") { it.name }
            val text = (parsedLangs + listOfNotNull(
                stream.name,
                stream.title,
                stream.description,
                stream.behaviorHints.filename,
                badgeText.takeIf { it.isNotBlank() },
            )).joinToString(" ")

            if (ptTokenRegex.containsMatchIn(text)) out += StreamQuickLanguage.PORTUGUESE
            if (enTokenRegex.containsMatchIn(text)) out += StreamQuickLanguage.ENGLISH
            if (esTokenRegex.containsMatchIn(text)) out += StreamQuickLanguage.SPANISH
            return out
        }

        internal fun detectFileTypes(stream: StreamItem): Set<StreamQuickFileType> {
            val out = mutableSetOf<StreamQuickFileType>()
            val isP2p = stream.needsLocalDebridResolve || stream.torrentMagnetUri != null || stream.torrentSchemeUri != null
            val isHttp = !isP2p && (
                stream.playableDirectUrl != null ||
                    stream.isCachedDebridTorrentStream ||
                    stream.isDirectDebridStream ||
                    stream.serverTarget != null
                )
            if (isHttp) out += StreamQuickFileType.HTTP
            if (isP2p || (stream.isTorrentStream && !stream.isCachedDebridTorrentStream && stream.playableDirectUrl == null)) {
                out += StreamQuickFileType.P2P
            }
            return out
        }

        internal fun extractSizeBytes(stream: StreamItem): Long? {
            val explicit = stream.behaviorHints.videoSize
                ?: stream.debridCacheStatus?.cachedSize
                ?: stream.clientResolve?.stream?.raw?.size
                ?: stream.clientResolve?.stream?.raw?.folderSize
            if (explicit != null && explicit > 0L) return explicit

            val text = listOfNotNull(
                stream.name,
                stream.title,
                stream.description,
                stream.badges.joinToString(" ") { it.name }.takeIf { it.isNotBlank() },
            ).joinToString(" ")

            val match = sizeRegex.find(text) ?: return null
            val value = match.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            if (value <= 0.0) return null
            val multiplier = when (match.groupValues[2].lowercase()) {
                "tb", "tib" -> TIB_BYTES
                "gb", "gib" -> GIB_BYTES
                "mb", "mib" -> MIB_BYTES
                else -> KIB_BYTES
            }
            return (value * multiplier).toLong()
        }
    }
}

@Serializable
internal data class StreamQuickFiltersPayload(
    val version: Int = 2,
    val global: StreamQuickFilters = StreamQuickFilters(),
    val byTitle: Map<String, StreamQuickFilters> = emptyMap(),
)

internal fun normalizeTitleFilterKey(parentMetaId: String, videoId: String): String? {
    val parent = parentMetaId.trim()
    if (parent.isNotEmpty()) return parent
    val raw = videoId.trim()
    if (raw.isEmpty()) return null
    val parts = raw.split(':')
    // Remove sufixo :temporada:episodio (ex: tt0760437:1:2 -> tt0760437)
    if (parts.size >= 3 && parts[parts.lastIndex].toIntOrNull() != null && parts[parts.lastIndex - 1].toIntOrNull() != null) {
        return parts.dropLast(2).joinToString(":").trim().takeIf { it.isNotEmpty() }
    }
    return raw
}

internal object StreamQuickFilterStore {
    private const val MAX_TITLE_OVERRIDES = 100
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }
    private val _state = MutableStateFlow(loadPersisted())
    val state: StateFlow<StreamQuickFiltersPayload> = _state.asStateFlow()

    private val _filters = MutableStateFlow(_state.value.global)
    val filters: StateFlow<StreamQuickFilters> = _filters.asStateFlow()

    fun refreshFromStorage() {
        val loaded = loadPersisted()
        _state.value = loaded
        _filters.value = loaded.global
    }

    fun effectiveFilters(titleKey: String?): StreamQuickFilters {
        val current = _state.value
        val key = titleKey?.trim()?.takeIf { it.isNotEmpty() } ?: return current.global
        return current.byTitle[key] ?: current.global
    }

    fun hasTitleOverride(titleKey: String?): Boolean {
        val key = titleKey?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return _state.value.byTitle.containsKey(key)
    }

    fun toggleQuality(quality: StreamQuickQuality, titleKey: String? = null) {
        updateScope(titleKey) { current ->
            val next = if (quality in current.qualities) current.qualities - quality else current.qualities + quality
            current.copy(qualities = next)
        }
    }

    fun toggleLanguage(language: StreamQuickLanguage, titleKey: String? = null) {
        updateScope(titleKey) { current ->
            val next = if (language in current.languages) current.languages - language else current.languages + language
            current.copy(languages = next)
        }
    }

    fun toggleFileType(fileType: StreamQuickFileType, titleKey: String? = null) {
        updateScope(titleKey) { current ->
            val next = if (fileType in current.fileTypes) current.fileTypes - fileType else current.fileTypes + fileType
            current.copy(fileTypes = next)
        }
    }

    fun toggleMaxSizeGb(gb: Int, titleKey: String? = null) {
        updateScope(titleKey) { current ->
            val next = if (gb in current.maxSizesGb) current.maxSizesGb - gb else current.maxSizesGb + gb
            current.copy(maxSizesGb = next)
        }
    }

    fun clear(titleKey: String? = null) {
        val key = titleKey?.trim()?.takeIf { it.isNotEmpty() }
        if (key == null) {
            val next = _state.value.copy(global = StreamQuickFilters())
            commit(next)
        } else {
            val map = LinkedHashMap(_state.value.byTitle)
            if (map.remove(key) != null) {
                commit(_state.value.copy(byTitle = map))
            }
        }
    }

    fun clearEffective(titleKey: String?) {
        if (hasTitleOverride(titleKey)) {
            clear(titleKey)
        } else {
            clear(null)
        }
    }

    private fun updateScope(
        titleKey: String?,
        transform: (StreamQuickFilters) -> StreamQuickFilters,
    ) {
        val key = titleKey?.trim()?.takeIf { it.isNotEmpty() }
        if (key == null) {
            val nextGlobal = transform(_state.value.global)
            commit(_state.value.copy(global = nextGlobal))
            return
        }
        val currentMap = LinkedHashMap(_state.value.byTitle)
        val existing = currentMap.remove(key) ?: StreamQuickFilters()
        val updated = transform(existing)
        if (updated.isActive) {
            currentMap[key] = updated
            while (currentMap.size > MAX_TITLE_OVERRIDES) {
                val oldestKey = currentMap.keys.firstOrNull() ?: break
                currentMap.remove(oldestKey)
            }
        }
        commit(_state.value.copy(byTitle = currentMap))
    }

    private fun commit(next: StreamQuickFiltersPayload) {
        _state.value = next
        _filters.value = next.global
        savePersisted(next)
    }

    private fun loadPersisted(): StreamQuickFiltersPayload {
        val raw = runCatching { StreamBadgeSettingsStorage.loadQuickFilters() }.getOrNull()?.trim().orEmpty()
        if (raw.isEmpty()) return StreamQuickFiltersPayload()
        return runCatching {
            val obj: JsonObject = json.parseToJsonElement(raw).jsonObject
            if ("global" in obj || "byTitle" in obj || "version" in obj) {
                json.decodeFromString<StreamQuickFiltersPayload>(raw)
            } else {
                StreamQuickFiltersPayload(global = json.decodeFromString<StreamQuickFilters>(raw))
            }
        }.getOrDefault(StreamQuickFiltersPayload())
    }

    private fun savePersisted(value: StreamQuickFiltersPayload) {
        runCatching {
            StreamBadgeSettingsStorage.saveQuickFilters(json.encodeToString(value))
        }
    }
}

internal data class QuickFilteredGroupsResult(
    val groups: List<AddonStreamGroup>,
    val hiddenCount: Int,
)

internal fun applyQuickFilters(
    groups: List<AddonStreamGroup>,
    filters: StreamQuickFilters,
    isLiveStream: Boolean,
): QuickFilteredGroupsResult {
    if (isLiveStream || !filters.isActive) {
        return QuickFilteredGroupsResult(groups = groups, hiddenCount = 0)
    }
    var hidden = 0
    val filtered = groups.map { group ->
        val kept = group.streams.filter(filters::matches)
        hidden += (group.streams.size - kept.size)
        group.copy(streams = kept)
    }
    return QuickFilteredGroupsResult(groups = filtered, hiddenCount = hidden)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun StreamQuickFiltersDialog(
    filters: StreamQuickFilters,
    onToggleQuality: (StreamQuickQuality) -> Unit,
    onToggleLanguage: (StreamQuickLanguage) -> Unit,
    onToggleFileType: (StreamQuickFileType) -> Unit,
    onToggleMaxSizeGb: (Int) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    titleScopeAvailable: Boolean = false,
    editingTitleScope: Boolean = false,
    hasTitleOverride: Boolean = false,
    isSeriesScope: Boolean = false,
    onEditingTitleScopeChanged: ((Boolean) -> Unit)? = null,
) {
    val tokens = MaterialTheme.nuvio
    val accent = tokens.colors.accent
    val sizeOptions = listOf(1, 5, 10, 20)
    val activeCount = filters.qualities.size +
        filters.languages.size +
        filters.fileTypes.size +
        filters.maxSizesGb.size

    BasicAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val cardShape = RoundedCornerShape(24.dp)
        val glassSurfaceBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xE0141925),
                Color(0xD40C1018),
            ),
        )
        val glassBorderBrush = Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.20f),
                Color.White.copy(alpha = 0.07f),
            ),
        )

        Box(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .fillMaxWidth()
                .widthIn(max = 408.dp)
                .clip(cardShape)
                .background(glassSurfaceBrush)
                .border(BorderStroke(1.dp, glassBorderBrush), cardShape),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 16.dp, top = 18.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Filtros",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = Color(0xFFF3F2EF),
                        )
                        if (activeCount > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(accent.copy(alpha = 0.20f))
                                    .border(1.dp, accent.copy(alpha = 0.45f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "$activeCount",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 11.sp,
                                    ),
                                    color = Color(0xFFF8F8F6),
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                        modifier = Modifier.size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Fechar",
                                tint = Color.White.copy(alpha = 0.78f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f), thickness = 1.dp)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(15.dp),
                ) {
                    if (titleScopeAvailable && onEditingTitleScopeChanged != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.09f), CircleShape)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                QuickFilterScopeSegment(
                                    label = if (hasTitleOverride) "Só este título •" else "Só este título",
                                    selected = editingTitleScope,
                                    onClick = { onEditingTitleScopeChanged(true) },
                                    modifier = Modifier.weight(1f),
                                )
                                QuickFilterScopeSegment(
                                    label = "Padrão global",
                                    selected = !editingTitleScope,
                                    onClick = { onEditingTitleScopeChanged(false) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = if (editingTitleScope) {
                                    if (isSeriesScope) {
                                        "Salvo para todos os episódios desta série (sobrepõe o padrão global)."
                                    } else {
                                        "Salvo somente para este título (sobrepõe o padrão global)."
                                    }
                                } else {
                                    "Aplicado a todos os títulos sem filtro próprio."
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.50f),
                            )
                        }
                    }

                    QuickFilterGroup(title = "Qualidade") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StreamQuickQuality.entries.forEach { quality ->
                                val label = if (quality == StreamQuickQuality.UHD_4K) "4K" else quality.label
                                QuickFilterPill(
                                    label = label,
                                    selected = quality in filters.qualities,
                                    onClick = { onToggleQuality(quality) },
                                )
                            }
                        }
                    }

                    QuickFilterGroup(title = "Idioma") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StreamQuickLanguage.entries.forEach { language ->
                                val label = when (language) {
                                    StreamQuickLanguage.PORTUGUESE -> "Português"
                                    StreamQuickLanguage.ENGLISH -> "Inglês"
                                    StreamQuickLanguage.SPANISH -> "Espanhol"
                                }
                                QuickFilterPill(
                                    label = label,
                                    selected = language in filters.languages,
                                    onClick = { onToggleLanguage(language) },
                                )
                            }
                        }
                    }

                    QuickFilterGroup(title = "Tipo de fonte") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StreamQuickFileType.entries.forEach { fileType ->
                                QuickFilterPill(
                                    label = fileType.label,
                                    selected = fileType in filters.fileTypes,
                                    onClick = { onToggleFileType(fileType) },
                                )
                            }
                        }
                    }

                    QuickFilterGroup(title = "Tamanho máximo") {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sizeOptions.forEach { gb ->
                                QuickFilterPill(
                                    label = "${gb}GB",
                                    selected = gb in filters.maxSizesGb,
                                    onClick = { onToggleMaxSizeGb(gb) },
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.07f), thickness = 1.dp)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val clearEnabled = if (editingTitleScope) hasTitleOverride || filters.isActive else filters.isActive
                    val clearColor = if (clearEnabled) {
                        Color(0xFFF3F2EF).copy(alpha = 0.88f)
                    } else {
                        Color.White.copy(alpha = 0.34f)
                    }
                    Surface(
                        onClick = onClear,
                        enabled = clearEnabled,
                        shape = CircleShape,
                        color = Color.White.copy(alpha = if (clearEnabled) 0.07f else 0.03f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = if (clearEnabled) 0.12f else 0.06f)),
                    ) {
                        Text(
                            text = if (editingTitleScope && hasTitleOverride) "Usar padrão global" else "Limpar",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                            ),
                            color = clearColor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    Surface(
                        onClick = onDismiss,
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.24f),
                        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.68f)),
                    ) {
                        Text(
                            text = "Aplicar",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            ),
                            color = Color(0xFFF8F8F6),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickFilterGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
            ),
            color = Color(0xFFF3F2EF).copy(alpha = 0.48f),
        )
        content()
    }
}

@Composable
private fun QuickFilterScopeSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    val containerColor by animateColorAsState(
        targetValue = if (selected) tokens.colors.accent.copy(alpha = 0.24f) else Color.Transparent,
        animationSpec = tween(150),
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) tokens.colors.accent.copy(alpha = 0.68f) else Color.Transparent,
        animationSpec = tween(150),
    )
    val contentColor = if (selected) Color(0xFFF8F8F6) else Color.White.copy(alpha = 0.64f)
    Surface(
        onClick = onClick,
        modifier = modifier.height(34.dp),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.5.sp,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val containerColor by animateColorAsState(
        targetValue = if (selected) tokens.colors.accent.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.07f),
        animationSpec = tween(150),
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) tokens.colors.accent.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(150),
    )
    val contentColor = if (selected) Color(0xFFF8F8F6) else Color(0xFFD7D7D5)
    Surface(
        onClick = onClick,
        modifier = Modifier.height(34.dp),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(if (selected) 1.25.dp else 1.dp, borderColor),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 15.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun StreamQuickFiltersNoticeBanner(
    hiddenCount: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (hiddenCount <= 0) return
    val tokens = MaterialTheme.nuvio
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(tokens.colors.accent.copy(alpha = 0.14f))
            .border(1.dp, tokens.colors.accent.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClear)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Fontes ocultas pelos filtros: $hiddenCount",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = tokens.colors.textPrimary.copy(alpha = 0.92f),
        )
        Text(
            text = "Limpar filtros",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = tokens.colors.accent,
        )
    }
}
