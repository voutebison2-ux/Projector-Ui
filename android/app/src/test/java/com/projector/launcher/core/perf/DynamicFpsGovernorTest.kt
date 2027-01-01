package com.projector.launcher.core.perf

import org.junit.Assert.assertEquals
import org.junit.Test

class DynamicFpsGovernorTest {

    @Test
    fun throttlesDuringIdleAndStaysFullWhenActive() {
        val t0 = 10_000L
        assertEquals(16L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 500L, t0, true, 60))
        assertEquals(42L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 3_000L, t0, true, 60))
        assertEquals(84L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 10_000L, t0, true, 60))
        assertEquals("62Hz", DynamicFpsGovernor.tierLabel(t0 + 100L, t0, true, 60))
        assertEquals("23Hz", DynamicFpsGovernor.tierLabel(t0 + 3_000L, t0, true, 60))
        assertEquals("11Hz", DynamicFpsGovernor.tierLabel(t0 + 10_000L, t0, true, 60))
    }

    @Test
    fun respectsDisabledDynamicFpsAndMaxCap() {
        val t0 = 10_000L
        assertEquals(16L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 20_000L, t0, false, 60))
        assertEquals(33L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 200L, t0, true, 30))
        assertEquals(42L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 3_000L, t0, true, 30))
        assertEquals(50L, DynamicFpsGovernor.computeFrameIntervalMs(t0 + 3_000L, t0, true, 20))
    }
}
