package com.projector.launcher.core.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.max

/**
 * Fetches series metadata, portrait poster covers, and wide ("long") background covers
 * live on-demand from the free keyless TVMaze API — ZERO pre-downloaded images in the APK.
 * Uses strict downsampling and bounded LRU caches tuned for 1 GB RAM projectors.
 */
class SeriesArtworkService {

    private val infoCache = LruCache<String, SeriesArtworkInfo>(16)
    private val posterCache = LruCache<String, Bitmap>(6)
    private val backdropCache = LruCache<String, Bitmap>(3)

    fun getCachedInfo(query: String): SeriesArtworkInfo? = infoCache.get(query)
    fun getCachedPoster(query: String): Bitmap? = posterCache.get(query)?.takeIf { !it.isRecycled }
    fun getCachedBackdrop(query: String): Bitmap? = backdropCache.get(query)?.takeIf { !it.isRecycled }

    suspend fun fetchInfo(query: String): SeriesArtworkInfo? {
        infoCache.get(query)?.let { return it }
        return withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val endpoint = "https://api.tvmaze.com/singlesearch/shows?q=$encoded&embed=images"
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "ProjectorLauncher/0.00.001")
                }
                if (conn.responseCode !in 200..299) return@withContext null
                val json = conn.inputStream.bufferedReader().use { it.readText() }
                SeriesArtworkParser.parseShowArtwork(query, json)?.also {
                    infoCache.put(query, it)
                }
            } catch (_: Exception) {
                null
            } finally {
                conn?.disconnect()
            }
        }
    }

    suspend fun fetchPoster(query: String, url: String): Bitmap? {
        getCachedPoster(query)?.let { return it }
        return downloadBitmapSampled(url, MAX_POSTER_W, MAX_POSTER_H)?.also {
            posterCache.put(query, it)
        }
    }

    suspend fun fetchBackdrop(query: String, url: String): Bitmap? {
        getCachedBackdrop(query)?.let { return it }
        return downloadBitmapSampled(url, MAX_BACKDROP_W, MAX_BACKDROP_H)?.also {
            backdropCache.put(query, it)
        }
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

    private suspend fun downloadBitmapSampled(url: String, reqW: Int, reqH: Int): Bitmap? {
        return withContext(Dispatchers.IO) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", "ProjectorLauncher/0.00.001")
                }
                if (conn.responseCode !in 200..299) return@withContext null
                val bytes = conn.inputStream.use { it.readBytes() }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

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
