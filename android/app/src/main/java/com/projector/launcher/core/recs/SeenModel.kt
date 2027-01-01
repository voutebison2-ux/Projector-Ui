package com.projector.launcher.core.recs

import kotlin.math.roundToInt

data class SeenGuess(val title: Title, val percent: Int, val fromEvidence: Boolean)

/**
 * Chance that the viewer already watched a title. Imported history and playback decide where they
 * exist; the rest is a modest guess from how widely watched a title is and how well it fits.
 */
object SeenModel {
    private const val MAX_GUESS = 0.55

    fun rank(log: WatchLog, popular: List<Title>, taste: TasteModel, limit: Int): List<SeenGuess> {
        val evidence = log.seen
            .sortedWith(compareByDescending<SeenTitle> { it.strength }.thenByDescending { it.at })
            .map { SeenGuess(it.title, percent(it.strength.toDouble()), true) }
        if (evidence.size >= limit) return evidence.take(limit)
        val known = log.seen.mapTo(HashSet()) { it.title.id }
        val guesses = popular
            .filterNot { it.id in known || it.id in log.notSeen || log.isRated(it.id) }
            .map { it to guess(it, taste) }
            .sortedByDescending { it.second }
            .take(limit - evidence.size)
            .map { (t, p) -> SeenGuess(t, percent(p), false) }
        return evidence + guesses
    }

    private fun guess(t: Title, taste: TasteModel): Double {
        val reach = t.popularity / (t.popularity + 60.0)
        return MAX_GUESS * reach * (0.5 + 0.5 * taste.chance(t))
    }

    private fun percent(p: Double) = (p * 100).roundToInt().coerceIn(1, 99)
}
