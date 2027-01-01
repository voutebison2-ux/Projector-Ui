package com.projector.launcher.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max

enum class GalleryMediaType { PHOTO, VIDEO }

data class GalleryItem(
    val id: String,
    val path: String,
    val title: String,
    val type: GalleryMediaType,
    val sizeBytes: Long,
    val modifiedMs: Long
)

/**
 * Lazy on-demand media repository for the built-in Gallery app.
 * Scans wallpapers, Pictures, DCIM, Movies, and Download only when opened (max 120 items).
 */
object GalleryRepository {

    private val photoExts = setOf("jpg", "jpeg", "png", "webp")
    private val videoExts = setOf("mp4", "mkv", "webm", "mov")

    suspend fun scanMedia(context: Context, maxItems: Int = 120): List<GalleryItem> =
        withContext(Dispatchers.IO) {
            val roots = linkedSetOf<File>()
            roots.add(File(context.filesDir, "wallpapers"))
            context.getExternalFilesDir("wallpapers")?.let { roots.add(it) }
            try {
                val ext = Environment.getExternalStorageDirectory()
                listOf("Pictures", "DCIM", "Movies", "Download", "Wallpapers").forEach { name ->
                    roots.add(File(ext, name))
                }
            } catch (_: Exception) {
            }

            val seen = HashSet<String>()
            val found = mutableListOf<GalleryItem>()

            for (root in roots) {
                if (!root.exists() || !root.isDirectory || !root.canRead()) continue
                collectFiles(root, depth = 0, maxDepth = 2, seen = seen, out = found)
                if (found.size >= maxItems * 2) break
            }

            found.sortByDescending { it.modifiedMs }
            found.take(maxItems)
        }

    private fun collectFiles(
        dir: File,
        depth: Int,
        maxDepth: Int,
        seen: MutableSet<String>,
        out: MutableList<GalleryItem>
    ) {
        if (depth > maxDepth) return
        val files = dir.listFiles() ?: return
        for (f in files) {
            if (f.name.startsWith(".")) continue
            if (f.isDirectory) {
                collectFiles(f, depth + 1, maxDepth, seen, out)
                continue
            }
            if (!f.isFile || f.length() <= 0L) continue
            val ext = f.extension.lowercase(Locale.ROOT)
            val type = when {
                ext in photoExts -> GalleryMediaType.PHOTO
                ext in videoExts -> GalleryMediaType.VIDEO
                else -> continue
            }
            val canonical = try {
                f.canonicalPath
            } catch (_: Exception) {
                f.absolutePath
            }
            if (!seen.add(canonical)) continue
            out.add(
                GalleryItem(
                    id = canonical,
                    path = canonical,
                    title = f.nameWithoutExtension,
                    type = type,
                    sizeBytes = f.length(),
                    modifiedMs = f.lastModified()
                )
            )
        }
    }

    suspend fun loadThumbnail(item: GalleryItem, reqW: Int = 260, reqH: Int = 156): Bitmap? =
        withContext(Dispatchers.IO) {
            when (item.type) {
                GalleryMediaType.PHOTO -> decodeSampled(item.path, reqW, reqH)
                GalleryMediaType.VIDEO -> {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(item.path)
                        val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.frameAtTime
                        if (frame != null && (frame.width > reqW * 2 || frame.height > reqH * 2)) {
                            val scale = minOf(reqW.toFloat() / frame.width, reqH.toFloat() / frame.height)
                            val scaled = Bitmap.createScaledBitmap(
                                frame,
                                max(1, (frame.width * scale).toInt()),
                                max(1, (frame.height * scale).toInt()),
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
                        }
                    }
                }
            }
        }

    suspend fun loadFullPhoto(path: String, maxW: Int = 1280, maxH: Int = 720): Bitmap? =
        withContext(Dispatchers.IO) {
            decodeSampled(path, maxW, maxH)
        }

    private fun decodeSampled(path: String, reqW: Int, reqH: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while ((bounds.outWidth / sample) > reqW * 2 || (bounds.outHeight / sample) > reqH * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sample)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(path, opts)
        } catch (_: Exception) {
            null
        }
    }
}
