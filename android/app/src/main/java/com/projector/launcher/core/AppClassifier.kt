package com.projector.launcher.core

import java.util.Locale

/**
 * Pure-Kotlin app classifier and sorter with zero Android dependencies
 * so heuristics remain trivial to unit-test and extend.
 */
object AppClassifier {

    private val mirroringTokens = listOf(
        "airplay",
        "airscreen",
        "airpin",
        "eshare",
        "transcreen",
        "miracast",
        "wfd",
        "castreceiver",
        "happycast",
        "lebo",
        "screenmirror",
        "screen mirror",
        "wireless display"
    )

    private val hdmiTokens = listOf(
        "hdmi",
        "tvinput",
        "tv input",
        "source",
        "atv"
    )

    private val streamingTokens = listOf(
        "netflix",
        "youtube",
        "amazon.avod",
        "primevideo",
        "prime video",
        "disney",
        "plex",
        "spotify",
        "hbo",
        "wbd.stream",
        "twitch",
        "kodi",
        "jellyfin",
        "vlc",
        "crunchyroll",
        "paramount",
        "peacock"
    )

    private val mediaTokens = listOf(
        "gallery",
        "music",
        "video",
        "media",
        "player",
        "photos"
    )

    private val utilityTokens = listOf(
        "settings",
        "file",
        "explorer",
        "browser",
        "chrome",
        "downloader",
        "store",
        "vending",
        "market"
    )

    fun classify(packageName: String, label: String): AppCategory {
        val pkg = packageName.lowercase(Locale.ROOT)
        val name = label.lowercase(Locale.ROOT)

        if (matchesAny(pkg, name, mirroringTokens)) {
            return AppCategory.MIRRORING
        }
        if (matchesAny(pkg, name, hdmiTokens)) {
            return AppCategory.HDMI
        }
        if (matchesAny(pkg, name, streamingTokens) || name == "max") {
            return AppCategory.STREAMING
        }
        if (matchesAny(pkg, name, mediaTokens)) {
            return AppCategory.MEDIA
        }
        if (matchesAny(pkg, name, utilityTokens)) {
            return AppCategory.UTILITY
        }
        return AppCategory.OTHER
    }

    /**
     * Sorts pinned favorites first, then recently launched apps (newest first),
     * then streaming/media/mirroring apps, then alphabetically by label.
     */
    fun sortApps(apps: List<AppEntry>): List<AppEntry> {
        return apps.sortedWith(
            compareByDescending<AppEntry> { it.isPinned }
                .thenByDescending { it.lastLaunchedAt > 0L }
                .thenByDescending { it.lastLaunchedAt }
                .thenBy { categoryRank(it.category) }
                .thenBy { it.label.lowercase(Locale.ROOT) }
                .thenBy { it.packageName.lowercase(Locale.ROOT) }
        )
    }

    private fun categoryRank(category: AppCategory): Int = when (category) {
        AppCategory.STREAMING -> 0
        AppCategory.MIRRORING -> 1
        AppCategory.HDMI -> 2
        AppCategory.MEDIA -> 3
        AppCategory.UTILITY -> 4
        AppCategory.OTHER -> 5
    }

    private fun matchesAny(pkg: String, label: String, tokens: List<String>): Boolean {
        return tokens.any { token -> pkg.contains(token) || label.contains(token) }
    }
}
