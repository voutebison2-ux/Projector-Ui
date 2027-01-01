package com.projector.launcher.core.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugLimitsTest {

    @Test
    fun scalesWallpaperAndCacheWithRamBudget() {
        val unlimited = DebugLimitsConfig(ramLimitMb = 0)
        val low = DebugLimitsConfig(ramLimitMb = 128)
        val ultraLow = DebugLimitsConfig(ramLimitMb = 64)

        assertEquals(1920, unlimited.maxWallpaperWidth())
        assertEquals(800, low.maxWallpaperWidth())
        assertEquals(540, ultraLow.maxWallpaperWidth())
        assertTrue(unlimited.maxArtworkCacheCount() > low.maxArtworkCacheCount())
        assertTrue(low.maxArtworkCacheCount() > ultraLow.maxArtworkCacheCount())
    }

    @Test
    fun scalesSchedulerDepthAndGlassWithCpuAndFpsCaps() {
        val full = DebugLimitsConfig(cpuCapPercent = 100, fpsCap = 60)
        val gaimoo = DebugLimitsConfig.gaimoo1GbSimulation()

        assertEquals(128, gaimoo.ramLimitMb)
        assertEquals(50, gaimoo.cpuCapPercent)
        assertEquals(30, gaimoo.fpsCap)
        assertEquals(GlassPipelineOverride.NEON_30, gaimoo.glassPipeline)
        assertTrue(gaimoo.schedulerQuietWindowMs() > full.schedulerQuietWindowMs())
        assertTrue(gaimoo.animatedDepthIntervalMs() > full.animatedDepthIntervalMs())
        assertTrue(gaimoo.glassDownsampleScale() > full.glassDownsampleScale())
        assertTrue(gaimoo.frameMinIntervalMs() > full.frameMinIntervalMs())
    }
}
