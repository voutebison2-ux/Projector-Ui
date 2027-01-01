package com.projector.launcher.core.depth

import android.graphics.Bitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Fast geodesic background-distance monocular depth estimator (`geodesic-depth-v3`).
 *
 * Why geodesic distance instead of Sobel + border-contrast?
 * - Smooth gradients (sky, sunset glow, radial light, bokeh) have tiny step costs, so they
 *   stay near 0.0 (background) with ZERO fog bleeding onto the clock.
 * - Sharp object boundaries (mountains, people, buildings, cars) incur a strong barrier jump
 *   that propagates inward across the ENTIRE object interior, preventing hollow holes.
 *
 * Runs at 160x90 in O(W*H) time (~4-8ms on CPU) with zero external ML dependencies.
 */
class HeuristicDepthEstimator(
    private val gridWidth: Int = DEFAULT_WIDTH,
    private val gridHeight: Int = DEFAULT_HEIGHT
) : DepthEstimator {

    override val name: String = "geodesic-depth-v3"

    override suspend fun estimate(source: Bitmap): DepthMap = withContext(Dispatchers.Default) {
        val w = gridWidth
        val h = gridHeight
        val count = w * h
        val scaled = Bitmap.createScaledBitmap(source, w, h, true)
        val pixels = IntArray(count)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)
        if (scaled !== source) {
            scaled.recycle()
        }

        // Perceptual YCbCr channels normalized roughly to [0, 1].
        val yCh = FloatArray(count)
        val cbCh = FloatArray(count)
        val crCh = FloatArray(count)
        for (i in 0 until count) {
            val c = pixels[i]
            val r = ((c shr 16) and 0xFF) * INV_255
            val g = ((c shr 8) and 0xFF) * INV_255
            val b = (c and 0xFF) * INV_255
            yCh[i] = 0.299f * r + 0.587f * g + 0.114f * b
            cbCh[i] = 0.5f - 0.168736f * r - 0.331264f * g + 0.5f * b
            crCh[i] = 0.5f + 0.5f * r - 0.418688f * g - 0.081312f * b
        }

        // Seed geodesic distance at 0 along the top border & upper side borders (sky/backdrop).
        val dist = FloatArray(count) { LARGE_DIST }
        val upperSideLimit = (h * 0.28f).toInt().coerceAtLeast(1)
        for (x in 0 until w) {
            dist[x] = 0f
        }
        for (y in 0 until upperSideLimit) {
            dist[y * w] = 0f
            dist[y * w + (w - 1)] = 0f
        }

        // Two full 4-direction raster-scan geodesic passes propagate barriers cleanly
        // into concave shapes and solid object interiors without hollow center holes.
        repeat(2) {
            // Pass 1: Top-Left -> Bottom-Right
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    var best = dist[idx]
                    if (x > 0) {
                        val cand = dist[idx - 1] + stepCost(yCh, cbCh, crCh, idx, idx - 1)
                        if (cand < best) best = cand
                    }
                    if (y > 0) {
                        val up = idx - w
                        val cand = dist[up] + stepCost(yCh, cbCh, crCh, idx, up)
                        if (cand < best) best = cand
                    }
                    dist[idx] = best
                }
            }

            // Pass 2: Bottom-Right -> Top-Left
            for (y in h - 1 downTo 0) {
                val row = y * w
                for (x in w - 1 downTo 0) {
                    val idx = row + x
                    var best = dist[idx]
                    if (x < w - 1) {
                        val cand = dist[idx + 1] + stepCost(yCh, cbCh, crCh, idx, idx + 1)
                        if (cand < best) best = cand
                    }
                    if (y < h - 1) {
                        val down = idx + w
                        val cand = dist[down] + stepCost(yCh, cbCh, crCh, idx, down)
                        if (cand < best) best = cand
                    }
                    dist[idx] = best
                }
            }

            // Pass 3: Top-Right -> Bottom-Left
            for (y in 0 until h) {
                val row = y * w
                for (x in w - 1 downTo 0) {
                    val idx = row + x
                    var best = dist[idx]
                    if (x < w - 1) {
                        val cand = dist[idx + 1] + stepCost(yCh, cbCh, crCh, idx, idx + 1)
                        if (cand < best) best = cand
                    }
                    if (y > 0) {
                        val up = idx - w
                        val cand = dist[up] + stepCost(yCh, cbCh, crCh, idx, up)
                        if (cand < best) best = cand
                    }
                    dist[idx] = best
                }
            }

            // Pass 4: Bottom-Left -> Top-Right
            for (y in h - 1 downTo 0) {
                val row = y * w
                for (x in 0 until w) {
                    val idx = row + x
                    var best = dist[idx]
                    if (x > 0) {
                        val cand = dist[idx - 1] + stepCost(yCh, cbCh, crCh, idx, idx - 1)
                        if (cand < best) best = cand
                    }
                    if (y < h - 1) {
                        val down = idx + w
                        val cand = dist[down] + stepCost(yCh, cbCh, crCh, idx, down)
                        if (cand < best) best = cand
                    }
                    dist[idx] = best
                }
            }
        }

        // Convert geodesic distance to normalized depth with a mild compression curve
        // so distant ridges sit at mid-depth and closest foreground sits near 1.0.
        percentileNormalizeInPlace(dist, lowPct = 0.02f, highPct = 0.96f)

        // Blend a very gentle vertical ground-plane bias (0.08 max) without contaminating sky.
        val invH = 1f / (h - 1).coerceAtLeast(1)
        for (y in 0 until h) {
            val ground = (y * invH) * (y * invH) * 0.08f
            val row = y * w
            for (x in 0 until w) {
                val idx = row + x
                val d = dist[idx]
                // Only add ground bias where geodesic barrier already indicates non-sky OR very bottom.
                val boost = if (d > 0.12f) ground else ground * 0.25f
                dist[idx] = (d * 0.92f + boost).coerceIn(0f, 1f)
            }
        }

        DepthMap(w, h, dist)
    }

    /**
     * Nonlinear geodesic edge step cost:
     * - Smooth gradient (colorDiff < 0.03) pays almost nothing (keeps sunset/glow sky at 0).
     * - Real object edge (colorDiff > 0.06) pays a strong barrier step that stays high inside.
     */
    private fun stepCost(
        yCh: FloatArray,
        cbCh: FloatArray,
        crCh: FloatArray,
        a: Int,
        b: Int
    ): Float {
        val dy = yCh[a] - yCh[b]
        val dcb = cbCh[a] - cbCh[b]
        val dcr = crCh[a] - crCh[b]
        val diff = sqrt(dy * dy * 1.4f + dcb * dcb + dcr * dcr)
        return if (diff < 0.022f) {
            diff * 0.12f
        } else {
            diff * 1.15f + (diff - 0.022f) * (diff - 0.022f) * 8f
        }
    }

    private fun percentileNormalizeInPlace(values: FloatArray, lowPct: Float, highPct: Float) {
        val sorted = values.copyOf()
        sorted.sort()
        val lowIdx = ((sorted.size - 1) * lowPct).toInt().coerceIn(0, sorted.size - 1)
        val highIdx = ((sorted.size - 1) * highPct).toInt().coerceIn(lowIdx, sorted.size - 1)
        val minVal = sorted[lowIdx]
        val maxVal = sorted[highIdx]
        val range = maxVal - minVal
        if (range <= 1e-5f) {
            values.fill(0f)
            return
        }
        val invRange = 1f / range
        for (i in values.indices) {
            values[i] = ((values[i] - minVal) * invRange).coerceIn(0f, 1f)
        }
    }

    companion object {
        const val DEFAULT_WIDTH = 160
        const val DEFAULT_HEIGHT = 90
        private const val LARGE_DIST = 1e6f
        private const val INV_255 = 1f / 255f
    }
}
