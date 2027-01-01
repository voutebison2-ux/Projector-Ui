package com.projector.launcher.core.glass

import android.graphics.Bitmap
import android.util.LruCache
import com.projector.launcher.core.perf.IdleProcessingScheduler
import com.projector.launcher.core.perf.ProcessingPriority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pre-renders frosted, vibrant liquid-glass backdrops once per background change
 * (API 26+ pure Kotlin/Bitmap — no RenderScript or Android 12 RenderEffect required).
 * Views then draw the pre-baked bitmap slice at 60fps with zero per-frame blur cost.
 */
class LiquidGlassBaker(maxCachedBackdrops: Int = 8) {

    private val cache = LruCache<String, BakedGlassBackdrop>(maxCachedBackdrops)

    fun getCached(backgroundId: String, config: GlassStyleConfig = GlassStyleConfig()): BakedGlassBackdrop? {
        val key = config.cacheKey(backgroundId)
        return cache.get(key)?.takeIf { !it.bitmap.isRecycled }
    }

    fun preRenderAsync(
        backgroundId: String,
        source: Bitmap,
        config: GlassStyleConfig = GlassStyleConfig(),
        scheduler: IdleProcessingScheduler,
        priority: ProcessingPriority = ProcessingPriority.VISIBLE,
        onReady: (BakedGlassBackdrop) -> Unit
    ) {
        getCached(backgroundId, config)?.let { cached ->
            onReady(cached)
            return
        }

        val key = config.cacheKey(backgroundId)
        scheduler.enqueue(key = "glass:$key", priority = priority) {
            if (source.isRecycled) return@enqueue
            val baked = bakeSync(backgroundId, source, config)
            cache.put(key, baked)
            withContext(Dispatchers.Main) {
                onReady(baked)
            }
        }
    }

    fun bakeSync(
        backgroundId: String,
        source: Bitmap,
        config: GlassStyleConfig = GlassStyleConfig()
    ): BakedGlassBackdrop {
        val (scaledW, scaledH) = config.computeScaledSize(source.width, source.height)
        val working = Bitmap.createScaledBitmap(source, scaledW, scaledH, true)
        val pixels = IntArray(scaledW * scaledH)
        working.getPixels(pixels, 0, scaledW, 0, 0, scaledW, scaledH)
        if (working !== source) {
            working.recycle()
        }

        val radius = config.blurRadius.coerceIn(1, 32)
        val passes = config.blurPasses.coerceIn(1, 5)
        var r = IntArray(pixels.size)
        var g = IntArray(pixels.size)
        var b = IntArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            r[i] = (c shr 16) and 0xFF
            g[i] = (c shr 8) and 0xFF
            b[i] = c and 0xFF
        }

        // Separable multi-pass box blur closely approximates a Gaussian blur at very low CPU cost.
        val rTmp = IntArray(pixels.size)
        val gTmp = IntArray(pixels.size)
        val bTmp = IntArray(pixels.size)
        repeat(passes) {
            boxBlurHorizontal(r, rTmp, scaledW, scaledH, radius)
            boxBlurHorizontal(g, gTmp, scaledW, scaledH, radius)
            boxBlurHorizontal(b, bTmp, scaledW, scaledH, radius)
            boxBlurVertical(rTmp, r, scaledW, scaledH, radius)
            boxBlurVertical(gTmp, g, scaledW, scaledH, radius)
            boxBlurVertical(bTmp, b, scaledW, scaledH, radius)
        }

        // Saturation/vibrancy boost + translucent tint blend.
        val sat = config.saturationBoost.coerceIn(0f, 2.5f)
        val tintA = ((config.tintColorArgb ushr 24) and 0xFF) / 255f
        val tintR = (config.tintColorArgb shr 16) and 0xFF
        val tintG = (config.tintColorArgb shr 8) and 0xFF
        val tintB = config.tintColorArgb and 0xFF
        val invTintA = 1f - tintA

        for (i in pixels.indices) {
            val rf = r[i].toFloat()
            val gf = g[i].toFloat()
            val bf = b[i].toFloat()
            val luma = 0.299f * rf + 0.587f * gf + 0.114f * bf

            val sr = (luma + (rf - luma) * sat).coerceIn(0f, 255f)
            val sg = (luma + (gf - luma) * sat).coerceIn(0f, 255f)
            val sb = (luma + (bf - luma) * sat).coerceIn(0f, 255f)

            val outR = (sr * invTintA + tintR * tintA).toInt().coerceIn(0, 255)
            val outG = (sg * invTintA + tintG * tintA).toInt().coerceIn(0, 255)
            val outB = (sb * invTintA + tintB * tintA).toInt().coerceIn(0, 255)
            pixels[i] = (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
        }

        val outBitmap = Bitmap.createBitmap(scaledW, scaledH, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pixels, 0, scaledW, 0, 0, scaledW, scaledH)

        return BakedGlassBackdrop(
            backgroundId = backgroundId,
            styleKey = config.cacheKey(backgroundId),
            bitmap = outBitmap,
            sourceWidth = source.width,
            sourceHeight = source.height
        )
    }

    fun clear() {
        cache.evictAll()
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val window = radius * 2 + 1
        for (y in 0 until height) {
            val row = y * width
            var sum = 0
            for (k in -radius..radius) {
                val x = k.coerceIn(0, width - 1)
                sum += src[row + x]
            }
            for (x in 0 until width) {
                dst[row + x] = sum / window
                val outX = (x - radius).coerceIn(0, width - 1)
                val inX = (x + radius + 1).coerceIn(0, width - 1)
                sum += src[row + inX] - src[row + outX]
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, width: Int, height: Int, radius: Int) {
        val window = radius * 2 + 1
        for (x in 0 until width) {
            var sum = 0
            for (k in -radius..radius) {
                val y = k.coerceIn(0, height - 1)
                sum += src[y * width + x]
            }
            for (y in 0 until height) {
                dst[y * width + x] = sum / window
                val outY = (y - radius).coerceIn(0, height - 1)
                val inY = (y + radius + 1).coerceIn(0, height - 1)
                sum += src[inY * width + x] - src[outY * width + x]
            }
        }
    }
}
