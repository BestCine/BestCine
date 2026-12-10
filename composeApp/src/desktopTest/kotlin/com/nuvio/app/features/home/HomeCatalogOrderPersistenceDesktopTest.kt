package com.nuvio.app.features.home

import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.features.addons.AddonCatalog
import com.nuvio.app.features.addons.AddonManifest
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.collection.Collection
import com.nuvio.app.features.collection.CollectionFolder
import com.nuvio.app.features.collection.CollectionRepository
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class HomeCatalogOrderPersistenceDesktopTest {

    @Test
    fun syncBestCineCatalogOrder_preservesUserOrder_whenExternalAddonsAndCollectionsLoadLater(): Unit = runBlocking {
        val store = DesktopStorage.store("nuvio_home_catalog_settings")
        val storageKey = ProfileScopedKey.of("home_catalog_settings")
        val previousPayload = store.getString(storageKey)
        try {
            store.putString(storageKey, null)
            CollectionRepository.clearLocalState()
            HomeRepository.clear()
            HomeCatalogSettingsRepository.clearLocalState()
            HomeCatalogSettingsRepository.setHeroEnabled(false)

            val bestCineUrl = "https://api.example.test/bc_test/manifest.json"
            val bestCineAddon = ManagedAddon(
                manifestUrl = bestCineUrl,
                manifest = AddonManifest(
                    id = "org.bestcine.addon",
                    name = "BestCine",
                    description = "",
                    version = "1",
                    resources = emptyList(),
                    types = listOf("movie"),
                    catalogs = listOf(
                        AddonCatalog(type = "movie", id = "populares", name = "Populares"),
                        AddonCatalog(type = "movie", id = "lancamentos", name = "Lancamentos"),
                    ),
                    transportUrl = "https://api.example.test/bc_test",
                ),
            )
            val externalAddon = ManagedAddon(
                manifestUrl = "https://ext.example.test/manifest.json",
                manifest = AddonManifest(
                    id = "ext.catalog",
                    name = "External",
                    description = "",
                    version = "1",
                    resources = emptyList(),
                    types = listOf("movie"),
                    catalogs = listOf(
                        AddonCatalog(type = "movie", id = "top", name = "Top External"),
                    ),
                    transportUrl = "https://ext.example.test",
                ),
            )
            val favCollection = Collection(
                id = "favorites",
                title = "Favorites",
                folders = listOf(CollectionFolder(id = "movies", title = "Movies")),
            )

            HomeCatalogSettingsRepository.syncCatalogs(listOf(bestCineAddon, externalAddon))
            HomeCatalogSettingsRepository.syncCollections(listOf(favCollection))

            // Usuário coloca coleção e addon externo no topo da Home.
            val initialKeys = HomeCatalogSettingsRepository.uiState.value.items.map { it.key }
            val collectionKey = "collection_${favCollection.id}"
            val externalKey = "ext.catalog:movie:top"
            HomeCatalogSettingsRepository.moveByIndex(initialKeys.indexOf(collectionKey), 0)
            val afterFirstMove = HomeCatalogSettingsRepository.uiState.value.items.map { it.key }
            HomeCatalogSettingsRepository.moveByIndex(afterFirstMove.indexOf(externalKey), 1)
            val expectedCustomOrder = HomeCatalogSettingsRepository.uiState.value.items.map { it.key }
            assertEquals(collectionKey, expectedCustomOrder[0])
            assertEquals(externalKey, expectedCustomOrder[1])

            // Simula reinício após atualização: BestCine carrega antes do addon externo e das coleções
            // (e ainda traz um catálogo novo adicionado no servidor).
            val updatedBestCineAddon = bestCineAddon.copy(
                manifest = bestCineAddon.manifest!!.copy(
                    catalogs = bestCineAddon.manifest.catalogs + AddonCatalog(
                        type = "movie",
                        id = "novidades",
                        name = "Novidades",
                    ),
                ),
            )
            HomeCatalogSettingsRepository.onProfileChanged()
            HomeCatalogSettingsRepository.syncBestCineCatalogOrder(
                addons = listOf(updatedBestCineAddon),
                bestCineManifestUrl = bestCineUrl,
            )

            // Addon externo e coleções terminam de carregar depois.
            HomeCatalogSettingsRepository.syncCatalogs(listOf(updatedBestCineAddon, externalAddon))
            HomeCatalogSettingsRepository.syncCollections(listOf(favCollection))

            val finalOrder = HomeCatalogSettingsRepository.uiState.value.items.map { it.key }
            assertEquals(
                expectedCustomOrder + "org.bestcine.addon:movie:novidades",
                finalOrder,
            )
        } finally {
            HomeRepository.clear()
            CollectionRepository.clearLocalState()
            HomeCatalogSettingsRepository.clearLocalState()
            store.putString(storageKey, previousPayload)
        }
    }
}
