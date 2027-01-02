package com.projector.launcher.ui

import android.content.Context
import com.projector.launcher.core.recs.Title
import com.projector.launcher.core.recs.TitleJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Locale

data class TitlePlaylist(
    val id: String,
    val name: String,
    val items: List<Title> = emptyList(),
    val createdAt: Long = 0L
)

data class WatchlistData(
    val watchlist: List<Title> = emptyList(),
    val playlists: List<TitlePlaylist> = emptyList()
)

/**
 * Pure JVM codec and state transitions for the user's Watchlist and custom playlists.
 * Kept strictly outside `core/recs/` so the recommendation engine stays untouched.
 */
object WatchlistCodec {

    private const val MAX_WATCHLIST = 200
    private const val MAX_PLAYLISTS = 30
    private const val MAX_PLAYLIST_ITEMS = 100
    private const val MAX_NAME_LEN = 36

    fun isInWatchlist(data: WatchlistData, titleId: String): Boolean =
        data.watchlist.any { it.id == titleId }

    fun toggleWatchlist(data: WatchlistData, title: Title): WatchlistData {
        val next = if (isInWatchlist(data, title.id)) {
            data.watchlist.filterNot { it.id == title.id }
        } else {
            (listOf(title) + data.watchlist.filterNot { it.id == title.id }).take(MAX_WATCHLIST)
        }
        return data.copy(watchlist = next)
    }

    fun createPlaylist(
        data: WatchlistData,
        rawName: String,
        nowMs: Long = System.currentTimeMillis()
    ): Pair<WatchlistData, TitlePlaylist?> {
        val clean = rawName.trim().take(MAX_NAME_LEN)
        if (clean.isEmpty() || data.playlists.size >= MAX_PLAYLISTS) return data to null

        val baseSlug = clean.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifEmpty { "list" }
            .take(18)
        val existingIds = data.playlists.mapTo(HashSet()) { it.id }
        var id = baseSlug
        var suffix = 2
        while (id in existingIds) {
            id = "${baseSlug}_$suffix"
            suffix++
        }
        val created = TitlePlaylist(id = id, name = clean, items = emptyList(), createdAt = nowMs)
        return data.copy(playlists = data.playlists + created) to created
    }

    fun renamePlaylist(data: WatchlistData, playlistId: String, rawName: String): WatchlistData {
        val clean = rawName.trim().take(MAX_NAME_LEN)
        if (clean.isEmpty()) return data
        return data.copy(
            playlists = data.playlists.map { pl ->
                if (pl.id == playlistId) pl.copy(name = clean) else pl
            }
        )
    }

    fun deletePlaylist(data: WatchlistData, playlistId: String): WatchlistData =
        data.copy(playlists = data.playlists.filterNot { it.id == playlistId })

    fun toggleInPlaylist(data: WatchlistData, playlistId: String, title: Title): WatchlistData {
        return data.copy(
            playlists = data.playlists.map { pl ->
                if (pl.id != playlistId) {
                    pl
                } else {
                    val exists = pl.items.any { it.id == title.id }
                    val nextItems = if (exists) {
                        pl.items.filterNot { it.id == title.id }
                    } else {
                        (listOf(title) + pl.items.filterNot { it.id == title.id }).take(MAX_PLAYLIST_ITEMS)
                    }
                    pl.copy(items = nextItems)
                }
            }
        )
    }

    fun playlistsContaining(data: WatchlistData, titleId: String): Set<String> =
        data.playlists.filter { pl -> pl.items.any { it.id == titleId } }.mapTo(LinkedHashSet()) { it.id }

    fun toJson(data: WatchlistData): String {
        val root = JSONObject()
        val wl = JSONArray()
        for (t in data.watchlist) wl.put(TitleJson.toJson(t))
        root.put("watchlist", wl)

        val pls = JSONArray()
        for (pl in data.playlists) {
            val items = JSONArray()
            for (t in pl.items) items.put(TitleJson.toJson(t))
            pls.put(
                JSONObject()
                    .put("id", pl.id)
                    .put("name", pl.name)
                    .put("createdAt", pl.createdAt)
                    .put("items", items)
            )
        }
        root.put("playlists", pls)
        return root.toString()
    }

    fun fromJson(raw: String): WatchlistData {
        if (raw.isBlank()) return WatchlistData()
        return try {
            val root = JSONObject(raw)
            val wlArr = root.optJSONArray("watchlist") ?: JSONArray()
            val watchlist = (0 until wlArr.length()).mapNotNull { i ->
                wlArr.optJSONObject(i)?.let(TitleJson::fromJson)
            }
            val plsArr = root.optJSONArray("playlists") ?: JSONArray()
            val playlists = (0 until plsArr.length()).mapNotNull { i ->
                val obj = plsArr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
                val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                val items = (0 until itemsArr.length()).mapNotNull { j ->
                    itemsArr.optJSONObject(j)?.let(TitleJson::fromJson)
                }
                TitlePlaylist(
                    id = id,
                    name = name,
                    items = items,
                    createdAt = obj.optLong("createdAt", 0L)
                )
            }
            WatchlistData(watchlist = watchlist, playlists = playlists)
        } catch (_: JSONException) {
            WatchlistData()
        }
    }
}

class WatchlistStore private constructor(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _data = MutableStateFlow(load())
    val data: StateFlow<WatchlistData> = _data.asStateFlow()

    fun toggleWatchlist(title: Title): Boolean {
        val next = WatchlistCodec.toggleWatchlist(_data.value, title)
        commit(next)
        return WatchlistCodec.isInWatchlist(next, title.id)
    }

    fun createPlaylist(name: String): TitlePlaylist? {
        val (next, created) = WatchlistCodec.createPlaylist(_data.value, name)
        if (created != null) commit(next)
        return created
    }

    fun renamePlaylist(playlistId: String, name: String) {
        val next = WatchlistCodec.renamePlaylist(_data.value, playlistId, name)
        if (next != _data.value) commit(next)
    }

    fun deletePlaylist(playlistId: String) {
        val next = WatchlistCodec.deletePlaylist(_data.value, playlistId)
        if (next != _data.value) commit(next)
    }

    fun toggleInPlaylist(playlistId: String, title: Title): Boolean {
        val next = WatchlistCodec.toggleInPlaylist(_data.value, playlistId, title)
        commit(next)
        return playlistId in WatchlistCodec.playlistsContaining(next, title.id)
    }

    private fun commit(next: WatchlistData) {
        _data.value = next
        prefs.edit().putString(KEY_DATA, WatchlistCodec.toJson(next)).apply()
    }

    private fun load(): WatchlistData = WatchlistCodec.fromJson(prefs.getString(KEY_DATA, "").orEmpty())

    companion object {
        private const val PREFS_NAME = "pic_watchlist_playlists"
        private const val KEY_DATA = "data_json"

        @Volatile
        private var instance: WatchlistStore? = null

        fun get(context: Context): WatchlistStore = instance ?: synchronized(this) {
            instance ?: WatchlistStore(context).also { instance = it }
        }
    }
}
