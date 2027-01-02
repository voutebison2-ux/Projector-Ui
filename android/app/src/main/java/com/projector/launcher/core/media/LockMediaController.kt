package com.projector.launcher.core.media

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockMediaState(
    val title: String = "",
    val subtitle: String = "",
    val isPlaying: Boolean = false,
    val hasActiveMedia: Boolean = false,
    val artwork: Bitmap? = null,
    val progressFraction: Float = 0f
)

/**
 * Lightweight Lock Screen media controller using [AudioManager] media key dispatch
 * and best-effort [MediaSessionManager] metadata lookup (no notification-listener permission needed).
 * Reports [LockMediaState.hasActiveMedia] = false when nothing is playing so the player stays hidden.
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
            sessionManager?.getActiveSessions(null)?.firstOrNull { ctrl ->
                val st = ctrl.playbackState?.state
                st == PlaybackState.STATE_PLAYING ||
                    st == PlaybackState.STATE_PAUSED ||
                    st == PlaybackState.STATE_BUFFERING
            }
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
            val pb = activeSession.playbackState
            val playing = pb?.state == PlaybackState.STATE_PLAYING || pb?.state == PlaybackState.STATE_BUFFERING
            val durationMs = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val positionMs = pb?.position?.coerceAtLeast(0L) ?: 0L
            val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            val rawArt = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            val art = rawArt?.let { scaleDownArtwork(it) }
            optimisticPlaying = null
            _state.value = LockMediaState(
                title = title,
                subtitle = artist,
                isPlaying = playing,
                hasActiveMedia = true,
                artwork = art,
                progressFraction = progress
            )
            return
        }

        val musicActive = audioManager?.isMusicActive ?: false
        if (musicActive) {
            optimisticPlaying = null
            _state.value = LockMediaState(
                title = "Now Playing",
                subtitle = "Active Audio",
                isPlaying = true,
                hasActiveMedia = true
            )
            return
        }

        val opt = optimisticPlaying
        if (opt == true) {
            _state.value = LockMediaState(
                title = "Now Playing",
                subtitle = "Audio Playback",
                isPlaying = true,
                hasActiveMedia = true
            )
        } else {
            optimisticPlaying = null
            _state.value = LockMediaState(hasActiveMedia = false, isPlaying = false)
        }
    }

    fun playPause() {
        val current = _state.value
        if (!current.hasActiveMedia && audioManager?.isMusicActive != true) return
        val next = !current.isPlaying
        optimisticPlaying = next
        dispatchMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        _state.value = current.copy(
            title = current.title.ifBlank { if (next) "Now Playing" else "Paused" },
            subtitle = current.subtitle.ifBlank { if (next) "Audio Playback" else "Paused" },
            isPlaying = next,
            hasActiveMedia = current.hasActiveMedia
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

    private fun scaleDownArtwork(src: Bitmap): Bitmap? {
        if (src.isRecycled || src.width <= 0 || src.height <= 0) return null
        val maxDim = 96
        if (src.width <= maxDim && src.height <= maxDim) {
            return try {
                src.copy(Bitmap.Config.ARGB_8888, false)
            } catch (_: Exception) {
                null
            }
        }
        val scale = maxDim.toFloat() / maxOf(src.width, src.height).toFloat()
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return try {
            Bitmap.createScaledBitmap(src, w, h, true)
        } catch (_: Exception) {
            null
        }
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
