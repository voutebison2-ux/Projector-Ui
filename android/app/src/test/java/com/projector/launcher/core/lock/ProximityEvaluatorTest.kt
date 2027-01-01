package com.projector.launcher.core.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityEvaluatorTest {

    @Test
    fun evaluatesNearbyThresholdAndFreshness() {
        val now = 20_000L
        assertTrue(ProximityEvaluator.isPhoneNearby(lastRssiDbm = -60, thresholdDbm = -70, lastSeenMs = 18_000L, nowMs = now))
        assertFalse(ProximityEvaluator.isPhoneNearby(lastRssiDbm = -82, thresholdDbm = -70, lastSeenMs = 18_000L, nowMs = now))
        assertFalse(ProximityEvaluator.isPhoneNearby(lastRssiDbm = -55, thresholdDbm = -70, lastSeenMs = 1_000L, nowMs = now))
        assertFalse(ProximityEvaluator.isPhoneNearby(lastRssiDbm = null, thresholdDbm = -70, lastSeenMs = 18_000L, nowMs = now))
    }

    @Test
    fun respectsEnabledAndManualLockCooldown() {
        assertTrue(ProximityEvaluator.canAutoUnlock(isNearby = true, enabled = true, manualLockCooldownUntilMs = 5_000L, nowMs = 6_000L))
        assertFalse(ProximityEvaluator.canAutoUnlock(isNearby = true, enabled = true, manualLockCooldownUntilMs = 9_000L, nowMs = 6_000L))
        assertFalse(ProximityEvaluator.canAutoUnlock(isNearby = true, enabled = false, manualLockCooldownUntilMs = 0L, nowMs = 6_000L))
        assertFalse(ProximityEvaluator.canAutoUnlock(isNearby = false, enabled = true, manualLockCooldownUntilMs = 0L, nowMs = 6_000L))
    }
}
