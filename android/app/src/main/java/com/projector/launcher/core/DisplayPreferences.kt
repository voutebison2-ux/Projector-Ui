package com.projector.launcher.core

import android.content.Context

enum class AppThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light")
}

enum class AppLanguage(val code: String, val label: String) {
    ENGLISH("en", "English"),
    FRENCH("fr", "Français")
}

enum class InterfaceStyle(val label: String) {
    LIQUID_GLASS("Liquid Glass"),
    CLEAN_MATTE("Clean Matte (Recs)")
}

enum class SeriesBackdropMode(val label: String) {
    DEPTH_DETACHED("3D Detached"),
    WATER_RIPPLE("Liquid Ripple"),
    STATIC("Static")
}

enum class AppIconStyle(val label: String) {
    ORIGINAL("Original"),
    AUTO_BW("Auto Pure B&W"),
    WHITE_BW("Pure White B&W"),
    BLACK_BW("Pure Black B&W")
}

enum class ScreensaverMode(val label: String) {
    OFF("Off"),
    FLOATING_CLOCK("Floating Clock"),
    AMBIENT_DROPLETS("Liquid Ripples"),
    PHOTO_FRAME("Photo Slideshow")
}

data class DisplayPrefs(
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val interfaceStyle: InterfaceStyle = InterfaceStyle.LIQUID_GLASS,
    val seriesBackdropMode: SeriesBackdropMode = SeriesBackdropMode.DEPTH_DETACHED,
    val iconStyle: AppIconStyle = AppIconStyle.ORIGINAL,
    val showWeatherPill: Boolean = false,
    val uiSoundsEnabled: Boolean = true,
    val screensaverMode: ScreensaverMode = ScreensaverMode.OFF
)

class DisplayPrefsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): DisplayPrefs {
        return DisplayPrefs(
            themeMode = enumOrDefault(prefs.getString(KEY_THEME_MODE, null), AppThemeMode.DARK),
            language = enumOrDefault(prefs.getString(KEY_LANGUAGE, null), AppLanguage.ENGLISH),
            interfaceStyle = enumOrDefault(prefs.getString(KEY_INTERFACE_STYLE, null), InterfaceStyle.LIQUID_GLASS),
            seriesBackdropMode = enumOrDefault(prefs.getString(KEY_SERIES_MODE, null), SeriesBackdropMode.DEPTH_DETACHED),
            iconStyle = enumOrDefault(prefs.getString(KEY_ICON_STYLE, null), AppIconStyle.ORIGINAL),
            showWeatherPill = prefs.getBoolean(KEY_WEATHER_PILL, false),
            uiSoundsEnabled = prefs.getBoolean(KEY_UI_SOUNDS, true),
            screensaverMode = enumOrDefault(prefs.getString(KEY_SCREENSAVER_MODE, null), ScreensaverMode.OFF)
        )
    }

    fun save(value: DisplayPrefs) {
        prefs.edit()
            .putString(KEY_THEME_MODE, value.themeMode.name)
            .putString(KEY_LANGUAGE, value.language.name)
            .putString(KEY_INTERFACE_STYLE, value.interfaceStyle.name)
            .putString(KEY_SERIES_MODE, value.seriesBackdropMode.name)
            .putString(KEY_ICON_STYLE, value.iconStyle.name)
            .putBoolean(KEY_WEATHER_PILL, value.showWeatherPill)
            .putBoolean(KEY_UI_SOUNDS, value.uiSoundsEnabled)
            .putString(KEY_SCREENSAVER_MODE, value.screensaverMode.name)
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
        private const val PREFS_NAME = "projector_display_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LANGUAGE = "app_language"
        private const val KEY_INTERFACE_STYLE = "interface_style"
        private const val KEY_SERIES_MODE = "series_backdrop_mode"
        private const val KEY_ICON_STYLE = "icon_style"
        private const val KEY_WEATHER_PILL = "show_weather_pill"
        private const val KEY_UI_SOUNDS = "ui_sounds_enabled"
        private const val KEY_SCREENSAVER_MODE = "screensaver_mode"
    }
}
