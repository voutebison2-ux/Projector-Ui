package com.projector.launcher.core.perf

import android.graphics.Bitmap
import android.util.LruCache
import com.projector.launcher.core.depth.DepthCache
import com.projector.launcher.core.depth.DepthEstimator
import com.projector.launcher.core.depth.DepthLayerCompositor
import com.projector.launcher.core.depth.DepthMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PopOutAssets(
    val id: String,
    val depthMap: DepthMap,
    val foregroundCutout: Bitmap
)

/**
 * Coordinates depth estimation and foreground cutout generation for home-screen movie posters
 * and lock-screen wallpapers, routed through [IdleProcessingScheduler] so UI stays smooth.
 */
class PosterDepthPipeline(
    private val estimator: DepthEstimator,
    private val depthCache: DepthCache,
    private val scheduler: IdleProcessingScheduler,
    maxMemoryItems: Int = 16
) {
    private val assetCache = LruCache<String, PopOutAssets>(maxMemoryItems)

    fun getCached(id: String): PopOutAssets? = assetCache.get(id)

    fun requestPopOut(
        id: String,
        source: Bitmap,
        priority: ProcessingPriority = ProcessingPriority.PREFETCH,
        threshold: Float = 0.52f,
        feather: Float = 0.14f,
        onReady: (PopOutAssets) -> Unit
    ) {
        assetCache.get(id)?.let { cached ->
            onReady(cached)
            return
        }

        scheduler.enqueue(key = "popout:$id", priority = priority) {
            if (source.isRecycled) return@enqueue

            val depthMap = depthCache.get("v3:$id") ?: estimator.estimate(source).also {
                depthCache.put("v3:$id", it)
            }
            val cutout = DepthLayerCompositor.createForegroundCutout(
                source = source,
                depthMap = depthMap,
                threshold = threshold,
                feather = feather
            )
            val assets = PopOutAssets(id = id, depthMap = depthMap, foregroundCutout = cutout)
            assetCache.put(id, assets)

            withContext(Dispatchers.Main) {
                onReady(assets)
            }
        }
    }

    fun clearMemoryCache() {
        assetCache.evictAll()
    }
}
