package com.projector.launcher.core

enum class AppCategory {
    STREAMING,
    MIRRORING,
    HDMI,
    MEDIA,
    UTILITY,
    OTHER
}

enum class SettingsTarget {
    WIFI,
    BLUETOOTH,
    DISPLAY_KEYSTONE,
    SOUND,
    SYSTEM
}

data class AppEntry(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val isTvApp: Boolean,
    val lastLaunchedAt: Long = 0L,
    val launchCount: Int = 0,
    val isPinned: Boolean = false
)

data class HdmiSource(
    val id: String,
    val label: String,
    val isConnected: Boolean,
    val fallbackPackage: String? = null
)

data class SystemStatus(
    val timeText: String,
    val wifiConnected: Boolean,
    val wifiName: String?,
    val bluetoothEnabled: Boolean,
    val volumePercent: Int
)

data class LauncherState(
    val apps: List<AppEntry> = emptyList(),
    val recentApps: List<AppEntry> = emptyList(),
    val mostUsedApps: List<AppEntry> = emptyList(),
    val highConfidenceApp: AppEntry? = null,
    val mirroringApp: AppEntry? = null,
    val hdmiSources: List<HdmiSource> = emptyList(),
    val status: SystemStatus = SystemStatus(
        timeText = "--:--",
        wifiConnected = false,
        wifiName = null,
        bluetoothEnabled = false,
        volumePercent = 0
    )
)
