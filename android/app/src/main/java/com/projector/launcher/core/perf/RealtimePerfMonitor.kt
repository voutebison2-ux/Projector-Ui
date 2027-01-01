package com.projector.launcher.core.perf

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.os.SystemClock
import android.view.Choreographer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

data class PerfSnapshot(
    val fps: Int = 0,
    val frameMs: Float = 0f,
    val p95FrameMs: Float = 0f,
    val cpuPercent: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val glassTier: String = "AGSL"
)

/**
 * Lightweight real-time telemetry monitor driven by [Choreographer.FrameCallback] so users can
 * inspect the live processor and frame-time cost of real-time Liquid Glass, animations, and depth.
 * Runs only while the Activity is resumed.
 */
class RealtimePerfMonitor(context: Context) : Choreographer.FrameCallback {

    private val appContext = context.applicationContext
    private val activityManager = appContext.getSystemService(ActivityManager::class.java)
    private val memInfo = ActivityManager.MemoryInfo()
    private val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)

    private val _snapshot = MutableStateFlow(PerfSnapshot())
    val snapshot: StateFlow<PerfSnapshot> = _snapshot.asStateFlow()

    private var running = false
    private var glassTierProvider: () -> String = { "AGSL" }

    private var lastFrameNs = 0L
    private var windowStartWallMs = 0L
    private var windowStartCpuMs = 0L
    private val frameDeltasMs = FloatArray(MAX_WINDOW_FRAMES)
    private var frameCount = 0

    fun start(tierProvider: () -> String) {
        glassTierProvider = tierProvider
        if (running) return
        running = true
        lastFrameNs = 0L
        frameCount = 0
        windowStartWallMs = SystemClock.elapsedRealtime()
        windowStartCpuMs = Process.getElapsedCpuTime()
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun stop() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return

        if (lastFrameNs != 0L) {
            val deltaMs = ((frameTimeNanos - lastFrameNs) / 1_000_000f).coerceIn(0.5f, 250f)
            if (frameCount < MAX_WINDOW_FRAMES) {
                frameDeltasMs[frameCount++] = deltaMs
            }
        }
        lastFrameNs = frameTimeNanos

        val nowWall = SystemClock.elapsedRealtime()
        val elapsedWall = nowWall - windowStartWallMs
        if (elapsedWall >= SAMPLE_WINDOW_MS) {
            val nowCpu = Process.getElapsedCpuTime()
            val elapsedCpu = (nowCpu - windowStartCpuMs).coerceAtLeast(0L)
            val cpuPct = if (elapsedWall > 0L) {
                ((elapsedCpu.toFloat() / (elapsedWall.toFloat() * cpuCores)) * 100f).coerceIn(0f, 100f)
            } else {
                0f
            }

            var avgMs = 0f
            var p95Ms = 0f
            var fps = 0
            if (frameCount > 0) {
                val sorted = frameDeltasMs.copyOf(frameCount)
                sorted.sort()
                var sum = 0f
                for (v in sorted) sum += v
                avgMs = sum / frameCount
                val p95Index = ((frameCount - 1) * 0.95f).roundToInt().coerceIn(0, frameCount - 1)
                p95Ms = sorted[p95Index]
                fps = ((frameCount * 1000f) / elapsedWall.toFloat()).roundToInt().coerceIn(1, 120)
            }

            val (usedMb, totalMb) = readRamMb()
            _snapshot.value = PerfSnapshot(
                fps = fps,
                frameMs = avgMs,
                p95FrameMs = p95Ms,
                cpuPercent = cpuPct,
                ramUsedMb = usedMb,
                ramTotalMb = totalMb,
                glassTier = glassTierProvider()
            )

            windowStartWallMs = nowWall
            windowStartCpuMs = nowCpu
            frameCount = 0
        }

        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun readRamMb(): Pair<Long, Long> {
        val am = activityManager ?: return 0L to 0L
        am.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024L * 1024L)
        val usedMb = (memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L) / (1024L * 1024L)
        return usedMb to totalMb
    }

    companion object {
        private const val SAMPLE_WINDOW_MS = 500L
        private const val MAX_WINDOW_FRAMES = 128
    }
}
