package com.projector.launcher.core.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale
import kotlin.math.abs

/**
 * Pure JVM URL & package-ID helpers for user-saved Website Apps (`pic.webapp.<id>`).
 * Uses pure ARGB hex constants so JVM unit tests run without Android Color stubs.
 */
object WebAppUrl {

    const val PACKAGE_PREFIX = "pic.webapp."

    private val palette = intArrayOf(
        0xFF1D4ED8.toInt(), // Cobalt
        0xFF0F766E.toInt(), // Deep Teal
        0xFF9333EA.toInt(), // Royal Violet
        0xFFBE123C.toInt(), // Crimson Rose
        0xFFB45309.toInt(), // Warm Amber
        0xFF1E3A8A.toInt(), // Midnight Indigo
        0xFF15803D.toInt(), // Forest Emerald
        0xFF334155.toInt()  // Slate Blue
    )

    fun isWebApp(packageName: String): Boolean = packageName.startsWith(PACKAGE_PREFIX)

    fun makePackageId(id: String): String = PACKAGE_PREFIX + id

    fun extractId(packageName: String): String? =
        if (isWebApp(packageName)) packageName.removePrefix(PACKAGE_PREFIX).takeIf { it.isNotEmpty() } else null

    fun normalizeUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { it.isWhitespace() } && !trimmed.contains('.')) return null
        if (trimmed.any { it.isWhitespace() }) return null

        val candidate = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }

        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return null
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val validHost = host.contains('.') || host == "localhost"
        if (!validHost) return null
        return candidate
    }

    fun defaultNameFromUrl(url: String): String {
        val host = extractHost(url) ?: return "Website"
        val stripped = host.removePrefix("www.")
        val primary = stripped.substringBefore('.').ifBlank { stripped }
        return primary.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
        }
    }

    fun pickBrandColor(url: String): Int {
        val key = (extractHost(url) ?: url).lowercase(Locale.ROOT).removePrefix("www.")
        val idx = abs(key.hashCode()) % palette.size
        return palette[idx]
    }

    private fun extractHost(url: String): String? = try {
        val normalized = if (url.startsWith("http://", ignoreCase = true) ||
            url.startsWith("https://", ignoreCase = true)
        ) {
            url
        } else {
            "https://$url"
        }
        URI(normalized).host?.lowercase(Locale.ROOT)
    } catch (_: Exception) {
        null
    }
}

data class WebAppEntry(
    val id: String,
    val name: String,
    val url: String,
    val color: Int
)

/**
 * Lightweight SharedPreferences JSON store for websites added as first-class PIC Apps.
 */
class WebAppStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun list(): List<WebAppEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<WebAppEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                val url = obj.optString("url").trim()
                val color = obj.optInt("color", WebAppUrl.pickBrandColor(url))
                if (id.isNotEmpty() && url.isNotEmpty()) {
                    out.add(WebAppEntry(id = id, name = name.ifEmpty { WebAppUrl.defaultNameFromUrl(url) }, url = url, color = color))
                }
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun findByPackage(packageName: String): WebAppEntry? {
        val id = WebAppUrl.extractId(packageName) ?: return null
        return list().firstOrNull { it.id == id }
    }

    fun add(name: String, rawUrl: String): WebAppEntry? {
        val normalized = WebAppUrl.normalizeUrl(rawUrl) ?: return null
        val displayName = name.trim().ifEmpty { WebAppUrl.defaultNameFromUrl(normalized) }.take(32)
        val current = list().toMutableList()
        val existingIdx = current.indexOfFirst { it.url.equals(normalized, ignoreCase = true) }
        val entry = if (existingIdx >= 0) {
            val prev = current[existingIdx]
            prev.copy(name = displayName, url = normalized).also { current[existingIdx] = it }
        } else {
            val baseId = displayName.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_")
                .trim('_')
                .ifEmpty { "site" }
                .take(16)
            val existingIds = current.map { it.id }.toSet()
            var candidateId = baseId
            var suffix = 2
            while (candidateId in existingIds) {
                candidateId = "${baseId}_$suffix"
                suffix++
            }
            WebAppEntry(
                id = candidateId,
                name = displayName,
                url = normalized,
                color = WebAppUrl.pickBrandColor(normalized)
            ).also { current.add(it) }
        }
        save(current)
        return entry
    }

    fun removeByPackage(packageName: String): Boolean {
        val id = WebAppUrl.extractId(packageName) ?: return false
        val current = list().toMutableList()
        val removed = current.removeAll { it.id == id }
        if (removed) save(current)
        return removed
    }

    private fun save(entries: List<WebAppEntry>) {
        val arr = JSONArray()
        for (entry in entries) {
            arr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("name", entry.name)
                    .put("url", entry.url)
                    .put("color", entry.color)
            )
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "projector_web_apps"
        private const val KEY_ENTRIES = "entries"
    }
}
