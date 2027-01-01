package com.projector.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Test

class AppClassifierTest {

    @Test
    fun classifiesStreamingApps() {
        assertEquals(AppCategory.STREAMING, AppClassifier.classify("com.netflix.ninja", "Netflix"))
        assertEquals(AppCategory.STREAMING, AppClassifier.classify("com.google.android.youtube.tv", "YouTube"))
        assertEquals(AppCategory.STREAMING, AppClassifier.classify("com.plexapp.android", "Plex"))
        assertEquals(AppCategory.STREAMING, AppClassifier.classify("com.amazon.avod.thirdpartyclient", "Prime Video"))
    }

    @Test
    fun classifiesMirroringApps() {
        assertEquals(AppCategory.MIRRORING, AppClassifier.classify("com.ionitech.airscreen", "AirScreen"))
        assertEquals(AppCategory.MIRRORING, AppClassifier.classify("com.ecloud.eshare.server", "EShare"))
        assertEquals(AppCategory.MIRRORING, AppClassifier.classify("com.softwinner.miracastReceiver", "Miracast"))
        assertEquals(AppCategory.MIRRORING, AppClassifier.classify("com.waxrain.airplayer2", "AirPin"))
    }

    @Test
    fun classifiesHdmiApps() {
        assertEquals(AppCategory.HDMI, AppClassifier.classify("com.softwinner.hdmiin", "HDMI"))
        assertEquals(AppCategory.HDMI, AppClassifier.classify("com.android.tv.input", "TV Input"))
        assertEquals(AppCategory.HDMI, AppClassifier.classify("com.projector.source", "Source"))
    }

    @Test
    fun classifiesGenericAppsAsOther() {
        assertEquals(AppCategory.OTHER, AppClassifier.classify("com.example.calculator", "Calculator"))
    }

    @Test
    fun sortsPinnedThenRecentThenCategoryThenAlphabetical() {
        val apps = listOf(
            AppEntry("com.example.zeta", "Zeta", AppCategory.OTHER, isTvApp = true, lastLaunchedAt = 0L),
            AppEntry("com.netflix.ninja", "Netflix", AppCategory.STREAMING, isTvApp = true, lastLaunchedAt = 0L),
            AppEntry("com.example.recent1", "Recent Old", AppCategory.OTHER, isTvApp = true, lastLaunchedAt = 100L),
            AppEntry("com.example.recent2", "Recent New", AppCategory.OTHER, isTvApp = true, lastLaunchedAt = 200L),
            AppEntry("com.example.pinned", "Pinned App", AppCategory.OTHER, isTvApp = true, lastLaunchedAt = 0L, isPinned = true),
            AppEntry("com.disney.disneyplus", "Disney+", AppCategory.STREAMING, isTvApp = true, lastLaunchedAt = 0L),
            AppEntry("com.ionitech.airscreen", "AirScreen", AppCategory.MIRRORING, isTvApp = true, lastLaunchedAt = 0L)
        )

        val sorted = AppClassifier.sortApps(apps).map { it.packageName }

        assertEquals(
            listOf(
                "com.example.pinned",
                "com.example.recent2",
                "com.example.recent1",
                "com.disney.disneyplus",
                "com.netflix.ninja",
                "com.ionitech.airscreen",
                "com.example.zeta"
            ),
            sorted
        )
    }
}
