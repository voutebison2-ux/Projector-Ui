package com.projector.launcher.core.icon

import kotlin.math.abs

/**
 * Pure-Kotlin strict 1-bit binarizer converting any colored app icon into pure Black & White
 * with ZERO grey pixels. Uses Otsu luminance thresholding plus chroma distance from border
 * pixels so vibrant icons on solid backgrounds (e.g. Spotify green, Play Store triangles)
 * cleanly separate into crisp monochrome silhouettes.
 */
object MonochromeIconConverter {

    fun binarizePixelsPureBw(
        pixels: IntArray,
        width: Int,
        height: Int,
        foregroundArgb: Int,
        backgroundArgb: Int,
        invert: Boolean = false
    ): IntArray {
        val count = pixels.size
        val out = IntArray(count)
        if (count == 0 || width <= 0 || height <= 0) return out

        val fgColor = if (invert) backgroundArgb else foregroundArgb
        val bgColor = if (invert) foregroundArgb else backgroundArgb

        // Compute luminance histogram over visible pixels (alpha >= 64).
        val lum = IntArray(count)
        val hist = IntArray(256)
        var visibleCount = 0

        // Sample average border RGB (for colorful icons on solid colored tiles).
        var brSum = 0L; var bgSum = 0L; var bbSum = 0L; var borderCount = 0
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val idx = row + x
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                if (a < 64) {
                    lum[idx] = -1
                    continue
                }
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val yVal = ((299 * r + 587 * g + 114 * b) / 1000).coerceIn(0, 255)
                lum[idx] = yVal
                hist[yVal]++
                visibleCount++

                if (x == 0 || x == width - 1 || y == 0 || y == height - 1) {
                    brSum += r; bgSum += g; bbSum += b; borderCount++
                }
            }
        }

        if (visibleCount == 0) return out

        // Check if visible pixels are nearly uniform luminance (e.g. colored icon on same-lum bg).
        var minLum = 255; var maxLum = 0
        for (v in 0..255) {
            if (hist[v] > 0) {
                if (v < minLum) minLum = v
                if (v > maxLum) maxLum = v
            }
        }

        val useChromaFallback = borderCount > 0 && (maxLum - minLum) < 28
        val borderR = if (borderCount > 0) (brSum / borderCount).toInt() else 0
        val borderG = if (borderCount > 0) (bgSum / borderCount).toInt() else 0
        val borderB = if (borderCount > 0) (bbSum / borderCount).toInt() else 0
        val threshold = computeOtsuThreshold(hist, visibleCount)

        for (i in 0 until count) {
            val yVal = lum[i]
            if (yVal < 0) {
                out[i] = 0x00000000
                continue
            }
            val isForeground = if (useChromaFallback) {
                val c = pixels[i]
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                val dist = abs(r - borderR) + abs(g - borderG) + abs(b - borderB)
                dist >= 55
            } else {
                yVal >= threshold
            }
            out[i] = if (isForeground) fgColor else bgColor
        }
        return out
    }

    private fun computeOtsuThreshold(hist: IntArray, total: Int): Int {
        var sumAll = 0.0
        for (t in 0..255) sumAll += t * hist[t]

        var sumB = 0.0
        var wB = 0
        var maxVar = -1.0
        var bestT = 128

        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break

            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sumAll - sumB) / wF
            val diff = mB - mF
            val between = wB.toDouble() * wF.toDouble() * diff * diff
            if (between > maxVar) {
                maxVar = between
                bestT = t
            }
        }
        return bestT.coerceIn(20, 235)
    }
}
