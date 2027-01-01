package com.projector.launcher.core.storage

import android.content.Context
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class ExplorerEntryKind { FOLDER, PHOTO, VIDEO, APK, FILE }

data class ExplorerEntry(
    val name: String,
    val path: String,
    val kind: ExplorerEntryKind,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val childCount: Int = 0
)

/**
 * Lazy on-demand File Explorer repository (reads a single directory only when navigated).
 */
object FileExplorerRepository {

    private val photoExts = setOf("jpg", "jpeg", "png", "webp")
    private val videoExts = setOf("mp4", "mkv", "webm", "mov")

    fun classifyKind(name: String, isDirectory: Boolean): ExplorerEntryKind {
        if (isDirectory) return ExplorerEntryKind.FOLDER
        val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when {
            ext in photoExts -> ExplorerEntryKind.PHOTO
            ext in videoExts -> ExplorerEntryKind.VIDEO
            ext == "apk" -> ExplorerEntryKind.APK
            else -> ExplorerEntryKind.FILE
        }
    }

    fun sortEntries(entries: List<ExplorerEntry>): List<ExplorerEntry> =
        entries.sortedWith(
            compareBy<ExplorerEntry> { it.kind != ExplorerEntryKind.FOLDER }
                .thenBy { it.name.lowercase(Locale.ROOT) }
        )

    fun quickRoots(context: Context): List<Pair<String, File>> {
        val out = mutableListOf<Pair<String, File>>()
        try {
            val ext = Environment.getExternalStorageDirectory()
            if (ext.exists()) out.add("Storage" to ext)
            val wp = File(context.filesDir, "wallpapers").apply { mkdirs() }
            out.add("Wallpapers" to wp)
            listOf("Download", "Pictures", "Movies", "DCIM").forEach { name ->
                val f = File(ext, name)
                if (f.exists() && f.isDirectory) out.add(name to f)
            }
        } catch (_: Exception) {
            val wp = File(context.filesDir, "wallpapers").apply { mkdirs() }
            out.add("Wallpapers" to wp)
        }
        return out
    }

    suspend fun listDirectory(dir: File, maxItems: Int = 200): List<ExplorerEntry> =
        withContext(Dispatchers.IO) {
            if (!dir.exists() || !dir.isDirectory || !dir.canRead()) return@withContext emptyList()
            val files = dir.listFiles() ?: return@withContext emptyList()
            val items = files
                .filter { !it.name.startsWith(".") }
                .map { f ->
                    val kind = classifyKind(f.name, f.isDirectory)
                    val children = if (f.isDirectory) f.listFiles()?.count { !it.name.startsWith(".") } ?: 0 else 0
                    ExplorerEntry(
                        name = f.name,
                        path = f.absolutePath,
                        kind = kind,
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        modifiedMs = f.lastModified(),
                        childCount = children
                    )
                }
            sortEntries(items).take(maxItems)
        }
}
