package com.projector.launcher

import com.projector.launcher.core.lock.LockScreenDefaults
import com.projector.launcher.core.lock.UnlockMode
import com.projector.launcher.core.update.GitHubReleaseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseConfigTest {

    @Test
    fun releaseBuildHasNoDefaultPasswordAndDebugSeedsCredentials() {
        assertFalse(LockScreenDefaults.shouldSeedDevCredentials(isDebug = false))
        assertTrue(LockScreenDefaults.shouldSeedDevCredentials(isDebug = true))

        assertEquals(UnlockMode.NONE, LockScreenDefaults.defaultUnlockMode(isDebug = false, hasCredential = false))
        assertEquals(UnlockMode.PIN, LockScreenDefaults.defaultUnlockMode(isDebug = false, hasCredential = true))
        assertEquals(UnlockMode.PIN, LockScreenDefaults.defaultUnlockMode(isDebug = true, hasCredential = false))
    }

    @Test
    fun releaseParserIgnoresDraftsAndPrereleasesByDefault() {
        val sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val json = """
            [
              {
                "tag_name": "v2.02.000-beta.1",
                "name": "Beta",
                "draft": false,
                "prerelease": true,
                "body": "Beta notes",
                "assets": [{"name": "PIC-v2.02.000-beta.1.apk", "browser_download_url": "https://example.com/beta.apk", "size": 100}]
              },
              {
                "tag_name": "v2.03.000",
                "name": "Draft",
                "draft": true,
                "prerelease": false,
                "body": "Draft notes",
                "assets": [{"name": "PIC-v2.03.000.apk", "browser_download_url": "https://example.com/draft.apk", "size": 100}]
              },
              {
                "tag_name": "v2.01.000",
                "name": "PIC v2.01.000",
                "draft": false,
                "prerelease": false,
                "body": "Release PIC v2.01.000\n\nSHA-256: $sha",
                "assets": [{"name": "PIC-v2.01.000.apk", "browser_download_url": "https://example.com/PIC-v2.01.000.apk", "size": 1024}]
              }
            ]
        """.trimIndent()

        val official = GitHubReleaseParser.parseReleasesList(json, includePrereleases = false)
        assertEquals(1, official.size)
        assertEquals("v2.01.000", official[0].tagName)
        assertEquals(sha, official[0].sha256)

        val withPre = GitHubReleaseParser.parseReleasesList(json, includePrereleases = true)
        assertEquals(2, withPre.size)
        assertEquals("v2.02.000-beta.1", withPre[0].tagName)
    }
}
