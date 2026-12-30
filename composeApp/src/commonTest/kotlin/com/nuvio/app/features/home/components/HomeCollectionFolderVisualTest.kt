package com.nuvio.app.features.home.components

import com.nuvio.app.features.collection.CollectionFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HomeCollectionFolderVisualTest {
    @Test
    fun staticCoverWithFocusGifPreservesStaticCoverAndEnablesAnimation() {
        val folder = CollectionFolder(
            id = "f1",
            title = "Marvel",
            coverImageUrl = "https://cdn.example.test/marvel.png",
            focusGifUrl = "https://cdn.example.test/marvel.gif",
            focusGifEnabled = true,
            mobileFocusGifEnabled = true,
        )

        val visual = resolveCollectionFolderCardVisual(folder)

        assertEquals("https://cdn.example.test/marvel.gif", visual.imageUrl)
        assertEquals("https://cdn.example.test/marvel.png", visual.staticImageUrl)
        assertTrue(visual.animateIfPossible)
    }

    @Test
    fun disabledFocusGifFallsBackToStaticCover() {
        val folder = CollectionFolder(
            id = "f2",
            title = "DC",
            coverImageUrl = "https://cdn.example.test/dc.jpg",
            focusGifUrl = "https://cdn.example.test/dc.gif",
            focusGifEnabled = false,
            mobileFocusGifEnabled = true,
        )

        val visual = resolveCollectionFolderCardVisual(folder)

        assertEquals("https://cdn.example.test/dc.jpg", visual.imageUrl)
        assertEquals("https://cdn.example.test/dc.jpg", visual.staticImageUrl)
        assertFalse(visual.animateIfPossible)
    }

    @Test
    fun gifDirectlyInCoverImageAnimatesWithoutStaticFallback() {
        val folder = CollectionFolder(
            id = "f3",
            title = "Animes",
            coverImageUrl = "https://cdn.example.test/animes.gif?v=1",
            focusGifUrl = null,
            focusGifEnabled = true,
            mobileFocusGifEnabled = true,
        )

        val visual = resolveCollectionFolderCardVisual(folder)

        assertEquals("https://cdn.example.test/animes.gif?v=1", visual.imageUrl)
        assertNull(visual.staticImageUrl)
        assertTrue(visual.animateIfPossible)
    }

    @Test
    fun onlyFocusGifAnimatesDirectly() {
        val folder = CollectionFolder(
            id = "f4",
            title = "Sci-Fi",
            coverImageUrl = null,
            focusGifUrl = "https://cdn.example.test/scifi.gif",
            focusGifEnabled = true,
            mobileFocusGifEnabled = true,
        )

        val visual = resolveCollectionFolderCardVisual(folder)

        assertEquals("https://cdn.example.test/scifi.gif", visual.imageUrl)
        assertNull(visual.staticImageUrl)
        assertTrue(visual.animateIfPossible)
    }

    @Test
    fun plainStaticCoverDoesNotAnimate() {
        val folder = CollectionFolder(
            id = "f5",
            title = "Drama",
            coverImageUrl = "https://cdn.example.test/drama.webp",
            focusGifUrl = null,
        )

        val visual = resolveCollectionFolderCardVisual(folder)

        assertEquals("https://cdn.example.test/drama.webp", visual.imageUrl)
        assertEquals("https://cdn.example.test/drama.webp", visual.staticImageUrl)
        assertFalse(visual.animateIfPossible)
    }
}
