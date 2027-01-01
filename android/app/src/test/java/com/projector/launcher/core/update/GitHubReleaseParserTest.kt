package com.projector.launcher.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleaseParserTest {

    @Test
    fun parsesLatestReleaseWithApkAndSha256() {
        val sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val json = """
            {
              "tag_name": "v0.2.0",
              "name": "Projector Launcher 0.2.0",
              "body": "Performance improvements\nsha256: $sha",
              "assets": [
                {
                  "name": "notes.txt",
                  "browser_download_url": "https://example.com/notes.txt",
                  "size": 100
                },
                {
                  "name": "projector-launcher-0.2.0.apk",
                  "browser_download_url": "https://example.com/projector-launcher-0.2.0.apk",
                  "size": 4123456
                }
              ]
            }
        """.trimIndent()

        val release = GitHubReleaseParser.parseLatestRelease(json)
        assertNotNull(release)
        assertEquals("0.2.0", release!!.version)
        assertEquals("v0.2.0", release.tagName)
        assertEquals("projector-launcher-0.2.0.apk", release.apkName)
        assertEquals(4123456L, release.apkSizeBytes)
        assertEquals(sha, release.sha256)
    }

    @Test
    fun returnsNullWhenReleaseHasNoApkAsset() {
        val json = """
            {
              "tag_name": "v0.2.0",
              "name": "Source only",
              "assets": [
                {
                  "name": "checksums.txt",
                  "browser_download_url": "https://example.com/checksums.txt",
                  "size": 64
                }
              ]
            }
        """.trimIndent()

        assertNull(GitHubReleaseParser.parseLatestRelease(json))
    }

    @Test
    fun parsesReleasesListOrderedNewestFirst() {
        val json = """
            [
              {
                "tag_name": "v0.01.000",
                "name": "Initial",
                "assets": [{ "name": "a.apk", "browser_download_url": "https://e/a.apk", "size": 10 }]
              },
              {
                "tag_name": "v0.01.002",
                "name": "Latest",
                "assets": [{ "name": "c.apk", "browser_download_url": "https://e/c.apk", "size": 30 }]
              },
              {
                "tag_name": "v0.01.001",
                "name": "Middle",
                "assets": [{ "name": "b.apk", "browser_download_url": "https://e/b.apk", "size": 20 }]
              }
            ]
        """.trimIndent()

        val list = GitHubReleaseParser.parseReleasesList(json)
        assertEquals(listOf("v0.01.002", "v0.01.001", "v0.01.000"), list.map { it.tagName })
    }
}
