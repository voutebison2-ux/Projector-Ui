package com.projector.launcher

import com.projector.launcher.core.AppCategory
import com.projector.launcher.core.AppEntry
import com.projector.launcher.core.AppRecommendationScorer
import com.projector.launcher.core.AppUsageSignals
import com.projector.launcher.core.DayPeriod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRecommendationScorerTest {

    private fun app(pkg: String, label: String, lastLaunchedAt: Long = 0L, launches: Int = 0) = AppEntry(
        packageName = pkg,
        label = label,
        category = AppCategory.STREAMING,
        isTvApp = true,
        lastLaunchedAt = lastLaunchedAt,
        launchCount = launches,
        isPinned = false
    )

    @Test
    fun mapsHoursToExpectedDayPeriods() {
        assertEquals(DayPeriod.MORNING, DayPeriod.periodForHour(5))
        assertEquals(DayPeriod.MORNING, DayPeriod.periodForHour(11))
        assertEquals(DayPeriod.AFTERNOON, DayPeriod.periodForHour(12))
        assertEquals(DayPeriod.AFTERNOON, DayPeriod.periodForHour(17))
        assertEquals(DayPeriod.EVENING, DayPeriod.periodForHour(18))
        assertEquals(DayPeriod.EVENING, DayPeriod.periodForHour(22))
        assertEquals(DayPeriod.NIGHT, DayPeriod.periodForHour(23))
        assertEquals(DayPeriod.NIGHT, DayPeriod.periodForHour(0))
        assertEquals(DayPeriod.NIGHT, DayPeriod.periodForHour(4))
    }

    @Test
    fun startupContextWindowIsActiveForThreeMinutes() {
        val start = 1_000_000L
        assertTrue(AppRecommendationScorer.isStartupContext(start, start + 30_000L))
        assertTrue(AppRecommendationScorer.isStartupContext(start, start + AppRecommendationScorer.STARTUP_WINDOW_MS))
        assertFalse(AppRecommendationScorer.isStartupContext(start, start + AppRecommendationScorer.STARTUP_WINDOW_MS + 1L))
        assertFalse(AppRecommendationScorer.isStartupContext(0L, start))
    }

    @Test
    fun recencyBoostRanksRecentAppAheadOfStaleApp() {
        val now = 100_000_000L
        val recent = app("com.recent", "Recent", lastLaunchedAt = now - 30 * 60_000L, launches = 1)
        val stale = app("com.stale", "Stale", lastLaunchedAt = now - 10 * 24 * 3_600_000L, launches = 1)

        val ranked = AppRecommendationScorer.rank(
            apps = listOf(stale, recent),
            signalProvider = {
                AppUsageSignals(it.packageName, it.lastLaunchedAt, it.launchCount, 0, 0, false, true, 0)
            },
            nowMs = now,
            isStartupContext = false,
            limit = 2
        )
        assertEquals("com.recent", ranked.first().packageName)
    }

    @Test
    fun timeOfDayAffinityPromotesEveningHabitApp() {
        val now = 100_000_000L
        val morningApp = app("com.morning", "Morning")
        val eveningApp = app("com.evening", "Evening")

        val ranked = AppRecommendationScorer.rank(
            apps = listOf(morningApp, eveningApp),
            signalProvider = {
                AppUsageSignals(
                    packageName = it.packageName,
                    lastLaunchedAt = now - 24 * 3_600_000L,
                    totalLaunches = 3,
                    periodLaunches = if (it.packageName == "com.evening") 4 else 0,
                    startupLaunches = 0,
                    isPinned = false,
                    isTvApp = true,
                    categoryRank = 0
                )
            },
            nowMs = now,
            isStartupContext = false,
            limit = 2
        )
        assertEquals("com.evening", ranked.first().packageName)
    }

    @Test
    fun startupHabitBoostsAppOnlyDuringStartupWindow() {
        val now = 10_000_000_000L
        val startupApp = app("com.startup", "Startup")
        val regularApp = app("com.regular", "Regular")

        val signals: (AppEntry) -> AppUsageSignals = {
            if (it.packageName == "com.startup") {
                AppUsageSignals(it.packageName, now - 48 * 3_600_000L, 4, 1, 5, false, true, 0)
            } else {
                AppUsageSignals(it.packageName, now - 3 * 3_600_000L, 4, 1, 0, false, true, 0)
            }
        }

        val atStartup = AppRecommendationScorer.rank(listOf(regularApp, startupApp), signals, now, isStartupContext = true, limit = 2)
        assertEquals("com.startup", atStartup.first().packageName)

        val later = AppRecommendationScorer.rank(listOf(regularApp, startupApp), signals, now, isStartupContext = false, limit = 2)
        assertEquals("com.regular", later.first().packageName)
    }

    @Test
    fun highConfidenceAppRequiresStrongScoreEvidenceAndLead() {
        val now = 10_000_000_000L
        val dominant = app("com.dominant", "Dominant")
        val other = app("com.other", "Other")

        val clearWinner = AppRecommendationScorer.highConfidenceApp(
            apps = listOf(dominant, other),
            signalProvider = {
                if (it.packageName == "com.dominant") {
                    AppUsageSignals(it.packageName, now - 10 * 60_000L, 6, 4, 3, false, true, 0)
                } else {
                    AppUsageSignals(it.packageName, now - 24 * 3_600_000L, 1, 0, 0, false, true, 0)
                }
            },
            nowMs = now,
            isStartupContext = true
        )
        assertEquals("com.dominant", clearWinner?.packageName)

        val closeTie = AppRecommendationScorer.highConfidenceApp(
            apps = listOf(dominant, other),
            signalProvider = {
                AppUsageSignals(it.packageName, now - 30 * 60_000L, 5, 3, 2, false, true, 0)
            },
            nowMs = now,
            isStartupContext = true
        )
        assertEquals(null, closeTie)
    }
}
