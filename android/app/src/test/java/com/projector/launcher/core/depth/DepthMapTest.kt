package com.projector.launcher.core.depth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DepthMapTest {

    @Test
    fun bilinearSampleInterpolatesCorrectly() {
        val map = DepthMap(
            width = 2,
            height = 2,
            values = floatArrayOf(
                0.0f, 1.0f,
                0.0f, 1.0f
            )
        )
        assertEquals(0.0f, map.sample(0f, 0.5f), 0.0001f)
        assertEquals(1.0f, map.sample(1f, 0.5f), 0.0001f)
        assertEquals(0.5f, map.sample(0.5f, 0.5f), 0.0001f)
    }

    @Test
    fun foregroundMaskAppliesSoftThreshold() {
        val map = DepthMap(
            width = 3,
            height = 1,
            values = floatArrayOf(0.1f, 0.52f, 0.9f)
        )
        val mask = map.computeForegroundMask(threshold = 0.52f, feather = 0.14f)
        assertEquals(0.0f, mask[0], 0.0001f)
        assertEquals(0.5f, mask[1], 0.01f)
        assertEquals(1.0f, mask[2], 0.0001f)
    }

    @Test
    fun parallaxOffsetMovesForegroundOppositeToBackground() {
        val (bgX, bgY) = DepthMap.computeParallaxOffset(normX = 1f, normY = -0.5f, depth = 0.1f, maxShiftPx = 20f)
        val (fgX, fgY) = DepthMap.computeParallaxOffset(normX = 1f, normY = -0.5f, depth = 0.9f, maxShiftPx = 20f)

        assertTrue(bgX < 0f && fgX > 0f)
        assertTrue(bgY > 0f && fgY < 0f)
        assertEquals(-bgX, fgX, 0.001f)
        assertEquals(-bgY, fgY, 0.001f)
    }
}
