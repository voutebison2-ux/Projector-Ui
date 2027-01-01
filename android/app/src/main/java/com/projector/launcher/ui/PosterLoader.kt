package com.projector.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Small poster cache sized for projectors with 1 GB of memory. */
internal object PosterLoader {
    private const val MAX_WIDTH = 360
    private val cache = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val downloads = Semaphore(4)

    fun cached(url: String?): Bitmap? = url?.let(cache::get)

    suspend fun load(url: String?): Bitmap? {
        if (url == null) return null
        cached(url)?.let { return it }
        return withContext(Dispatchers.IO) { downloads.withPermit { download(url) } }?.also { cache.put(url, it) }
    }

    fun clear() = cache.evictAll()

    private fun download(url: String): Bitmap? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7_000
                readTimeout = 10_000
            }
            if (connection.responseCode != 200) return null
            val bytes = connection.inputStream.use { it.readBytes() }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            var sample = 1
            while (options.outWidth / (sample * 2) >= MAX_WIDTH) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        } catch (_: IOException) {
            null
        } finally {
            connection?.disconnect()
        }
    }
}
