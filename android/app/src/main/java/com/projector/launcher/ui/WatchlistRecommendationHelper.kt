package com.projector.launcher.ui

import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.SeenGuess
import com.projector.launcher.core.recs.Title
import java.util.Locale

data class AdjustedFeed(
    val seen: List<SeenGuess>,
    val matches: List<Recommendation>,
    val savedIds: Set<String>
)

/**
 * Pure JVM layer applied OUTSIDE `core/recs/`:
 * - Excludes saved Watchlist & Playlist items from BOTH "Have you watched?" and Recommendations
 * - Applies a gentle interest boost (+2 pts per genre overlap, max +6, capped at 99%) from Watchlist genres
 */
object WatchlistRecommendationHelper {

    private const val MAX_BOOST = 6
    private const val BOOST_PER_OVERLAP = 2
    const val MIN_SEEN_PERCENT = 40

    fun applyWatchlist(
        seen: List<SeenGuess>,
        matches: List<Recommendation>,
        watchlist: List<Title>,
        playlists: List<TitlePlaylist> = emptyList()
    ): AdjustedFeed {
        val savedIds = HashSet<String>()
        watchlist.forEach { savedIds.add(it.id) }
        playlists.forEach { pl -> pl.items.forEach { savedIds.add(it.id) } }

        val filteredSeen = seen.filter { it.title.id !in savedIds && it.percent >= MIN_SEEN_PERCENT }
        val candidates = matches.filterNot { it.title.id in savedIds }

        val genreWeights = HashMap<String, Int>()
        watchlist.forEach { title ->
            title.genres.forEach { g ->
                val key = g.trim().lowercase(Locale.ROOT)
                if (key.isNotEmpty()) {
                    genreWeights[key] = (genreWeights[key] ?: 0) + 1
                }
            }
        }

        val adjustedMatches = if (genreWeights.isEmpty()) {
            candidates
        } else {
            candidates
                .map { rec ->
                    val overlap = rec.title.genres.sumOf { g ->
                        genreWeights[g.trim().lowercase(Locale.ROOT)] ?: 0
                    }
                    val boost = minOf(MAX_BOOST, overlap * BOOST_PER_OVERLAP)
                    if (boost > 0) {
                        rec.copy(percent = (rec.percent + boost).coerceAtMost(99))
                    } else {
                        rec
                    }
                }
                .sortedByDescending { it.percent }
        }

        return AdjustedFeed(
            seen = filteredSeen,
            matches = adjustedMatches,
            savedIds = savedIds
        )
    }
}
