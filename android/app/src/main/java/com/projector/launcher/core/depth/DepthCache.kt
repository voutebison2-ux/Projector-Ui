package com.projector.launcher.core.depth

import android.content.Context
import android.util.LruCache
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

/**
 * Two-level cache (memory LRU + binary disk cache) so depth estimation runs
 * only once per wallpaper or movie poster.
 */
class DepthCache(context: Context, maxMemoryEntries: Int = 24) {

    private val memoryCache = LruCache<String, DepthMap>(maxMemoryEntries)
    private val cacheDir = File(context.applicationContext.cacheDir, "depth").apply { mkdirs() }

    fun get(key: String): DepthMap? {
        memoryCache.get(key)?.let { return it }

        val file = fileForKey(key)
        if (!file.exists()) return null

        return try {
            DataInputStream(FileInputStream(file).buffered()).use { input ->
                val magic = input.readInt()
                if (magic != CACHE_MAGIC) return null
                val width = input.readInt()
                val height = input.readInt()
                if (width <= 0 || height <= 0 || width * height > MAX_CACHED_CELLS) return null
                val values = FloatArray(width * height)
                for (i in values.indices) {
                    values[i] = input.readFloat().coerceIn(0f, 1f)
                }
                DepthMap(width, height, values).also { memoryCache.put(key, it) }
            }
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    fun put(key: String, depthMap: DepthMap) {
        memoryCache.put(key, depthMap)
        val file = fileForKey(key)
        try {
            DataOutputStream(FileOutputStream(file).buffered()).use { output ->
                output.writeInt(CACHE_MAGIC)
                output.writeInt(depthMap.width)
                output.writeInt(depthMap.height)
                for (v in depthMap.values) {
                    output.writeFloat(v)
                }
            }
        } catch (_: Exception) {
            file.delete()
        }
    }

    fun clear() {
        memoryCache.evictAll()
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun fileForKey(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
        return File(cacheDir, "$hash.dmap")
    }

    companion object {
        private const val CACHE_MAGIC = 0x444D5031 // "DMP1"
        private const val MAX_CACHED_CELLS = 256 * 256
    }
}
