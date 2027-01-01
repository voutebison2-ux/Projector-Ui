package com.projector.launcher.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesArtworkParserTest {

    @Test
    fun parsesPosterAndLandscapeBackdropFromTvMaze() {
        val json = """
            {
              "name": "Breaking Bad",
              "premiered": "2008-01-20",
              "genres": ["Drama", "Crime", "Thriller"],
              "rating": { "average": 9.2 },
              "_embedded": {
                "images": [
                  {
                    "type": "poster",
                    "main": true,
                    "resolutions": { "original": { "url": "https://static.tvmaze.com/poster.jpg", "width": 680, "height": 1000 } }
                  },
                  {
                    "type": "background",
                    "main": false,
                    "resolutions": { "original": { "url": "https://static.tvmaze.com/bg_small.jpg", "width": 1280, "height": 720 } }
                  },
                  {
                    "type": "background",
                    "main": false,
                    "resolutions": { "original": { "url": "https://static.tvmaze.com/bg_hd.jpg", "width": 1920, "height": 1080 } }
                  }
                ]
              }
            }
        """.trimIndent()

        val info = SeriesArtworkParser.parseShowArtwork("Breaking Bad", json)
        assertNotNull(info)
        assertEquals("Breaking Bad", info!!.showName)
        assertEquals("2008", info.year)
        assertEquals("Drama, Crime", info.genres)
        assertEquals("9.2", info.rating)
        assertEquals("https://static.tvmaze.com/poster.jpg", info.posterUrl)
        assertEquals("https://static.tvmaze.com/bg_hd.jpg", info.backdropUrl)
    }

    @Test
    fun fallsBackToPrimaryImageWhenEmbeddedMissing() {
        val json = """
            {
              "name": "Suits",
              "image": { "original": "https://static.tvmaze.com/suits_main.jpg" }
            }
        """.trimIndent()

        val info = SeriesArtworkParser.parseShowArtwork("Suits", json)
        assertNotNull(info)
        assertEquals("https://static.tvmaze.com/suits_main.jpg", info!!.posterUrl)
        assertNull(info.backdropUrl)
    }
}
