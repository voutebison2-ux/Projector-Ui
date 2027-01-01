package com.projector.launcher.core.color

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Hands the color matrix to a root helper (assets/pic_color_helper.sh), which applies it to all apps.
 * The helper is started here where `su` exists, or from a PC with tools/enable-system-color.ps1.
 */
class SystemColorSink(context: Context) {

    private val appContext = context.applicationContext
    private val dir: File = appContext.filesDir
    private val matrixFile = File(dir, "color_matrix")
    private val statusFile = File(dir, "color_status")
    private var lastLine: String? = null

    /** True while a helper is alive and the last matrix was accepted. */
    fun isActive(): Boolean {
        val age = System.currentTimeMillis() - statusFile.lastModified()
        if (age !in -CLOCK_SLACK_MS..HEARTBEAT_TIMEOUT_MS) return false
        return try {
            statusFile.readText().trim() == "ok"
        } catch (_: IOException) {
            false
        }
    }

    fun write(transform: RgbTransform) {
        val line = transform.toSurfaceFlingerMatrix()
            .joinToString(" ") { String.format(Locale.ROOT, "%.5f", it) }
        if (line == lastLine && matrixFile.exists()) return
        try {
            val tmp = File(dir, "color_matrix.tmp")
            tmp.writeText(line + "\n")
            if (tmp.renameTo(matrixFile)) lastLine = line
        } catch (_: IOException) {
            lastLine = null
        }
    }

    /** Starts the helper through `su`. Returns false on projectors without root. */
    suspend fun tryStartWithRoot(): Boolean = withContext(Dispatchers.IO) {
        val script = File(dir, HELPER_NAME)
        try {
            appContext.assets.open(HELPER_NAME).use { input ->
                script.outputStream().use { input.copyTo(it) }
            }
        } catch (_: IOException) {
            return@withContext false
        }
        val attempts = listOf(
            listOf("su", "-c", "sh ${script.path} ${dir.path}"),
            listOf("su", "0", "sh", script.path, dir.path)
        )
        attempts.any { command ->
            try {
                val process = ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .redirectOutput(File("/dev/null"))
                    .start()
                // The helper loops forever, so an early exit means it was refused.
                !process.waitFor(3, TimeUnit.SECONDS)
            } catch (_: IOException) {
                false
            }
        }
    }

    companion object {
        private const val HELPER_NAME = "pic_color_helper.sh"
        private const val HEARTBEAT_TIMEOUT_MS = 30_000L
        private const val CLOCK_SLACK_MS = 5_000L
    }
}
