package com.projector.launcher.core.perf

/**
 * Pure-Kotlin Dynamic FPS governor that saves GPU/CPU while idle while keeping full
 * responsiveness during user navigation and transitions.
 */
object DynamicFpsGovernor {

    const val ACTIVE_WINDOW_MS = 1_500L
    const val AMBIENT_IDLE_MS = 6_000L

    fun computeFrameIntervalMs(
        nowMs: Long,
        lastInteractionMs: Long,
        dynamicEnabled: Boolean,
        maxFpsCap: Int
    ): Long {
        val base = 1000L / maxFpsCap.coerceIn(15, 60)
        if (!dynamicEnabled) return base
        val idleMs = (nowMs - lastInteractionMs).coerceAtLeast(0L)
        return when {
            idleMs < ACTIVE_WINDOW_MS -> base
            idleMs < AMBIENT_IDLE_MS -> maxOf(42L, base) // ~24 fps ambient
            else -> maxOf(84L, base) // ~12 fps deep idle
        }
    }

    fun tierLabel(
        nowMs: Long,
        lastInteractionMs: Long,
        dynamicEnabled: Boolean,
        maxFpsCap: Int
    ): String {
        val interval = computeFrameIntervalMs(nowMs, lastInteractionMs, dynamicEnabled, maxFpsCap)
        val hz = (1000L / interval.coerceAtLeast(1L)).toInt()
        return "${hz}Hz"
    }
}
