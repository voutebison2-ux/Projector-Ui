package com.projector.launcher.core.recs

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Verdict(val label: String, val score: Float, val weight: Float = 1f) {
    LOVED("Loved it", 1f),
    LIKED("Liked it", 0.8f),
    OKAY("It was okay", 0.4f),
    DISLIKED("Didn't like it", 0.03f),
    NOT_INTERESTED("Not interested", 0.2f, 0.3f)
}

data class Title(
    val id: String,
    val isSeries: Boolean,
    val name: String,
    val year: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<String> = emptyList(),
    val directors: List<String> = emptyList(),
    val country: String? = null,
    val rating: Float? = null,
    /** TMDB popularity; 0 when hardly anyone watches it. */
    val popularity: Float = 0f,
    val poster: String? = null,
    val description: String = "",
    val services: Set<String> = emptySet()
)

data class RatedTitle(val title: Title, val verdict: Verdict, val ratedAt: Long)

/**
 * Chance that the viewer likes a title: logistic regression on genre, people, era and country,
 * trained on the viewer's own ratings. Critic scores set the starting point, so the percentage
 * is sensible before the first rating and becomes personal with each one.
 */
class TasteModel private constructor(private val weights: Map<String, Double>, private val bias: Double) {

    /** 0..1 */
    fun chance(title: Title): Double = sigmoid(
        baseline(title) + bias + features(title).entries.sumOf { (k, v) -> (weights[k] ?: 0.0) * v }
    )

    fun percent(title: Title): Int = (chance(title) * 100).roundToInt().coerceIn(1, 99)

    /** The traits that raise this title most, in words, e.g. ["Crime", "Bryan Cranston"]. */
    fun reasons(title: Title, max: Int = 2): List<String> = features(title)
        .map { (k, v) -> k to (weights[k] ?: 0.0) * v }
        .filter { it.second > REASON_THRESHOLD && it.first.substringBefore(':') in NAMED }
        .sortedByDescending { it.second }
        .take(max)
        .map { it.first.substringAfter(':') }

    companion object {
        private const val RIDGE = 0.8
        private const val STEPS = 800
        private const val REASON_THRESHOLD = 0.04
        private val NAMED = setOf("genre", "cast", "director")

        fun train(ratings: List<RatedTitle>): TasteModel {
            if (ratings.isEmpty()) return TasteModel(emptyMap(), 0.0)
            val keys = LinkedHashMap<String, Int>()
            val rows = ratings.map { r ->
                features(r.title).map { (k, v) -> keys.getOrPut(k) { keys.size } to v }
            }
            val w = DoubleArray(keys.size)
            val gradient = DoubleArray(keys.size)
            var bias = 0.0
            // Step size from the curvature bound, so training always converges.
            val curvature = rows.sumOf { row -> 1.0 + row.sumOf { it.second * it.second } } * 0.25 + RIDGE
            val step = 1.0 / curvature
            val base = DoubleArray(rows.size) { baseline(ratings[it].title) }
            repeat(STEPS) {
                for (j in w.indices) gradient[j] = RIDGE * w[j]
                var biasGradient = RIDGE * bias
                rows.forEachIndexed { i, row ->
                    val p = sigmoid(base[i] + bias + row.sumOf { (j, v) -> w[j] * v })
                    val error = (p - ratings[i].verdict.score) * ratings[i].verdict.weight
                    row.forEach { (j, v) -> gradient[j] += error * v }
                    biasGradient += error
                }
                for (j in w.indices) w[j] -= step * gradient[j]
                bias -= step * biasGradient
            }
            return TasteModel(keys.mapValues { w[it.value] }, bias)
        }

        private fun baseline(t: Title): Double {
            // A 9.4 from a handful of fans says little, so small audiences pull the score to average.
            val trust = t.popularity / (t.popularity + 8.0)
            val p = (0.5 + ((t.rating ?: 6.5f) - 6.5f) * 0.12 * trust).coerceIn(0.12, 0.85)
            return ln(p / (1 - p))
        }

        private fun sigmoid(x: Double) = 1 / (1 + exp(-x))

        private fun features(t: Title): Map<String, Double> {
            val f = LinkedHashMap<String, Double>()
            f[if (t.isSeries) "type:series" else "type:movie"] = 0.4
            val genreValue = 1.3 / sqrt(t.genres.size.coerceAtLeast(1).toDouble())
            t.genres.forEach { f["genre:$it"] = genreValue }
            t.directors.take(2).forEach { f["director:$it"] = 0.9 }
            t.cast.take(4).forEach { f["cast:$it"] = 0.6 }
            t.year?.let { f["era:${it / 10}0s"] = 0.4 }
            t.country?.let { f["country:$it"] = 0.4 }
            return f
        }
    }
}
