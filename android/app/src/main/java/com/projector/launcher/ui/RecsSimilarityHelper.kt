package com.projector.launcher.ui

import com.projector.launcher.core.recs.RatedTitle
import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import java.util.Locale

data class BecauseYouLikedShelf(
    val anchor: RatedTitle,
    val items: List<Recommendation>
)

/**
 * Pure JVM helper computing similarity links between recommended titles and
 * titles the viewer already liked/loved — without modifying the recommendation engine.
 */
object RecsSimilarityHelper {

    fun similarityScore(candidate: Title, watched: Title): Double {
        if (candidate.id == watched.id) return 0.0
        val candGenres = candidate.genres.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val watchGenres = watched.genres.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val sharedGenres = candGenres.intersect(watchGenres).size

        val candDirs = candidate.directors.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val watchDirs = watched.directors.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val sharedDirs = candDirs.intersect(watchDirs).size

        val candCast = candidate.cast.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val watchCast = watched.cast.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        val sharedCast = candCast.intersect(watchCast).size

        val coreScore = sharedGenres * 2.0 + sharedDirs * 3.5 + sharedCast * 2.5
        if (coreScore <= 0.0) return 0.0
        val typeBonus = if (candidate.isSeries == watched.isSeries) 0.5 else 0.0
        return coreScore + typeBonus
    }

    fun findSimilarWatched(
        candidate: Title,
        ratings: List<RatedTitle>,
        max: Int = 2
    ): List<RatedTitle> {
        return ratings
            .filter { it.verdict == Verdict.LOVED || it.verdict == Verdict.LIKED }
            .mapNotNull { rated ->
                val sim = similarityScore(candidate, rated.title)
                if (sim >= 2.0) rated to (sim * rated.verdict.score) else null
            }
            .sortedByDescending { it.second }
            .take(max)
            .map { it.first }
    }

    fun buildBecauseYouLikedShelves(
        ratings: List<RatedTitle>,
        matches: List<Recommendation>,
        maxShelves: Int = 2,
        minCards: Int = 3,
        maxCardsPerShelf: Int = 10
    ): List<BecauseYouLikedShelf> {
        if (ratings.isEmpty() || matches.isEmpty()) return emptyList()
        val lovedFirst = ratings
            .filter { it.verdict == Verdict.LOVED }
            .asReversed() +
            ratings
                .filter { it.verdict == Verdict.LIKED }
                .asReversed()

        val seenAnchors = HashSet<String>()
        val shelves = mutableListOf<BecauseYouLikedShelf>()

        for (anchor in lovedFirst) {
            if (shelves.size >= maxShelves) break
            if (!seenAnchors.add(anchor.title.id)) continue
            val ranked = matches
                .mapNotNull { rec ->
                    val sim = similarityScore(rec.title, anchor.title)
                    if (sim >= 2.0) rec to (sim * 10.0 + rec.percent * 0.1) else null
                }
                .sortedByDescending { it.second }
                .take(maxCardsPerShelf)
                .map { it.first }

            if (ranked.size >= minCards) {
                shelves.add(BecauseYouLikedShelf(anchor, ranked))
            }
        }
        return shelves
    }

    fun cardReasonNote(
        rec: Recommendation,
        similarWatched: List<RatedTitle>,
        fallback: String
    ): String = when {
        similarWatched.isNotEmpty() -> "Because you liked ${similarWatched.first().title.name}"
        rec.reasons.isNotEmpty() -> "Likes: ${rec.reasons.joinToString(" · ")}"
        else -> fallback
    }
}
