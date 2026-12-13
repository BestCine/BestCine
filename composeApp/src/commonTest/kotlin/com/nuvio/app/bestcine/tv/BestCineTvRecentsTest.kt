package com.nuvio.app.bestcine.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestCineTvRecentsTest {

    @Test
    fun recordRecentKey_movesToFront_deduplicates_andCapsAtTen() {
        var list = emptyList<String>()
        for (i in 1..12) {
            list = BestCineTvRepository.recordRecentKey(list, "bc_ch::esportes::canal $i")
        }
        assertEquals(10, list.size)
        assertEquals("bc_ch::esportes::canal 12", list.first())
        assertEquals("bc_ch::esportes::canal 3", list.last())

        // Reassistir um canal existente sobe ele para o topo sem duplicar nem alterar o limite.
        val rewatched = BestCineTvRepository.recordRecentKey(list, "bc_ch::esportes::canal 5")
        assertEquals(10, rewatched.size)
        assertEquals("bc_ch::esportes::canal 5", rewatched.first())
        assertEquals(1, rewatched.count { it == "bc_ch::esportes::canal 5" })
    }

    @Test
    fun recordRecentKey_ignoresBlankKeys() {
        val initial = listOf("bc_ch::filmes::hbo")
        assertEquals(initial, BestCineTvRepository.recordRecentKey(initial, "   "))
    }

    @Test
    fun canonicalRecentsForCloud_preservesOrder_filtersVolatileIds_andCapsAtTen() {
        val raw = listOf(
            "  bc_ch::esportes::espn  ",
            "bestcine_tv_12345",
            "bc_ch::abertos::globo",
            "bc_ch::esportes::espn",
            "",
        ) + (1..12).map { "bc_ch::filmes::canal $it" }

        val canonical = BestCineTvRepository.canonicalRecentsForCloud(raw)
        assertEquals(10, canonical.size)
        assertEquals("bc_ch::esportes::espn", canonical[0])
        assertEquals("bc_ch::abertos::globo", canonical[1])
        assertEquals("bc_ch::filmes::canal 1", canonical[2])
        assertFalse(canonical.any { it.startsWith("bestcine_tv_") })
    }

    @Test
    fun reconcileCloudRecents_uploadsLocalWhenRemoteDoesNotExist() {
        val local = listOf("bc_ch::esportes::espn", "bc_ch::abertos::globo")
        val result = BestCineTvRepository.reconcileCloudRecents(
            localKeys = local,
            remoteKeys = emptyList(),
            hasRemote = false,
            alreadySyncedForToken = false,
        )
        assertEquals(local, result.mergedKeys)
        assertTrue(result.shouldPushToCloud)
        assertEquals("merge", result.pushMode)
    }

    @Test
    fun reconcileCloudRecents_mergesOnFirstSyncKeepingRemoteMostRecentFirst() {
        val local = listOf("bc_ch::esportes::sportv", "bc_ch::filmes::hbo")
        val remote = listOf("bc_ch::abertos::globo", "bc_ch::esportes::sportv")
        val result = BestCineTvRepository.reconcileCloudRecents(
            localKeys = local,
            remoteKeys = remote,
            hasRemote = true,
            alreadySyncedForToken = false,
        )
        assertEquals(
            listOf("bc_ch::abertos::globo", "bc_ch::esportes::sportv", "bc_ch::filmes::hbo"),
            result.mergedKeys,
        )
        assertTrue(result.shouldPushToCloud)
        assertEquals("merge", result.pushMode)
    }

    @Test
    fun reconcileCloudRecents_adoptsRemoteOrderAfterAlreadySynced() {
        val local = listOf("bc_ch::esportes::sportv")
        val remote = listOf("bc_ch::abertos::band", "bc_ch::esportes::sportv")
        val result = BestCineTvRepository.reconcileCloudRecents(
            localKeys = local,
            remoteKeys = remote,
            hasRemote = true,
            alreadySyncedForToken = true,
        )
        assertEquals(remote, result.mergedKeys)
        assertFalse(result.shouldPushToCloud)
    }
}
