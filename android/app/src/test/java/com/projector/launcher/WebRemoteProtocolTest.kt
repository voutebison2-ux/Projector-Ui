package com.projector.launcher

import com.projector.launcher.core.media.SeriesArtworkParser
import com.projector.launcher.core.remote.WebRemoteProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRemoteProtocolTest {

    @Test
    fun generatesFourDigitNumericToken() {
        repeat(20) {
            val t = WebRemoteProtocol.generateToken()
            assertEquals(4, t.length)
            assertTrue(t.all { it.isDigit() })
            assertTrue(t.toInt() in 1000..9999)
        }
    }

    @Test
    fun validatesTokenStrictly() {
        assertTrue(WebRemoteProtocol.validateToken("4821", "4821"))
        assertFalse(WebRemoteProtocol.validateToken("4821", "4822"))
        assertFalse(WebRemoteProtocol.validateToken("4821", "482"))
        assertFalse(WebRemoteProtocol.validateToken("4821", null))
        assertFalse(WebRemoteProtocol.validateToken("", ""))
    }

    @Test
    fun parsesQueryParamsWithDecodingAndMissingValues() {
        val params = WebRemoteProtocol.parseQueryParams("/api/cmd?k=1234&a=search&v=Breaking%20Bad&flag")
        assertEquals("1234", params["k"])
        assertEquals("search", params["a"])
        assertEquals("Breaking Bad", params["v"])
        assertEquals("", params["flag"])
        assertTrue(WebRemoteProtocol.parseQueryParams("/").isEmpty())
    }

    @Test
    fun checksAllowedActionsWhitelist() {
        assertTrue(WebRemoteProtocol.isAllowedAction("up"))
        assertTrue(WebRemoteProtocol.isAllowedAction("vol_up"))
        assertTrue(WebRemoteProtocol.isAllowedAction("dim_cycle"))
        assertTrue(WebRemoteProtocol.isAllowedAction("launch"))
        assertFalse(WebRemoteProtocol.isAllowedAction("rm_rf"))
        assertFalse(WebRemoteProtocol.isAllowedAction(""))
    }

    @Test
    fun autoStopsOnlyWhenRunningWithoutConnectedPhone() {
        assertTrue(WebRemoteProtocol.shouldAutoStopOnUiClose(isRunning = true, hasConnectedPhone = false))
        assertFalse(WebRemoteProtocol.shouldAutoStopOnUiClose(isRunning = true, hasConnectedPhone = true))
        assertFalse(WebRemoteProtocol.shouldAutoStopOnUiClose(isRunning = false, hasConnectedPhone = false))
        assertFalse(WebRemoteProtocol.shouldAutoStopOnUiClose(isRunning = false, hasConnectedPhone = true))
    }

    @Test
    fun parsesTvMazeSearchResultsWithLimit() {
        val json = """
            [
              {"score":0.9,"show":{"name":"Arcane","premiered":"2021-11-06","genres":["Action","Sci-Fi"],"rating":{"average":9.0},"image":{"medium":"https://img/a.jpg"}}},
              {"score":0.7,"show":{"name":"Breaking Bad","premiered":"2008-01-20","genres":["Drama","Crime"],"rating":{"average":9.5}}},
              {"score":0.5,"show":{"name":"Dark","premiered":"2017-12-01","genres":["Mystery"]}}
            ]
        """.trimIndent()
        val results = SeriesArtworkParser.parseSearchResults(json, limit = 2)
        assertEquals(2, results.size)
        assertEquals("Arcane", results[0].showName)
        assertEquals("2021", results[0].year)
        assertEquals("9.0", results[0].rating)
        assertEquals("https://img/a.jpg", results[0].posterUrl)
        assertEquals("Breaking Bad", results[1].showName)
        assertTrue(SeriesArtworkParser.parseSearchResults("bad-json").isEmpty())
    }

    @Test
    fun deduplicatesRepeatedSeriesNamesInSearchResults() {
        val json = """
            [
              {"score":0.9,"show":{"name":"Arcane","premiered":"2021-11-06","genres":["Action"]}},
              {"score":0.8,"show":{"name":"arcane","premiered":"2021-11-06","genres":["Action"]}},
              {"score":0.7,"show":{"name":"  Arcane  ","premiered":"2022-01-01","genres":["Drama"]}},
              {"score":0.6,"show":{"name":"Dark","premiered":"2017-12-01","genres":["Mystery"]}}
            ]
        """.trimIndent()
        val results = SeriesArtworkParser.parseSearchResults(json, limit = 8)
        assertEquals(2, results.size)
        assertEquals(listOf("Arcane", "Dark"), results.map { it.showName })
    }

    @Test
    fun sanitizesUploadedApkFilenamesSafely() {
        assertEquals("MyApp.apk", WebRemoteProtocol.sanitizeApkFilename("MyApp.apk"))
        assertEquals("MyApp.apk", WebRemoteProtocol.sanitizeApkFilename("MyApp"))
        assertEquals("evil.apk", WebRemoteProtocol.sanitizeApkFilename("../../evil.apk"))
        assertEquals("app.apk", WebRemoteProtocol.sanitizeApkFilename("C:\\temp\\app.apk"))
        assertEquals("my_app_v2.apk", WebRemoteProtocol.sanitizeApkFilename("my app (v2).apk".replace("(", "").replace(")", "")))
        assertEquals("cool_app_.apk", WebRemoteProtocol.sanitizeApkFilename("cool app!.apk"))
        assertEquals("uploaded.apk", WebRemoteProtocol.sanitizeApkFilename(""))
        assertEquals("uploaded.apk", WebRemoteProtocol.sanitizeApkFilename(null))
        assertEquals("uploaded.apk", WebRemoteProtocol.sanitizeApkFilename("...apk"))
    }
}
