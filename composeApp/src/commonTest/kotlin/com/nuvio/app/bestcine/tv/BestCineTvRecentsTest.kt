package com.nuvio.app.bestcine.tv

import kotlin.test.Test
import kotlin.test.assertEquals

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
}
