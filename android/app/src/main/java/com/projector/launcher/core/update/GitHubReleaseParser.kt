package com.projector.launcher.core.update

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

object GitHubReleaseParser {

    private val sha256Pattern = Regex(
        pattern = "(?:sha[-_]?256\\s*[:=]\\s*)([0-9a-fA-F]{64})",
        option = RegexOption.IGNORE_CASE
    )

    fun parseLatestRelease(jsonText: String): ReleaseInfo? {
        val root = try {
            JSONObject(jsonText)
        } catch (_: Exception) {
            return null
        }
        return parseReleaseObject(root)
    }

    /**
     * Parses a GitHub `/releases` array response, keeping only published non-draft
     * (and by default non-prerelease) releases with downloadable `.apk` assets,
     * ordered newest-first by [SemVer] (falling back to original array order).
     */
    fun parseReleasesList(jsonText: String, includePrereleases: Boolean = false): List<ReleaseInfo> {
        val arr = try {
            JSONArray(jsonText)
        } catch (_: Exception) {
            return emptyList()
        }

        val parsed = mutableListOf<ReleaseInfo>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue
            if (!includePrereleases && obj.optBoolean("prerelease", false)) continue
            parseReleaseObject(obj)?.let { parsed.add(it) }
        }

        return parsed.sortedWith { a, b ->
            val sa = SemVer.parse(a.tagName)
            val sb = SemVer.parse(b.tagName)
            when {
                sa != null && sb != null -> sb.compareTo(sa)
                else -> 0
            }
        }
    }

    private fun parseReleaseObject(root: JSONObject): ReleaseInfo? {
        val tagName = root.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null

        val assets = root.optJSONArray("assets") ?: return null
        var selectedAsset: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")
            if (name.lowercase(Locale.ROOT).endsWith(".apk") && url.isNotBlank()) {
                selectedAsset = asset
                break
            }
        }
        if (selectedAsset == null) return null

        val title = root.optString("name", "").trim().ifEmpty { tagName }
        val notes = root.optString("body", "").trim()
        val parsedVersion = SemVer.parse(tagName)?.toString() ?: tagName.removePrefix("v").removePrefix("V")
        val sha256 = extractSha256(notes)

        return ReleaseInfo(
            version = parsedVersion,
            tagName = tagName,
            title = title,
            notes = notes,
            apkUrl = selectedAsset.optString("browser_download_url", ""),
            apkName = selectedAsset.optString("name", "update.apk"),
            apkSizeBytes = selectedAsset.optLong("size", 0L),
            sha256 = sha256
        )
    }

    internal fun extractSha256(text: String): String? {
        val match = sha256Pattern.find(text) ?: return null
        return match.groupValues[1].lowercase(Locale.ROOT)
    }
}
