package com.projector.launcher.core.perf

enum class ProcessingPriority(val rank: Int) {
    /** Immediate user-requested work (e.g., active lock screen cutout). */
    CRITICAL(0),
    /** Visible on-screen cards/glass backdrops. */
    VISIBLE(1),
    /** Upcoming items just off-screen in a rail/shelf. */
    PREFETCH(2),
    /** Speculative background pre-computation when the UI is completely idle. */
    BACKGROUND(3)
}

data class ScheduledWorkItem(
    val key: String,
    val priority: ProcessingPriority,
    val seq: Long,
    val work: suspend () -> Unit
)
