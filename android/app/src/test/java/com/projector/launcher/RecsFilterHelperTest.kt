package com.projector.launcher

import com.projector.launcher.core.AppLanguage
import com.projector.launcher.core.recs.Title
import com.projector.launcher.ui.RecsFilter
import com.projector.launcher.ui.RecsFilterHelper
import com.projector.launcher.ui.RecsFilterState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecsFilterHelperTest {

    private val animeShow = Title(
        id = "tt1",
        isSeries = true,
        name = "Attack on Titan",
        genres = listOf("Animation", "Action"),
        country = "Japan",
        services = setOf("cru")
    )
    private val animeByCountry = Title(
        id = "tt2",
        isSeries = false,
        name = "Spirited Away",
        genres = listOf("Animation", "Fantasy"),
        country = "Japan"
    )
    private val cartoonShow = Title(
        id = "tt3",
        isSeries = true,
        name = "The Amazing World of Gumball",
        genres = listOf("Animation", "Comedy"),
        country = "United Kingdom"
    )
    private val dramaMovie = Title(
        id = "tt4",
        isSeries = false,
        name = "Oppenheimer",
        genres = listOf("Drama", "History"),
        country = "United States"
    )
    private val thrillerSeries = Title(
        id = "tt5",
        isSeries = true,
        name = "Dark",
        genres = listOf("Mystery", "Sci-Fi", "Thriller"),
        country = "Germany"
    )

    @Test
    fun togglesFormatMutuallyExclusively() {
        val s0 = RecsFilterState()
        assertTrue(s0.isAll)

        val s1 = s0.toggle(RecsFilter.SERIES)
        assertEquals(RecsFilter.SERIES, s1.format)
        assertFalse(s1.isAll)

        val s2 = s1.toggle(RecsFilter.MOVIES)
        assertEquals(RecsFilter.MOVIES, s2.format)

        val s3 = s2.toggle(RecsFilter.MOVIES)
        assertNull(s3.format)
        assertTrue(s3.isAll)
    }

    @Test
    fun distinguishesAnimeFromCartoons() {
        assertTrue(RecsFilterHelper.isAnime(animeShow))
        assertTrue(RecsFilterHelper.isAnime(animeByCountry))
        assertFalse(RecsFilterHelper.isCartoon(animeShow))
        assertFalse(RecsFilterHelper.isCartoon(animeByCountry))

        assertTrue(RecsFilterHelper.isCartoon(cartoonShow))
        assertFalse(RecsFilterHelper.isAnime(cartoonShow))
        assertFalse(RecsFilterHelper.isCartoon(dramaMovie))
    }

    @Test
    fun combinesFormatWithCategoriesAndGenres() {
        val seriesAndAnime = RecsFilterState().toggle(RecsFilter.SERIES).toggle(RecsFilter.ANIME)
        assertTrue(RecsFilterHelper.matches(animeShow, seriesAndAnime))
        assertFalse(RecsFilterHelper.matches(animeByCountry, seriesAndAnime))
        assertFalse(RecsFilterHelper.matches(cartoonShow, seriesAndAnime))

        val animatedBoth = RecsFilterState().toggle(RecsFilter.ANIME).toggle(RecsFilter.CARTOON)
        assertTrue(RecsFilterHelper.matches(animeShow, animatedBoth))
        assertTrue(RecsFilterHelper.matches(cartoonShow, animatedBoth))
        assertFalse(RecsFilterHelper.matches(dramaMovie, animatedBoth))

        assertTrue(RecsFilterHelper.matchesSingle(thrillerSeries, RecsFilter.SCIFI_FANTASY))
        assertTrue(RecsFilterHelper.matchesSingle(thrillerSeries, RecsFilter.THRILLER_HORROR))
        assertTrue(RecsFilterHelper.matchesSingle(dramaMovie, RecsFilter.DRAMA))
        assertTrue(RecsFilterHelper.matchesSingle(animeShow, RecsFilter.ACTION))
        assertTrue(RecsFilterHelper.matchesSingle(cartoonShow, RecsFilter.COMEDY))
    }

    @Test
    fun visibleFiltersKeepsCoreFiltersAndHidesEmptyGenres() {
        val visible = RecsFilterHelper.visibleFilters(listOf(dramaMovie), RecsFilterState())
        assertTrue(RecsFilter.SERIES in visible)
        assertTrue(RecsFilter.MOVIES in visible)
        assertTrue(RecsFilter.CARTOON in visible)
        assertTrue(RecsFilter.ANIME in visible)
        assertTrue(RecsFilter.DRAMA in visible)
        assertFalse(RecsFilter.DOCUMENTARY in visible)
        assertFalse(RecsFilter.SCIFI_FANTASY in visible)

        // All labels exist in both EN and FR
        for (f in RecsFilter.entries) {
            assertTrue(RecsFilterHelper.label(f, AppLanguage.ENGLISH).isNotBlank())
            assertTrue(RecsFilterHelper.label(f, AppLanguage.FRENCH).isNotBlank())
        }
    }
}
