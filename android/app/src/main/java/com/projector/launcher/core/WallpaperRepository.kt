package com.projector.launcher.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.projector.launcher.core.depth.DepthLayerCompositor
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max

enum class WallpaperMediaType {
    STATIC_IMAGE,
    ANIMATED_GIF,
    ANIMATED_VIDEO,
    LIVE_SHADER
}

data class WallpaperOption(
    val id: String,
    val label: String,
    val filePath: String? = null,
    val presetId: String? = null,
    val mediaType: WallpaperMediaType = WallpaperMediaType.STATIC_IMAGE
)

/**
 * Manages ALL user wallpapers (images, animated GIF/WebP, looping MP4/WebM/MKV videos)
 * plus 3 lightweight 60fps built-in Live Animated Wallpapers and static atmospheric presets.
 */
class WallpaperRepository(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val appWallpapersDir: File
        get() = (appContext.getExternalFilesDir("wallpapers") ?: File(appContext.filesDir, "wallpapers"))
            .apply { mkdirs() }

    init {
        purgeRemovedWallpapers()
    }

    private fun purgeRemovedWallpapers() {
        val activePath = prefs.getString(KEY_ACTIVE_PATH, null)
        if (!activePath.isNullOrBlank() && File(activePath).name.lowercase(Locale.ROOT) in REMOVED_BUNDLED_WALLPAPERS) {
            prefs.edit().remove(KEY_ACTIVE_PATH).remove(KEY_ACTIVE_ID).apply()
        }
        try {
            appWallpapersDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.lowercase(Locale.ROOT) in REMOVED_BUNDLED_WALLPAPERS) {
                    file.delete()
                }
            }
        } catch (_: SecurityException) {
            // Ignore read-only storage; listOptions() also filters them out.
        }
    }

    fun listOptions(): List<WallpaperOption> {
        val options = mutableListOf<WallpaperOption>()
        val seenPaths = mutableSetOf<String>()

        // Show only user-imported wallpapers from the app's own folder (never public Pictures/Downloads/Movies).
        val files = try {
            appWallpapersDir.listFiles()
        } catch (_: SecurityException) {
            null
        }
        files
            ?.filter {
                it.isFile &&
                    classifyMediaType(it.name) != null &&
                    !isRemovedDevWallpaper(it.name)
            }
            ?.sortedBy { it.name.lowercase(Locale.ROOT) }
            ?.take(MAX_FILES_PER_DIR)
            ?.forEach { file ->
                val path = file.absolutePath
                if (seenPaths.add(path)) {
                    val type = classifyMediaType(file.name) ?: WallpaperMediaType.STATIC_IMAGE
                    val badge = when (type) {
                        WallpaperMediaType.ANIMATED_VIDEO -> "▶ "
                        WallpaperMediaType.ANIMATED_GIF -> "GIF · "
                        else -> ""
                    }
                    options.add(
                        WallpaperOption(
                            id = "file:$path",
                            label = (badge + file.nameWithoutExtension).take(22),
                            filePath = path,
                            mediaType = type
                        )
                    )
                }
            }

        options.addAll(BUILT_IN_LIVE)
        options.addAll(BUILT_IN_PRESETS)
        return options
    }

    fun getActiveOption(): WallpaperOption {
        val savedId = prefs.getString(KEY_ACTIVE_ID, null)
        val savedPath = prefs.getString(KEY_ACTIVE_PATH, null)
        if (!savedPath.isNullOrBlank()) {
            val f = File(savedPath)
            if (f.exists() && f.isFile && !isRemovedDevWallpaper(f.name)) {
                val type = classifyMediaType(f.name) ?: WallpaperMediaType.STATIC_IMAGE
                return WallpaperOption(
                    id = savedId ?: "file:$savedPath",
                    label = f.nameWithoutExtension.take(22),
                    filePath = savedPath,
                    mediaType = type
                )
            }
        }
        if (!savedId.isNullOrBlank()) {
            BUILT_IN_LIVE.firstOrNull { it.id == savedId }?.let { return it }
            BUILT_IN_PRESETS.firstOrNull { it.id == savedId }?.let { return it }
        }
        return BUILT_IN_PRESETS.first()
    }

    fun setActiveOption(option: WallpaperOption) {
        prefs.edit().apply {
            putString(KEY_ACTIVE_ID, option.id)
            if (option.filePath != null) {
                putString(KEY_ACTIVE_PATH, option.filePath)
            } else {
                remove(KEY_ACTIVE_PATH)
            }
        }.apply()
    }

    fun getRotationDegrees(wallpaperId: String): Int {
        return prefs.getInt(KEY_ROTATION_PREFIX + wallpaperId, 0)
    }

    fun rotateNext90(wallpaperId: String): Int {
        val current = getRotationDegrees(wallpaperId)
        val next = when (current) {
            0 -> 270
            270 -> 90
            90 -> 180
            else -> 0
        }
        prefs.edit().putInt(KEY_ROTATION_PREFIX + wallpaperId, next).apply()
        return next
    }

    fun findByFilename(filename: String): WallpaperOption? {
        val target = File(appWallpapersDir, filename)
        if (target.exists() && target.isFile) {
            return WallpaperOption(
                id = "file:${target.absolutePath}",
                label = target.nameWithoutExtension.take(22),
                filePath = target.absolutePath,
                mediaType = classifyMediaType(target.name) ?: WallpaperMediaType.STATIC_IMAGE
            )
        }
        return listOptions().firstOrNull { it.filePath != null && File(it.filePath).name.equals(filename, ignoreCase = true) }
    }

    fun getDepthThreshold(): Float {
        return prefs.getFloat(KEY_DEPTH_THRESHOLD, DEFAULT_DEPTH_THRESHOLD).coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
    }

    fun setDepthThreshold(threshold: Float): Float {
        val clamped = threshold.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
        prefs.edit().putFloat(KEY_DEPTH_THRESHOLD, clamped).apply()
        return clamped
    }

    fun importFromUri(uri: Uri): WallpaperOption? {
        return try {
            val mime = appContext.contentResolver.getType(uri)?.lowercase(Locale.ROOT) ?: ""
            val fallbackType = classifyMediaType(File(uri.path ?: "").name)
            when {
                mime.startsWith("video/") || (mime.isBlank() && fallbackType == WallpaperMediaType.ANIMATED_VIDEO) -> {
                    val outFile = File(appWallpapersDir, "picked_${System.currentTimeMillis()}.mp4")
                    copyUriToFile(uri, outFile)
                    WallpaperOption(
                        id = "file:${outFile.absolutePath}",
                        label = "▶ ${outFile.nameWithoutExtension}".take(22),
                        filePath = outFile.absolutePath,
                        mediaType = WallpaperMediaType.ANIMATED_VIDEO
                    ).also { setActiveOption(it) }
                }
                mime == "image/gif" || (mime.isBlank() && fallbackType == WallpaperMediaType.ANIMATED_GIF) -> {
                    val outFile = File(appWallpapersDir, "picked_${System.currentTimeMillis()}.gif")
                    copyUriToFile(uri, outFile)
                    WallpaperOption(
                        id = "file:${outFile.absolutePath}",
                        label = "GIF · ${outFile.nameWithoutExtension}".take(22),
                        filePath = outFile.absolutePath,
                        mediaType = WallpaperMediaType.ANIMATED_GIF
                    ).also { setActiveOption(it) }
                }
                else -> {
                    val bitmap = decodeUriSampled(uri, MAX_IMPORT_WIDTH, MAX_IMPORT_HEIGHT) ?: return null
                    val outFile = File(appWallpapersDir, "picked_${System.currentTimeMillis()}.jpg")
                    FileOutputStream(outFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                    bitmap.recycle()
                    WallpaperOption(
                        id = "file:${outFile.absolutePath}",
                        label = outFile.nameWithoutExtension.take(22),
                        filePath = outFile.absolutePath,
                        mediaType = WallpaperMediaType.STATIC_IMAGE
                    ).also { setActiveOption(it) }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun loadBitmap(option: WallpaperOption, maxWidth: Int = 1280, maxHeight: Int = 720): Bitmap {
        val raw = when {
            option.mediaType == WallpaperMediaType.ANIMATED_VIDEO && option.filePath != null -> {
                extractVideoFrame(option.filePath, maxWidth, maxHeight)
                    ?: DepthLayerCompositor.createDemoWallpaper(640, 360)
            }
            option.filePath != null -> {
                decodeFileSampled(option.filePath, maxWidth, maxHeight)
                    ?: DepthLayerCompositor.createDemoWallpaper(640, 360)
            }
            option.presetId == LIVE_AURORA_FLOW -> createAuroraRidgePreset(640, 360)
            option.presetId == LIVE_STARFIELD -> createStarfieldReference(640, 360)
            option.presetId == LIVE_SUNSET_WAVES -> createDesertDunePreset(640, 360)
            option.presetId == PRESET_AURORA_RIDGE -> createAuroraRidgePreset(960, 540)
            option.presetId == PRESET_DESERT_DUNE -> createDesertDunePreset(960, 540)
            else -> DepthLayerCompositor.createDemoWallpaper(960, 540)
        }

        val deg = getRotationDegrees(option.id)
        if (deg == 0 || option.mediaType == WallpaperMediaType.LIVE_SHADER) return raw

        val matrix = Matrix().apply { postRotate(deg.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) {
            raw.recycle()
        }
        return rotated
    }

    private fun extractVideoFrame(path: String, maxW: Int, maxH: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            if (frame.width > maxW || frame.height > maxH) {
                val scale = minOf(maxW.toFloat() / frame.width, maxH.toFloat() / frame.height)
                val scaled = Bitmap.createScaledBitmap(
                    frame,
                    (frame.width * scale).toInt().coerceAtLeast(1),
                    (frame.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled !== frame) frame.recycle()
                scaled
            } else {
                frame
            }
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
                // ignore
            }
        }
    }

    private fun copyUriToFile(uri: Uri, target: File) {
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
            }
        }
    }

    private fun decodeFileSampled(path: String, reqW: Int, reqH: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(path, opts)
    }

    private fun decodeUriSampled(uri: Uri, reqW: Int, reqH: Int): Bitmap? {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, reqW, reqH)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun computeSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var sample = 1
        while ((srcW / sample) > reqW * 1.5f || (srcH / sample) > reqH * 1.5f) {
            sample *= 2
        }
        return max(1, sample)
    }

    private fun classifyMediaType(name: String): WallpaperMediaType? {
        val lower = name.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".mp4") || lower.endsWith(".webm") || lower.endsWith(".mkv") ->
                WallpaperMediaType.ANIMATED_VIDEO
            lower.endsWith(".gif") ->
                WallpaperMediaType.ANIMATED_GIF
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") || lower.endsWith(".webp") ->
                WallpaperMediaType.STATIC_IMAGE
            else -> null
        }
    }

    private fun createStarfieldReference(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(6, 8, 18), Color.rgb(14, 20, 40)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = RadialGradient(
            width * 0.5f, height * 0.45f, width * 0.45f,
            intArrayOf(Color.argb(95, 110, 145, 255), Color.argb(0, 10, 14, 30)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        return bmp
    }

    private fun createAuroraRidgePreset(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(6, 14, 24), Color.rgb(12, 42, 58), Color.rgb(20, 74, 78)),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        paint.shader = RadialGradient(
            width * 0.48f, height * 0.34f, width * 0.42f,
            intArrayOf(Color.argb(120, 56, 217, 169), Color.argb(0, 14, 116, 144)),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.48f, height * 0.34f, width * 0.42f, paint)

        paint.shader = null
        paint.color = Color.rgb(20, 48, 62)
        val back = Path().apply {
            moveTo(0f, height * 0.68f)
            lineTo(width * 0.20f, height * 0.54f)
            lineTo(width * 0.38f, height * 0.64f)
            lineTo(width * 0.64f, height * 0.50f)
            lineTo(width * 0.86f, height * 0.62f)
            lineTo(width.toFloat(), height * 0.56f)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        canvas.drawPath(back, paint)

        paint.shader = LinearGradient(
            0f, height * 0.32f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(10, 20, 28), Color.rgb(4, 8, 12)),
            null,
            Shader.TileMode.CLAMP
        )
        val peak = Path().apply {
            moveTo(width * 0.14f, height.toFloat())
            lineTo(width * 0.34f, height * 0.58f)
            lineTo(width * 0.46f, height * 0.39f)
            lineTo(width * 0.50f, height * 0.34f)
            lineTo(width * 0.57f, height * 0.46f)
            lineTo(width * 0.72f, height * 0.62f)
            lineTo(width * 0.90f, height.toFloat())
            close()
        }
        canvas.drawPath(peak, paint)
        return bmp
    }

    private fun createDesertDunePreset(width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        paint.shader = LinearGradient(
            0f, 0f, 0f, height * 0.75f,
            intArrayOf(Color.rgb(34, 42, 68), Color.rgb(112, 82, 92), Color.rgb(228, 148, 98)),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

        paint.shader = null
        paint.color = Color.rgb(142, 86, 62)
        val farDune = Path().apply {
            moveTo(0f, height * 0.64f)
            cubicTo(width * 0.25f, height * 0.48f, width * 0.65f, height * 0.72f, width.toFloat(), height * 0.54f)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        canvas.drawPath(farDune, paint)

        paint.shader = LinearGradient(
            0f, height * 0.36f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(66, 36, 26), Color.rgb(22, 12, 10)),
            null,
            Shader.TileMode.CLAMP
        )
        val frontDune = Path().apply {
            moveTo(0f, height * 0.80f)
            cubicTo(width * 0.28f, height * 0.48f, width * 0.46f, height * 0.35f, width * 0.56f, height * 0.36f)
            cubicTo(width * 0.72f, height * 0.38f, width * 0.84f, height * 0.66f, width.toFloat(), height * 0.76f)
            lineTo(width.toFloat(), height.toFloat())
            lineTo(0f, height.toFloat())
            close()
        }
        canvas.drawPath(frontDune, paint)
        return bmp
    }

    companion object {
        const val PRESET_DUSK_MOUNTAIN = "dusk_mountain"
        const val PRESET_AURORA_RIDGE = "aurora_ridge"
        const val PRESET_DESERT_DUNE = "desert_dune"
        const val LIVE_AURORA_FLOW = "live_aurora_flow"
        const val LIVE_STARFIELD = "live_starfield"
        const val LIVE_SUNSET_WAVES = "live_sunset_waves"
        const val DEFAULT_DEPTH_THRESHOLD = 0.36f
        const val MIN_THRESHOLD = 0.15f
        const val MAX_THRESHOLD = 0.80f

        private const val PREFS_NAME = "projector_wallpaper_prefs"
        private const val KEY_ACTIVE_ID = "active_wallpaper_id"
        private const val KEY_ACTIVE_PATH = "active_wallpaper_path"
        private const val KEY_DEPTH_THRESHOLD = "depth_threshold"
        private const val KEY_ROTATION_PREFIX = "rotation_"
        private const val MAX_IMPORT_WIDTH = 1920
        private const val MAX_IMPORT_HEIGHT = 1080
        private const val MAX_FILES_PER_DIR = 100

        internal val REMOVED_BUNDLED_WALLPAPERS: Set<String> = setOf(
            "676102962843462610.jpeg",  // forest
            "1097822846706322815.jpeg", // tree
            "705446729177536054.jpeg",  // guy with city
            "716213147056589343.jpeg",  // Luffy
            "973692381956132415.jpeg",  // Miles Morales
            "wallpaper 4k.jpeg",        // Wallpaper 4k
            "1096133996828695458.jpeg", // remaining dev wallpaper
            "958703839435427812.jpeg"   // remaining dev wallpaper
        )

        internal fun isRemovedDevWallpaper(fileName: String): Boolean =
            fileName.lowercase(Locale.ROOT) in REMOVED_BUNDLED_WALLPAPERS

        val BUILT_IN_LIVE: List<WallpaperOption> = listOf(
            WallpaperOption(id = "live:$LIVE_AURORA_FLOW", label = "Live Aurora", presetId = LIVE_AURORA_FLOW, mediaType = WallpaperMediaType.LIVE_SHADER),
            WallpaperOption(id = "live:$LIVE_STARFIELD", label = "Live Starfield", presetId = LIVE_STARFIELD, mediaType = WallpaperMediaType.LIVE_SHADER),
            WallpaperOption(id = "live:$LIVE_SUNSET_WAVES", label = "Live Sunset", presetId = LIVE_SUNSET_WAVES, mediaType = WallpaperMediaType.LIVE_SHADER)
        )

        val BUILT_IN_PRESETS: List<WallpaperOption> = listOf(
            WallpaperOption(id = "preset:$PRESET_DUSK_MOUNTAIN", label = "Dusk Peak", presetId = PRESET_DUSK_MOUNTAIN),
            WallpaperOption(id = "preset:$PRESET_AURORA_RIDGE", label = "Aurora Ridge", presetId = PRESET_AURORA_RIDGE),
            WallpaperOption(id = "preset:$PRESET_DESERT_DUNE", label = "Desert Dune", presetId = PRESET_DESERT_DUNE)
        )
    }
}
