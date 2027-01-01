package com.projector.launcher.core.media

import android.content.Context
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockMediaState(
    val title: String = "Media Controls",
    val subtitle: String = "Ready · Play / Pause",
    val isPlaying: Boolean = false
)

/**
 * Lightweight Lock Screen media controller using [AudioManager] media key dispatch
 * and best-effort [MediaSessionManager] metadata lookup (no notification-listener permission needed).
 */
class LockMediaController(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val sessionManager = appContext.getSystemService(MediaSessionManager::class.java)

    private val _state = MutableStateFlow(LockMediaState())
    val state: StateFlow<LockMediaState> = _state.asStateFlow()

    private var optimisticPlaying: Boolean? = null

    fun refresh() {
        val activeSession = try {
            sessionManager?.getActiveSessions(null)?.firstOrNull()
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }

        if (activeSession != null) {
            val md = activeSession.metadata
            val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
                ?: "Now Playing"
            val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
                ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() }
                ?: "Active Session"
            val playing = activeSession.playbackState?.state == PlaybackState.STATE_PLAYING
            optimisticPlaying = null
            _state.value = LockMediaState(title = title, subtitle = artist, isPlaying = playing)
            return
        }

        val musicActive = audioManager?.isMusicActive ?: false
        val playing = optimisticPlaying ?: musicActive
        _state.value = if (playing) {
            LockMediaState(title = "Now Playing", subtitle = "Active Audio", isPlaying = true)
        } else {
            LockMediaState(title = "Media Controls", subtitle = "Ready · Play / Pause", isPlaying = false)
        }
    }

    fun playPause() {
        val next = !_state.value.isPlaying
        optimisticPlaying = next
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        _state.value = _state.value.copy(
            title = if (next) "Now Playing" else "Paused",
            subtitle = if (next) "Audio Playback" else "Ready · Tap Play",
            isPlaying = next
        )
    }

    fun next() {
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
        _state.value = _state.value.copy(subtitle = "Skipped Next")
    }

    fun previous() {
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        _state.value = _state.value.copy(subtitle = "Skipped Previous")
    }

    private fun dispatchMediaKey(keyCode: Int) {
        val am = audioManager ?: return
        try {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Exception) {
            // Device/emulator may lack active media target.
        }
    }
}
