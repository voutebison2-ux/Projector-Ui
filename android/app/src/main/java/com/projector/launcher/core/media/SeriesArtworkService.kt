package com.projector.launcher.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max

/**
 * Fetches series metadata, portrait poster covers, and wide ("long") background covers
 * live on-demand from the free keyless TVMaze API — ZERO pre-downloaded images in the APK.
 * Uses strict downsampling, bounded LRU caches, and optional persistent disk cache for Fast Mode.
 */
class SeriesArtworkService(private val diskCacheDir: File? = null) {

    init {
        diskCacheDir?.mkdirs()
    }

    private val infoCache = LruCache<String, SeriesArtworkInfo>(24)
    private val posterCache = LruCache<String, Bitmap>(16)
    private val backdropCache = LruCache<String, Bitmap>(8)

    fun getCachedInfo(query: String): SeriesArtworkInfo? = infoCache.get(query)
    fun getCachedPoster(query: String): Bitmap? = posterCache.get(query)?.takeIf { !it.isRecycled }
    fun getCachedBackdrop(query: String): Bitmap? = backdropCache.get(query)?.takeIf { !it.isRecycled }

    suspend fun fetchInfo(query: String): SeriesArtworkInfo? {
        infoCache.get(query)?.let { return it }
        return withContext(Dispatchers.IO) {
            // Check disk cache first for instant Fast Mode / offline loads.
            readDiskInfo(query)?.let { cached ->
                infoCache.put(query, cached)
                return@withContext cached
            }

            val encoded = URLEncoder.encode(query, "UTF-8")
            val endpoint = "https://api.tvmaze.com/singlesearch/shows?q=$encoded&embed=images"
            for (attempt in 0..1) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = CONNECT_TIMEOUT_MS
                        readTimeout = READ_TIMEOUT_MS
                        setRequestProperty("Accept", "application/json")
                        setRequestProperty("User-Agent", "ProjectorLauncher/2.01.000")
                    }
                    if (conn.responseCode in 200..299) {
                        val json = conn.inputStream.bufferedReader().use { it.readText() }
                        return@withContext SeriesArtworkParser.parseShowArtwork(query, json)?.also {
                            writeDiskInfo(query, json)
                            infoCache.put(query, it)
                        }
                    }
                } catch (_: Exception) {
                    // Retry once on transient failure
                } finally {
                    conn?.disconnect()
                }
                if (attempt == 0) delay(350L)
            }
            null
        }
    }

    suspend fun searchShows(query: String, limit: Int = 8): List<SeriesArtworkInfo> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(trimmed, "UTF-8")
            val endpoint = "https://api.tvmaze.com/search/shows?q=$encoded"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "ProjectorLauncher/2.00.000")
                }
                if (conn.responseCode !in 200..299) return@withContext emptyList()
                val json = conn.inputStream.bufferedReader().use { it.readText() }
                SeriesArtworkParser.parseSearchResults(json, limit)
            } catch (_: Exception) {
                emptyList()
            } finally {
                conn?.disconnect()
            }
        }
    }

    suspend fun fetchPoster(query: String, url: String): Bitmap? = fetchDirectPoster(query, url)

    suspend fun fetchDirectPoster(cacheKey: String, url: String): Bitmap? {
        getCachedPoster(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            readDiskBitmap("poster", cacheKey)?.let { cached ->
                posterCache.put(cacheKey, cached)
                return@withContext cached
            }
            downloadBitmapSampledWithRetry(url, MAX_POSTER_W, MAX_POSTER_H)?.also { bmp ->
                writeDiskBitmap("poster", cacheKey, bmp, quality = 88)
                posterCache.put(cacheKey, bmp)
            }
        }
    }

    suspend fun fetchBackdrop(query: String, url: String): Bitmap? = fetchDirectBackdrop(query, url)

    suspend fun fetchDirectBackdrop(cacheKey: String, url: String): Bitmap? {
        getCachedBackdrop(cacheKey)?.let { return it }
        return withContext(Dispatchers.IO) {
            readDiskBitmap("bg", cacheKey)?.let { cached ->
                backdropCache.put(cacheKey, cached)
                return@withContext cached
            }
            downloadBitmapSampledWithRetry(url, MAX_BACKDROP_W, MAX_BACKDROP_H)?.also { bmp ->
                writeDiskBitmap("bg", cacheKey, bmp, quality = 86)
                backdropCache.put(cacheKey, bmp)
            }
        }
    }

    fun clearDiskCache() {
        diskCacheDir?.listFiles()?.forEach { it.delete() }
        infoCache.evictAll()
        posterCache.evictAll()
        backdropCache.evictAll()
    }

    fun trimMemory() {
        posterCache.evictAll()
        backdropCache.evictAll()
    }

    fun setCacheLimit(maxItems: Int) {
        val infoMax = maxItems.coerceIn(2, 24)
        val posterMax = (maxItems / 2).coerceIn(2, 10)
        val bgMax = (maxItems / 4).coerceIn(1, 5)
        infoCache.trimToSize(infoMax)
        posterCache.trimToSize(posterMax)
        backdropCache.trimToSize(bgMax)
    }

    private fun readDiskInfo(query: String): SeriesArtworkInfo? {
        val dir = diskCacheDir ?: return null
        val file = File(dir, "info_${safeKey(query)}.json")
        if (!file.exists()) return null
        return try {
            SeriesArtworkParser.parseShowArtwork(query, file.readText())
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDiskInfo(query: String, rawJson: String) {
        val dir = diskCacheDir ?: return
        try {
            dir.mkdirs()
            File(dir, "info_${safeKey(query)}.json").writeText(rawJson)
        } catch (_: Exception) {
            // Non-fatal cache write failure
        }
    }

    private fun readDiskBitmap(prefix: String, query: String): Bitmap? {
        val dir = diskCacheDir ?: return null
        val file = File(dir, "${prefix}_${safeKey(query)}.jpg")
        if (!file.exists() || file.length() <= 0L) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeDiskBitmap(prefix: String, query: String, bmp: Bitmap, quality: Int) {
        val dir = diskCacheDir ?: return
        if (bmp.isRecycled) return
        try {
            dir.mkdirs()
            val file = File(dir, "${prefix}_${safeKey(query)}.jpg")
            FileOutputStream(file).use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
        } catch (_: Exception) {
            // Non-fatal cache write failure
        }
    }

    private fun safeKey(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.lowercase(Locale.ROOT).toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    private suspend fun downloadBitmapSampledWithRetry(url: String, reqW: Int, reqH: Int): Bitmap? {
        val first = downloadBitmapSampled(url, reqW, reqH)
        if (first != null) return first
        delay(350L)
        return downloadBitmapSampled(url, reqW, reqH)
    }

    private fun downloadBitmapSampled(url: String, reqW: Int, reqH: Int): Bitmap? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "ProjectorLauncher/2.00.000")
            }
            if (conn.responseCode !in 200..299) return null
            val bytes = conn.inputStream.use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while ((bounds.outWidth / sample) > reqW * 1.5f || (bounds.outHeight / sample) > reqH * 1.5f) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sample)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 7_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val MAX_POSTER_W = 360
        private const val MAX_POSTER_H = 540
        private const val MAX_BACKDROP_W = 1280
        private const val MAX_BACKDROP_H = 720
    }
}
