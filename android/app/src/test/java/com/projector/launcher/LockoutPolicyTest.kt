package com.projector.launcher

import com.projector.launcher.core.lock.LockoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {

    @Test
    fun escalatesCooldownAndCapsAtFiveMinutes() {
        assertEquals(0, LockoutPolicy.cooldownSecondsForFailures(0))
        assertEquals(0, LockoutPolicy.cooldownSecondsForFailures(4))
        assertEquals(30, LockoutPolicy.cooldownSecondsForFailures(5))
        assertEquals(60, LockoutPolicy.cooldownSecondsForFailures(6))
        assertEquals(120, LockoutPolicy.cooldownSecondsForFailures(7))
        assertEquals(300, LockoutPolicy.cooldownSecondsForFailures(8))
        assertEquals(300, LockoutPolicy.cooldownSecondsForFailures(20))
    }

    @Test
    fun computesRemainingSecondsRoundedUpAndClamped() {
        assertEquals(0, LockoutPolicy.remainingSeconds(1000L, 1000L))
        assertEquals(0, LockoutPolicy.remainingSeconds(900L, 1000L))
        assertEquals(1, LockoutPolicy.remainingSeconds(1001L, 1000L))
        assertEquals(30, LockoutPolicy.remainingSeconds(31_000L, 1_000L))
        assertEquals(12, LockoutPolicy.remainingSeconds(12_100L, 1_000L))
    }

    @Test
    fun formatsCountdownClockCleanly() {
        assertEquals("0:00", LockoutPolicy.formatCountdown(-5))
        assertEquals("0:05", LockoutPolicy.formatCountdown(5))
        assertEquals("0:30", LockoutPolicy.formatCountdown(30))
        assertEquals("1:00", LockoutPolicy.formatCountdown(60))
        assertEquals("2:05", LockoutPolicy.formatCountdown(125))
        assertEquals("5:00", LockoutPolicy.formatCountdown(300))
    }

    @Test
    fun computesAttemptsRemainingBeforeLockout() {
        assertEquals(5, LockoutPolicy.attemptsRemainingBeforeLockout(0))
        assertEquals(2, LockoutPolicy.attemptsRemainingBeforeLockout(3))
        assertEquals(1, LockoutPolicy.attemptsRemainingBeforeLockout(4))
        assertEquals(0, LockoutPolicy.attemptsRemainingBeforeLockout(5))
        assertEquals(0, LockoutPolicy.attemptsRemainingBeforeLockout(9))
    }

    @Test
    fun locksAfterFiveMinutesInactive() {
        val fiveMin = LockoutPolicy.SLEEP_LOCK_THRESHOLD_MS
        assertEquals(false, LockoutPolicy.shouldLockAfterInactive(0L, 1_000_000L))
        assertEquals(false, LockoutPolicy.shouldLockAfterInactive(1_000L, 1_000L + fiveMin - 1L))
        assertEquals(true, LockoutPolicy.shouldLockAfterInactive(1_000L, 1_000L + fiveMin))
        assertEquals(true, LockoutPolicy.shouldLockAfterInactive(1_000L, 1_000L + fiveMin + 60_000L))
    }
}
