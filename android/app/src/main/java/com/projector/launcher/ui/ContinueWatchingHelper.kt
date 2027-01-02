package com.projector.launcher.ui

import com.projector.launcher.core.AppEntry
import com.projector.launcher.core.ShowCardItem
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.Verdict
import com.projector.launcher.core.recs.WatchLog
import java.util.Locale

data class ContinueWatchingItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val progressPercent: Int,
    val query: String,
    val recTitle: Title? = null,
    val fallbackShow: ShowCardItem? = null,
    val appEntry: AppEntry? = null
)

/**
 * Pure JVM helper building the Home Continue Watching hero carousel (up to 5 slides)
 * from the viewer's WatchLog, falling back cleanly to curated [ShowCardItem]s on fresh installs.
 */
object ContinueWatchingHelper {

    const val DEFAULT_COUNT = 5
    private val FALLBACK_PROGRESS = intArrayOf(64, 42, 78, 35, 55)

    fun buildItems(
        log: WatchLog,
        fallbackShows: List<ShowCardItem>,
        maxItems: Int = DEFAULT_COUNT,
        highConfidenceApp: AppEntry? = null
    ): List<ContinueWatchingItem> {
        if (maxItems <= 0) return emptyList()
        val out = ArrayList<ContinueWatchingItem>(maxItems)
        val seenNames = HashSet<String>()

        fun keyOf(name: String): String = name.trim().lowercase(Locale.ROOT)

        fun tryAdd(item: ContinueWatchingItem) {
            if (out.size >= maxItems) return
            val key = keyOf(item.title)
            if (key.isEmpty() || !seenNames.add(key)) return
            out.add(item)
        }

        // 1. Most recently opened title from launcher
        log.opened?.title?.let { t ->
            tryAdd(
                ContinueWatchingItem(
                    id = t.id,
                    title = t.name,
                    subtitle = describeTitle(t),
                    progressPercent = 45,
                    query = t.name,
                    recTitle = t
                )
            )
        }

        // 2. Pending questions (newest first — likely just watched)
        log.pending.asReversed().forEach { p ->
            val t = p.title
            tryAdd(
                ContinueWatchingItem(
                    id = t.id,
                    title = t.name,
                    subtitle = describeTitle(t),
                    progressPercent = 72,
                    query = t.name,
                    recTitle = t
                )
            )
        }

        // 3. Evidence-backed seen titles (most recent first)
        log.seen
            .sortedByDescending { it.at }
            .forEach { s ->
                val t = s.title
                val pct = (s.strength * 85f).toInt().coerceIn(25, 88)
                val baseMeta = describeTitle(t)
                val subtitle = listOfNotNull(
                    s.source.takeIf { it.isNotBlank() }?.let { "From $it" },
                    baseMeta.takeIf { it.isNotBlank() }
                ).joinToString("  ·  ")
                tryAdd(
                    ContinueWatchingItem(
                        id = t.id,
                        title = t.name,
                        subtitle = subtitle,
                        progressPercent = pct,
                        query = t.name,
                        recTitle = t
                    )
                )
            }

        // 4. Positive ratings (newest first)
        log.ratings
            .filter { it.verdict == Verdict.LOVED || it.verdict == Verdict.LIKED || it.verdict == Verdict.OKAY }
            .asReversed()
            .forEach { r ->
                val t = r.title
                tryAdd(
                    ContinueWatchingItem(
                        id = t.id,
                        title = t.name,
                        subtitle = describeTitle(t),
                        progressPercent = 60,
                        query = t.name,
                        recTitle = t
                    )
                )
            }

        // 5. Curated fallback shows so fresh installs still show 5 polished slides
        fallbackShows.forEachIndexed { idx, show ->
            tryAdd(
                ContinueWatchingItem(
                    id = show.id,
                    title = show.title,
                    subtitle = show.meta,
                    progressPercent = FALLBACK_PROGRESS[idx % FALLBACK_PROGRESS.size],
                    query = show.query,
                    fallbackShow = show
                )
            )
        }

        // Insert a high-confidence predicted app right up front (slot 0, or slot 1 behind the most recently opened title).
        if (highConfidenceApp != null) {
            val appItem = ContinueWatchingItem(
                id = "app_${highConfidenceApp.packageName}",
                title = highConfidenceApp.label,
                subtitle = "Recommended for you right now",
                progressPercent = 100,
                query = highConfidenceApp.label,
                appEntry = highConfidenceApp
            )
            val insertAt = if (log.opened != null && out.isNotEmpty()) 1 else 0
            out.add(insertAt, appItem)
            while (out.size > maxItems) {
                out.removeAt(out.lastIndex)
            }
        }

        return out
    }

    fun wrapIndex(current: Int, delta: Int, size: Int): Int {
        if (size <= 0) return 0
        return ((current + delta) % size + size) % size
    }

    fun shouldReturnToCarouselOnUp(focusedShowPosition: Int): Boolean = focusedShowPosition == 0

    fun isPlayable(
        item: ContinueWatchingItem,
        installedPackages: Set<String>,
        installedServiceCodes: Set<String>,
        connectedServiceCodes: Set<String> = emptySet()
    ): Boolean {
        if (item.appEntry != null) return true
        val recTitle = item.recTitle
        if (recTitle != null) {
            return recTitle.services.any { it in installedServiceCodes || it in connectedServiceCodes }
        }
        val fallback = item.fallbackShow
        if (fallback != null) {
            return installedPackages.any { pkg ->
                val lower = pkg.lowercase(Locale.ROOT)
                fallback.targetAppHints.any { hint -> lower.contains(hint.lowercase(Locale.ROOT)) }
            }
        }
        return false
    }

    private fun describeTitle(t: Title): String {
        val kind = if (t.isSeries) "Series" else "Movie"
        val parts = mutableListOf<String>()
        parts.add(kind)
        t.year?.let { parts.add(it.toString()) }
        if (t.genres.isNotEmpty()) parts.add(t.genres.take(2).joinToString(", "))
        return parts.joinToString(" · ")
    }
}
