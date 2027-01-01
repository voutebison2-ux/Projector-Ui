package com.projector.launcher.core.depth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DepthClockContourTest {

    @Test
    fun stretchStopsWhenForegroundObstacleIsBelowDigit() {
        val w = 10
        val h = 100
        val values = FloatArray(w * h)
        // Left half: obstacle rises at row 38 (v = 0.38).
        // Right half: open sky all the way down.
        for (y in 0 until h) {
            for (x in 0 until w) {
                values[y * w + x] = if (x < 5 && y >= 38) 0.9f else 0.05f
            }
        }
        val map = DepthMap(w, h, values)

        val blocked = DepthClockContour.computeStretchFactor(
            depthMap = map,
            uLeft = 0.0f,
            uRight = 0.4f,
            topV = 0.10f,
            baseHeightV = 0.20f,
            threshold = 0.5f
        )
        val openSky = DepthClockContour.computeStretchFactor(
            depthMap = map,
            uLeft = 0.6f,
            uRight = 1.0f,
            topV = 0.10f,
            baseHeightV = 0.20f,
            threshold = 0.5f
        )

        assertTrue("Expected open sky ($openSky) to stretch taller than obstacle side ($blocked)", openSky > blocked)
        assertTrue("Expected blocked digit to stop around 1.3x, got $blocked", blocked in 1.15f..1.50f)
    }

    @Test
    fun extractAdaptiveTintReturnsBrightOpaqueColor() {
        val blueWall = IntArray(64) { 0xFF1E64C8.toInt() }
        val tint = DepthClockContour.extractAdaptiveTint(blueWall)
        val alpha = (tint ushr 24) and 0xFF
        val r = (tint shr 16) and 0xFF
        val b = tint and 0xFF

        assertEquals(255, alpha)
        assertTrue("Expected lifted blue tint (b=$b > r=$r)", b > r)
        assertTrue("Expected bright legible tint (b=$b)", b > 180)
    }
}
