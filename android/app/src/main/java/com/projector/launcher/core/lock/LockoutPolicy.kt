package com.projector.launcher.core.lock

import java.util.Locale
import kotlin.math.ceil

/**
 * Pure JVM escalating timeout policy for repeated failed unlock attempts.
 * Caps cooldown at 5 minutes so a projector can never be permanently locked out.
 */
object LockoutPolicy {

    const val MAX_FREE_ATTEMPTS = 5
    const val SLEEP_LOCK_THRESHOLD_MS = 5L * 60L * 1_000L

    fun shouldLockAfterInactive(
        lastInactiveMs: Long,
        nowMs: Long,
        thresholdMs: Long = SLEEP_LOCK_THRESHOLD_MS
    ): Boolean = lastInactiveMs > 0L && (nowMs - lastInactiveMs) >= thresholdMs

    fun cooldownSecondsForFailures(failedAttempts: Int): Int = when {
        failedAttempts < MAX_FREE_ATTEMPTS -> 0
        failedAttempts == 5 -> 30
        failedAttempts == 6 -> 60
        failedAttempts == 7 -> 120
        else -> 300
    }

    fun remainingSeconds(lockoutUntilMs: Long, nowMs: Long): Int {
        if (lockoutUntilMs <= nowMs) return 0
        return ceil((lockoutUntilMs - nowMs) / 1000.0).toInt().coerceAtLeast(0)
    }

    fun formatCountdown(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.ROOT, "%d:%02d", mins, secs)
    }

    fun attemptsRemainingBeforeLockout(failedAttempts: Int): Int =
        (MAX_FREE_ATTEMPTS - failedAttempts).coerceAtLeast(0)
}
