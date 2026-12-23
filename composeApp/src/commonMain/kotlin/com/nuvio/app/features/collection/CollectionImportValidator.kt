package com.nuvio.app.features.collection

import com.nuvio.app.features.addons.isOfficialTorrentioManifest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

internal sealed interface CollectionPayloadInspection {
    data class CollectionsArray(val normalizedJson: String) : CollectionPayloadInspection
    data class BlockedOrUnsupported(val message: String) : CollectionPayloadInspection
    data class ParseError(val message: String) : CollectionPayloadInspection
}

private val inspectionJson = Json {
    ignoreUnknownKeys = true
    isLenient = false
}

private val PLUGIN_BUNDLE_KEYS = setOf(
    "plugins",
    "plugin",
    "pluginrepositories",
    "pluginrepos",
    "repositories",
    "scrapers",
    "providers",
    "extensions",
    "scripts",
)

private val ADDON_BUNDLE_KEYS = setOf(
    "addons",
    "installedaddons",
    "stremioaddons",
    "addonslist",
    "externaladdons",
)

private val STREAM_ADDON_BUNDLE_KEYS = setOf(
    "streamaddons",
    "streamsaddons",
)

private val DISALLOWED_COLLECTION_SOURCE_PROVIDERS = setOf(
    "plugin",
    "plugins",
    "scraper",
    "scrapers",
    "provider",
    "providers",
    "stream",
    "streams",
)

internal fun isCollectionImportUrl(rawInput: String): Boolean {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
    return trimmed.startsWith("https://", ignoreCase = true) ||
        trimmed.startsWith("http://", ignoreCase = true)
}

internal fun inspectCollectionImportPayload(
    rawInput: String,
    sourceUrl: String? = null,
): CollectionPayloadInspection {
    val cleaned = rawInput.removePrefix("\uFEFF").trim()
    if (cleaned.isEmpty()) {
        return CollectionPayloadInspection.ParseError("JSON está vazio.")
    }
    if (cleaned.startsWith("<!doctype", ignoreCase = true) || cleaned.startsWith("<html", ignoreCase = true)) {
        return CollectionPayloadInspection.ParseError(
            "O link retornou uma página HTML em vez de um arquivo JSON de coleções. Verifique se a URL aponta diretamente para um arquivo .json.",
        )
    }

    val parsed = try {
        inspectionJson.parseToJsonElement(cleaned)
    } catch (e: Exception) {
        val hint = if (sourceUrl != null) {
            "O conteúdo retornado pelo link não é um JSON válido."
        } else {
            e.message?.takeIf { it.isNotBlank() } ?: "formato inválido"
        }
        return CollectionPayloadInspection.ParseError(hint)
    }

    return when (parsed) {
        is JsonObject -> inspectRootObject(parsed, sourceUrl)
        is JsonArray -> inspectRootArray(parsed)
        else -> CollectionPayloadInspection.BlockedOrUnsupported(
            "Este conteúdo não está no formato de coleções do BestCine (esperada uma lista de coleções em JSON).",
        )
    }
}

private data class BlockedFindings(
    val plugins: MutableList<String> = mutableListOf(),
    val streamAddons: MutableList<String> = mutableListOf(),
    val externalAddons: MutableList<String> = mutableListOf(),
    val allowedAddons: MutableList<String> = mutableListOf(),
) {
    val hasBlockedPolicyItems: Boolean
        get() = plugins.isNotEmpty() || streamAddons.isNotEmpty() || externalAddons.isNotEmpty()
}

private fun inspectRootObject(
    obj: JsonObject,
    sourceUrl: String?,
): CollectionPayloadInspection {
    // 1. Manifesto individual de addon Stremio (ex.: .../manifest.json)
    if (looksLikeStremioManifest(obj)) {
        val manifestName = obj.firstStringField("name", "id") ?: "Addon"
        val manifestId = obj.firstStringField("id")
        val manifestUrl = obj.firstStringField("transportUrl", "manifestUrl", "url") ?: sourceUrl.orEmpty()
        val isTorrentio = isOfficialTorrentioManifest(manifestUrl = manifestUrl, manifestId = manifestId)
        val hasStream = manifestDeclaresStreamResource(obj)
        return if (hasStream && !isTorrentio) {
            CollectionPayloadInspection.BlockedOrUnsupported(
                buildString {
                    appendLine("Não é possível importar este arquivo no BestCine.")
                    appendLine()
                    appendLine("Item não permitido detectado:")
                    appendLine("• Addon externo de stream ($manifestName)")
                    appendLine()
                    append("O BestCine não permite plugins nem addons externos de stream (exceto o Torrentio oficial). Este campo aceita apenas coleções (.json).")
                },
            )
        } else {
            CollectionPayloadInspection.BlockedOrUnsupported(
                "Este arquivo/link é um manifesto de addon ($manifestName), e não uma coleção.\n\nPara instalar addons permitidos (catálogo, legendas, metadados ou Torrentio oficial), acesse Configurações → Addons.",
            )
        }
    }

    // 2. Manifesto individual de repositório de plugins/scrapers
    val findings = BlockedFindings()
    if (looksLikePluginObject(obj)) {
        val scrapers = obj.valueIgnoreCase("scrapers") as? JsonArray
        if (scrapers != null && scrapers.isNotEmpty()) {
            collectPluginLabels(scrapers, findings.plugins)
        } else {
            findings.plugins += (obj.firstStringField("name", "title", "id", "filename") ?: "Plugin externo")
        }
    }

    // 3. Inspeciona chaves de pacotes/backups/configurações completas (Nuvio / Stremio / Cinebra etc.)
    for ((rawKey, value) in obj) {
        val key = rawKey.lowercase()
        when {
            key in PLUGIN_BUNDLE_KEYS -> {
                if (isMeaningfulNonEmptyValue(value)) {
                    collectPluginLabels(value, findings.plugins)
                }
            }
            key in STREAM_ADDON_BUNDLE_KEYS -> {
                if (isMeaningfulNonEmptyValue(value)) {
                    collectAddonLabels(value, findings, forceStreamCategory = true)
                }
            }
            key in ADDON_BUNDLE_KEYS -> {
                if (isMeaningfulNonEmptyValue(value)) {
                    collectAddonLabels(value, findings, forceStreamCategory = false)
                }
            }
        }
    }

    if (findings.hasBlockedPolicyItems) {
        return CollectionPayloadInspection.BlockedOrUnsupported(formatBlockedFindingsMessage(findings))
    }

    // 4. Objeto wrapper legítimo contendo apenas {"collections": [...]}
    val wrappedCollections = obj.valueIgnoreCase("collections") as? JsonArray
    if (wrappedCollections != null) {
        return inspectRootArray(wrappedCollections)
    }

    if (findings.allowedAddons.isNotEmpty()) {
        return CollectionPayloadInspection.BlockedOrUnsupported(
            "Este arquivo contém apenas configurações de addons (${formatLabelPreview(findings.allowedAddons)}), e não coleções.\n\nPara gerenciar addons permitidos (catálogo, legendas, metadados ou Torrentio oficial), acesse Configurações → Addons.",
        )
    }

    return CollectionPayloadInspection.BlockedOrUnsupported(
        "Este JSON não está no formato de coleções do BestCine (esperada uma lista de coleções '[...]').",
    )
}

private fun inspectRootArray(array: JsonArray): CollectionPayloadInspection {
    val findings = BlockedFindings()
    var hasCollectionLikeElement = false

    for (element in array) {
        when (element) {
            is JsonObject -> {
                val isCollectionLike = element.containsKeyIgnoreCase("folders")
                if (isCollectionLike) {
                    hasCollectionLikeElement = true
                    inspectCollectionObjectSources(element, findings)
                } else if (looksLikePluginObject(element)) {
                    val nestedScrapers = element.valueIgnoreCase("scrapers") as? JsonArray
                    if (nestedScrapers != null && nestedScrapers.isNotEmpty()) {
                        collectPluginLabels(nestedScrapers, findings.plugins)
                    } else {
                        findings.plugins += (element.firstStringField("name", "title", "id", "filename") ?: "Plugin externo")
                    }
                } else if (looksLikeAddonObject(element)) {
                    classifyAddonObject(element, findings, forceStreamCategory = false)
                }
            }
            is JsonPrimitive -> {
                val text = element.contentOrNull?.trim().orEmpty()
                if (isCollectionImportUrl(text)) {
                    classifyAddonUrl(text, findings, forceStreamCategory = false)
                }
            }
            else -> Unit
        }
    }

    if (findings.hasBlockedPolicyItems) {
        return CollectionPayloadInspection.BlockedOrUnsupported(formatBlockedFindingsMessage(findings))
    }

    if (!hasCollectionLikeElement && findings.allowedAddons.isNotEmpty()) {
        return CollectionPayloadInspection.BlockedOrUnsupported(
            "Este arquivo contém uma lista de addons (${formatLabelPreview(findings.allowedAddons)}), e não coleções.\n\nPara gerenciar addons permitidos (catálogo, legendas, metadados ou Torrentio oficial), acesse Configurações → Addons.",
        )
    }

    return CollectionPayloadInspection.CollectionsArray(array.toString())
}

private fun inspectCollectionObjectSources(
    collectionObj: JsonObject,
    findings: BlockedFindings,
) {
    val folders = collectionObj.valueIgnoreCase("folders") as? JsonArray ?: return
    for (folderEl in folders) {
        val folderObj = folderEl as? JsonObject ?: continue
        val sources = folderObj.valueIgnoreCase("sources") as? JsonArray ?: continue
        for (sourceEl in sources) {
            val sourceObj = sourceEl as? JsonObject ?: continue
            val provider = sourceObj.firstStringField("provider")?.lowercase() ?: continue
            if (provider in DISALLOWED_COLLECTION_SOURCE_PROVIDERS) {
                val label = sourceObj.firstStringField("title", "addonId", "catalogId") ?: "provider: $provider"
                if (provider == "stream" || provider == "streams") {
                    findings.streamAddons += label
                } else {
                    findings.plugins += label
                }
            }
        }
    }
}

private fun collectPluginLabels(value: JsonElement, target: MutableList<String>) {
    when (value) {
        is JsonArray -> {
            if (value.isEmpty()) return
            for (item in value) {
                when (item) {
                    is JsonObject -> {
                        val nested = item.valueIgnoreCase("scrapers") as? JsonArray
                        if (nested != null && nested.isNotEmpty()) {
                            collectPluginLabels(nested, target)
                        } else {
                            target += (
                                item.firstStringField("name", "title", "id", "filename", "manifestUrl", "url")
                                    ?: "Plugin externo"
                                )
                        }
                    }
                    is JsonPrimitive -> {
                        val str = item.contentOrNull?.trim().orEmpty()
                        if (str.isNotEmpty()) target += compactUrlOrLabel(str)
                    }
                    else -> target += "Plugin externo"
                }
            }
        }
        is JsonObject -> {
            val nested = value.valueIgnoreCase("scrapers") as? JsonArray
                ?: value.valueIgnoreCase("repositories") as? JsonArray
                ?: value.valueIgnoreCase("plugins") as? JsonArray
            if (nested != null && nested.isNotEmpty()) {
                collectPluginLabels(nested, target)
            } else if (value.isNotEmpty()) {
                target += (
                    value.firstStringField("name", "title", "id", "manifestUrl", "url")
                        ?: "Plugins externos"
                    )
            }
        }
        is JsonPrimitive -> {
            val str = value.contentOrNull?.trim().orEmpty()
            if (str.isNotEmpty() && value.booleanOrNull != false) {
                target += compactUrlOrLabel(str)
            }
        }
    }
}

private fun collectAddonLabels(
    value: JsonElement,
    findings: BlockedFindings,
    forceStreamCategory: Boolean,
) {
    when (value) {
        is JsonArray -> {
            for (item in value) {
                when (item) {
                    is JsonObject -> classifyAddonObject(item, findings, forceStreamCategory)
                    is JsonPrimitive -> {
                        val str = item.contentOrNull?.trim().orEmpty()
                        if (str.isNotEmpty()) classifyAddonUrl(str, findings, forceStreamCategory)
                    }
                    else -> Unit
                }
            }
        }
        is JsonObject -> {
            val nestedList = value.valueIgnoreCase("addons") as? JsonArray
                ?: value.valueIgnoreCase("items") as? JsonArray
            if (nestedList != null) {
                collectAddonLabels(nestedList, findings, forceStreamCategory)
            } else if (value.isNotEmpty()) {
                classifyAddonObject(value, findings, forceStreamCategory)
            }
        }
        is JsonPrimitive -> {
            val str = value.contentOrNull?.trim().orEmpty()
            if (str.isNotEmpty()) classifyAddonUrl(str, findings, forceStreamCategory)
        }
    }
}

private fun classifyAddonObject(
    obj: JsonObject,
    findings: BlockedFindings,
    forceStreamCategory: Boolean,
) {
    val manifestObj = (obj.valueIgnoreCase("manifest") as? JsonObject) ?: obj
    val manifestUrl = obj.firstStringField("transportUrl", "manifestUrl", "url")
        ?: manifestObj.firstStringField("transportUrl", "manifestUrl", "url")
        ?: ""
    val manifestId = manifestObj.firstStringField("id") ?: obj.firstStringField("id")
    val label = manifestObj.firstStringField("name", "title")
        ?: obj.firstStringField("userSetName", "name", "title")
        ?: manifestId
        ?: manifestUrl.takeIf { it.isNotBlank() }?.let(::compactUrlOrLabel)
        ?: "Addon externo"

    val isTorrentio = isOfficialTorrentioManifest(manifestUrl = manifestUrl, manifestId = manifestId)
    if (isTorrentio) {
        findings.allowedAddons += label
        return
    }

    val resourcesEl = manifestObj.valueIgnoreCase("resources") as? JsonArray
    if (forceStreamCategory || manifestDeclaresStreamResource(manifestObj)) {
        findings.streamAddons += label
    } else if (resourcesEl != null) {
        findings.allowedAddons += label
    } else {
        // Sem lista de resources (ex.: apenas URL/nome do addon) — pode conter streams externos
        findings.externalAddons += label
    }
}

private fun classifyAddonUrl(
    rawUrl: String,
    findings: BlockedFindings,
    forceStreamCategory: Boolean,
) {
    val label = compactUrlOrLabel(rawUrl)
    if (isOfficialTorrentioManifest(manifestUrl = rawUrl, manifestId = null)) {
        findings.allowedAddons += label
        return
    }
    if (forceStreamCategory) {
        findings.streamAddons += label
    } else {
        findings.externalAddons += label
    }
}

private fun formatBlockedFindingsMessage(findings: BlockedFindings): String =
    buildString {
        appendLine("Não é possível importar este arquivo no BestCine.")
        appendLine()
        appendLine("Itens não permitidos detectados:")
        if (findings.plugins.isNotEmpty()) {
            appendLine("• Plugins / provedores externos (${findings.plugins.size}): ${formatLabelPreview(findings.plugins)}")
        }
        if (findings.streamAddons.isNotEmpty()) {
            appendLine("• Addons externos de stream (${findings.streamAddons.size}): ${formatLabelPreview(findings.streamAddons)}")
        }
        if (findings.externalAddons.isNotEmpty()) {
            appendLine("• Addons externos (${findings.externalAddons.size}): ${formatLabelPreview(findings.externalAddons)}")
        }
        appendLine()
        append("O BestCine não permite plugins nem addons externos de stream (exceto o Torrentio oficial). Este campo aceita apenas coleções (.json).")
    }

private fun formatLabelPreview(labels: List<String>, maxItems: Int = 5): String {
    val unique = labels.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    if (unique.isEmpty()) return ""
    val shown = unique.take(maxItems).joinToString(", ")
    val remaining = unique.size - maxItems
    return if (remaining > 0) "$shown e mais $remaining" else shown
}

private fun compactUrlOrLabel(value: String): String {
    val trimmed = value.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
        return trimmed
    }
    val host = trimmed.substringAfter("://", trimmed).substringBefore("/").substringBefore("?")
    return host.ifBlank { trimmed }
}

private fun looksLikeStremioManifest(obj: JsonObject): Boolean {
    val hasResources = obj.valueIgnoreCase("resources") is JsonArray
    val hasIdentity = obj.containsKeyIgnoreCase("id") || obj.containsKeyIgnoreCase("name")
    val hasCatalogsOrTypes = obj.valueIgnoreCase("catalogs") is JsonArray || obj.valueIgnoreCase("types") is JsonArray
    return hasResources && hasIdentity && hasCatalogsOrTypes
}

private fun looksLikeAddonObject(obj: JsonObject): Boolean {
    if (looksLikeStremioManifest(obj)) return true
    val hasManifest = obj.valueIgnoreCase("manifest") is JsonObject
    val hasAddonUrl = obj.containsKeyIgnoreCase("transportUrl") || obj.containsKeyIgnoreCase("manifestUrl")
    return hasManifest || hasAddonUrl
}

private fun looksLikePluginObject(obj: JsonObject): Boolean {
    if (obj.valueIgnoreCase("scrapers") is JsonArray) return true
    val hasCodeOrScript = obj.containsKeyIgnoreCase("filename") ||
        obj.containsKeyIgnoreCase("scriptUrl") ||
        obj.containsKeyIgnoreCase("code") ||
        obj.containsKeyIgnoreCase("repositoryUrl")
    val hasPluginMeta = obj.containsKeyIgnoreCase("supportedTypes") ||
        obj.containsKeyIgnoreCase("manifestEnabled") ||
        obj.containsKeyIgnoreCase("scraperCount")
    return hasCodeOrScript || hasPluginMeta
}

private fun manifestDeclaresStreamResource(obj: JsonObject): Boolean {
    val resources = obj.valueIgnoreCase("resources") as? JsonArray ?: return false
    return resources.any { res ->
        when (res) {
            is JsonPrimitive -> res.contentOrNull.equals("stream", ignoreCase = true)
            is JsonObject -> res.firstStringField("name").equals("stream", ignoreCase = true)
            else -> false
        }
    }
}

private fun isMeaningfulNonEmptyValue(value: JsonElement): Boolean =
    when (value) {
        is JsonNull -> false
        is JsonArray -> value.isNotEmpty()
        is JsonObject -> value.isNotEmpty()
        is JsonPrimitive -> {
            val bool = value.booleanOrNull
            if (bool != null) bool else !value.contentOrNull.isNullOrBlank()
        }
    }

private fun JsonObject.containsKeyIgnoreCase(target: String): Boolean =
    keys.any { it.equals(target, ignoreCase = true) }

private fun JsonObject.valueIgnoreCase(target: String): JsonElement? =
    entries.firstOrNull { (key, _) -> key.equals(target, ignoreCase = true) }?.value

private fun JsonObject.firstStringField(vararg names: String): String? {
    for (name in names) {
        val primitive = valueIgnoreCase(name) as? JsonPrimitive ?: continue
        val text = primitive.contentOrNull?.trim()
        if (!text.isNullOrEmpty()) return text
    }
    return null
}
