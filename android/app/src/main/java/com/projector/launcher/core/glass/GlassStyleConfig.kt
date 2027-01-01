package com.projector.launcher.core.glass

import kotlin.math.roundToInt

/**
 * Pure-Kotlin configuration for pre-rendered liquid glass backdrops.
 * Changing the background ID or any style parameter automatically produces a distinct cache key.
 */
data class GlassStyleConfig(
    val downsampleScale: Float = 0.25f,
    val blurRadius: Int = 10,
    val blurPasses: Int = 3,
    val saturationBoost: Float = 1.25f,
    val tintColorArgb: Int = 0x24FFFFFF,
    val borderHighlightArgb: Int = 0x66FFFFFF,
    val cornerRadiusDp: Float = 20f
) {
    fun cacheKey(backgroundId: String): String {
        val styleHash = listOf(
            downsampleScale,
            blurRadius,
            blurPasses,
            saturationBoost,
            tintColorArgb,
            borderHighlightArgb,
            cornerRadiusDp
        ).joinToString("_")
        return "$backgroundId|$styleHash"
    }

    fun computeScaledSize(srcWidth: Int, srcHeight: Int): Pair<Int, Int> {
        val safeW = srcWidth.coerceAtLeast(1)
        val safeH = srcHeight.coerceAtLeast(1)
        val scale = downsampleScale.coerceIn(0.05f, 1f)
        val scaledW = (safeW * scale).roundToInt().coerceIn(MIN_BAKED_DIMENSION, safeW.coerceAtLeast(MIN_BAKED_DIMENSION))
        val scaledH = (safeH * scale).roundToInt().coerceIn(MIN_BAKED_DIMENSION, safeH.coerceAtLeast(MIN_BAKED_DIMENSION))
        return scaledW to scaledH
    }

    companion object {
        const val MIN_BAKED_DIMENSION = 16
    }
}
