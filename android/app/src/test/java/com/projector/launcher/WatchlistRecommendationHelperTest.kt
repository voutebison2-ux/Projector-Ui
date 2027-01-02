package com.projector.launcher

import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.SeenGuess
import com.projector.launcher.core.recs.Title
import com.projector.launcher.ui.TitlePlaylist
import com.projector.launcher.ui.WatchlistRecommendationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchlistRecommendationHelperTest {

    private fun title(id: String, name: String, genres: List<String>) = Title(
        id = id,
        name = name,
        year = 2022,
        isSeries = true,
        poster = "",
        genres = genres
    )

    @Test
    fun excludesWatchlistAndPlaylistItemsFromSeenAndMatches() {
        val wlItem = title("tt1", "Saved Show", listOf("Sci-Fi", "Thriller"))
        val plItem = title("tt2", "Playlist Show", listOf("Comedy"))
        val matchBoosted = title("tt3", "Similar Sci-Fi", listOf("Sci-Fi", "Thriller"))
        val matchPlain = title("tt4", "Drama Show", listOf("Drama"))

        val adjusted = WatchlistRecommendationHelper.applyWatchlist(
            seen = listOf(
                SeenGuess(wlItem, 80, fromEvidence = true),
                SeenGuess(plItem, 70, fromEvidence = false),
                SeenGuess(matchPlain, 50, fromEvidence = false)
            ),
            matches = listOf(
                Recommendation(wlItem, 95, emptyList()),
                Recommendation(plItem, 88, emptyList()),
                Recommendation(matchPlain, 70, emptyList()),
                Recommendation(matchBoosted, 68, emptyList())
            ),
            watchlist = listOf(wlItem),
            playlists = listOf(TitlePlaylist(id = "weekend", name = "Weekend", items = listOf(plItem)))
        )

        assertEquals(listOf("tt4"), adjusted.seen.map { it.title.id })
        assertEquals(listOf("tt3", "tt4"), adjusted.matches.map { it.title.id })
        // Boosted by +4 (2 genre overlaps), capped safely under 99
        assertEquals(72, adjusted.matches.first().percent)
        assertEquals(70, adjusted.matches.last().percent)
        assertTrue(adjusted.savedIds.containsAll(listOf("tt1", "tt2")))
    }

    @Test
    fun capsBoostedPercentAtNinetyNine() {
        val wlItem = title("tt1", "Saved", listOf("Action", "Sci-Fi", "Drama", "Crime"))
        val highMatch = title("tt2", "Candidate", listOf("Action", "Sci-Fi", "Drama", "Crime"))

        val adjusted = WatchlistRecommendationHelper.applyWatchlist(
            seen = emptyList(),
            matches = listOf(Recommendation(highMatch, 97, emptyList())),
            watchlist = listOf(wlItem)
        )
        assertEquals(99, adjusted.matches.single().percent)
    }

    @Test
    fun filtersSeenItemsBelowFortyPercent() {
        val t15 = title("tt15", "Low Seen", listOf("Drama"))
        val t39 = title("tt39", "Almost Seen", listOf("Drama"))
        val t40 = title("tt40", "Threshold Seen", listOf("Drama"))
        val t75 = title("tt75", "Likely Seen", listOf("Drama"))

        val adjusted = WatchlistRecommendationHelper.applyWatchlist(
            seen = listOf(
                SeenGuess(t15, 15, fromEvidence = false),
                SeenGuess(t39, 39, fromEvidence = false),
                SeenGuess(t40, 40, fromEvidence = false),
                SeenGuess(t75, 75, fromEvidence = true)
            ),
            matches = emptyList(),
            watchlist = emptyList()
        )
        assertEquals(listOf("tt40", "tt75"), adjusted.seen.map { it.title.id })
    }
}
