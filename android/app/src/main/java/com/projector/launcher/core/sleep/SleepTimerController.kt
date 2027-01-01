package com.projector.launcher.core.sleep

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SleepTimerState(
    val activeMinutes: Int = 0,
    val remainingSeconds: Int = 0
) {
    val isActive: Boolean
        get() = remainingSeconds > 0

    val formattedRemaining: String
        get() = SleepTimerController.formatRemaining(remainingSeconds)
}

/**
 * Bedroom/cinema sleep timer cycling Off -> 15m -> 30m -> 60m -> 90m.
 * When it reaches zero, invokes [onExpired] so [com.projector.launcher.core.ProjectorEngine]
 * can lock the screen and dim the projector output.
 */
class SleepTimerController(
    private val scope: CoroutineScope,
    private val onExpired: () -> Unit
) {
    private var tickJob: Job? = null

    private val _state = MutableStateFlow(SleepTimerState())
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun cyclePreset(): Int {
        val current = _state.value.activeMinutes
        val next = nextPreset(current)
        if (next == 0) {
            cancel()
        } else {
            startMinutes(next)
        }
        return next
    }

    fun startMinutes(minutes: Int) {
        tickJob?.cancel()
        if (minutes <= 0) {
            _state.value = SleepTimerState()
            return
        }

        val totalSeconds = minutes * 60
        _state.value = SleepTimerState(activeMinutes = minutes, remainingSeconds = totalSeconds)

        tickJob = scope.launch {
            var remaining = totalSeconds
            while (remaining > 0) {
                delay(1_000L)
                remaining -= 1
                _state.value = SleepTimerState(activeMinutes = minutes, remainingSeconds = remaining)
            }
            _state.value = SleepTimerState()
            onExpired()
        }
    }

    fun cancel() {
        tickJob?.cancel()
        tickJob = null
        _state.value = SleepTimerState()
    }

    companion object {
        val PRESETS_MINUTES: IntArray = intArrayOf(0, 15, 30, 60, 90)

        fun nextPreset(currentMinutes: Int): Int {
            val idx = PRESETS_MINUTES.indexOf(currentMinutes)
            return PRESETS_MINUTES[(idx + 1) % PRESETS_MINUTES.size]
        }

        fun formatRemaining(seconds: Int): String {
            val safe = seconds.coerceAtLeast(0)
            val hours = safe / 3600
            val mins = (safe % 3600) / 60
            val secs = safe % 60
            return if (hours > 0) {
                "%d:%02d:%02d".format(hours, mins, secs)
            } else {
                "%02d:%02d".format(mins, secs)
            }
        }
    }
}
