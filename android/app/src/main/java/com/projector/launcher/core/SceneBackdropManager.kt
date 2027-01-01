package com.projector.launcher.core

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.projector.launcher.core.depth.DepthClockContour
import com.projector.launcher.core.depth.DepthEstimator
import com.projector.launcher.core.depth.DepthLayerCompositor
import com.projector.launcher.core.depth.DepthMap
import com.projector.launcher.core.glass.BakedGlassBackdrop
import com.projector.launcher.core.glass.GlassStyleConfig
import com.projector.launcher.core.glass.LiquidGlassBaker
import com.projector.launcher.core.perf.IdleProcessingScheduler
import com.projector.launcher.core.perf.PosterDepthPipeline
import com.projector.launcher.core.perf.PreRenderCacheManager
import com.projector.launcher.core.perf.ProcessingPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class DepthPerfMetrics(
    val depthMs: Long = 0L,
    val matteMs: Long = 0L,
    val glassMs: Long = 0L,
    val isRealTime: Boolean = false,
    val isCached: Boolean = false
)

data class SceneBackdropState(
    val backgroundId: String? = null,
    val wallpaper: Bitmap? = null,
    val depthMap: DepthMap? = null,
    val foregroundCutout: Bitmap? = null,
    val glassBackdrop: BakedGlassBackdrop? = null,
    val depthThreshold: Float = WallpaperRepository.DEFAULT_DEPTH_THRESHOLD,
    val adaptiveAccentColor: Int = Color.WHITE,
    val metrics: DepthPerfMetrics = DepthPerfMetrics()
)

/**
 * Manages the active Lock Screen scene. When [realTimeNoCache] is true (default for Lock Screen),
 * depth estimation, guided-filter matte cutout, and frosted glass are computed LIVE on every
 * change with zero cache so real hardware performance can be measured directly via [DepthPerfMetrics].
 */
class SceneBackdropManager(
    private val depthEstimator: DepthEstimator,
    private val posterPipeline: PosterDepthPipeline,
    private val glassBaker: LiquidGlassBaker,
    private val scheduler: IdleProcessingScheduler,
    private val preRenderCache: PreRenderCacheManager? = null,
    val glassConfig: GlassStyleConfig = GlassStyleConfig()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activeRealTimeJob: Job? = null

    private val _state = MutableStateFlow(SceneBackdropState())
    val state: StateFlow<SceneBackdropState> = _state.asStateFlow()

    fun setActiveScene(
        backgroundId: String,
        wallpaper: Bitmap,
        priority: ProcessingPriority = ProcessingPriority.CRITICAL,
        depthThreshold: Float = _state.value.depthThreshold,
        realTimeNoCache: Boolean = true
    ) {
        if (realTimeNoCache) {
            runRealTimePipeline(backgroundId, wallpaper, depthThreshold)
            return
        }

        // Cached path kept available if caller explicitly opts out of live benchmarking.
        val cachedPopOut = posterPipeline.getCached(backgroundId)
        val cachedGlass = glassBaker.getCached(backgroundId, glassConfig)
        _state.value = SceneBackdropState(
            backgroundId = backgroundId,
            wallpaper = wallpaper,
            depthMap = cachedPopOut?.depthMap,
            foregroundCutout = cachedPopOut?.foregroundCutout,
            glassBackdrop = cachedGlass,
            depthThreshold = depthThreshold,
            adaptiveAccentColor = _state.value.adaptiveAccentColor,
            metrics = DepthPerfMetrics(isRealTime = false)
        )
        if (cachedPopOut == null) {
            posterPipeline.requestPopOut(
                id = backgroundId,
                source = wallpaper,
                priority = priority,
                threshold = depthThreshold,
                feather = 0.10f
            ) { assets ->
                if (_state.value.backgroundId == backgroundId) {
                    _state.value = _state.value.copy(
                        depthMap = assets.depthMap,
                        foregroundCutout = assets.foregroundCutout
                    )
                }
            }
        }
        if (cachedGlass == null) {
            glassBaker.preRenderAsync(
                backgroundId = backgroundId,
                source = wallpaper,
                config = glassConfig,
                scheduler = scheduler,
                priority = priority
            ) { baked ->
                if (_state.value.backgroundId == backgroundId) {
                    _state.value = _state.value.copy(glassBackdrop = baked)
                }
            }
        }
    }

    private fun runRealTimePipeline(
        backgroundId: String,
        wallpaper: Bitmap,
        depthThreshold: Float
    ) {
        activeRealTimeJob?.cancel()

        // Preserve existing cutout/depth when recomputing the SAME wallpaper (e.g. threshold nudge)
        // so the clock NEVER flashes to the front during live slider adjustments.
        val prev = _state.value
        val sameBg = prev.backgroundId == backgroundId
        _state.value = prev.copy(
            backgroundId = backgroundId,
            wallpaper = wallpaper,
            depthThreshold = depthThreshold,
            foregroundCutout = if (sameBg) prev.foregroundCutout else null,
            depthMap = if (sameBg) prev.depthMap else null,
            metrics = DepthPerfMetrics(isRealTime = true)
        )

        activeRealTimeJob = scope.launch {
            val result = withContext(Dispatchers.Default) {
                if (wallpaper.isRecycled) return@withContext null

                // Check pre-rendered disk cache first for instant ~1-2ms wallpaper swaps!
                val bucket = (depthThreshold * 100f).roundToInt()
                val diskHit = preRenderCache?.getWallpaperCache(backgroundId, bucket)
                if (diskHit != null) {
                    return@withContext LiveSceneResult(
                        depthMap = diskHit.depthMap,
                        cutout = diskHit.foregroundCutout,
                        glass = null,
                        accent = diskHit.accentColor,
                        metrics = DepthPerfMetrics(
                            depthMs = 0L,
                            matteMs = 0L,
                            glassMs = 0L,
                            isRealTime = false,
                            isCached = true
                        )
                    )
                }

                // 1. Live geodesic depth estimation (NO cache lookup).
                val t0 = SystemClock.elapsedRealtime()
                val depthMap = depthEstimator.estimate(wallpaper)
                val depthMs = SystemClock.elapsedRealtime() - t0

                // 2. Live guided-filter foreground cutout matte (NO cache lookup).
                val t1 = SystemClock.elapsedRealtime()
                val cutout = DepthLayerCompositor.createForegroundCutout(
                    source = wallpaper,
                    depthMap = depthMap,
                    threshold = depthThreshold,
                    feather = 0.10f
                )
                val matteMs = SystemClock.elapsedRealtime() - t1

                // 3. No pre-rendered frosted glass bake on the live path — real-time LiquidGlassView
                //    renders GPU/NEON SDF refraction, dispersion, and blur directly over the wallpaper.
                val glassMs = 0L

                // 4. Adaptive clock accent color from wallpaper sample grid.
                val sw = 32
                val sh = 18
                val thumb = Bitmap.createScaledBitmap(wallpaper, sw, sh, true)
                val samplePx = IntArray(sw * sh)
                thumb.getPixels(samplePx, 0, sw, 0, 0, sw, sh)
                if (thumb !== wallpaper) thumb.recycle()
                val accent = DepthClockContour.extractAdaptiveTint(samplePx)

                LiveSceneResult(
                    depthMap = depthMap,
                    cutout = cutout,
                    glass = null,
                    accent = accent,
                    metrics = DepthPerfMetrics(
                        depthMs = depthMs,
                        matteMs = matteMs,
                        glassMs = glassMs,
                        isRealTime = true
                    )
                )
            } ?: return@launch

            if (_state.value.backgroundId == backgroundId) {
                _state.value = SceneBackdropState(
                    backgroundId = backgroundId,
                    wallpaper = wallpaper,
                    depthMap = result.depthMap,
                    foregroundCutout = result.cutout,
                    glassBackdrop = result.glass,
                    depthThreshold = depthThreshold,
                    adaptiveAccentColor = result.accent,
                    metrics = result.metrics
                )
            }
        }
    }

    fun trimMemory() {
        activeRealTimeJob?.cancel()
        posterPipeline.clearMemoryCache()
        glassBaker.clear()
    }

    private data class LiveSceneResult(
        val depthMap: DepthMap,
        val cutout: Bitmap,
        val glass: BakedGlassBackdrop?,
        val accent: Int,
        val metrics: DepthPerfMetrics
    )
}
