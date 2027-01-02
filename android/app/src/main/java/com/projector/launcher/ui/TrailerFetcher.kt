package com.projector.launcher.ui

import android.util.LruCache
import com.projector.launcher.core.recs.Title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class TrailerMeta(
    val youtubeId: String?,
    val backgroundUrl: String?
)

/**
 * Pure JVM parser & HTML embed builder for inline Cinemeta trailers.
 * Plays strictly inside an in-app WebView via youtube-nocookie.com (never opens YouTube app).
 */
object TrailerMetaParser {

    private val ytIdRegex = Regex("^[A-Za-z0-9_-]{6,20}$")

    fun parse(jsonText: String): TrailerMeta {
        return try {
            val meta = JSONObject(jsonText).optJSONObject("meta") ?: return TrailerMeta(null, null)
            val bg = meta.optString("background", "")
                .trim()
                .takeIf { it.startsWith("https://") }

            var ytId: String? = null
            val trailers = meta.optJSONArray("trailers")
            if (trailers != null) {
                var fallback: String? = null
                for (i in 0 until trailers.length()) {
                    val obj = trailers.optJSONObject(i) ?: continue
                    val src = obj.optString("source", "").trim()
                    if (!ytIdRegex.matches(src)) continue
                    if (obj.optString("type").equals("Trailer", ignoreCase = true)) {
                        ytId = src
                        break
                    }
                    if (fallback == null) fallback = src
                }
                if (ytId == null) ytId = fallback
            }

            if (ytId == null) {
                val streams = meta.optJSONArray("trailerStreams")
                if (streams != null) {
                    for (i in 0 until streams.length()) {
                        val obj = streams.optJSONObject(i) ?: continue
                        val candidate = obj.optString("ytId", "").trim()
                        if (ytIdRegex.matches(candidate)) {
                            ytId = candidate
                            break
                        }
                    }
                }
            }

            TrailerMeta(youtubeId = ytId, backgroundUrl = bg)
        } catch (_: JSONException) {
            TrailerMeta(null, null)
        }
    }

    fun buildEmbedHtml(youtubeId: String): String {
        val safeId = youtubeId.trim().takeIf { ytIdRegex.matches(it) } ?: ""
        return """
            <!doctype html>
            <html>
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
              <style>
                html,body{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden}
                iframe{position:fixed;inset:0;width:100%;height:100%;border:0;background:#000}
              </style>
            </head>
            <body>
              <iframe
                src="https://www.youtube-nocookie.com/embed/$safeId?autoplay=1&rel=0&modestbranding=1&playsinline=1&controls=1&fs=0"
                allow="autoplay; encrypted-media; picture-in-picture"
                referrerpolicy="strict-origin-when-cross-origin">
              </iframe>
            </body>
            </html>
        """.trimIndent()
    }
}

object TrailerFetcher {

    private val cache = LruCache<String, TrailerMeta>(48)

    suspend fun fetch(title: Title): TrailerMeta {
        cache.get(title.id)?.let { return it }
        return withContext(Dispatchers.IO) {
            val type = if (title.isSeries) "series" else "movie"
            val url = "https://v3-cinemeta.strem.io/meta/$type/${title.id}.json"
            var connection: HttpURLConnection? = null
            val parsed = try {
                connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 5_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "ProjectorLauncher")
                }
                if (connection.responseCode != 200) {
                    TrailerMeta(null, null)
                } else {
                    TrailerMetaParser.parse(connection.inputStream.bufferedReader().use { it.readText() })
                }
            } catch (_: IOException) {
                TrailerMeta(null, null)
            } finally {
                connection?.disconnect()
            }
            cache.put(title.id, parsed)
            parsed
        }
    }
}
