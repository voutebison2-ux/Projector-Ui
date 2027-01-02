package com.projector.launcher.core.weather

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class WeatherSnapshot(
    val tempC: Int,
    val icon: String,
    val condition: String,
    val city: String,
    val fetchedAtMs: Long
) {
    fun pillText(): String = if (city.isNotBlank()) "$icon ${tempC}°C · $city" else "$icon ${tempC}°C"
    fun minimalText(): String = "${tempC}°C"
}

/**
 * Pure JVM parser for Open-Meteo `current_weather` JSON responses.
 */
object WeatherParser {

    fun parseOpenMeteo(
        jsonText: String,
        city: String,
        nowMs: Long = System.currentTimeMillis()
    ): WeatherSnapshot? {
        val root = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }
        val current = root.optJSONObject("current_weather") ?: return null
        if (!current.has("temperature") || current.isNull("temperature")) return null
        val temp = current.optDouble("temperature", Double.NaN)
        if (temp.isNaN()) return null
        val code = current.optInt("weathercode", -1)
        val (icon, condition) = mapWmoCode(code)
        return WeatherSnapshot(
            tempC = temp.roundToInt(),
            icon = icon,
            condition = condition,
            city = city.trim(),
            fetchedAtMs = nowMs
        )
    }

    fun mapWmoCode(code: Int): Pair<String, String> = when (code) {
        0 -> "☀" to "Clear"
        1, 2, 3 -> "⛅" to "Partly Cloudy"
        45, 48 -> "🌫" to "Fog"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67 -> "🌧" to "Rain"
        71, 73, 75, 77, 85, 86 -> "❄" to "Snow"
        80, 81, 82 -> "🌦" to "Showers"
        95, 96, 99 -> "⛈" to "Storm"
        else -> "☁" to "Cloudy"
    }
}

/**
 * Optional keyless live weather fetcher using Open-Meteo + IP geolocation fallback.
 * Performs ZERO network calls when `enabled == false` and caches results for 30 minutes.
 */
class WeatherService(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getCached(): WeatherSnapshot? {
        val fetched = prefs.getLong(KEY_FETCHED_MS, 0L)
        if (fetched <= 0L) return null
        val temp = prefs.getInt(KEY_TEMP_C, Int.MIN_VALUE)
        if (temp == Int.MIN_VALUE) return null
        return WeatherSnapshot(
            tempC = temp,
            icon = prefs.getString(KEY_ICON, "☁") ?: "☁",
            condition = prefs.getString(KEY_CONDITION, "Cloudy") ?: "Cloudy",
            city = prefs.getString(KEY_CITY, "") ?: "",
            fetchedAtMs = fetched
        )
    }

    suspend fun fetchIfEnabled(enabled: Boolean, force: Boolean = false): WeatherSnapshot? {
        if (!enabled) return null
        val now = System.currentTimeMillis()
        val cached = getCached()
        if (!force && cached != null && (now - cached.fetchedAtMs) < CACHE_TTL_MS) {
            return cached
        }

        return withContext(Dispatchers.IO) {
            val (city, lat, lon) = resolveGeo()
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current_weather=true"
            val json = httpGet(url) ?: return@withContext cached
            val parsed = WeatherParser.parseOpenMeteo(json, city, now) ?: return@withContext cached
            saveCache(parsed)
            parsed
        }
    }

    private fun resolveGeo(): Triple<String, Double, Double> {
        val raw = httpGet("https://get.geojs.io/v1/ip/geo.json")
        if (raw != null) {
            try {
                val obj = JSONObject(raw)
                val city = obj.optString("city", "").trim()
                val lat = obj.optString("latitude", "").toDoubleOrNull()
                val lon = obj.optString("longitude", "").toDoubleOrNull()
                if (lat != null && lon != null) {
                    return Triple(city.ifBlank { "Local" }, lat, lon)
                }
            } catch (_: Exception) {
                // Fall back to default coordinates
            }
        }
        return Triple("Paris", 48.8566, 2.3522)
    }

    private fun httpGet(endpoint: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5_000
                readTimeout = 6_000
                setRequestProperty("User-Agent", "ProjectorLauncher/2.00.000")
            }
            if (conn.responseCode !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun saveCache(s: WeatherSnapshot) {
        prefs.edit()
            .putInt(KEY_TEMP_C, s.tempC)
            .putString(KEY_ICON, s.icon)
            .putString(KEY_CONDITION, s.condition)
            .putString(KEY_CITY, s.city)
            .putLong(KEY_FETCHED_MS, s.fetchedAtMs)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "projector_weather_cache"
        private const val KEY_TEMP_C = "temp_c"
        private const val KEY_ICON = "icon"
        private const val KEY_CONDITION = "condition"
        private const val KEY_CITY = "city"
        private const val KEY_FETCHED_MS = "fetched_ms"
        private const val CACHE_TTL_MS = 30L * 60L * 1_000L
    }
}
