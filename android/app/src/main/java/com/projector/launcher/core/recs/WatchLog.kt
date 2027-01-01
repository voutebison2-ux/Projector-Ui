package com.projector.launcher.core.recs

import org.json.JSONArray
import org.json.JSONObject

/** A title that was probably just watched and still needs an opinion. */
data class PendingQuestion(val title: Title, val askAfter: Long)

/** Something opened from the launcher; becomes a question if the viewer stays away long enough. */
data class OpenedTitle(val title: Title, val at: Long)

/** Ratings and open questions. Pure data, so the rules are easy to test. */
data class WatchLog(
    val ratings: List<RatedTitle> = emptyList(),
    val pending: List<PendingQuestion> = emptyList(),
    val opened: OpenedTitle? = null
) {
    fun isRated(id: String) = ratings.any { it.title.id == id }

    fun rate(title: Title, verdict: Verdict, now: Long) = copy(
        ratings = (ratings.filterNot { it.title.id == title.id } + RatedTitle(title, verdict, now)).takeLast(MAX_RATINGS),
        pending = pending.filterNot { it.title.id == title.id }
    )

    fun removeRating(id: String) = copy(ratings = ratings.filterNot { it.title.id == id })

    /** Each title is asked about once; a series does not ask again after every episode. */
    fun watched(title: Title, now: Long): WatchLog {
        if (isRated(title.id) || pending.any { it.title.id == title.id }) return this
        return copy(pending = (pending + PendingQuestion(title, now)).takeLast(MAX_PENDING))
    }

    fun snooze(id: String, now: Long) = copy(
        pending = pending.map { if (it.title.id == id) it.copy(askAfter = now + SNOOZE_MS) else it }
    )

    fun dropQuestion(id: String) = copy(pending = pending.filterNot { it.title.id == id })

    fun nextQuestion(now: Long): PendingQuestion? = pending.lastOrNull { it.askAfter <= now }

    fun returned(now: Long): WatchLog {
        val o = opened ?: return this
        val away = now - o.at
        val cleared = copy(opened = null)
        return if (away in MIN_WATCH_MS..MAX_WATCH_MS) cleared.watched(o.title, now) else cleared
    }

    fun toJson(): String = JSONObject()
        .put("ratings", JSONArray(ratings.map {
            JSONObject().put("title", TitleJson.toJson(it.title)).put("verdict", it.verdict.name).put("at", it.ratedAt)
        }))
        .put("pending", JSONArray(pending.map {
            JSONObject().put("title", TitleJson.toJson(it.title)).put("after", it.askAfter)
        }))
        .apply { opened?.let { put("opened", JSONObject().put("title", TitleJson.toJson(it.title)).put("at", it.at)) } }
        .toString()

    companion object {
        private const val MAX_RATINGS = 500
        private const val MAX_PENDING = 5
        private const val SNOOZE_MS = 24 * 3_600_000L
        private const val MIN_WATCH_MS = 20 * 60_000L
        private const val MAX_WATCH_MS = 8 * 3_600_000L

        /** Throws org.json.JSONException when the text is damaged. */
        fun fromJson(text: String): WatchLog {
            val o = JSONObject(text)
            fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).map(a::getJSONObject) }.orEmpty()
            return WatchLog(
                ratings = list("ratings").mapNotNull { r ->
                    val t = TitleJson.fromJson(r.getJSONObject("title")) ?: return@mapNotNull null
                    val v = Verdict.entries.firstOrNull { it.name == r.getString("verdict") } ?: return@mapNotNull null
                    RatedTitle(t, v, r.getLong("at"))
                },
                pending = list("pending").mapNotNull { p ->
                    TitleJson.fromJson(p.getJSONObject("title"))?.let { PendingQuestion(it, p.getLong("after")) }
                },
                opened = o.optJSONObject("opened")?.let { e ->
                    TitleJson.fromJson(e.getJSONObject("title"))?.let { OpenedTitle(it, e.getLong("at")) }
                }
            )
        }
    }
}

/** Follows one app's player and decides when a movie or episode counts as finished. */
class PlaybackTracker {
    private var key: String? = null
    private var names: List<String> = emptyList()
    private var fired = false

    /** Returns the possible titles once, when at least 90% of something long has played. */
    fun update(texts: List<String?>, positionMs: Long, durationMs: Long): List<String>? {
        val found = TitleMatcher.candidates(*texts.toTypedArray())
        val newKey = found.joinToString("|")
        if (newKey != key) {
            key = newKey
            names = found
            fired = false
        }
        if (fired || names.isEmpty() || durationMs < MIN_DURATION_MS) return null
        if (positionMs < durationMs * 0.9) return null
        fired = true
        return names
    }

    companion object {
        // Skips songs, clips and adverts.
        private const val MIN_DURATION_MS = 15 * 60_000L
    }
}
