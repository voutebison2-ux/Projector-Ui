package com.projector.launcher

import com.projector.launcher.core.browser.WebAppUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebAppUrlTest {

    @Test
    fun normalizesValidUrlsAndRejectsInvalidOnes() {
        assertEquals("https://youtube.com", WebAppUrl.normalizeUrl("youtube.com"))
        assertEquals("https://www.netflix.com/browse", WebAppUrl.normalizeUrl("  https://www.netflix.com/browse  "))
        assertEquals("http://localhost:8080/app", WebAppUrl.normalizeUrl("http://localhost:8080/app"))
        assertNull(WebAppUrl.normalizeUrl(""))
        assertNull(WebAppUrl.normalizeUrl("   "))
        assertNull(WebAppUrl.normalizeUrl("not a url"))
        assertNull(WebAppUrl.normalizeUrl("hello world.com"))
        assertNull(WebAppUrl.normalizeUrl("ftp://example.com"))
    }

    @Test
    fun extractsCleanDefaultNameFromUrl() {
        assertEquals("Netflix", WebAppUrl.defaultNameFromUrl("https://www.netflix.com/browse"))
        assertEquals("Twitch", WebAppUrl.defaultNameFromUrl("twitch.tv"))
        assertEquals("Archive", WebAppUrl.defaultNameFromUrl("https://archive.org/details/feature_films"))
    }

    @Test
    fun buildsAndParsesWebAppPackageIds() {
        val pkg = WebAppUrl.makePackageId("youtube")
        assertEquals("pic.webapp.youtube", pkg)
        assertTrue(WebAppUrl.isWebApp(pkg))
        assertFalse(WebAppUrl.isWebApp("com.netflix.ninja"))
        assertEquals("youtube", WebAppUrl.extractId(pkg))
        assertNull(WebAppUrl.extractId("com.netflix.ninja"))
        assertNull(WebAppUrl.extractId("pic.webapp."))
    }

    @Test
    fun picksDeterministicOpaqueBrandColor() {
        val c1 = WebAppUrl.pickBrandColor("https://www.youtube.com/watch?v=123")
        val c2 = WebAppUrl.pickBrandColor("youtube.com")
        assertEquals(c1, c2)
        assertNotEquals(0, c1)
        assertEquals(0xFF, (c1 ushr 24) and 0xFF)
    }
}
