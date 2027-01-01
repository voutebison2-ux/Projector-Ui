package com.projector.launcher.core.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserRulesTest {

    @Test
    fun addressFieldOpensSitesAndSearchesTheRest() {
        assertEquals("https://netflix.com", BrowserAddress.resolve(" netflix.com "))
        assertEquals("https://a.co/x?y=1", BrowserAddress.resolve("http://a.co/x?y=1"))
        assertEquals("https://duckduckgo.com/?q=dark+series", BrowserAddress.resolve("dark series"))
        assertEquals("https://duckduckgo.com/?q=javascript%3Aalert%281%29", BrowserAddress.resolve("javascript:alert(1)"))
        assertNull(BrowserAddress.resolve("  "))
    }

    @Test
    fun onlyWebPagesAreFollowed() {
        assertTrue(BrowserAddress.isWebPage("https://x.com"))
        for (bad in listOf("intent://x", "file:///data", "javascript:1", "nflx://x", "about:blank")) {
            assertFalse(bad, BrowserAddress.isWebPage(bad))
        }
    }

    @Test
    fun adHostsMatchWholeDomainsOnly() {
        assertTrue(AdHosts.blocks("stats.g.doubleclick.net"))
        assertFalse(AdHosts.blocks("notdoubleclick.net"))
        assertFalse(AdHosts.blocks("www.netflix.com"))
        assertFalse(AdHosts.blocks(null))
    }
}
