package com.projector.launcher.core.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Ultra-lightweight synthesized water/glass UI sound engine.
 * Generates tiny 16-bit mono PCM chimes in memory (no bundled audio assets!)
 * lazily on first use. When [enabled] is false, zero memory or CPU is allocated.
 */
class LiquidSoundEngine(initialEnabled: Boolean = true) {

    @Volatile
    var enabled: Boolean = initialEnabled

    private val lock = Any()
    private var executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pic-liquid-sfx").apply { isDaemon = true }
    }

    private var focusPcm: ShortArray? = null
    private var clickPcm: ShortArray? = null
    private var backPcm: ShortArray? = null
    private var unlockPcm: ShortArray? = null
    private var errorPcm: ShortArray? = null
    private var lastFocusMs = 0L

    fun playFocus() {
        if (!enabled) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastFocusMs < 65L) return
        lastFocusMs = now
        playAsync {
            focusPcm ?: synthesizeGlide(
                durationMs = 24,
                startHz = 780.0,
                endHz = 1040.0,
                amplitude = 0.58,
                decay = 5.5
            ).also { focusPcm = it }
        }
    }

    fun playClick() {
        if (!enabled) return
        playAsync {
            clickPcm ?: synthesizeWaterBlip(
                durationMs = 48,
                baseStartHz = 620.0,
                baseEndHz = 990.0,
                amplitude = 0.85
            ).also { clickPcm = it }
        }
    }

    fun playBack() {
        if (!enabled) return
        playAsync {
            backPcm ?: synthesizeGlide(
                durationMs = 50,
                startHz = 760.0,
                endHz = 430.0,
                amplitude = 0.72,
                decay = 4.4
            ).also { backPcm = it }
        }
    }

    fun playUnlock() {
        if (!enabled) return
        playAsync {
            unlockPcm ?: synthesizeShimmerChord().also { unlockPcm = it }
        }
    }

    fun playError() {
        if (!enabled) return
        playAsync {
            errorPcm ?: synthesizeErrorDoubleThud().also { errorPcm = it }
        }
    }

    fun release() {
        synchronized(lock) {
            focusPcm = null
            clickPcm = null
            backPcm = null
            unlockPcm = null
            errorPcm = null
            executor.shutdownNow()
        }
    }

    private fun playAsync(pcmProvider: () -> ShortArray) {
        try {
            executor.execute {
                try {
                    val pcm = synchronized(lock) { pcmProvider() }
                    playPcm(pcm)
                } catch (_: Throwable) {
                    // Ignore audio device errors on headless emulators
                }
            }
        } catch (_: Exception) {
            // Executor already shut down
        }
    }

    private fun playPcm(pcm: ShortArray) {
        val byteLen = pcm.size * 2
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()

        val track = AudioTrack.Builder()
            .setAudioAttributes(attrs)
            .setAudioFormat(format)
            .setBufferSizeInBytes(byteLen)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(pcm, 0, pcm.size)
            track.setVolume(AudioTrack.getMaxVolume())
            track.play()
            val sleepMs = (pcm.size * 1000L / SAMPLE_RATE) + 25L
            Thread.sleep(sleepMs)
        } finally {
            try {
                track.stop()
            } catch (_: Exception) {
            }
            track.release()
        }
    }

    private fun synthesizeGlide(
        durationMs: Int,
        startHz: Double,
        endHz: Double,
        amplitude: Double,
        decay: Double
    ): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        var phase = 0.0
        for (i in 0 until samples) {
            val t = i.toDouble() / samples
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val attack = if (i < 16) i / 16.0 else 1.0
            val env = attack * exp(-decay * t)
            out[i] = (sin(phase) * env * amplitude * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeWaterBlip(
        durationMs: Int,
        baseStartHz: Double,
        baseEndHz: Double,
        amplitude: Double
    ): ShortArray {
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until samples) {
            val t = i.toDouble() / samples
            val eased = t * t
            val freq1 = baseStartHz + (baseEndHz - baseStartHz) * eased
            val freq2 = freq1 * 2.0
            phase1 += 2.0 * PI * freq1 / SAMPLE_RATE
            phase2 += 2.0 * PI * freq2 / SAMPLE_RATE
            val attack = if (i < 24) i / 24.0 else 1.0
            val env = attack * exp(-4.6 * t)
            val s = 0.78 * sin(phase1) + 0.22 * sin(phase2)
            out[i] = (s * env * amplitude * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeShimmerChord(): ShortArray {
        val durationMs = 190
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        // C6, E6, G6 staggered clear glass shimmer
        val notes = doubleArrayOf(1046.5, 1318.5, 1568.0)
        val offsets = intArrayOf(0, samples / 7, (samples * 2) / 7)
        for (i in 0 until samples) {
            var sum = 0.0
            for (n in notes.indices) {
                val local = i - offsets[n]
                if (local >= 0) {
                    val t = local.toDouble() / (samples - offsets[n])
                    val attack = if (local < 28) local / 28.0 else 1.0
                    val env = attack * exp(-3.6 * t)
                    sum += sin(2.0 * PI * notes[n] * local / SAMPLE_RATE) * env
                }
            }
            out[i] = ((sum / 3.0) * 0.88 * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthesizeErrorDoubleThud(): ShortArray {
        val durationMs = 155
        val samples = (SAMPLE_RATE * durationMs) / 1000
        val out = ShortArray(samples)
        val p1End = (SAMPLE_RATE * 60) / 1000
        val p2Start = (SAMPLE_RATE * 75) / 1000
        var phase1 = 0.0
        var phase2 = 0.0
        for (i in 0 until samples) {
            var sample = 0.0
            if (i < p1End) {
                val t = i.toDouble() / p1End
                val freq = 240.0 + (175.0 - 240.0) * t
                phase1 += 2.0 * PI * freq / SAMPLE_RATE
                val attack = if (i < 22) i / 22.0 else 1.0
                val env = attack * exp(-5.2 * t)
                sample = (0.82 * sin(phase1) + 0.18 * sin(phase1 * 1.98)) * env
            } else if (i >= p2Start) {
                val local = i - p2Start
                val len = (samples - p2Start).coerceAtLeast(1)
                val t = local.toDouble() / len
                val freq = 180.0 + (125.0 - 180.0) * t
                phase2 += 2.0 * PI * freq / SAMPLE_RATE
                val attack = if (local < 22) local / 22.0 else 1.0
                val env = attack * exp(-4.8 * t)
                sample = (0.84 * sin(phase2) + 0.16 * sin(phase2 * 1.98)) * env
            }
            out[i] = (sample * 0.80 * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    companion object {
        private const val SAMPLE_RATE = 22_050
    }
}
