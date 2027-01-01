package com.projector.launcher.core.depth

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin helpers for Samsung One UI-style adaptive clock stretching against a live [DepthMap]
 * and extracting a legible adaptive clock accent color from a wallpaper bitmap.
 */
object DepthClockContour {

    /**
     * Scans downward across 3 horizontal columns inside [uLeft, uRight] starting just below the
     * digit top edge until the foreground depth meets [threshold].
     * Returns the vertical scale factor in [1.0, maxStretch] so the digit stretches cleanly
     * downward to meet the foreground subject contour without overlapping it.
     */
    fun computeStretchFactor(
        depthMap: DepthMap?,
        uLeft: Float,
        uRight: Float,
        topV: Float,
        baseHeightV: Float,
        threshold: Float,
        maxStretch: Float = 2.6f
    ): Float {
        if (depthMap == null || baseHeightV <= 0.005f) return 1.0f

        val uMin = uLeft.coerceIn(0f, 1f)
        val uMax = uRight.coerceIn(uMin, 1f)
        val uMid = (uMin + uMax) * 0.5f
        val samples = floatArrayOf(uMin, uMid, uMax)

        val scanStart = (topV + baseHeightV * 0.25f).coerceIn(0f, 0.90f)
        val scanEnd = 0.88f
        val step = 0.01f

        var earliestHitV = scanEnd
        var hitFound = false

        for (u in samples) {
            var v = scanStart
            while (v <= scanEnd) {
                if (depthMap.sample(u, v) >= threshold) {
                    if (v < earliestHitV) {
                        earliestHitV = v
                        hitFound = true
                    }
                    break
                }
                v += step
            }
        }

        val gap = 0.015f
        val targetBottom = if (hitFound) {
            (earliestHitV - gap).coerceAtLeast(topV + baseHeightV)
        } else {
            // Open sky with no foreground obstacle: stretch gracefully tall, not endlessly.
            (topV + baseHeightV * min(maxStretch, 1.95f)).coerceAtMost(scanEnd)
        }

        val availableH = targetBottom - topV
        return (availableH / baseHeightV).coerceIn(1.0f, maxStretch)
    }

    /**
     * Extracts a bright, legible ARGB accent color matching the wallpaper's dominant palette
     * (pure Kotlin integer math so JVM unit tests run with zero Android dependency).
     */
    fun extractAdaptiveTint(pixels: IntArray): Int {
        if (pixels.isEmpty()) return 0xFFFFFFFF.toInt()
        val stride = max(1, pixels.size / 1024)
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var count = 0

        var i = 0
        while (i < pixels.size) {
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val lum = (r * 3 + g * 6 + b) / 10
            if (lum in 40..230) {
                sumR += r
                sumG += g
                sumB += b
                count++
            }
            i += stride
        }

        if (count == 0) return 0xFFFFFFFF.toInt()
        val avgR = (sumR / count).toInt()
        val avgG = (sumG / count).toInt()
        val avgB = (sumB / count).toInt()

        // Lift toward white (60% white + 40% dominant hue) so text always stays legible on dark or bright walls.
        val outR = (avgR * 0.42f + 255f * 0.58f).toInt().coerceIn(0, 255)
        val outG = (avgG * 0.42f + 255f * 0.58f).toInt().coerceIn(0, 255)
        val outB = (avgB * 0.42f + 255f * 0.58f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }
}
