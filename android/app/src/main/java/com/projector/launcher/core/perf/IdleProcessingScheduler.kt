package com.projector.launcher.core.perf

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Priority-aware, single-worker background scheduler tuned for low-end projector CPUs.
 * - Uses a single worker (`limitedParallelism(1)`) so depth/glass tasks never saturate all cores.
 * - Yields during user navigation (`idleQuietWindowMs` after the last interaction).
 * - Deduplicates queued jobs by key and upgrades priority when requested urgently.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IdleProcessingScheduler(
    @Volatile private var idleQuietWindowMs: Long = 350L,
    workerDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    private val scope = CoroutineScope(SupervisorJob() + workerDispatcher)
    private val mutex = Mutex()
    private val sequence = AtomicLong(0L)
    private val lastInteractionMs = AtomicLong(0L)
    private val pumpScheduled = AtomicBoolean(false)

    private val queue = LinkedHashMap<String, ScheduledWorkItem>()

    private val _pendingCount = MutableStateFlow(0)
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun notifyUserInteraction() {
        lastInteractionMs.set(nowMs())
    }

    fun setQuietWindowMs(ms: Long) {
        idleQuietWindowMs = ms.coerceAtLeast(0L)
    }

    fun enqueue(
        key: String,
        priority: ProcessingPriority = ProcessingPriority.VISIBLE,
        work: suspend () -> Unit
    ) {
        scope.launch {
            mutex.withLock {
                val existing = queue[key]
                if (existing != null) {
                    // Upgrade priority if the new request is more urgent; keep work deduplicated.
                    if (priority.rank < existing.priority.rank) {
                        queue[key] = existing.copy(priority = priority, work = work)
                    }
                } else {
                    queue[key] = ScheduledWorkItem(
                        key = key,
                        priority = priority,
                        seq = sequence.incrementAndGet(),
                        work = work
                    )
                    _pendingCount.value = queue.size
                }
            }
            schedulePump()
        }
    }

    fun cancel(key: String) {
        scope.launch {
            mutex.withLock {
                if (queue.remove(key) != null) {
                    _pendingCount.value = queue.size
                }
            }
        }
    }

    fun clear() {
        scope.launch {
            mutex.withLock {
                queue.clear()
                _pendingCount.value = 0
            }
        }
    }

    fun shutdown() {
        scope.cancel()
    }

    private fun schedulePump() {
        if (!pumpScheduled.compareAndSet(false, true)) return
        scope.launch {
            try {
                pumpLoop()
            } finally {
                pumpScheduled.set(false)
                // Guard against items enqueued right between checking queue emptiness and clearing flag.
                val hasMore = mutex.withLock { queue.isNotEmpty() }
                if (hasMore) {
                    schedulePump()
                }
            }
        }
    }

    private suspend fun pumpLoop() {
        while (true) {
            val next = mutex.withLock {
                queue.values.minWithOrNull(
                    compareBy<ScheduledWorkItem> { it.priority.rank }
                        .thenBy { it.seq }
                )
            } ?: break

            // CRITICAL work runs immediately; non-critical work waits until the UI is quiet.
            if (next.priority != ProcessingPriority.CRITICAL && idleQuietWindowMs > 0L) {
                val elapsed = nowMs() - lastInteractionMs.get()
                if (elapsed < idleQuietWindowMs) {
                    delayFn(idleQuietWindowMs - elapsed)
                    continue
                }
            }

            // Re-pop the highest-priority item atomically in case a higher-priority item arrived.
            val itemToRun = mutex.withLock {
                val best = queue.values.minWithOrNull(
                    compareBy<ScheduledWorkItem> { it.priority.rank }
                        .thenBy { it.seq }
                )
                if (best != null) {
                    queue.remove(best.key)
                    _pendingCount.value = queue.size
                }
                best
            } ?: break

            _isBusy.value = true
            try {
                itemToRun.work()
            } finally {
                _isBusy.value = false
            }
        }
    }
}
