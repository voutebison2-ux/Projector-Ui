package com.projector.launcher

import com.projector.launcher.core.ShowCardItem
import com.projector.launcher.core.recs.OpenedTitle
import com.projector.launcher.core.recs.PendingQuestion
import com.projector.launcher.core.recs.RatedTitle
import com.projector.launcher.core.recs.SeenTitle
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import com.projector.launcher.core.recs.WatchLog
import com.projector.launcher.ui.ContinueWatchingHelper
import com.projector.launcher.ui.ContinueWatchingItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueWatchingHelperTest {

    private fun show(rank: Int, name: String) = ShowCardItem(
        id = "series_$rank",
        rank = rank,
        title = name,
        query = name,
        meta = "Drama · 2024",
        targetAppHints = emptyList(),
        colorTop = 0xFF112233.toInt(),
        colorBottom = 0xFF000000.toInt(),
        accent = 0xFF8EE1C6.toInt()
    )

    private val fallbacks = listOf(
        show(1, "Suits"),
        show(2, "Breaking Bad"),
        show(3, "Attack on Titan"),
        show(4, "Arcane"),
        show(5, "Game of Thrones")
    )

    @Test
    fun fillsFiveSlidesFromFallbacksWhenLogIsEmpty() {
        val items = ContinueWatchingHelper.buildItems(WatchLog(), fallbacks, maxItems = 5)
        assertEquals(5, items.size)
        assertEquals("Suits", items[0].title)
        assertEquals("Game of Thrones", items[4].title)
        assertTrue(items.all { it.progressPercent in 1..100 })
        assertNotNull(items[0].fallbackShow)
    }

    @Test
    fun prioritizesOpenedPendingSeenAndRatingsAndDeduplicates() {
        val opened = Title(id = "tt1", isSeries = true, name = "Suits", year = 2011, genres = listOf("Drama"))
        val pending = Title(id = "tt2", isSeries = true, name = "Severance", year = 2022, genres = listOf("Sci-Fi"))
        val seenOld = Title(id = "tt3", isSeries = true, name = "Dark", year = 2017, genres = listOf("Mystery"))
        val seenNew = Title(id = "tt4", isSeries = false, name = "Dune", year = 2021, genres = listOf("Sci-Fi"))
        val liked = Title(id = "tt5", isSeries = true, name = "Andor", year = 2022, genres = listOf("Action"))
        val disliked = Title(id = "tt6", isSeries = false, name = "Skip Me", year = 2020)

        val log = WatchLog(
            opened = OpenedTitle(opened, 500L),
            pending = listOf(PendingQuestion(pending, 400L)),
            seen = listOf(
                SeenTitle(seenOld, 0.7f, 100L, "Netflix"),
                SeenTitle(seenNew, 0.8f, 300L, "Prime Video")
            ),
            ratings = listOf(
                RatedTitle(disliked, Verdict.DISLIKED, 200L),
                RatedTitle(liked, Verdict.LOVED, 250L)
            )
        )

        val items = ContinueWatchingHelper.buildItems(log, fallbacks, maxItems = 5)
        assertEquals(listOf("Suits", "Severance", "Dune", "Dark", "Andor"), items.map { it.title })
        assertTrue(items[2].subtitle.contains("Prime Video"))
        assertEquals(45, items[0].progressPercent)
        assertEquals(72, items[1].progressPercent)
    }

    @Test
    fun wrapsCarouselIndexSafely() {
        assertEquals(0, ContinueWatchingHelper.wrapIndex(4, 1, 5))
        assertEquals(4, ContinueWatchingHelper.wrapIndex(0, -1, 5))
        assertEquals(2, ContinueWatchingHelper.wrapIndex(1, 1, 5))
        assertEquals(0, ContinueWatchingHelper.wrapIndex(0, 1, 0))
    }

    @Test
    fun checksPlayabilityAndSmartUpNavigation() {
        val netflixShow = show(1, "Breaking Bad").copy(targetAppHints = listOf("netflix"))
        val fallbackItem = ContinueWatchingItem(
            id = "s1",
            title = "Breaking Bad",
            subtitle = "Crime",
            progressPercent = 50,
            query = "Breaking Bad",
            fallbackShow = netflixShow
        )
        assertTrue(ContinueWatchingHelper.isPlayable(fallbackItem, setOf("com.netflix.ninja"), emptySet()))
        assertFalse(ContinueWatchingHelper.isPlayable(fallbackItem, setOf("com.spotify.tv.android"), emptySet()))

        val recTitle = Title(id = "tt9", isSeries = true, name = "Severance", services = setOf("atp"))
        val recItem = ContinueWatchingItem(
            id = "tt9",
            title = "Severance",
            subtitle = "Sci-Fi",
            progressPercent = 40,
            query = "Severance",
            recTitle = recTitle
        )
        assertTrue(ContinueWatchingHelper.isPlayable(recItem, emptySet(), setOf("atp")))
        assertTrue(ContinueWatchingHelper.isPlayable(recItem, emptySet(), emptySet(), setOf("atp")))
        assertFalse(ContinueWatchingHelper.isPlayable(recItem, emptySet(), setOf("nfx"), setOf("cru")))

        assertTrue(ContinueWatchingHelper.shouldReturnToCarouselOnUp(0))
        assertFalse(ContinueWatchingHelper.shouldReturnToCarouselOnUp(1))
        assertFalse(ContinueWatchingHelper.shouldReturnToCarouselOnUp(4))
    }

    @Test
    fun insertsHighConfidenceAppIntoCarouselAndMarksItPlayable() {
        val app = com.projector.launcher.core.AppEntry(
            packageName = "com.netflix.ninja",
            label = "Netflix",
            category = com.projector.launcher.core.AppCategory.STREAMING,
            isTvApp = true,
            lastLaunchedAt = 100L,
            launchCount = 8,
            isPinned = false
        )
        val items = ContinueWatchingHelper.buildItems(
            log = WatchLog(),
            fallbackShows = fallbacks,
            maxItems = 5,
            highConfidenceApp = app
        )
        assertEquals(5, items.size)
        assertEquals("Netflix", items[0].title)
        assertEquals("com.netflix.ninja", items[0].appEntry?.packageName)
        assertTrue(ContinueWatchingHelper.isPlayable(items[0], emptySet(), emptySet()))
    }
}
