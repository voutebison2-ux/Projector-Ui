package com.projector.launcher.core.lock

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ProximityEvaluator {
    fun isPhoneNearby(
        lastRssiDbm: Int?,
        thresholdDbm: Int,
        lastSeenMs: Long,
        nowMs: Long,
        maxAgeMs: Long = 15_000L
    ): Boolean {
        if (lastRssiDbm == null) return false
        val age = nowMs - lastSeenMs
        return lastRssiDbm >= thresholdDbm && age in 0L..maxAgeMs
    }

    fun canAutoUnlock(
        isNearby: Boolean,
        enabled: Boolean,
        manualLockCooldownUntilMs: Long,
        nowMs: Long
    ): Boolean {
        if (!enabled || !isNearby) return false
        return nowMs >= manualLockCooldownUntilMs
    }
}

data class ProximityState(
    val enabled: Boolean = false,
    val trustedAddress: String? = null,
    val trustedName: String? = null,
    val thresholdDbm: Int = -70,
    val lastRssiDbm: Int? = null,
    val isNearby: Boolean = false,
    val statusText: String = "Off"
)

/**
 * Monitors a designated trusted paired phone via Bluetooth/BLE RSSI while on the Lock Screen.
 * When the phone comes within [thresholdDbm], triggers [onAutoUnlockTriggered].
 * Includes a safe emulator simulation helper ([simulateNearbyPhone]).
 */
class PhoneProximityController(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val btManager = appContext.getSystemService(BluetoothManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    var onAutoUnlockTriggered: (() -> Unit)? = null

    private var monitoring = false
    private var lastRssiDbm: Int? = null
    private var lastSeenMs: Long = 0L
    private var manualLockCooldownUntilMs: Long = 0L
    private var bleScanning = false
    private var lastBleScanStartMs = 0L

    private val _state = MutableStateFlow(buildState(nowMs = SystemClock.elapsedRealtime()))
    val state: StateFlow<ProximityState> = _state.asStateFlow()

    private val bleCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            val res = result ?: return
            val addr = res.device?.address ?: return
            onRssiReading(addr, res.rssi)
        }
    }

    private val watchdogTick = object : Runnable {
        override fun run() {
            if (!monitoring) return
            evaluateAndEmit()
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS)
        }
    }

    private val deferredUnlockCheck = Runnable {
        if (monitoring) evaluateAndEmit()
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        evaluateAndEmit()
    }

    fun toggleEnabled(): Boolean {
        val next = !isEnabled()
        setEnabled(next)
        return next
    }

    fun setTrustedDevice(address: String?, name: String?) {
        prefs.edit().apply {
            if (address.isNullOrBlank()) {
                remove(KEY_TRUSTED_ADDR)
                remove(KEY_TRUSTED_NAME)
            } else {
                putString(KEY_TRUSTED_ADDR, address)
                putString(KEY_TRUSTED_NAME, name?.takeIf { it.isNotBlank() } ?: address)
            }
        }.apply()
        lastRssiDbm = null
        lastSeenMs = 0L
        evaluateAndEmit()
    }

    fun cycleThresholdDbm(): Int {
        val current = getThresholdDbm()
        val idx = THRESHOLD_PRESETS.indexOfFirst { it == current }
        val next = THRESHOLD_PRESETS[(idx + 1) % THRESHOLD_PRESETS.size]
        prefs.edit().putInt(KEY_THRESHOLD_DBM, next).apply()
        evaluateAndEmit()
        return next
    }

    fun thresholdLabel(dbm: Int = getThresholdDbm()): String = when {
        dbm >= -62 -> "Near ($dbm dBm)"
        dbm >= -70 -> "Medium ($dbm dBm)"
        else -> "Room ($dbm dBm)"
    }

    /**
     * Suppresses immediate auto-unlock for 8 seconds after user explicitly clicks Lock Screen.
     */
    fun notifyManualLock() {
        manualLockCooldownUntilMs = SystemClock.elapsedRealtime() + MANUAL_LOCK_COOLDOWN_MS
        handler.removeCallbacks(deferredUnlockCheck)
        handler.postDelayed(deferredUnlockCheck, MANUAL_LOCK_COOLDOWN_MS + 200L)
        evaluateAndEmit()
    }

    fun startMonitoring() {
        if (monitoring) return
        monitoring = true
        startBleScanSafe()
        handler.removeCallbacks(watchdogTick)
        handler.postDelayed(watchdogTick, WATCHDOG_INTERVAL_MS)
        evaluateAndEmit()
    }

    fun stopMonitoring() {
        if (!monitoring) return
        monitoring = false
        handler.removeCallbacks(watchdogTick)
        handler.removeCallbacks(deferredUnlockCheck)
        stopBleScanSafe()
    }

    fun onRssiReading(address: String, rssiDbm: Int) {
        val trusted = prefs.getString(KEY_TRUSTED_ADDR, null) ?: return
        if (!address.equals(trusted, ignoreCase = true)) return
        lastRssiDbm = rssiDbm
        lastSeenMs = SystemClock.elapsedRealtime()
        evaluateAndEmit()
    }

    /**
     * Allows testing proximity auto-unlock on the Android TV emulator (which lacks a real BT radio).
     */
    fun simulateNearbyPhone(rssiDbm: Int = -58) {
        manualLockCooldownUntilMs = 0L
        lastRssiDbm = rssiDbm
        lastSeenMs = SystemClock.elapsedRealtime()
        if (!isEnabled()) {
            prefs.edit().putBoolean(KEY_ENABLED, true).apply()
        }
        evaluateAndEmit(allowUnpairedSimulation = true)
    }

    fun clearSimulatedProximity() {
        lastRssiDbm = null
        lastSeenMs = 0L
        evaluateAndEmit()
    }

    private fun evaluateAndEmit(allowUnpairedSimulation: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        val next = buildState(now, allowUnpairedSimulation)
        _state.value = next

        val canUnlock = ProximityEvaluator.canAutoUnlock(
            isNearby = next.isNearby,
            enabled = next.enabled,
            manualLockCooldownUntilMs = manualLockCooldownUntilMs,
            nowMs = now
        )
        if (monitoring && canUnlock) {
            onAutoUnlockTriggered?.invoke()
        }
    }

    private fun buildState(nowMs: Long, allowUnpairedSimulation: Boolean = false): ProximityState {
        val enabled = isEnabled()
        val addr = prefs.getString(KEY_TRUSTED_ADDR, null)
        val name = prefs.getString(KEY_TRUSTED_NAME, null)
        val threshold = getThresholdDbm()
        val hasTrusted = !addr.isNullOrBlank() || allowUnpairedSimulation
        val nearby = enabled && hasTrusted && ProximityEvaluator.isPhoneNearby(
            lastRssiDbm = lastRssiDbm,
            thresholdDbm = threshold,
            lastSeenMs = lastSeenMs,
            nowMs = nowMs
        )

        val status = when {
            !enabled -> "Off"
            addr.isNullOrBlank() && !nearby -> "Pick a trusted phone in Bluetooth"
            nearby && nowMs < manualLockCooldownUntilMs ->
                "Phone nearby (${lastRssiDbm} dBm) · Cooldown"
            nearby ->
                "Phone nearby (${lastRssiDbm} dBm) · Unlocking…"
            lastRssiDbm != null ->
                "Out of range (${lastRssiDbm} dBm < $threshold)"
            else ->
                "Watching for ${name ?: "phone"}"
        }

        return ProximityState(
            enabled = enabled,
            trustedAddress = addr,
            trustedName = name,
            thresholdDbm = threshold,
            lastRssiDbm = lastRssiDbm,
            isNearby = nearby,
            statusText = status
        )
    }

    @SuppressLint("MissingPermission")
    private fun startBleScanSafe() {
        if (!isEnabled() || bleScanning) return
        val now = SystemClock.elapsedRealtime()
        if (lastBleScanStartMs != 0L && now - lastBleScanStartMs < BLE_SCAN_COOLDOWN_MS) return
        val adapter = btManager?.adapter ?: return
        try {
            if (!adapter.isEnabled) return
            val scanner = adapter.bluetoothLeScanner ?: return
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                .build()
            scanner.startScan(null, settings, bleCallback)
            bleScanning = true
            lastBleScanStartMs = now
        } catch (_: SecurityException) {
            bleScanning = false
        } catch (_: Exception) {
            bleScanning = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScanSafe() {
        if (!bleScanning) return
        bleScanning = false
        try {
            btManager?.adapter?.bluetoothLeScanner?.stopScan(bleCallback)
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun isEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)
    private fun getThresholdDbm(): Int = prefs.getInt(KEY_THRESHOLD_DBM, DEFAULT_THRESHOLD_DBM)

    companion object {
        private const val PREFS_NAME = "projector_proximity_prefs"
        private const val KEY_ENABLED = "prox_enabled"
        private const val KEY_TRUSTED_ADDR = "prox_trusted_addr"
        private const val KEY_TRUSTED_NAME = "prox_trusted_name"
        private const val KEY_THRESHOLD_DBM = "prox_threshold_dbm"
        private const val DEFAULT_THRESHOLD_DBM = -70
        private val THRESHOLD_PRESETS = listOf(-62, -70, -78)
        private const val MANUAL_LOCK_COOLDOWN_MS = 8_000L
        private const val WATCHDOG_INTERVAL_MS = 2_000L
        private const val BLE_SCAN_COOLDOWN_MS = 10_000L
    }
}
