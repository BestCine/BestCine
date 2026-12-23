package com.nuvio.app.features.collection

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CollectionRepositoryTest {
    @Test
    fun `deduplication keeps stable order and latest collection value`() {
        val collections = listOf(
            Collection(id = "duplicate", title = "Old value"),
            Collection(id = "other", title = "Other"),
            Collection(id = "duplicate", title = "Latest value"),
        )

        val result = collections.deduplicatedById()

        assertEquals(listOf("duplicate", "other"), result.map(Collection::id))
        assertEquals("Latest value", result.first().title)
    }

    @Test
    fun `upsert replaces duplicate collection without changing its position`() {
        val collections = listOf(
            Collection(id = "duplicate", title = "Old value"),
            Collection(id = "other", title = "Other"),
            Collection(id = "duplicate", title = "Stale duplicate"),
        )

        val result = collections.upsertCollectionById(
            Collection(id = "duplicate", title = "Replacement"),
        )

        assertEquals(listOf("duplicate", "other"), result.map(Collection::id))
        assertEquals("Replacement", result.first().title)
    }

    @Test
    fun `isCollectionImportUrl recognizes single line http and https urls`() {
        assertTrue(isCollectionImportUrl("https://api.example.test/collections.json"))
        assertTrue(isCollectionImportUrl("  http://api.example.test/list.json  "))
        assertFalse(isCollectionImportUrl("[{\"id\":\"c1\",\"title\":\"A\"}]"))
        assertFalse(isCollectionImportUrl("https://api.example.test/a.json\nhttps://api.example.test/b.json"))
        assertFalse(isCollectionImportUrl("   "))
    }

    @Test
    fun `inspectCollectionImportPayload accepts valid collections array and pure wrapper`() {
        val arrayPayload = """
            [
              {
                "id": "col-1",
                "title": "Favoritos",
                "folders": [
                  {
                    "id": "f-1",
                    "title": "Ação",
                    "sources": [
                      { "provider": "tmdb", "tmdbSourceType": "DISCOVER", "mediaType": "movie" }
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()

        val arrayResult = inspectCollectionImportPayload(arrayPayload)
        assertIs<CollectionPayloadInspection.CollectionsArray>(arrayResult)

        val wrappedResult = inspectCollectionImportPayload("""{"collections": $arrayPayload}""")
        assertIs<CollectionPayloadInspection.CollectionsArray>(wrappedResult)
    }

    @Test
    fun `inspectCollectionImportPayload blocks bundles with plugins and external stream addons`() {
        val bundle = """
            {
              "plugins": [
                { "id": "p1", "name": "Scraper Alfa", "filename": "alfa.js" },
                { "id": "p2", "name": "Scraper Beta", "filename": "beta.js" }
              ],
              "addons": [
                {
                  "transportUrl": "https://streams.example.test/manifest.json",
                  "manifest": {
                    "id": "com.example.streams",
                    "name": "Stream Externo X",
                    "resources": ["stream", "catalog"],
                    "types": ["movie"]
                  }
                },
                {
                  "transportUrl": "https://torrentio.strem.fun/manifest.json",
                  "manifest": {
                    "id": "com.stremio.torrentio.addon",
                    "name": "Torrentio",
                    "resources": ["stream"],
                    "types": ["movie"]
                  }
                }
              ],
              "collections": []
            }
        """.trimIndent()

        val result = inspectCollectionImportPayload(bundle)
        val blocked = assertIs<CollectionPayloadInspection.BlockedOrUnsupported>(result)
        assertTrue(blocked.message.contains("Plugins / provedores externos (2)"))
        assertTrue(blocked.message.contains("Scraper Alfa"))
        assertTrue(blocked.message.contains("Addons externos de stream (1)"))
        assertTrue(blocked.message.contains("Stream Externo X"))
        assertFalse(blocked.message.contains("Torrentio,"))
    }

    @Test
    fun `inspectCollectionImportPayload blocks plugin repository manifest`() {
        val pluginRepo = """
            {
              "name": "Repo Externo",
              "version": "1.0.0",
              "scrapers": [
                { "id": "s1", "name": "Provedor Um", "version": "1.0", "filename": "um.js" }
              ]
            }
        """.trimIndent()

        val result = inspectCollectionImportPayload(pluginRepo)
        val blocked = assertIs<CollectionPayloadInspection.BlockedOrUnsupported>(result)
        assertTrue(blocked.message.contains("Plugins / provedores externos"))
        assertTrue(blocked.message.contains("Provedor Um"))
    }

    @Test
    fun `inspectCollectionImportPayload distinguishes stream addon manifest from catalog addon manifest`() {
        val streamManifest = """
            {
              "id": "com.example.stream",
              "name": "External Streamer",
              "version": "1.0.0",
              "resources": ["stream"],
              "types": ["movie"],
              "catalogs": []
            }
        """.trimIndent()
        val streamBlocked = assertIs<CollectionPayloadInspection.BlockedOrUnsupported>(
            inspectCollectionImportPayload(streamManifest, sourceUrl = "https://addons.example.test/manifest.json"),
        )
        assertTrue(streamBlocked.message.contains("Addon externo de stream (External Streamer)"))

        val catalogManifest = """
            {
              "id": "com.example.catalog",
              "name": "Catálogo Exemplo",
              "version": "1.0.0",
              "resources": ["catalog"],
              "types": ["movie"],
              "catalogs": [{ "type": "movie", "id": "top", "name": "Top" }]
            }
        """.trimIndent()
        val catalogInfo = assertIs<CollectionPayloadInspection.BlockedOrUnsupported>(
            inspectCollectionImportPayload(catalogManifest, sourceUrl = "https://catalog.example.test/manifest.json"),
        )
        assertTrue(catalogInfo.message.contains("Configurações → Addons"))
    }

    @Test
    fun `inspectCollectionImportPayload blocks collection sources with plugin provider and html responses`() {
        val collectionWithPluginSource = """
            [
              {
                "id": "c1",
                "title": "Teste",
                "folders": [
                  {
                    "id": "f1",
                    "title": "Pasta",
                    "sources": [
                      { "provider": "plugin", "title": "Plugin XYZ" }
                    ]
                  }
                ]
              }
            ]
        """.trimIndent()
        val blocked = assertIs<CollectionPayloadInspection.BlockedOrUnsupported>(
            inspectCollectionImportPayload(collectionWithPluginSource),
        )
        assertTrue(blocked.message.contains("Plugin XYZ"))

        val htmlError = assertIs<CollectionPayloadInspection.ParseError>(
            inspectCollectionImportPayload("<!DOCTYPE html><html><body>Not found</body></html>", sourceUrl = "https://api.example.test/page"),
        )
        assertTrue(htmlError.message.contains("HTML"))
    }
}
