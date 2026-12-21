package com.nuvio.app.bestcine.tv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestCineTvFavoritesSyncTest {

    @Test
    fun canonicalFavoritesExcludesVolatileIdsAndDeduplicates() {
        val canonical = BestCineTvRepository.canonicalFavoritesForCloud(
            setOf(
                "bestcine_tv_12",
                "bc_ch::abertos::globo sp",
                "  bc_ch::abertos::globo sp  ",
                "bcname:sportv",
            ),
        )
        assertEquals(listOf("bc_ch::abertos::globo sp", "bcname:sportv"), canonical)
    }

    @Test
    fun firstSyncWithoutRemoteUploadsLocalFavorites() {
        val res = BestCineTvRepository.reconcileCloudFavorites(
            localKeys = setOf("bc_ch::abertos::globo sp"),
            remoteKeys = emptyList(),
            hasRemote = false,
            alreadySyncedForToken = false,
        )
        assertEquals(setOf("bc_ch::abertos::globo sp"), res.mergedKeys)
        assertTrue(res.shouldPushToCloud)
        assertEquals("replace", res.pushMode)
    }

    @Test
    fun syncWithRemoteRespectsRemovalsWithoutResurrectingLocalChannels() {
        val res = BestCineTvRepository.reconcileCloudFavorites(
            localKeys = setOf("bc_ch::abertos::globo sp", "bc_ch::esportes::sportv"),
            remoteKeys = listOf("bc_ch::esportes::sportv"),
            hasRemote = true,
            alreadySyncedForToken = false,
        )
        assertEquals(
            setOf("bc_ch::esportes::sportv"),
            res.mergedKeys,
        )
        assertFalse(res.shouldPushToCloud)
    }

    @Test
    fun syncRespectsRemoteClearEvenAfterRestart() {
        val res = BestCineTvRepository.reconcileCloudFavorites(
            localKeys = setOf("bc_ch::abertos::globo sp"),
            remoteKeys = emptyList(),
            hasRemote = true,
            alreadySyncedForToken = false,
        )
        assertEquals(emptySet(), res.mergedKeys)
        assertFalse(res.shouldPushToCloud)
    }
}
