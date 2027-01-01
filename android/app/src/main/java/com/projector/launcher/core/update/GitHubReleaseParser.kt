package com.projector.launcher.core.update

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
