package com.projector.launcher.core.recs

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService

/**
 * Notices when a movie or episode finishes in another app. Android only shows players to apps with
 * notification access; notifications themselves are never read. Apps that hide what they play
 * cannot be detected.
 */
class WatchListenerService : NotificationListenerService() {

    private val handler = Handler(Looper.getMainLooper())
    private val trackers = HashMap<String, PlaybackTracker>()
    private var controllers: List<MediaController> = emptyList()
    private var sessions: MediaSessionManager? = null

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        check()
        controllers = list.orEmpty()
        check()
        schedule()
    }

    private val poll = Runnable {
        check()
        schedule()
    }

    override fun onListenerConnected() {
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        val self = ComponentName(this, WatchListenerService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionListener, self, handler)
            controllers = manager.getActiveSessions(self)
            sessions = manager
        } catch (_: SecurityException) {
            return
        }
        schedule()
    }

    override fun onListenerDisconnected() = release()

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        handler.removeCallbacks(poll)
        sessions?.removeOnActiveSessionsChangedListener(sessionListener)
        sessions = null
        controllers = emptyList()
    }

    /** Idle when nothing has a player open. */
    private fun schedule() {
        handler.removeCallbacks(poll)
        if (controllers.isNotEmpty()) handler.postDelayed(poll, POLL_MS)
    }

    private fun check() {
        for (c in controllers) {
            if (!isVideoApp(c.packageName)) continue
            val data = c.metadata ?: continue
            val state = c.playbackState ?: continue
            val texts = listOf(
                data.getString(MediaMetadata.METADATA_KEY_TITLE),
                data.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                data.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                data.getString(MediaMetadata.METADATA_KEY_ALBUM)
            )
            val milestone = trackers.getOrPut(c.packageName) { PlaybackTracker() }
                .update(texts, positionOf(state), data.getLong(MediaMetadata.METADATA_KEY_DURATION))
            if (milestone != null) RecommendationEngine.get(this).onMilestone(milestone, sourceOf(c.packageName))
        }
    }

    /** Titles are looked up online, so only movie and series apps are considered. */
    private fun isVideoApp(name: String) =
        StreamingService.forPackage(name) != null || LIBRARY_APPS.any { name.startsWith(it) }

    private fun sourceOf(name: String) = StreamingService.forPackage(name)?.label ?: "another app"

    private fun positionOf(state: PlaybackState): Long {
        if (state.state != PlaybackState.STATE_PLAYING) return state.position
        val elapsed = SystemClock.elapsedRealtime() - state.lastPositionUpdateTime
        return state.position + (elapsed * state.playbackSpeed).toLong()
    }

    companion object {
        private val LIBRARY_APPS =
            listOf("com.plexapp.", "org.jellyfin.", "org.xbmc.kodi", "org.videolan.vlc", "tv.emby.", "com.mb.android", "com.stremio.")
        private const val POLL_MS = 20_000L
    }
}
