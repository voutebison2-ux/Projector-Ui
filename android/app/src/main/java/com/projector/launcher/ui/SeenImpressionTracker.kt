package com.projector.launcher.ui

import android.content.Context

/**
 * Pure JVM policy for auto-assuming a title was NOT watched after the viewer sees it
 * repeatedly in "Have you watched?" / "Probably watched" / post-watch prompts without reacting.
 */
object SeenImpressionPolicy {

    const val GUESS_DENY_THRESHOLD = 3
    const val EVIDENCE_DENY_THRESHOLD = 5
    const val PROMPT_DENY_THRESHOLD = 3
    const val MIN_DWELL_MS = 1_500L
    private const val MAX_TRACKED_ENTRIES = 200
    private const val PROMPT_PREFIX = "p:"

    data class BatchResult(
        val updatedCounts: Map<String, Int>,
        val toDeny: List<String>
    )

    fun thresholdFor(fromEvidence: Boolean): Int =
        if (fromEvidence) EVIDENCE_DENY_THRESHOLD else GUESS_DENY_THRESHOLD

    fun promptKey(titleId: String): String = "$PROMPT_PREFIX$titleId"

    fun applyIgnoredVisit(
        currentCounts: Map<String, Int>,
        shownInVisit: Map<String, Boolean>,
        reactedIds: Set<String>,
        alreadyResolvedIds: Set<String>
    ): BatchResult {
        val updated = LinkedHashMap<String, Int>(currentCounts)
        val toDeny = mutableListOf<String>()

        for (id in reactedIds) {
            updated.remove(id)
            updated.remove(promptKey(id))
        }
        for (id in alreadyResolvedIds) {
            updated.remove(id)
            updated.remove(promptKey(id))
        }

        for ((id, fromEvidence) in shownInVisit) {
            if (id in reactedIds || id in alreadyResolvedIds) continue
            val next = (updated[id] ?: 0) + 1
            if (next >= thresholdFor(fromEvidence)) {
                toDeny.add(id)
                updated.remove(id)
                updated.remove(promptKey(id))
            } else {
                updated.remove(id)
                updated[id] = next
            }
        }

        while (updated.size > MAX_TRACKED_ENTRIES) {
            val oldest = updated.keys.firstOrNull() ?: break
            updated.remove(oldest)
        }

        return BatchResult(updatedCounts = updated, toDeny = toDeny)
    }

    fun applyIgnoredPrompt(
        currentCounts: Map<String, Int>,
        titleId: String
    ): Pair<Map<String, Int>, Boolean> {
        val updated = LinkedHashMap<String, Int>(currentCounts)
        val key = promptKey(titleId)
        val next = (updated[key] ?: 0) + 1
        return if (next >= PROMPT_DENY_THRESHOLD) {
            updated.remove(key)
            updated.remove(titleId)
            updated to true
        } else {
            updated.remove(key)
            updated[key] = next
            while (updated.size > MAX_TRACKED_ENTRIES) {
                val oldest = updated.keys.firstOrNull() ?: break
                updated.remove(oldest)
            }
            updated to false
        }
    }
}

/**
 * Lightweight SharedPreferences store for [SeenImpressionPolicy] counters.
 * Purely event-driven — zero background threads, timers, or polling.
 */
class SeenImpressionTracker(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun recordIgnoredVisit(
        shownInVisit: Map<String, Boolean>,
        reactedIds: Set<String>,
        alreadyResolvedIds: Set<String>
    ): List<String> {
        val current = loadCounts()
        val result = SeenImpressionPolicy.applyIgnoredVisit(
            currentCounts = current,
            shownInVisit = shownInVisit,
            reactedIds = reactedIds,
            alreadyResolvedIds = alreadyResolvedIds
        )
        saveCounts(result.updatedCounts)
        return result.toDeny
    }

    fun recordIgnoredPrompt(titleId: String): Boolean {
        val current = loadCounts()
        val (updated, autoDeny) = SeenImpressionPolicy.applyIgnoredPrompt(current, titleId)
        saveCounts(updated)
        return autoDeny
    }

    fun clear(titleId: String) {
        prefs.edit()
            .remove(titleId)
            .remove(SeenImpressionPolicy.promptKey(titleId))
            .apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    private fun loadCounts(): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        for ((k, v) in prefs.all) {
            val count = (v as? Number)?.toInt() ?: continue
            if (count > 0) out[k] = count
        }
        return out
    }

    private fun saveCounts(counts: Map<String, Int>) {
        val editor = prefs.edit().clear()
        for ((k, v) in counts) {
            editor.putInt(k, v)
        }
        editor.apply()
    }

    companion object {
        private const val PREFS_NAME = "recs_seen_impressions"
    }
}
