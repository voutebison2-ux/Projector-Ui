package com.projector.launcher.core.media

import org.json.JSONArray
import org.json.JSONObject

data class SeriesArtworkInfo(
    val query: String,
    val showName: String,
    val year: String?,
    val genres: String,
    val rating: String?,
    val posterUrl: String?,
    val backdropUrl: String?
)

/**
 * Pure-Kotlin parser for TVMaze `singlesearch/shows?q=<query>&embed=images` responses.
 * Selects the best portrait poster cover and best wide landscape background ("long") cover.
 */
object SeriesArtworkParser {

    fun parseShowArtwork(query: String, jsonText: String): SeriesArtworkInfo? {
        val root = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }

        val name = root.optString("name", "").trim()
        if (name.isEmpty()) return null

        val premiered = root.optString("premiered", "").trim()
        val year = premiered.takeIf { it.length >= 4 }?.substring(0, 4)

        val genresArr = root.optJSONArray("genres")
        val genreList = mutableListOf<String>()
        if (genresArr != null) {
            for (i in 0 until minOf(genresArr.length(), 2)) {
                val g = genresArr.optString(i, "").trim()
                if (g.isNotEmpty()) genreList.add(g)
            }
        }
        val genres = genreList.joinToString(", ")

        val ratingObj = root.optJSONObject("rating")
        val avg = ratingObj?.optDouble("average", Double.NaN) ?: Double.NaN
        val rating = if (!avg.isNaN() && avg > 0.0) String.format(java.util.Locale.ROOT, "%.1f", avg) else null

        var posterUrl: String? = null
        var backdropUrl: String? = null
        var bestBackdropArea = -1L

        val embedded = root.optJSONObject("_embedded")
        val images = embedded?.optJSONArray("images")
        if (images != null) {
            for (i in 0 until images.length()) {
                val img = images.optJSONObject(i) ?: continue
                val type = img.optString("type", "")
                val isMain = img.optBoolean("main", false)
                val resolutions = img.optJSONObject("resolutions") ?: continue
                val original = resolutions.optJSONObject("original") ?: continue
                val url = original.optString("url", "").trim().takeIf { it.startsWith("http") } ?: continue
                val w = original.optInt("width", 0)
                val h = original.optInt("height", 0)

                when (type) {
                    "poster" -> {
                        if (posterUrl == null || isMain) {
                            posterUrl = url
                        }
                    }
                    "background" -> {
                        val isLandscape = w <= 0 || h <= 0 || w > h
                        val area = w.toLong() * h.toLong()
                        if (isLandscape && (backdropUrl == null || area > bestBackdropArea)) {
                            backdropUrl = url
                            bestBackdropArea = area
                        }
                    }
                }
            }
        }

        // Fallback to primary show image if no embedded poster was returned.
        if (posterUrl == null) {
            val primaryImg = root.optJSONObject("image")
            posterUrl = primaryImg?.optString("original", "")?.takeIf { it.startsWith("http") }
                ?: primaryImg?.optString("medium", "")?.takeIf { it.startsWith("http") }
        }

        return SeriesArtworkInfo(
            query = query,
            showName = name,
            year = year,
            genres = genres,
            rating = rating,
            posterUrl = posterUrl,
            backdropUrl = backdropUrl
        )
    }

    /**
     * Parses TVMaze `search/shows?q=<query>` JSON array responses into compact [SeriesArtworkInfo] entries.
     */
    fun parseSearchResults(jsonText: String, limit: Int = 8): List<SeriesArtworkInfo> {
        val arr = try {
            JSONArray(jsonText)
        } catch (_: Exception) {
            return emptyList()
        }
        val results = mutableListOf<SeriesArtworkInfo>()
        val seenNames = HashSet<String>()
        for (i in 0 until arr.length()) {
            if (results.size >= limit) break
            val entry = arr.optJSONObject(i) ?: continue
            val showObj = entry.optJSONObject("show") ?: continue
            val name = showObj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val normKey = name.lowercase(java.util.Locale.ROOT).replace(Regex("\\s+"), " ")
            if (!seenNames.add(normKey)) continue
            parseShowArtwork(name, showObj.toString())?.let { results.add(it) }
        }
        return results
    }
}
