package com.projector.launcher.core.recs

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationTest {

    private fun title(n: Int, vararg genres: String, rating: Float? = 7f, director: String? = null) =
        Title("tt$n", false, "Title $n", 2010, genres.toList(), directors = listOfNotNull(director), rating = rating, popularity = 50f)

    private fun rated(t: Title, v: Verdict) = RatedTitle(t, v, 0)

    @Test
    fun withoutRatingsCriticScoresDecide() {
        val m = TasteModel.train(emptyList())
        assertTrue(m.percent(title(1, "Drama", rating = 9f)) > m.percent(title(2, "Drama", rating = 5f)))
        assertEquals(50, m.percent(title(3, "Drama", rating = null)))
    }

    @Test
    fun highScoresFromTinyAudiencesDoNotLead() {
        val m = TasteModel.train(emptyList())
        val obscure = title(1, "Drama", rating = 9.4f).copy(popularity = 0f)
        assertTrue(m.percent(obscure) < m.percent(title(2, "Drama", rating = 8f)))
    }

    @Test
    fun ratingsMoveSimilarTitlesAndExplainWhy() {
        val m = TasteModel.train(
            (1..5).map { rated(title(it, "Crime"), Verdict.LOVED) } +
                (6..10).map { rated(title(it, "Romance"), Verdict.DISLIKED) }
        )
        val crime = title(20, "Crime")
        val romance = title(21, "Romance")
        assertTrue("crime ${m.percent(crime)}", m.percent(crime) >= 75)
        assertTrue("romance ${m.percent(romance)}", m.percent(romance) <= 30)
        assertEquals(listOf("Crime"), m.reasons(crime))
        assertTrue(m.reasons(romance).isEmpty())
    }

    @Test
    fun personalTasteCanBeatTheCritics() {
        val m = TasteModel.train(
            (1..8).map { rated(title(it, "Horror", rating = 5.5f), Verdict.LOVED) } +
                (9..16).map { rated(title(it, "Drama", rating = 8.5f), Verdict.DISLIKED) }
        )
        assertTrue(m.chance(title(30, "Horror", rating = 5.5f)) > m.chance(title(31, "Drama", rating = 8.5f)))
    }

    @Test
    fun oneRatingNudgesInsteadOfDeciding() {
        val before = TasteModel.train(emptyList()).percent(title(2, "Drama"))
        val after = TasteModel.train(listOf(rated(title(1, "Drama"), Verdict.DISLIKED))).percent(title(2, "Drama"))
        assertTrue("$before -> $after", after in (before - 25) until before)
    }

    @Test
    fun trainingStaysStableWithManyRatings() {
        val all = (1..500).map { rated(title(it, if (it % 2 == 0) "Crime" else "War"), if (it % 2 == 0) Verdict.LOVED else Verdict.OKAY) }
        val m = TasteModel.train(all)
        assertTrue(m.chance(title(900, "Crime")) > 0.85)
        assertEquals(0.4, m.chance(title(901, "War")), 0.1)
    }

    @Test
    fun parsesCatalogEntriesAndSurvivesStorage() {
        val json = """{"metas":[{"imdb_id":"tt5753856","type":"series","name":"Dark","releaseInfo":"2017–2020",
            "genres":["Crime","Drama"],"cast":["Louis Hofmann"],"director":null,"country":"Germany, United States",
            "imdbRating":"8.7","poster":"https://x/y","description":null},{"name":"No id"},{"id":"kitsu:1","name":"Other"}]}"""
        val t = TitleJson.parseMetas(json, "nfx").single()
        assertEquals(2017, t.year)
        assertEquals("Germany", t.country)
        assertEquals("", t.description)
        val log = WatchLog().rate(t, Verdict.LOVED, 5).copy(opened = OpenedTitle(t, 7)).watched(title(1), 9)
        assertEquals(log, WatchLog.fromJson(log.toJson()))
        assertTrue(TitleJson.parseMetas("oops").isEmpty())
        assertEquals(t, TitleJson.fromJson(JSONObject(TitleJson.toJson(t).toString())))
    }

    @Test
    fun matchesPlayerTextToExactNamesOnly() {
        assertTrue("Dark" in TitleMatcher.candidates("Dark S1:E3 Past and Present"))
        assertTrue("Breaking Bad" in TitleMatcher.candidates("Breaking Bad - Ozymandias"))
        val results = listOf(title(1).copy(name = "Dark Matter"), title(2).copy(name = "Dark"))
        assertEquals("tt2", TitleMatcher.pick("dark", results)?.id)
        assertNull(TitleMatcher.pick("Dar", results))
        assertEquals("amelie", TitleMatcher.normalize("Amélie!"))
    }

    @Test
    fun asksOncePerTitleAndRespectsSnooze() {
        val t = title(1)
        var log = WatchLog().watched(t, 100).watched(t, 200)
        assertEquals(1, log.pending.size)
        log = log.snooze(t.id, 1_000)
        assertNull(log.nextQuestion(2_000))
        assertNotNull(log.nextQuestion(1_000 + 24 * 3_600_000L))
        log = log.rate(t, Verdict.LIKED, 3_000)
        assertTrue(log.pending.isEmpty())
        assertTrue(log.watched(t, 4_000).pending.isEmpty())
    }

    @Test
    fun openingATitleAsksOnlyAfterALongStay() {
        val log = WatchLog(opened = OpenedTitle(title(1), 0))
        assertNull(log.returned(60_000).nextQuestion(60_000))
        val later = 45 * 60_000L
        assertEquals("tt1", log.returned(later).nextQuestion(later)?.title?.id)
        assertNull(log.returned(later).opened)
    }

    @Test
    fun trackerFiresOnceNearTheEndOfLongVideosOnly() {
        val t = PlaybackTracker()
        val hour = 3_600_000L
        assertNull(t.update(listOf("Dune"), hour / 2, hour))
        assertEquals(listOf("Dune"), t.update(listOf("Dune"), hour * 95 / 100, hour))
        assertNull(t.update(listOf("Dune"), hour, hour))
        assertNull(t.update(listOf("A song"), 200_000, 200_000))
        assertFalse(t.update(listOf("Arcane"), hour, hour).isNullOrEmpty())
    }
}
