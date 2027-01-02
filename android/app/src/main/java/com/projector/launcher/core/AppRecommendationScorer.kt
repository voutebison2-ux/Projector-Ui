package com.projector.launcher.core

/**
 * Time-of-day buckets used to predict which apps the user is most likely to open right now.
 */
enum class DayPeriod {
    MORNING,
    AFTERNOON,
    EVENING,
    NIGHT;

    companion object {
        fun periodForHour(hourOfDay: Int): DayPeriod = when (((hourOfDay % 24) + 24) % 24) {
            in 5..11 -> MORNING
            in 12..17 -> AFTERNOON
            in 18..22 -> EVENING
            else -> NIGHT
        }
    }
}

data class AppUsageSignals(
    val packageName: String,
    val lastLaunchedAt: Long,
    val totalLaunches: Int,
    val periodLaunches: Int,
    val startupLaunches: Int,
    val isPinned: Boolean,
    val isTvApp: Boolean,
    val categoryRank: Int
)

/**
 * Pure JVM scorer recommending the most probable apps using 3 contextual signals:
 * 1. Recency (most recently opened apps decay smoothly over time)
 * 2. Time of day (apps opened in the current morning/afternoon/evening/night bucket)
 * 3. Startup / post-unlock habits (apps opened shortly after startup or unlocking)
 */
object AppRecommendationScorer {

    const val STARTUP_WINDOW_MS: Long = 3L * 60_000L

    fun isStartupContext(sessionStartedAtMs: Long, nowMs: Long): Boolean {
        return sessionStartedAtMs > 0L && (nowMs - sessionStartedAtMs) in 0L..STARTUP_WINDOW_MS
    }

    fun score(
        signals: AppUsageSignals,
        nowMs: Long,
        isStartupContext: Boolean
    ): Double {
        val recencyScore = if (signals.lastLaunchedAt > 0L) {
            val ageHours = (nowMs - signals.lastLaunchedAt).coerceAtLeast(0L) / 3_600_000.0
            45.0 / (1.0 + ageHours / 12.0)
        } else {
            0.0
        }

        val periodScore = minOf(35.0, signals.periodLaunches.coerceAtLeast(0) * 9.0)

        val startupScore = if (isStartupContext) {
            minOf(35.0, signals.startupLaunches.coerceAtLeast(0) * 11.0)
        } else {
            minOf(10.0, signals.startupLaunches.coerceAtLeast(0) * 2.5)
        }

        val tieBreaker = minOf(12.0, signals.totalLaunches.coerceAtLeast(0) * 1.5) +
            (if (signals.isPinned) 8.0 else 0.0) +
            (if (signals.isTvApp) 2.0 else 0.0) +
            ((5 - signals.categoryRank).coerceAtLeast(0) * 0.4)

        return recencyScore + periodScore + startupScore + tieBreaker
    }

    fun rank(
        apps: List<AppEntry>,
        signalProvider: (AppEntry) -> AppUsageSignals,
        nowMs: Long,
        isStartupContext: Boolean,
        limit: Int
    ): List<AppEntry> {
        if (limit <= 0 || apps.isEmpty()) return emptyList()
        return apps
            .map { app -> app to score(signalProvider(app), nowMs, isStartupContext) }
            .sortedWith(
                compareByDescending<Pair<AppEntry, Double>> { it.second }
                    .thenByDescending { it.first.lastLaunchedAt }
                    .thenBy { it.first.label.lowercase() }
            )
            .take(limit)
            .map { it.first }
    }

    /**
     * Returns a single app only when usage evidence strongly predicts the user is about to open it.
     */
    fun highConfidenceApp(
        apps: List<AppEntry>,
        signalProvider: (AppEntry) -> AppUsageSignals,
        nowMs: Long,
        isStartupContext: Boolean
    ): AppEntry? {
        if (apps.isEmpty()) return null
        val scored = apps.map { app ->
            val sig = signalProvider(app)
            Triple(app, sig, score(sig, nowMs, isStartupContext))
        }.sortedByDescending { it.third }
        val (topApp, topSig, topScore) = scored.first()
        val secondScore = scored.getOrNull(1)?.third
        val hasHabitEvidence = topSig.periodLaunches >= 2 || topSig.startupLaunches >= 2 || topSig.totalLaunches >= 4
        val clearLead = secondScore == null || (topScore - secondScore) >= 12.0
        return if (hasHabitEvidence && topScore >= 60.0 && clearLead) topApp else null
    }
}
