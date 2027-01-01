package com.projector.launcher.core.recs

import org.json.JSONArray
import org.json.JSONObject

/** A title that was probably just watched and still needs an opinion. */
data class PendingQuestion(val title: Title, val askAfter: Long)

/** Something opened from the launcher; becomes a question if the viewer stays away long enough. */
data class OpenedTitle(val title: Title, val at: Long)

/** Evidence that a title was watched, 0..1, and where it came from. */
data class SeenTitle(val title: Title, val strength: Float, val at: Long, val source: String)

/** Ratings, evidence and open questions. Pure data, so the rules are easy to test. */
data class WatchLog(
    val ratings: List<RatedTitle> = emptyList(),
    val pending: List<PendingQuestion> = emptyList(),
    val opened: OpenedTitle? = null,
    val seen: List<SeenTitle> = emptyList(),
    val notSeen: Set<String> = emptySet(),
    /** Service code to the time of its last history import; 0 when it needs a new sign-in. */
    val connections: Map<String, Long> = emptyMap()
) {
    val isEmpty get() = ratings.isEmpty() && seen.isEmpty()

    fun isRated(id: String) = ratings.any { it.title.id == id }

    fun rate(title: Title, verdict: Verdict, now: Long) = copy(
        ratings = (ratings.filterNot { it.title.id == title.id } + RatedTitle(title, verdict, now)).takeLast(MAX_RATINGS),
        pending = pending.filterNot { it.title.id == title.id },
        seen = seen.filterNot { it.title.id == title.id }
    )

    /** Keeps the strongest evidence. Once denied, only a title played to the end comes back. */
    fun saw(title: Title, strength: Float, source: String, now: Long): WatchLog {
        if (isRated(title.id) || (title.id in notSeen && strength < FINISHED)) return this
        val known = seen.firstOrNull { it.title.id == title.id }
        val entry = SeenTitle(title, maxOf(strength, known?.strength ?: 0f), now, source)
        return copy(
            seen = (seen.filterNot { it.title.id == title.id } + entry).takeLast(MAX_SEEN),
            notSeen = notSeen - title.id
        )
    }

    fun deny(id: String) = copy(
        seen = seen.filterNot { it.title.id == id },
        pending = pending.filterNot { it.title.id == id },
        notSeen = (notSeen + id).toList().takeLast(MAX_NOT_SEEN).toSet()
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

    fun nextQuestion(now: Long): PendingQuestion? = pending.lastOrNull { it.askAfter <= now }

    fun returned(now: Long): WatchLog {
        val o = opened ?: return this
        val away = now - o.at
        val cleared = copy(opened = null)
        return if (away in MIN_WATCH_MS..MAX_WATCH_MS) {
            cleared.saw(o.title, OPENED_LONG, "launcher", now).watched(o.title, now)
        } else {
            cleared
        }
    }

    fun toJson(): String = JSONObject()
        .put("ratings", JSONArray(ratings.map {
            JSONObject().put("title", TitleJson.toJson(it.title)).put("verdict", it.verdict.name).put("at", it.ratedAt)
        }))
        .put("pending", JSONArray(pending.map {
            JSONObject().put("title", TitleJson.toJson(it.title)).put("after", it.askAfter)
        }))
        .apply { opened?.let { put("opened", JSONObject().put("title", TitleJson.toJson(it.title)).put("at", it.at)) } }
        .put("seen", JSONArray(seen.map {
            JSONObject().put("title", TitleJson.toJson(it.title)).put("strength", it.strength.toDouble())
                .put("at", it.at).put("source", it.source)
        }))
        .put("notSeen", JSONArray(notSeen.toList()))
        .put("connections", JSONObject(connections))
        .toString()

    companion object {
        const val FINISHED = 0.97f
        private const val OPENED_LONG = 0.6f
        private const val MAX_SEEN = 400
        private const val MAX_NOT_SEEN = 400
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
                },
                seen = list("seen").mapNotNull { e ->
                    TitleJson.fromJson(e.getJSONObject("title"))
                        ?.let { SeenTitle(it, e.getDouble("strength").toFloat(), e.getLong("at"), e.getString("source")) }
                },
                notSeen = o.optJSONArray("notSeen")?.let { a -> (0 until a.length()).map(a::getString).toSet() }.orEmpty(),
                connections = o.optJSONObject("connections")?.let { c -> c.keys().asSequence().associateWith(c::getLong) }.orEmpty()
            )
        }
    }
}

/** A point reached in a long video. [names] are the possible titles, most specific first. */
data class Milestone(val names: List<String>, val finished: Boolean, val isSeries: Boolean?)

/** Follows one player and reports once when a movie or episode is well under way, and once at its end. */
class PlaybackTracker {
    private var key: String? = null
    private var reported = 0

    fun update(texts: List<String?>, positionMs: Long, durationMs: Long): Milestone? {
        if (durationMs < MIN_DURATION_MS) return null
        val names = TitleMatcher.candidates(*texts.toTypedArray())
        if (names.isEmpty()) return null
        val newKey = names.joinToString("|")
        if (newKey != key) {
            key = newKey
            reported = 0
        }
        val level = when {
            positionMs >= durationMs * 0.9 -> 2
            positionMs >= durationMs * 0.3 -> 1
            else -> 0
        }
        if (level <= reported) return null
        reported = level
        val episode = texts.any { it != null && TitleMatcher.isEpisode(it) }
        return Milestone(names, finished = level == 2, isSeries = if (episode) true else null)
    }

    companion object {
        // Skips songs, clips and adverts.
        private const val MIN_DURATION_MS = 15 * 60_000L
    }
}
