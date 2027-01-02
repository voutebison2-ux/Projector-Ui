package com.projector.launcher

import com.projector.launcher.core.recs.Title
import com.projector.launcher.ui.WatchlistCodec
import com.projector.launcher.ui.WatchlistData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchlistCodecTest {

    private val t1 = Title(id = "tt0903747", isSeries = true, name = "Breaking Bad", year = 2008, genres = listOf("Crime", "Drama"))
    private val t2 = Title(id = "tt11126994", isSeries = true, name = "Arcane", year = 2021, genres = listOf("Animation", "Action"))

    @Test
    fun togglesWatchlistAndPrependsNewItems() {
        var d = WatchlistData()
        assertFalse(WatchlistCodec.isInWatchlist(d, t1.id))

        d = WatchlistCodec.toggleWatchlist(d, t1)
        assertTrue(WatchlistCodec.isInWatchlist(d, t1.id))

        d = WatchlistCodec.toggleWatchlist(d, t2)
        assertEquals(listOf(t2.id, t1.id), d.watchlist.map { it.id })

        d = WatchlistCodec.toggleWatchlist(d, t1)
        assertFalse(WatchlistCodec.isInWatchlist(d, t1.id))
        assertEquals(listOf(t2.id), d.watchlist.map { it.id })
    }

    @Test
    fun createsRenamesDeletesAndPopulatesCustomPlaylists() {
        var d = WatchlistData()
        val (unchanged, blank) = WatchlistCodec.createPlaylist(d, "   ")
        assertNull(blank)
        assertTrue(unchanged.playlists.isEmpty())

        val (d1, pl1) = WatchlistCodec.createPlaylist(d, "Weekend", nowMs = 100L)
        assertNotNull(pl1)
        val (d2, pl2) = WatchlistCodec.createPlaylist(d1, "Weekend", nowMs = 200L)
        assertNotNull(pl2)
        assertTrue(pl1!!.id != pl2!!.id)

        d = WatchlistCodec.toggleInPlaylist(d2, pl1.id, t1)
        d = WatchlistCodec.toggleInPlaylist(d, pl2.id, t1)
        assertEquals(setOf(pl1.id, pl2.id), WatchlistCodec.playlistsContaining(d, t1.id))

        d = WatchlistCodec.renamePlaylist(d, pl1.id, "Cozy Nights")
        assertEquals("Cozy Nights", d.playlists.first { it.id == pl1.id }.name)

        d = WatchlistCodec.toggleInPlaylist(d, pl1.id, t1)
        assertEquals(setOf(pl2.id), WatchlistCodec.playlistsContaining(d, t1.id))

        d = WatchlistCodec.deletePlaylist(d, pl2.id)
        assertEquals(1, d.playlists.size)
        assertEquals("Cozy Nights", d.playlists[0].name)
    }

    @Test
    fun serializesAndRestoresJsonRoundTripAndHandlesCorruptInput() {
        var d = WatchlistData()
        d = WatchlistCodec.toggleWatchlist(d, t1)
        val (d1, pl) = WatchlistCodec.createPlaylist(d, "Favorites", nowMs = 1234L)
        val filled = WatchlistCodec.toggleInPlaylist(d1, pl!!.id, t2)

        val json = WatchlistCodec.toJson(filled)
        val restored = WatchlistCodec.fromJson(json)
        assertEquals(listOf(t1.id), restored.watchlist.map { it.id })
        assertEquals("Favorites", restored.playlists[0].name)
        assertEquals(listOf(t2.id), restored.playlists[0].items.map { it.id })
        assertEquals(1234L, restored.playlists[0].createdAt)

        val corrupt = WatchlistCodec.fromJson("not-json")
        assertTrue(corrupt.watchlist.isEmpty())
        assertTrue(corrupt.playlists.isEmpty())
    }
}
