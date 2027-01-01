package com.projector.launcher.core.storage

import android.content.Context
import android.content.pm.PackageManager
import android.os.Environment
import android.os.StatFs
import com.projector.launcher.core.ProjectorEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class StorageOverview(
    val totalBytes: Long,
    val usedBytes: Long,
    val freeBytes: Long,
    val usedPercent: Int
)

data class CacheBreakdown(
    val preRenderBytes: Long,
    val seriesArtBytes: Long,
    val iconCacheBytes: Long,
    val otherCacheBytes: Long
) {
    val totalBytes: Long get() = preRenderBytes + seriesArtBytes + iconCacheBytes + otherCacheBytes
}

data class InstalledAppStorage(
    val packageName: String,
    val label: String,
    val apkSizeBytes: Long
)

data class StorageReport(
    val overview: StorageOverview,
    val cache: CacheBreakdown,
    val apps: List<InstalledAppStorage>
)

/**
 * Pure JVM byte formatter used by Storage Manager and unit tests.
 */
object StorageFormat {
    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.ROOT, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }
}

/**
 * Lazy on-demand device storage & PIC cache analyzer (runs only when Storage Manager is opened).
 */
object StorageAnalyzer {

    suspend fun analyze(context: Context): StorageReport = withContext(Dispatchers.IO) {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val free = stat.availableBytes
        val used = (total - free).coerceAtLeast(0L)
        val pct = if (total > 0L) ((used * 100L) / total).toInt().coerceIn(0, 100) else 0

        val cacheRoot = context.cacheDir
        val preRenderDir = File(cacheRoot, "prerender_v1")
        val seriesArtDir = File(cacheRoot, "series_art_v2")
        val iconDir1 = File(context.filesDir, "custom_icons")
        val iconDir2 = File(context.filesDir, "icon_cache")

        val preRenderBytes = folderSize(preRenderDir)
        val seriesArtBytes = folderSize(seriesArtDir)
        val iconBytes = folderSize(iconDir1) + folderSize(iconDir2)
        val allCacheBytes = folderSize(cacheRoot)
        val otherBytes = (allCacheBytes - preRenderBytes - seriesArtBytes).coerceAtLeast(0L)

        val pm = context.packageManager
        val apps = try {
            @Suppress("DEPRECATION")
            pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .mapNotNull { info ->
                    val source = info.sourceDir ?: return@mapNotNull null
                    val size = File(source).length()
                    if (size <= 0L) return@mapNotNull null
                    val label = try {
                        pm.getApplicationLabel(info).toString()
                    } catch (_: Exception) {
                        info.packageName
                    }
                    InstalledAppStorage(info.packageName, label, size)
                }
                .sortedByDescending { it.apkSizeBytes }
                .take(40)
        } catch (_: Exception) {
            emptyList()
        }

        StorageReport(
            overview = StorageOverview(total, used, free, pct),
            cache = CacheBreakdown(preRenderBytes, seriesArtBytes, iconBytes, otherBytes),
            apps = apps
        )
    }

    fun clearAllPicCaches(context: Context, engine: ProjectorEngine): Long {
        val before = folderSize(context.cacheDir)
        engine.clearPreRenderCache()
        engine.seriesArtwork.clearDiskCache()
        context.cacheDir.listFiles()?.forEach { child ->
            if (child.name != "prerender_v1" && child.name != "series_art_v2") {
                deleteRecursively(child)
            }
        }
        val after = folderSize(context.cacheDir)
        return (before - after).coerceAtLeast(0L)
    }

    private fun folderSize(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { folderSize(it) } ?: 0L
    }

    private fun deleteRecursively(file: File) {
        if (!file.exists()) return
        if (file.isDirectory) {
            file.listFiles()?.forEach { deleteRecursively(it) }
        }
        file.delete()
    }
}
