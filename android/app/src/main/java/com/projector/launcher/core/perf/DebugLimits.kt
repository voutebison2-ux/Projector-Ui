package com.projector.launcher.core.perf

import android.content.Context

enum class GlassBendPreset(
    val label: String,
    val refractionDp: Float,
    val bevelDp: Float,
    val falloff: Float,
    val dispersion: Float,
    val tintStrength: Float
) {
    NORMAL("Normal", 28f, 24f, 1.8f, 0.14f, 0.42f),
    STRONG("Strong", 52f, 38f, 1.25f, 0.24f, 0.36f),
    EXTREME("Ultra Bend", 74f, 48f, 0.95f, 0.32f, 0.30f)
}

enum class GlassPipelineOverride(val label: String, val apiCap: Int) {
    AUTO("Auto (Native)", Int.MAX_VALUE),
    AGSL_33("API 33 Lens", 33),
    NEON_30("API 30 NEON (Gaimoo)", 30)
}

data class DebugLimitsConfig(
    val ramLimitMb: Int = 0,
    val cpuCapPercent: Int = 100,
    val fpsCap: Int = 60,
    val dynamicFpsEnabled: Boolean = true,
    val glassBend: GlassBendPreset = GlassBendPreset.STRONG,
    val glassPipeline: GlassPipelineOverride = GlassPipelineOverride.AUTO
) {
    fun maxWallpaperWidth(): Int = when {
        ramLimitMb <= 0 -> 1920
        ramLimitMb >= 512 -> 1440
        ramLimitMb >= 256 -> 1080
        ramLimitMb >= 128 -> 800
        else -> 540
    }

    fun schedulerQuietWindowMs(): Long = when {
        cpuCapPercent >= 100 -> 350L
        cpuCapPercent >= 75 -> 550L
        cpuCapPercent >= 50 -> 900L
        else -> 1500L
    }

    fun animatedDepthIntervalMs(): Long = when {
        cpuCapPercent >= 100 -> 110L
        cpuCapPercent >= 75 -> 200L
        cpuCapPercent >= 50 -> 380L
        else -> 750L
    }

    fun glassDownsampleScale(): Int = when {
        cpuCapPercent >= 100 -> 2
        cpuCapPercent >= 75 -> 2
        cpuCapPercent >= 50 -> 3
        else -> 4
    }

    fun frameMinIntervalMs(): Long = 1000L / fpsCap.coerceIn(15, 60)

    fun maxArtworkCacheCount(): Int = when {
        ramLimitMb <= 0 -> 16
        ramLimitMb >= 512 -> 12
        ramLimitMb >= 256 -> 8
        ramLimitMb >= 128 -> 5
        else -> 3
    }

    fun ramLabel(): String = if (ramLimitMb <= 0) "Unlimited" else "$ramLimitMb MB"

    companion object {
        val RAM_OPTIONS = listOf(0, 512, 256, 128, 64)
        val CPU_OPTIONS = listOf(100, 75, 50, 25)
        val FPS_OPTIONS = listOf(60, 30, 20)

        fun gaimoo1GbSimulation(): DebugLimitsConfig = DebugLimitsConfig(
            ramLimitMb = 128,
            cpuCapPercent = 50,
            fpsCap = 30,
            dynamicFpsEnabled = true,
            glassBend = GlassBendPreset.STRONG,
            glassPipeline = GlassPipelineOverride.NEON_30
        )
    }
}

class DebugLimitsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): DebugLimitsConfig {
        val ram = prefs.getInt(KEY_RAM_LIMIT, 0)
        val cpu = prefs.getInt(KEY_CPU_CAP, 100)
        val fps = prefs.getInt(KEY_FPS_CAP, 60)
        val dynFps = prefs.getBoolean(KEY_DYNAMIC_FPS, true)
        val bend = enumOrDefault(prefs.getString(KEY_GLASS_BEND, null), GlassBendPreset.STRONG)
        val pipeline = enumOrDefault(prefs.getString(KEY_GLASS_PIPELINE, null), GlassPipelineOverride.AUTO)
        return DebugLimitsConfig(
            ramLimitMb = if (ram in DebugLimitsConfig.RAM_OPTIONS) ram else 0,
            cpuCapPercent = if (cpu in DebugLimitsConfig.CPU_OPTIONS) cpu else 100,
            fpsCap = if (fps in DebugLimitsConfig.FPS_OPTIONS) fps else 60,
            dynamicFpsEnabled = dynFps,
            glassBend = bend,
            glassPipeline = pipeline
        )
    }

    fun save(config: DebugLimitsConfig) {
        prefs.edit()
            .putInt(KEY_RAM_LIMIT, config.ramLimitMb)
            .putInt(KEY_CPU_CAP, config.cpuCapPercent)
            .putInt(KEY_FPS_CAP, config.fpsCap)
            .putBoolean(KEY_DYNAMIC_FPS, config.dynamicFpsEnabled)
            .putString(KEY_GLASS_BEND, config.glassBend.name)
            .putString(KEY_GLASS_PIPELINE, config.glassPipeline.name)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return try {
            enumValueOf<T>(raw)
        } catch (_: IllegalArgumentException) {
            default
        }
    }

    companion object {
        private const val PREFS_NAME = "projector_debug_limits"
        private const val KEY_RAM_LIMIT = "ram_limit_mb"
        private const val KEY_CPU_CAP = "cpu_cap_percent"
        private const val KEY_FPS_CAP = "fps_cap"
        private const val KEY_DYNAMIC_FPS = "dynamic_fps_enabled"
        private const val KEY_GLASS_BEND = "glass_bend_preset"
        private const val KEY_GLASS_PIPELINE = "glass_pipeline_override"
    }
}
