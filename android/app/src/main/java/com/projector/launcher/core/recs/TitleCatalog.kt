package com.projector.launcher.core.recs

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** A streaming service whose line-up is known, and the apps that play it. */
enum class StreamingService(val code: String, val label: String, private vararg val packages: String) {
    NETFLIX("nfx", "Netflix", "com.netflix."),
    PRIME("amp", "Prime Video", "com.amazon.amazonvideo", "com.amazon.avod"),
    DISNEY("dnp", "Disney+", "com.disney.disneyplus"),
    MAX("hbm", "HBO Max", "com.wbd.stream", "com.hbo."),
    APPLE("atp", "Apple TV+", "com.apple.atve"),
    CRUNCHYROLL("cru", "Crunchyroll", "com.crunchyroll."),
    PARAMOUNT("pmp", "Paramount+", "com.cbs.", "com.paramountplus"),
    PEACOCK("pcp", "Peacock", "com.peacocktv."),
    HULU("hlu", "Hulu", "com.hulu."),
    CANAL("cpd", "Canal+", "com.canal."),
    SKYSHOWTIME("sst", "SkyShowtime", "com.skyshowtime."),
    DISCOVERY("dpe", "discovery+", "com.discovery.discoveryplus"),
    BRITBOX("bbo", "BritBox", "com.britbox."),
    HAYU("hay", "hayu", "com.upst.hayu");

    fun matches(packageName: String) = packages.any { packageName.startsWith(it, ignoreCase = true) }

    companion object {
        fun forPackage(packageName: String) = entries.firstOrNull { it.matches(packageName) }
        fun forCode(code: String) = entries.firstOrNull { it.code == code }
    }
}

object TitleJson {

    /** Reads one entry of a Stremio-style `metas` list. */
    fun parseMeta(o: JSONObject, service: String? = null): Title? {
        val id = o.optString("imdb_id").ifBlank { o.optString("id") }
        val name = o.optString("name").trim()
        if (!id.matches(Regex("tt\\d+")) || name.isEmpty()) return null
        return Title(
            id = id,
            isSeries = o.optString("type") == "series",
            name = name,
            year = Regex("\\d{4}").find(o.optString("releaseInfo").ifBlank { o.optString("year") })?.value?.toInt(),
            genres = strings(o, "genres").ifEmpty { strings(o, "genre") },
            cast = strings(o, "cast").take(4),
            directors = strings(o, "director").take(2),
            country = text(o, "country")?.substringBefore(',')?.trim(),
            rating = text(o, "imdbRating")?.toFloatOrNull()?.takeIf { it > 0f },
            popularity = (o.optJSONObject("popularities")?.optDouble("moviedb", 0.0) ?: 0.0).toFloat().coerceAtLeast(0f),
            poster = text(o, "poster")?.takeIf { it.startsWith("https://") },
            description = text(o, "description").orEmpty(),
            services = setOfNotNull(service)
        )
    }

    fun parseMetas(json: String, service: String? = null): List<Title> = try {
        val metas = JSONObject(json).optJSONArray("metas") ?: JSONArray()
        (0 until metas.length()).mapNotNull { i -> metas.optJSONObject(i)?.let { parseMeta(it, service) } }
    } catch (_: JSONException) {
        emptyList()
    }

    fun toJson(t: Title): JSONObject = JSONObject()
        .put("id", t.id)
        .put("type", if (t.isSeries) "series" else "movie")
        .put("name", t.name)
        .put("year", t.year?.toString().orEmpty())
        .put("genres", JSONArray(t.genres))
        .put("cast", JSONArray(t.cast))
        .put("director", JSONArray(t.directors))
        .put("country", t.country.orEmpty())
        .put("imdbRating", t.rating?.toString().orEmpty())
        .put("popularities", JSONObject().put("moviedb", t.popularity.toDouble()))
        .put("poster", t.poster.orEmpty())
        .put("description", t.description)
        .put("services", JSONArray(t.services.toList()))

    fun fromJson(o: JSONObject): Title? = parseMeta(o)?.copy(services = strings(o, "services").toSet())

    private fun text(o: JSONObject, key: String) =
        if (o.isNull(key)) null else o.optString(key).trim().takeIf { it.isNotEmpty() }

    private fun strings(o: JSONObject, key: String): List<String> {
        val a = o.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() && it != "null" }
    }
}

object TitleMatcher {
    private val marks = Regex("\\p{M}+")
    private val other = Regex("[^\\p{L}\\p{N}]+")
    private val episodeInfo = Regex("(?i)\\b(s\\d{1,2}\\s*[:.]?\\s*e\\d{1,3}|season|saison|episode|épisode|ep\\.?)\\b.*")

    fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "").lowercase().replace(other, " ").trim()

    /** Names a player's text may stand for, most specific first. */
    fun candidates(vararg texts: String?): List<String> = texts.filterNotNull().flatMap { raw ->
        val noEpisode = raw.replace(episodeInfo, "").trim(' ', '-', ':', '·', '|', ',', '(')
        listOf(raw.trim(), noEpisode, noEpisode.split(" - ", ": ", " | ", " · ").first().trim())
    }.filter { it.length >= 2 }.distinct()

    /** Only an exact name counts; a wrong guess would teach the profile something false. */
    fun pick(name: String, results: List<Title>): Title? {
        val wanted = normalize(name)
        return if (wanted.isEmpty()) null else results.firstOrNull { normalize(it.name) == wanted }
    }
}

/** Free, account-free title data. Blocking: call from a background thread. */
class TitleCatalog(private val cacheDir: File) {

    fun search(query: String): List<Title> {
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        if (q.isEmpty()) return emptyList()
        val movies = fetch("$META/catalog/movie/top/search=$q.json")?.let { TitleJson.parseMetas(it) }.orEmpty()
        val series = fetch("$META/catalog/series/top/search=$q.json")?.let { TitleJson.parseMetas(it) }.orEmpty()
        // Exact names first, then both lists interleaved in their own relevance order.
        val wanted = TitleMatcher.normalize(query)
        return (0 until maxOf(movies.size, series.size))
            .flatMap { listOfNotNull(movies.getOrNull(it), series.getOrNull(it)) }
            .sortedByDescending { TitleMatcher.normalize(it.name) == wanted }
            .take(MAX_RESULTS)
    }

    /** Search results lack genres and people, which the taste profile needs. */
    fun details(title: Title): Title {
        if (title.genres.isNotEmpty()) return title
        val type = if (title.isSeries) "series" else "movie"
        val body = fetch("$META/meta/$type/${title.id}.json") ?: return title
        return try {
            JSONObject(body).optJSONObject("meta")?.let { TitleJson.parseMeta(it) }
                ?.copy(services = title.services) ?: title
        } catch (_: JSONException) {
            title
        }
    }

    /** Popular titles of these services, merged; each list is refreshed once a day. */
    fun popular(services: Collection<StreamingService>): List<Title> {
        val merged = LinkedHashMap<String, Title>()
        for (service in services) for (type in listOf("movie", "series")) {
            for (t in cachedCatalog(service, type)) {
                val known = merged[t.id]
                merged[t.id] = known?.copy(services = known.services + t.services) ?: t
            }
        }
        return merged.values.toList()
    }

    private fun cachedCatalog(service: StreamingService, type: String): List<Title> {
        val file = File(cacheDir, "recs_${service.code}_$type.json")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() in 0..CACHE_MS
        if (!fresh) {
            val titles = fetch("$SERVICES/catalog/$type/${service.code}.json")
                ?.let { TitleJson.parseMetas(it, service.code) }.orEmpty()
            if (titles.isNotEmpty()) {
                try {
                    file.writeText(JSONObject().put("t", JSONArray(titles.map(TitleJson::toJson))).toString())
                } catch (_: IOException) {
                    // Works without a cache, only slower.
                }
                return titles
            }
        }
        // Without a connection an old list is still useful.
        return try {
            val a = JSONObject(file.readText()).getJSONArray("t")
            (0 until a.length()).mapNotNull { TitleJson.fromJson(a.getJSONObject(it)) }
        } catch (_: IOException) {
            emptyList()
        } catch (_: JSONException) {
            emptyList()
        }
    }

    private fun fetch(url: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 7_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "ProjectorLauncher")
            }
            if (connection.responseCode != 200) null
            else connection.inputStream.bufferedReader().use { it.readText() }
        } catch (_: IOException) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        private const val META = "https://v3-cinemeta.strem.io"
        private const val SERVICES = "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club"
        private const val MAX_RESULTS = 24
        private const val CACHE_MS = 24 * 3_600_000L
    }
}
