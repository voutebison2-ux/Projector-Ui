package com.projector.launcher.core.lock

import android.content.Context

enum class ClockDepthMode(val label: String) {
    BEHIND("Behind"),
    STRETCH("Stretch"),
    FRONT("Front")
}

enum class ClockLayout(val label: String) {
    HORIZONTAL("Horizontal"),
    STACKED("Stacked")
}

enum class ClockFont(val label: String) {
    BOLD("Bold"),
    SERIF("Serif"),
    THIN("Thin"),
    MONO("Mono")
}

enum class ClockColorPreset(val label: String) {
    ADAPTIVE("Adaptive"),
    WHITE("White"),
    LIQUID_GLASS("Glass"),
    WARM_GOLD("Gold"),
    ICE_BLUE("Ice"),
    OBSIDIAN("Dark")
}

enum class ClockAnchor(val label: String, val col: Int, val row: Int) {
    TOP_LEFT("Top Left", 0, 0),
    TOP_CENTER("Top Center", 1, 0),
    TOP_RIGHT("Top Right", 2, 0),
    CENTER_LEFT("Left", 0, 1),
    CENTER("Center", 1, 1),
    CENTER_RIGHT("Right", 2, 1),
    BOTTOM_LEFT("Bottom Left", 0, 2),
    BOTTOM_CENTER("Bottom Center", 1, 2),
    BOTTOM_RIGHT("Bottom Right", 2, 2);

    fun snap(dx: Int, dy: Int): ClockAnchor {
        val nextCol = (col + dx).coerceIn(0, 2)
        val nextRow = (row + dy).coerceIn(0, 2)
        return entries.first { it.col == nextCol && it.row == nextRow }
    }
}

data class LockClockStyle(
    val depthMode: ClockDepthMode = ClockDepthMode.BEHIND,
    val layout: ClockLayout = ClockLayout.HORIZONTAL,
    val font: ClockFont = ClockFont.BOLD,
    val colorPreset: ClockColorPreset = ClockColorPreset.LIQUID_GLASS,
    val anchor: ClockAnchor = ClockAnchor.TOP_CENTER,
    val offsetXNorm: Float = 0f,
    val offsetYNorm: Float = 0f,
    val scale: Float = 1.0f,
    val showDate: Boolean = true,
    val showMediaPlayer: Boolean = true
)

class LockClockStyleStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): LockClockStyle {
        val migrated = prefs.getBoolean(KEY_GLASS_DEFAULT_MIGRATED, false)
        val colorPreset = if (!migrated) {
            prefs.edit()
                .putString(KEY_COLOR, ClockColorPreset.LIQUID_GLASS.name)
                .putBoolean(KEY_GLASS_DEFAULT_MIGRATED, true)
                .apply()
            ClockColorPreset.LIQUID_GLASS
        } else {
            enumOrDefault(prefs.getString(KEY_COLOR, null), ClockColorPreset.LIQUID_GLASS)
        }
        return LockClockStyle(
            depthMode = enumOrDefault(prefs.getString(KEY_DEPTH_MODE, null), ClockDepthMode.BEHIND),
            layout = enumOrDefault(prefs.getString(KEY_LAYOUT, null), ClockLayout.HORIZONTAL),
            font = enumOrDefault(prefs.getString(KEY_FONT, null), ClockFont.BOLD),
            colorPreset = colorPreset,
            anchor = enumOrDefault(prefs.getString(KEY_ANCHOR, null), ClockAnchor.TOP_CENTER),
            offsetXNorm = prefs.getFloat(KEY_OFFSET_X, 0f).coerceIn(-0.4f, 0.4f),
            offsetYNorm = prefs.getFloat(KEY_OFFSET_Y, 0f).coerceIn(-0.3f, 0.45f),
            scale = prefs.getFloat(KEY_SCALE, 1.0f).coerceIn(0.65f, 1.45f),
            showDate = prefs.getBoolean(KEY_SHOW_DATE, true),
            showMediaPlayer = prefs.getBoolean(KEY_SHOW_MEDIA_PLAYER, true)
        )
    }

    fun save(style: LockClockStyle) {
        prefs.edit()
            .putString(KEY_DEPTH_MODE, style.depthMode.name)
            .putString(KEY_LAYOUT, style.layout.name)
            .putString(KEY_FONT, style.font.name)
            .putString(KEY_COLOR, style.colorPreset.name)
            .putString(KEY_ANCHOR, style.anchor.name)
            .putFloat(KEY_OFFSET_X, style.offsetXNorm.coerceIn(-0.4f, 0.4f))
            .putFloat(KEY_OFFSET_Y, style.offsetYNorm.coerceIn(-0.3f, 0.45f))
            .putFloat(KEY_SCALE, style.scale.coerceIn(0.65f, 1.45f))
            .putBoolean(KEY_SHOW_DATE, style.showDate)
            .putBoolean(KEY_SHOW_MEDIA_PLAYER, style.showMediaPlayer)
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
        private const val PREFS_NAME = "projector_clock_style_prefs"
        private const val KEY_DEPTH_MODE = "depth_mode"
        private const val KEY_LAYOUT = "layout"
        private const val KEY_FONT = "font"
        private const val KEY_COLOR = "color_preset"
        private const val KEY_ANCHOR = "anchor"
        private const val KEY_OFFSET_X = "offset_x"
        private const val KEY_OFFSET_Y = "offset_y"
        private const val KEY_SCALE = "scale"
        private const val KEY_SHOW_DATE = "show_date"
        private const val KEY_SHOW_MEDIA_PLAYER = "show_media_player"
        private const val KEY_GLASS_DEFAULT_MIGRATED = "glass_default_migrated_v2"
    }
}
