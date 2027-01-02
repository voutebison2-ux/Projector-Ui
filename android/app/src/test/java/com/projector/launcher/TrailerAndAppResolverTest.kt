package com.projector.launcher

import com.projector.launcher.core.recs.StreamingService
import com.projector.launcher.ui.StreamingAppMatcher
import com.projector.launcher.ui.TrailerMetaParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailerAndAppResolverTest {

    @Test
    fun parsesTrailerAndBackgroundFromCinemetaMeta() {
        val json = """
            {
              "meta": {
                "background": "https://images.metahub.space/background/medium/tt0903747/img",
                "trailers": [
                  {"source": "HhesaQXLuRY", "type": "Teaser"},
                  {"source": "VFkjBy2b50Q", "type": "Trailer"}
                ],
                "trailerStreams": [
                  {"title": "Breaking Bad", "ytId": "FallbackId1"}
                ]
              }
            }
        """.trimIndent()
        val parsed = TrailerMetaParser.parse(json)
        assertEquals("VFkjBy2b50Q", parsed.youtubeId)
        assertEquals("https://images.metahub.space/background/medium/tt0903747/img", parsed.backgroundUrl)
    }

    @Test
    fun fallsBackToTrailerStreamsAndRejectsInvalidIds() {
        val fallbackJson = """
            {
              "meta": {
                "trailers": [{"source": "bad/id!", "type": "Trailer"}],
                "trailerStreams": [{"title": "Show", "ytId": "abcDEF12345"}]
              }
            }
        """.trimIndent()
        val parsed = TrailerMetaParser.parse(fallbackJson)
        assertEquals("abcDEF12345", parsed.youtubeId)
        assertNull(parsed.backgroundUrl)
        assertNull(TrailerMetaParser.parse("invalid-json").youtubeId)
    }

    @Test
    fun buildsSafeInlineNoCookieEmbedHtml() {
        val html = TrailerMetaParser.buildEmbedHtml("VFkjBy2b50Q")
        assertTrue(html.contains("https://www.youtube-nocookie.com/embed/VFkjBy2b50Q"))
        assertTrue(html.contains("autoplay=1"))
        assertTrue(html.contains("playsinline=1"))
    }

    @Test
    fun matchesRealWorldPrimeAndStreamingPackageVariants() {
        assertEquals(StreamingService.PRIME, StreamingAppMatcher.matchService("com.amazon.amazonvideo.livingroom"))
        assertEquals(StreamingService.PRIME, StreamingAppMatcher.matchService("com.amazon.avod.thirdpartyclient"))
        assertEquals(StreamingService.PRIME, StreamingAppMatcher.matchService("com.amazon.firebat"))
        assertEquals(StreamingService.PRIME, StreamingAppMatcher.matchService("com.amazon.primevideo"))
        assertEquals(StreamingService.PRIME, StreamingAppMatcher.matchService("com.example.tvapp", "Prime Video"))
        assertEquals(StreamingService.NETFLIX, StreamingAppMatcher.matchService("com.netflix.ninja"))
        assertEquals(StreamingService.DISNEY, StreamingAppMatcher.matchService("com.disney.disneyplus"))
        assertEquals(StreamingService.CRUNCHYROLL, StreamingAppMatcher.matchService("com.crunchyroll.crunchyroid"))
        assertNull(StreamingAppMatcher.matchService("com.spotify.tv.android", "Spotify"))
    }
}
