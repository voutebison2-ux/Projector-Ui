package com.projector.launcher.core.depth

import kotlin.math.floor

/**
 * Normalized monocular depth map where 1.0 = closest foreground subject
 * and 0.0 = farthest background. Pure Kotlin for easy unit testing.
 */
class DepthMap(
    val width: Int,
    val height: Int,
    val values: FloatArray
) {
    init {
        require(width > 0 && height > 0) { "DepthMap dimensions must be positive" }
        require(values.size == width * height) {
            "Expected ${width * height} depth values, got ${values.size}"
        }
    }

    /**
     * Bilinear depth lookup for normalized coordinates u, v in [0, 1].
     */
    fun sample(u: Float, v: Float): Float {
        val cu = u.coerceIn(0f, 1f)
        val cv = v.coerceIn(0f, 1f)
        val fx = cu * (width - 1)
        val fy = cv * (height - 1)
        val x0 = floor(fx).toInt().coerceIn(0, width - 1)
        val y0 = floor(fy).toInt().coerceIn(0, height - 1)
        val x1 = (x0 + 1).coerceIn(0, width - 1)
        val y1 = (y0 + 1).coerceIn(0, height - 1)
        val tx = fx - x0
        val ty = fy - y0

        val d00 = values[y0 * width + x0]
        val d10 = values[y0 * width + x1]
        val d01 = values[y1 * width + x0]
        val d11 = values[y1 * width + x1]

        val top = d00 + (d10 - d00) * tx
        val bottom = d01 + (d11 - d01) * tx
        return (top + (bottom - top) * ty).coerceIn(0f, 1f)
    }

    /**
     * Produces a smoothstep alpha mask [0, 1] for iOS-style foreground subject cutouts.
     */
    fun computeForegroundMask(
        threshold: Float = 0.52f,
        feather: Float = 0.14f
    ): FloatArray {
        val mask = FloatArray(values.size)
        val half = (feather * 0.5f).coerceAtLeast(0.001f)
        val edge0 = threshold - half
        val edge1 = threshold + half
        for (i in values.indices) {
            val t = ((values[i] - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            // Smoothstep curve for soft, natural subject edges.
            mask[i] = t * t * (3f - 2f * t)
        }
        return mask
    }

    companion object {
        /**
         * Returns (dx, dy) displacement in pixels for a layer at the given normalized depth.
         * Foreground (depth > 0.5) shifts opposite to background (depth < 0.5) to produce 3D parallax.
         */
        fun computeParallaxOffset(
            normX: Float,
            normY: Float,
            depth: Float,
            maxShiftPx: Float
        ): Pair<Float, Float> {
            val cx = normX.coerceIn(-1f, 1f)
            val cy = normY.coerceIn(-1f, 1f)
            val signedDepth = (depth.coerceIn(0f, 1f) - 0.5f) * 2f
            val dx = cx * signedDepth * maxShiftPx
            val dy = cy * signedDepth * maxShiftPx
            return dx to dy
        }
    }
}
