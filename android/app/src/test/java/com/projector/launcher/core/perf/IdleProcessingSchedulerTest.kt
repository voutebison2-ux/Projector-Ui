package com.projector.launcher.core.perf

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

class IdleProcessingSchedulerTest {

    @Test
    fun executesHigherPriorityItemsFirstAndDeduplicates() {
        val fakeClock = AtomicLong(1_000L)
        val scheduler = IdleProcessingScheduler(
            idleQuietWindowMs = 0L,
            nowMs = { fakeClock.get() },
            delayFn = { }
        )

        val gate = CountDownLatch(1)
        val order = Collections.synchronizedList(mutableListOf<String>())
        val done = CountDownLatch(4)

        // Hold the single worker briefly so all subsequent items queue up deterministically.
        scheduler.enqueue("gate", ProcessingPriority.CRITICAL) {
            gate.await(2, TimeUnit.SECONDS)
        }
        scheduler.enqueue("bg", ProcessingPriority.BACKGROUND) {
            order.add("bg")
            done.countDown()
        }
        scheduler.enqueue("prefetch", ProcessingPriority.PREFETCH) {
            order.add("prefetch")
            done.countDown()
        }
        scheduler.enqueue("visible", ProcessingPriority.VISIBLE) {
            order.add("visible")
            done.countDown()
        }
        // Duplicate key upgraded from BACKGROUND -> CRITICAL.
        scheduler.enqueue("bg", ProcessingPriority.CRITICAL) {
            order.add("bg-upgraded")
            done.countDown()
        }
        scheduler.enqueue("crit", ProcessingPriority.CRITICAL) {
            order.add("crit")
            done.countDown()
        }

        // Release gate once queue is populated.
        Thread.sleep(60)
        gate.countDown()

        assertTrue("Timed out waiting for scheduled work", done.await(3, TimeUnit.SECONDS))
        assertEquals(listOf("bg-upgraded", "crit", "visible", "prefetch"), order)
        scheduler.shutdown()
    }

    @Test
    fun nonCriticalWorkWaitsForIdleQuietWindow() = runBlocking {
        val fakeClock = AtomicLong(1_000L)
        val delays = Collections.synchronizedList(mutableListOf<Long>())
        val done = CountDownLatch(1)

        val scheduler = IdleProcessingScheduler(
            idleQuietWindowMs = 300L,
            nowMs = { fakeClock.get() },
            delayFn = { ms ->
                delays.add(ms)
                fakeClock.addAndGet(ms)
            }
        )

        scheduler.notifyUserInteraction()
        scheduler.enqueue("poster1", ProcessingPriority.PREFETCH) {
            done.countDown()
        }

        assertTrue("Timed out waiting for delayed work", done.await(2, TimeUnit.SECONDS))
        assertEquals(listOf(300L), delays)
        scheduler.shutdown()
    }
}
