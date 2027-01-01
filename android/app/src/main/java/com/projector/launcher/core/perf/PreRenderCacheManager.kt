package com.projector.launcher.core.perf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.projector.launcher.core.ShowCatalog
import com.projector.launcher.core.WallpaperMediaType
import com.projector.launcher.core.WallpaperRepository
import com.projector.launcher.core.depth.DepthClockContour
import com.projector.launcher.core.depth.DepthEstimator
import com.projector.launcher.core.depth.DepthLayerCompositor
import com.projector.launcher.core.depth.DepthMap
import com.projector.launcher.core.depth.DetachedDepthLayers
import com.projector.launcher.core.media.SeriesArtworkService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

data class CachedWallpaperDepth(
    val depthMap: DepthMap,
    val foregroundCutout: Bitmap,
    val accentColor: Int
)

data class PreRenderProgress(
    val running: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val statusLabel: String = "Not pre-rendered",
    val cacheSizeKb: Long = 0L
)

/**
 * One-tap disk cache for pre-rendering Lock Screen wallpaper depth maps/cutouts
 * and Series detached 3D backgrounds so switching scenes takes ~1-2ms instead of
 * recomputing geodesic depth + guided-filter matting on every launch.
 */
class PreRenderCacheManager(context: Context) {

    private val cacheDir = File(context.applicationContext.cacheDir, "prerender_v1").apply { mkdirs() }

    private val _progress = MutableStateFlow(
        PreRenderProgress(
            running = false,
            statusLabel = initialStatusLabel(),
            cacheSizeKb = computeCacheSizeKb()
        )
    )
    val progress: StateFlow<PreRenderProgress> = _progress.asStateFlow()

    suspend fun preRenderAll(
        wallpapers: WallpaperRepository,
        seriesArtwork: SeriesArtworkService,
        depthEstimator: DepthEstimator,
        maxWallpaperWidth: Int = 1280
    ) {
        if (_progress.value.running) return
        val wpList = wallpapers.listOptions()
            .filter { it.mediaType == WallpaperMediaType.STATIC_IMAGE }
            .take(MAX_PRE_RENDER_WALLPAPERS)
        val shows = ShowCatalog.items
        val total = wpList.size + shows.size
        val threshold = wallpapers.getDepthThreshold()
        val thresholdBucket = (threshold * 100f).roundToInt()

        _progress.value = PreRenderProgress(
            running = true,
            completed = 0,
            total = total,
            statusLabel = "Pre-rendering 0/$total…",
            cacheSizeKb = computeCacheSizeKb()
        )

        withContext(Dispatchers.Default) {
            var done = 0
            val maxH = (maxWallpaperWidth * 9) / 16

            for (wp in wpList) {
                try {
                    val bmp = wallpapers.loadBitmap(wp, maxWidth = maxWallpaperWidth, maxHeight = maxH)
                    val depth = depthEstimator.estimate(bmp)
                    val cutout = DepthLayerCompositor.createForegroundCutout(
                        source = bmp,
                        depthMap = depth,
                        threshold = threshold,
                        feather = 0.10f,
                        maxDimension = 960
                    )
                    val thumb = Bitmap.createScaledBitmap(bmp, 32, 18, true)
                    val px = IntArray(32 * 18)
                    thumb.getPixels(px, 0, 32, 0, 0, 32, 18)
                    if (thumb !== bmp) thumb.recycle()
                    val accent = DepthClockContour.extractAdaptiveTint(px)

                    saveWallpaperCache(wp.id, thresholdBucket, depth, cutout, accent)
                    cutout.recycle()
                    bmp.recycle()
                } catch (_: Exception) {
                    // Skip broken media gracefully
                }
                done++
                _progress.value = PreRenderProgress(
                    running = true,
                    completed = done,
                    total = total,
                    statusLabel = "Cached wallpaper $done/$total",
                    cacheSizeKb = computeCacheSizeKb()
                )
            }

            for (show in shows) {
                try {
                    val info = seriesArtwork.fetchInfo(show.query)
                    val url = info?.backdropUrl ?: info?.posterUrl
                    if (url != null) {
                        val backdrop = seriesArtwork.fetchBackdrop(show.query, url)
                        if (backdrop != null && !backdrop.isRecycled) {
                            val depth = depthEstimator.estimate(backdrop)
                            val detached = DepthLayerCompositor.createDetachedScene(
                                source = backdrop,
                                depthMap = depth,
                                threshold = 0.44f,
                                feather = 0.14f,
                                maxDimension = 720
                            )
                            saveSeriesDetachedCache(show.query, detached)
                            detached.inpaintedBackground.recycle()
                            detached.foregroundCutout.recycle()
                        }
                    }
                } catch (_: Exception) {
                    // Skip offline show gracefully
                }
                done++
                _progress.value = PreRenderProgress(
                    running = true,
                    completed = done,
                    total = total,
                    statusLabel = "Cached show $done/$total",
                    cacheSizeKb = computeCacheSizeKb()
                )
            }

            val sizeKb = computeCacheSizeKb()
            _progress.value = PreRenderProgress(
                running = false,
                completed = done,
                total = total,
                statusLabel = "Cached $done items (${sizeKb} KB)",
                cacheSizeKb = sizeKb
            )
        }
    }

    fun getWallpaperCache(wallpaperId: String, thresholdBucket: Int): CachedWallpaperDepth? {
        val key = safeKey("${wallpaperId}_t$thresholdBucket")
        val depthFile = File(cacheDir, "wp_${key}_depth.bin")
        val cutoutFile = File(cacheDir, "wp_${key}_cutout.png")
        val accentFile = File(cacheDir, "wp_${key}_accent.txt")
        if (!depthFile.exists() || !cutoutFile.exists()) return null

        return try {
            val depth = readDepthMap(depthFile) ?: return null
            val cutout = BitmapFactory.decodeFile(cutoutFile.absolutePath) ?: return null
            val accent = if (accentFile.exists()) {
                accentFile.readText().trim().toIntOrNull() ?: Color.WHITE
            } else {
                Color.WHITE
            }
            CachedWallpaperDepth(depth, cutout, accent)
        } catch (_: Exception) {
            null
        }
    }

    fun getSeriesDetachedCache(query: String): DetachedDepthLayers? {
        val key = safeKey("show_$query")
        val bgFile = File(cacheDir, "${key}_bg.png")
        val fgFile = File(cacheDir, "${key}_fg.png")
        if (!bgFile.exists() || !fgFile.exists()) return null
        return try {
            val bg = BitmapFactory.decodeFile(bgFile.absolutePath) ?: return null
            val fg = BitmapFactory.decodeFile(fgFile.absolutePath) ?: run {
                bg.recycle()
                return null
            }
            DetachedDepthLayers(bg, fg)
        } catch (_: Exception) {
            null
        }
    }

    fun clearAll() {
        cacheDir.listFiles()?.forEach { it.delete() }
        _progress.value = PreRenderProgress(
            running = false,
            completed = 0,
            total = 0,
            statusLabel = "Cache cleared",
            cacheSizeKb = 0L
        )
    }

    fun computeCacheSizeKb(): Long {
        val bytes = cacheDir.listFiles()?.sumOf { it.length() } ?: 0L
        return bytes / 1024L
    }

    private fun initialStatusLabel(): String {
        val kb = computeCacheSizeKb()
        return if (kb > 0L) "Ready (${kb} KB cached)" else "Not pre-rendered"
    }

    private fun saveWallpaperCache(
        wallpaperId: String,
        thresholdBucket: Int,
        depth: DepthMap,
        cutout: Bitmap,
        accent: Int
    ) {
        val key = safeKey("${wallpaperId}_t$thresholdBucket")
        writeDepthMap(File(cacheDir, "wp_${key}_depth.bin"), depth)
        FileOutputStream(File(cacheDir, "wp_${key}_cutout.png")).use { out ->
            cutout.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        File(cacheDir, "wp_${key}_accent.txt").writeText(accent.toString())
    }

    private fun saveSeriesDetachedCache(query: String, layers: DetachedDepthLayers) {
        val key = safeKey("show_$query")
        FileOutputStream(File(cacheDir, "${key}_bg.png")).use { out ->
            layers.inpaintedBackground.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
        FileOutputStream(File(cacheDir, "${key}_fg.png")).use { out ->
            layers.foregroundCutout.compress(Bitmap.CompressFormat.PNG, 90, out)
        }
    }

    private fun writeDepthMap(file: File, map: DepthMap) {
        DataOutputStream(FileOutputStream(file).buffered()).use { dos ->
            dos.writeInt(map.width)
            dos.writeInt(map.height)
            for (v in map.values) dos.writeFloat(v)
        }
    }

    private fun readDepthMap(file: File): DepthMap? {
        DataInputStream(FileInputStream(file).buffered()).use { dis ->
            val w = dis.readInt()
            val h = dis.readInt()
            if (w <= 0 || h <= 0 || w * h > 500_000) return null
            val values = FloatArray(w * h)
            for (i in values.indices) values[i] = dis.readFloat()
            return DepthMap(w, h, values)
        }
    }

    private fun safeKey(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    companion object {
        private const val MAX_PRE_RENDER_WALLPAPERS = 15
    }
}
