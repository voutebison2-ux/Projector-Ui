package com.projector.launcher.ui

import com.projector.launcher.core.AppLanguage
import com.projector.launcher.core.recs.Title
import java.util.Locale

enum class RecsFilter(val isFormat: Boolean, val alwaysShow: Boolean) {
    SERIES(isFormat = true, alwaysShow = true),
    MOVIES(isFormat = true, alwaysShow = true),
    CARTOON(isFormat = false, alwaysShow = true),
    ANIME(isFormat = false, alwaysShow = true),
    ACTION(isFormat = false, alwaysShow = false),
    COMEDY(isFormat = false, alwaysShow = false),
    DRAMA(isFormat = false, alwaysShow = false),
    SCIFI_FANTASY(isFormat = false, alwaysShow = false),
    THRILLER_HORROR(isFormat = false, alwaysShow = false),
    DOCUMENTARY(isFormat = false, alwaysShow = false)
}

data class RecsFilterState(
    val format: RecsFilter? = null,
    val categories: Set<RecsFilter> = emptySet()
) {
    val isAll: Boolean get() = format == null && categories.isEmpty()

    fun isActive(filter: RecsFilter): Boolean = filter == format || filter in categories

    fun toggle(filter: RecsFilter): RecsFilterState = if (filter.isFormat) {
        copy(format = if (format == filter) null else filter)
    } else {
        val next = categories.toMutableSet()
        if (!next.add(filter)) next.remove(filter)
        copy(categories = next)
    }

    fun clear(): RecsFilterState = RecsFilterState()
}

/**
 * Pure JVM classification and combinable filtering for Recommendations
 * (Series, Movies, Cartoons, Anime & genres) with zero network overhead.
 */
object RecsFilterHelper {

    fun isAnime(title: Title): Boolean {
        if ("cru" in title.services) return true
        val genres = lowerGenres(title)
        if (genres.any { it.contains("anime") }) return true
        val isAnimated = genres.any { it.contains("animation") }
        if (!isAnimated) return false
        val country = title.country?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return country == "japan" || country == "jp" || country == "japanese" || country.contains("japan")
    }

    fun isCartoon(title: Title): Boolean {
        if (isAnime(title)) return false
        val genres = lowerGenres(title)
        return genres.any { it.contains("animation") || it.contains("cartoon") || it.contains("kids") }
    }

    fun matchesSingle(title: Title, filter: RecsFilter): Boolean {
        val genres by lazy { lowerGenres(title) }
        return when (filter) {
            RecsFilter.SERIES -> title.isSeries
            RecsFilter.MOVIES -> !title.isSeries
            RecsFilter.ANIME -> isAnime(title)
            RecsFilter.CARTOON -> isCartoon(title)
            RecsFilter.ACTION -> genres.any { it.contains("action") || it.contains("adventure") }
            RecsFilter.COMEDY -> genres.any { it.contains("comedy") }
            RecsFilter.DRAMA -> genres.any { it.contains("drama") || it.contains("crime") }
            RecsFilter.SCIFI_FANTASY -> genres.any {
                it.contains("sci-fi") || it.contains("science fiction") || it.contains("scifi") || it.contains("fantasy")
            }
            RecsFilter.THRILLER_HORROR -> genres.any {
                it.contains("thriller") || it.contains("horror") || it.contains("mystery")
            }
            RecsFilter.DOCUMENTARY -> genres.any { it.contains("documentary") }
        }
    }

    fun matches(title: Title, state: RecsFilterState): Boolean {
        if (state.format != null && !matchesSingle(title, state.format)) return false
        if (state.categories.isNotEmpty() && state.categories.none { matchesSingle(title, it) }) return false
        return true
    }

    fun visibleFilters(titles: List<Title>, state: RecsFilterState): List<RecsFilter> =
        RecsFilter.entries.filter { filter ->
            filter.alwaysShow || state.isActive(filter) || titles.any { matchesSingle(it, filter) }
        }

    fun label(filter: RecsFilter, lang: AppLanguage): String = when (lang) {
        AppLanguage.ENGLISH -> when (filter) {
            RecsFilter.SERIES -> "Series"
            RecsFilter.MOVIES -> "Movies"
            RecsFilter.CARTOON -> "Cartoons"
            RecsFilter.ANIME -> "Anime"
            RecsFilter.ACTION -> "Action"
            RecsFilter.COMEDY -> "Comedy"
            RecsFilter.DRAMA -> "Drama"
            RecsFilter.SCIFI_FANTASY -> "Sci-Fi & Fantasy"
            RecsFilter.THRILLER_HORROR -> "Thriller & Horror"
            RecsFilter.DOCUMENTARY -> "Documentary"
        }
        AppLanguage.FRENCH -> when (filter) {
            RecsFilter.SERIES -> "Séries"
            RecsFilter.MOVIES -> "Films"
            RecsFilter.CARTOON -> "Dessins animés"
            RecsFilter.ANIME -> "Anime"
            RecsFilter.ACTION -> "Action"
            RecsFilter.COMEDY -> "Comédie"
            RecsFilter.DRAMA -> "Drame"
            RecsFilter.SCIFI_FANTASY -> "Sci-Fi & Fantastique"
            RecsFilter.THRILLER_HORROR -> "Thriller & Horreur"
            RecsFilter.DOCUMENTARY -> "Documentaires"
        }
    }

    private fun lowerGenres(title: Title): List<String> =
        title.genres.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }
}
