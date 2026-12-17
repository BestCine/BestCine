package com.nuvio.app.features.home

import com.nuvio.app.bestcine.catalog.BestCineStreamingCatalogs
import com.nuvio.app.core.i18n.localizedMediaTypeLabel
import com.nuvio.app.features.addons.AddonCatalog
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.enabledAddons
import com.nuvio.app.features.catalog.supportsPagination
import com.nuvio.app.features.servers.ServerCatalog
import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.home_catalog_default_title
import org.jetbrains.compose.resources.getString

data class HomeCatalogDefinition(
    val key: String,
    val defaultTitle: String,
    val catalogName: String,
    val addonName: String,
    val manifestUrl: String,
    val type: String,
    val catalogId: String,
    val supportsPagination: Boolean,
    val descriptorSignature: String,
    val serverConnectionId: String? = null,
) {
    val cacheKey: String
        get() = "$key|$descriptorSignature"

    fun titleFor(showCatalogType: Boolean): String =
        if (showCatalogType) defaultTitle else catalogName
}

fun buildAddonCatalogRefreshSignature(addons: List<ManagedAddon>): List<String> =
    addons.enabledAddons().map { addon ->
        val signature = CatalogDescriptorSignature()
        signature.addAddon(addon)
        addon.manifest?.let { manifest ->
            signature.addManifest(manifest)
            manifest.catalogs.forEach(signature::addCatalog)
        }
        signature.value()
    }.sorted()

internal const val BUILTIN_CINEMETA_MANIFEST_URL = "https://v3-cinemeta.strem.io/manifest.json"
internal const val BUILTIN_CINEMETA_MOVIES_KEY = "bestcine_builtin_cinemeta:movie:top"
internal const val BUILTIN_CINEMETA_SERIES_KEY = "bestcine_builtin_cinemeta:series:top"

internal fun buildBuiltinCinemetaHomeDefinitions(): List<HomeCatalogDefinition> = listOf(
    HomeCatalogDefinition(
        key = BUILTIN_CINEMETA_MOVIES_KEY,
        defaultTitle = "Filmes Populares",
        catalogName = "Filmes Populares",
        addonName = "BestCine",
        manifestUrl = BUILTIN_CINEMETA_MANIFEST_URL,
        type = "movie",
        catalogId = "top",
        supportsPagination = true,
        descriptorSignature = "builtin_cinemeta_movie_top_v1",
    ),
    HomeCatalogDefinition(
        key = BUILTIN_CINEMETA_SERIES_KEY,
        defaultTitle = "Séries Populares",
        catalogName = "Séries Populares",
        addonName = "BestCine",
        manifestUrl = BUILTIN_CINEMETA_MANIFEST_URL,
        type = "series",
        catalogId = "top",
        supportsPagination = true,
        descriptorSignature = "builtin_cinemeta_series_top_v1",
    ),
)

fun buildHomeCatalogDefinitions(addons: List<ManagedAddon>): List<HomeCatalogDefinition> {
    val showBestCineDefaults = HomeCatalogSettingsRepository.showBestCineDefaultCatalogs()
    val activeManifestAddons = addons.enabledAddons().mapNotNull { addon ->
        val manifest = addon.manifest ?: return@mapNotNull null
        addon to manifest
    }
    val builtinCinemetaDefs = if (showBestCineDefaults && activeManifestAddons.isNotEmpty()) {
        buildBuiltinCinemetaHomeDefinitions()
    } else {
        emptyList()
    }
    val addonDefs = activeManifestAddons
        .filter { (addon, _) ->
            showBestCineDefaults || !AddonRepository.isBestCineOfficialAddonUrl(addon.manifestUrl)
        }
        .flatMap { (addon, manifest) ->
            val isCinemeta = manifest.id.equals("com.linvo.cinemeta", ignoreCase = true) ||
                addon.manifestUrl.contains("cinemeta", ignoreCase = true)
            manifest.catalogs
                .filter { catalog ->
                    catalog.extra.none { it.isRequired } &&
                        !(
                            isCinemeta && showBestCineDefaults && (
                                catalog.id.equals("top", ignoreCase = true) ||
                                    catalog.id.equals("year", ignoreCase = true) ||
                                    catalog.id.equals("imdbRating", ignoreCase = true)
                                )
                            )
                }
                .map { catalog ->
                    val displayCatalogName = if (isCinemeta) {
                        when (catalog.name.trim().lowercase()) {
                            "featured" -> "Destaques"
                            "new" -> "Novidades"
                            "popular" -> "Populares"
                            else -> catalog.name
                        }
                    } else {
                        catalog.name
                    }
                    HomeCatalogDefinition(
                        key = "${manifest.id}:${catalog.type}:${catalog.id}",
                        defaultTitle = runBlocking {
                            getString(
                                Res.string.home_catalog_default_title,
                                displayCatalogName,
                                localizedMediaTypeLabel(catalog.type),
                            )
                        },
                        catalogName = displayCatalogName,
                        addonName = addon.displayTitle,
                        manifestUrl = addon.manifestUrl,
                        type = catalog.type,
                        catalogId = catalog.id,
                        supportsPagination = catalog.supportsPagination(),
                        descriptorSignature = buildHomeCatalogDescriptorSignature(addon, manifest, catalog),
                    )
                }
        }
    val streamingDefs = BestCineStreamingCatalogs.buildHomeDefinitions(
        HomeCatalogSettingsRepository.streamingCatalogConfig(),
    )
    return (builtinCinemetaDefs + addonDefs + streamingDefs).distinctBy(HomeCatalogDefinition::key) + ServerCatalog.homeDefinitions()
}

private fun buildHomeCatalogDescriptorSignature(
    addon: ManagedAddon,
    manifest: AddonManifest,
    catalog: AddonCatalog,
): String {
    val signature = CatalogDescriptorSignature()
    signature.addAddon(addon)
    signature.addManifest(manifest)
    signature.addCatalog(catalog)
    return signature.value()
}

private class CatalogDescriptorSignature {
    private var hash = -3750763034362895579L

    fun add(value: String?) {
        val text = value.orEmpty()
        mix(text.length)
        text.forEach { character -> mix(character.code) }
    }

    fun add(value: Boolean) {
        mix(if (value) 1 else 0)
    }

    fun add(value: Int?) {
        mix(value ?: Int.MIN_VALUE)
    }

    fun addAddon(addon: ManagedAddon) {
        add(addon.userSetName)
        add(addon.enabled)
        add(addon.isRefreshing)
        add(addon.errorMessage)
        add(addon.manifestUrl)
    }

    fun addManifest(manifest: AddonManifest) {
        add(manifest.id)
        add(manifest.name)
        add(manifest.version)
        add(manifest.description)
        add(manifest.logoUrl)
        add(manifest.transportUrl)
        manifest.types.forEach(::add)
        manifest.idPrefixes.forEach(::add)
        manifest.resources.forEach { resource ->
            add(resource.name)
            resource.types.forEach(::add)
            resource.idPrefixes.forEach(::add)
        }
        add(manifest.behaviorHints.configurable)
        add(manifest.behaviorHints.configurationRequired)
        add(manifest.behaviorHints.adult)
        add(manifest.behaviorHints.p2p)
    }

    fun addCatalog(catalog: AddonCatalog) {
        add(catalog.type)
        add(catalog.id)
        add(catalog.name)
        add(catalog.supportsPagination())
        catalog.extra.forEach { extra ->
            add(extra.name)
            add(extra.isRequired)
            extra.options.forEach(::add)
            add(extra.optionsLimit)
        }
    }

    fun value(): String = hash.toULong().toString(16)

    private fun mix(value: Int) {
        hash = (hash xor value.toLong()) * 1099511628211L
    }
}

internal fun String.displayLabel(): String = localizedMediaTypeLabel(this)
