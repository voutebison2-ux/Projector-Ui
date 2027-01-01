package com.projector.launcher

import com.projector.launcher.core.recs.RatedTitle
import com.projector.launcher.core.recs.Recommendation
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import com.projector.launcher.ui.RecsSimilarityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecsSimilarityHelperTest {

    private fun show(
        id: String,
        name: String,
        genres: List<String>,
        directors: List<String> = emptyList(),
        cast: List<String> = emptyList(),
        isSeries: Boolean = true
    ) = Title(id = id, isSeries = isSeries, name = name, genres = genres, directors = directors, cast = cast)

    @Test
    fun similarityScoreHandlesSelfExclusionAndOverlap() {
        val bb = show("tt1", "Breaking Bad", listOf("Crime", "Drama"), cast = listOf("Bryan Cranston"))
        val bcs = show("tt2", "Better Call Saul", listOf("Crime", "Drama"), cast = listOf("Bob Odenkirk"))
        val comedy = show("tt3", "The Office", listOf("Comedy"), isSeries = true)

        assertEquals(0.0, RecsSimilarityHelper.similarityScore(bb, bb), 0.001)
        assertTrue(RecsSimilarityHelper.similarityScore(bcs, bb) >= 4.0)
        assertEquals(0.0, RecsSimilarityHelper.similarityScore(comedy, bb), 0.001)
    }

    @Test
    fun findSimilarWatchedFiltersToLikedAndLovedAndSortsBestFirst() {
        val lovedCrime = RatedTitle(
            show("tt1", "Breaking Bad", listOf("Crime", "Drama"), cast = listOf("Bryan Cranston")),
            Verdict.LOVED,
            100L
        )
        val likedDrama = RatedTitle(
            show("tt2", "Suits", listOf("Drama")),
            Verdict.LIKED,
            200L
        )
        val dislikedCrime = RatedTitle(
            show("tt3", "Bad Show", listOf("Crime", "Drama"), cast = listOf("Bryan Cranston")),
            Verdict.DISLIKED,
            300L
        )
        val candidate = show("tt4", "Ozark", listOf("Crime", "Drama"), cast = listOf("Bryan Cranston"))

        val similar = RecsSimilarityHelper.findSimilarWatched(
            candidate,
            listOf(dislikedCrime, likedDrama, lovedCrime),
            max = 2
        )
        assertEquals(listOf("Breaking Bad", "Suits"), similar.map { it.title.name })
    }

    @Test
    fun buildBecauseYouLikedShelvesRespectsMinCards() {
        val anchor = RatedTitle(show("tt1", "Breaking Bad", listOf("Crime", "Drama")), Verdict.LOVED, 100L)
        val matches = listOf(
            Recommendation(show("tt2", "Better Call Saul", listOf("Crime", "Drama")), 92, emptyList()),
            Recommendation(show("tt3", "Ozark", listOf("Crime", "Thriller")), 87, emptyList()),
            Recommendation(show("tt4", "Narcos", listOf("Crime", "Drama")), 85, emptyList()),
            Recommendation(show("tt5", "Toy Story", listOf("Animation", "Family"), isSeries = false), 70, emptyList())
        )

        val shelves = RecsSimilarityHelper.buildBecauseYouLikedShelves(
            ratings = listOf(anchor),
            matches = matches,
            maxShelves = 2,
            minCards = 3
        )
        assertEquals(1, shelves.size)
        assertEquals("Breaking Bad", shelves[0].anchor.title.name)
        assertEquals(3, shelves[0].items.size)

        val none = RecsSimilarityHelper.buildBecauseYouLikedShelves(
            ratings = listOf(anchor),
            matches = matches,
            minCards = 4
        )
        assertTrue(none.isEmpty())
    }

    @Test
    fun cardReasonNotePrefersSimilarWatchedThenEngineReasonsThenFallback() {
        val rec = Recommendation(
            show("tt2", "Ozark", listOf("Crime")),
            90,
            listOf("Crime", "Drama")
        )
        val similar = listOf(RatedTitle(show("tt1", "Breaking Bad", listOf("Crime")), Verdict.LOVED, 1L))

        assertEquals(
            "Because you liked Breaking Bad",
            RecsSimilarityHelper.cardReasonNote(rec, similar, "Netflix · 2017")
        )
        assertEquals(
            "Likes: Crime · Drama",
            RecsSimilarityHelper.cardReasonNote(rec, emptyList(), "Netflix · 2017")
        )
        assertEquals(
            "Netflix · 2017",
            RecsSimilarityHelper.cardReasonNote(rec.copy(reasons = emptyList()), emptyList(), "Netflix · 2017")
        )
    }
}
