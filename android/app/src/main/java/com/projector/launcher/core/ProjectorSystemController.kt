package com.projector.launcher.core

import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.provider.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ProjectorSystemController(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun openSettings(target: SettingsTarget): Boolean {
        val candidates = when (target) {
            SettingsTarget.WIFI -> listOf(
                Intent(Settings.ACTION_WIFI_SETTINGS),
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            SettingsTarget.BLUETOOTH -> listOf(
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            SettingsTarget.DISPLAY_KEYSTONE -> listOf(
                Intent(ACTION_PROJECTOR_KEYSTONE),
                Intent(ACTION_ALLWINNER_KEYSTONE),
                Intent(Settings.ACTION_DISPLAY_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            SettingsTarget.SOUND -> listOf(
                Intent(Settings.ACTION_SOUND_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            SettingsTarget.SYSTEM -> listOf(
                Intent(Settings.ACTION_SETTINGS)
            )
        }

        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: ActivityNotFoundException) {
                // Try next fallback candidate.
            } catch (_: SecurityException) {
                // Try next fallback candidate.
            }
        }
        return false
    }

    fun adjustVolume(direction: Int) {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    fun toggleMute() {
        val audio = context.getSystemService(AudioManager::class.java) ?: return
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)
    }

    fun getNightDimAlpha(): Float {
        return prefs.getFloat(KEY_NIGHT_DIM_ALPHA, 0f).coerceIn(0f, 0.75f)
    }

    fun setNightDimAlpha(alpha: Float): Float {
        val clamped = alpha.coerceIn(0f, 0.75f)
        prefs.edit().putFloat(KEY_NIGHT_DIM_ALPHA, clamped).apply()
        return clamped
    }

    fun cycleNightDimAlpha(): Float {
        val current = getNightDimAlpha()
        val idx = DIM_LEVELS.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
        val next = DIM_LEVELS[(idx + 1) % DIM_LEVELS.size]
        return setNightDimAlpha(next)
    }

    fun readMemorySummary(): Pair<Int, Int> {
        val am = context.getSystemService(ActivityManager::class.java) ?: return 0 to 0
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalMb = (info.totalMem / BYTES_PER_MB).toInt()
        val availMb = (info.availMem / BYTES_PER_MB).toInt()
        return (totalMb - availMb).coerceAtLeast(0) to totalMb
    }

    fun readSystemStatus(): SystemStatus {
        val timeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val (wifiConnected, wifiName) = readWifiState()
        val bluetoothEnabled = readBluetoothEnabled()
        val volumePercent = readVolumePercent()

        return SystemStatus(
            timeText = timeText,
            wifiConnected = wifiConnected,
            wifiName = wifiName,
            bluetoothEnabled = bluetoothEnabled,
            volumePercent = volumePercent
        )
    }

    private fun readWifiState(): Pair<Boolean, String?> {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false to null
        val network = cm.activeNetwork ?: return false to null
        val caps = cm.getNetworkCapabilities(network) ?: return false to null
        val connected = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (!connected) return false to null

        val ssid = try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            @Suppress("DEPRECATION")
            val raw = wm?.connectionInfo?.ssid
            raw?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } catch (_: SecurityException) {
            null
        }
        return true to ssid
    }

    private fun readBluetoothEnabled(): Boolean {
        return try {
            val bm = context.getSystemService(BluetoothManager::class.java)
            val adapter: BluetoothAdapter? = bm?.adapter
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun readVolumePercent(): Int {
        val audio = context.getSystemService(AudioManager::class.java) ?: return 0
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((current * 100f) / max).toInt().coerceIn(0, 100)
    }

    companion object {
        private const val PREFS_NAME = "projector_system_prefs"
        private const val KEY_NIGHT_DIM_ALPHA = "night_dim_alpha"
        private const val ACTION_PROJECTOR_KEYSTONE = "com.android.settings.KEYSTONE_SETTINGS"
        private const val ACTION_ALLWINNER_KEYSTONE = "com.softwinner.settings.keystone"
        private const val BYTES_PER_MB = 1024L * 1024L
        private val DIM_LEVELS = floatArrayOf(0f, 0.25f, 0.45f, 0.65f)
    }
}
