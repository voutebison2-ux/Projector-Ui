package com.projector.launcher.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address

data class WifiNetworkItem(
    val ssid: String,
    val levelPercent: Int,
    val secured: Boolean,
    val connected: Boolean
)

data class BtDeviceItem(
    val name: String,
    val address: String,
    val bonded: Boolean,
    val typeLabel: String
)

/**
 * 100% in-app Wi-Fi and Bluetooth management so users never have to leave PIC
 * to inspect networks, enter Wi-Fi passwords, scan nearby BT devices, or pair remotes/speakers.
 */
class InAppNetworkBluetoothController(context: Context) {

    private val appContext = context.applicationContext
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val btManager = appContext.getSystemService(BluetoothManager::class.java)

    private val _wifiNetworks = MutableStateFlow<List<WifiNetworkItem>>(emptyList())
    val wifiNetworks: StateFlow<List<WifiNetworkItem>> = _wifiNetworks.asStateFlow()

    private val _wifiSummary = MutableStateFlow("Wi-Fi: --")
    val wifiSummary: StateFlow<String> = _wifiSummary.asStateFlow()

    private val _btDevices = MutableStateFlow<List<BtDeviceItem>>(emptyList())
    val btDevices: StateFlow<List<BtDeviceItem>> = _btDevices.asStateFlow()

    private val _btStatus = MutableStateFlow("Bluetooth: --")
    val btStatus: StateFlow<String> = _btStatus.asStateFlow()

    var onDeviceRssi: ((address: String, rssi: Int) -> Unit)? = null

    private val discoveredBt = linkedMapOf<String, BtDeviceItem>()
    private var receiverRegistered = false
    private var lastWifiAutoScanMs = 0L
    private var lastBtAutoScanMs = 0L

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context?, intent: Intent?) {
            when (intent?.action) {
                WifiManager.SCAN_RESULTS_AVAILABLE_ACTION -> refreshWifiResults()
                BluetoothDevice.ACTION_FOUND -> {
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null) {
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                        if (rssi != Short.MIN_VALUE.toInt()) {
                            onDeviceRssi?.invoke(device.address, rssi)
                        }
                        addDiscoveredBt(device)
                        emitBtList()
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothAdapter.ACTION_STATE_CHANGED -> refreshBluetooth()
            }
        }
    }

    fun start() {
        if (receiverRegistered) return
        receiverRegistered = true
        val filter = IntentFilter().apply {
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(receiver, filter)
        }
        refreshWifiResults()
        refreshBluetooth()
    }

    fun stop() {
        if (!receiverRegistered) return
        receiverRegistered = false
        try {
            appContext.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // already unregistered
        }
    }

    @SuppressLint("MissingPermission")
    fun scanWifi(): String {
        val wm = wifiManager ?: return "Wi-Fi hardware unavailable"
        if (!wm.isWifiEnabled) {
            return "Wi-Fi is currently turned off"
        }
        return try {
            lastWifiAutoScanMs = SystemClock.elapsedRealtime()
            @Suppress("DEPRECATION")
            val started = wm.startScan()
            refreshWifiResults()
            if (started) "Scanning nearby Wi-Fi networks…" else "Showing cached Wi-Fi networks"
        } catch (_: SecurityException) {
            "Grant Location permission to scan Wi-Fi inside PIC"
        }
    }

    fun autoScanWifiIfDue(minIntervalMs: Long = 15_000L): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (lastWifiAutoScanMs != 0L && now - lastWifiAutoScanMs < minIntervalMs) {
            refreshWifiResults()
            return false
        }
        val wm = wifiManager ?: return false
        if (!wm.isWifiEnabled) return false
        scanWifi()
        return true
    }

    @SuppressLint("MissingPermission")
    fun refreshWifiResults() {
        val wm = wifiManager ?: run {
            _wifiSummary.value = "Wi-Fi unavailable"
            return
        }
        val currentSsid = try {
            @Suppress("DEPRECATION")
            wm.connectionInfo?.ssid?.trim('"')?.takeIf { it.isNotBlank() && it != "<unknown ssid>" }
        } catch (_: SecurityException) {
            null
        }
        val ip = readIpv4Address()
        _wifiSummary.value = when {
            !wm.isWifiEnabled -> "Wi-Fi: Off"
            currentSsid != null && ip != null -> "Connected: $currentSsid ($ip)"
            currentSsid != null -> "Connected: $currentSsid"
            ip != null -> "Connected ($ip)"
            else -> "Wi-Fi: On (Not connected)"
        }

        val results = try {
            wm.scanResults ?: emptyList()
        } catch (_: SecurityException) {
            emptyList()
        }

        val bestBySsid = linkedMapOf<String, WifiNetworkItem>()
        for (res in results) {
            @Suppress("DEPRECATION")
            val ssid = res.SSID?.trim() ?: continue
            if (ssid.isEmpty()) continue
            val pct = WifiManager.calculateSignalLevel(res.level, 100).coerceIn(0, 100)
            val caps = res.capabilities ?: ""
            val secured = caps.contains("WPA") || caps.contains("WEP") || caps.contains("SAE")
            val item = WifiNetworkItem(
                ssid = ssid,
                levelPercent = pct,
                secured = secured,
                connected = ssid == currentSsid
            )
            val existing = bestBySsid[ssid]
            if (existing == null || item.levelPercent > existing.levelPercent) {
                bestBySsid[ssid] = item
            }
        }
        _wifiNetworks.value = bestBySsid.values.sortedWith(
            compareByDescending<WifiNetworkItem> { it.connected }.thenByDescending { it.levelPercent }
        )
    }

    @SuppressLint("MissingPermission")
    fun connectWifi(ssid: String, password: String): String {
        val wm = wifiManager ?: return "Wi-Fi hardware unavailable"
        if (ssid.isBlank()) return "Select a network first"

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val builder = WifiNetworkSuggestion.Builder().setSsid(ssid)
                if (password.isNotEmpty()) {
                    builder.setWpa2Passphrase(password)
                }
                val status = wm.addNetworkSuggestions(listOf(builder.build()))
                when (status) {
                    WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS ->
                        "Requested connection to '$ssid' (saved in Wi-Fi)"
                    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE ->
                        "Network '$ssid' is already saved"
                    else -> "Wi-Fi suggestion status: $status"
                }
            } else {
                @Suppress("DEPRECATION")
                val cfg = WifiConfiguration().apply {
                    SSID = "\"$ssid\""
                    if (password.isNotEmpty()) {
                        preSharedKey = "\"$password\""
                    } else {
                        allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE)
                    }
                }
                @Suppress("DEPRECATION")
                val netId = wm.addNetwork(cfg)
                if (netId != -1) {
                    @Suppress("DEPRECATION")
                    wm.enableNetwork(netId, true)
                    "Connecting to '$ssid'…"
                } else {
                    "Could not save '$ssid'"
                }
            }
        } catch (_: SecurityException) {
            "Permission denied saving Wi-Fi network"
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBluetooth() {
        val adapter = btManager?.adapter
        if (adapter == null) {
            _btStatus.value = "Bluetooth unavailable"
            _btDevices.value = emptyList()
            return
        }
        val enabled = try {
            adapter.isEnabled
        } catch (_: SecurityException) {
            false
        }
        _btStatus.value = if (enabled) "Bluetooth: On" else "Bluetooth: Off"

        if (enabled) {
            try {
                adapter.bondedDevices?.forEach { addDiscoveredBt(it) }
            } catch (_: SecurityException) {
                // ignore until granted
            }
        }
        emitBtList()
    }

    @SuppressLint("MissingPermission")
    fun startBtScan(): String {
        val adapter = btManager?.adapter ?: return "Bluetooth hardware unavailable"
        return try {
            if (!adapter.isEnabled) return "Bluetooth is off"
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            lastBtAutoScanMs = SystemClock.elapsedRealtime()
            val ok = adapter.startDiscovery()
            refreshBluetooth()
            if (ok) "Scanning nearby Bluetooth devices…" else "Could not start Bluetooth scan"
        } catch (_: SecurityException) {
            "Grant Bluetooth permission to scan devices inside PIC"
        }
    }

    @SuppressLint("MissingPermission")
    fun autoScanBtIfDue(minIntervalMs: Long = 15_000L): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (lastBtAutoScanMs != 0L && now - lastBtAutoScanMs < minIntervalMs) {
            refreshBluetooth()
            return false
        }
        val adapter = btManager?.adapter ?: return false
        return try {
            if (!adapter.isEnabled || adapter.isDiscovering) return false
            startBtScan()
            true
        } catch (_: SecurityException) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopBtScan() {
        val adapter = btManager?.adapter ?: return
        try {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
        } catch (_: SecurityException) {
            // ignore
        }
    }

    @SuppressLint("MissingPermission")
    fun toggleBluetooth(): String {
        val adapter = btManager?.adapter ?: return "Bluetooth unavailable"
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "Android 13+ restricts direct BT power toggle — use remote pairing below"
            } else {
                @Suppress("DEPRECATION")
                if (adapter.isEnabled) {
                    adapter.disable()
                    "Turning Bluetooth off…"
                } else {
                    adapter.enable()
                    "Turning Bluetooth on…"
                }
            }
        } catch (_: SecurityException) {
            "Permission denied toggling Bluetooth"
        }
    }

    @SuppressLint("MissingPermission")
    fun pairDevice(address: String): String {
        val adapter = btManager?.adapter ?: return "Bluetooth unavailable"
        return try {
            val device = adapter.getRemoteDevice(address)
            if (device.bondState == BluetoothDevice.BOND_BONDED) {
                "${device.name ?: address} is already paired"
            } else {
                val started = device.createBond()
                if (started) "Pairing with ${device.name ?: address}…" else "Pairing request failed"
            }
        } catch (_: SecurityException) {
            "Grant Bluetooth Connect permission to pair"
        } catch (_: IllegalArgumentException) {
            "Invalid Bluetooth address"
        }
    }

    @SuppressLint("MissingPermission")
    private fun addDiscoveredBt(device: BluetoothDevice) {
        val addr = device.address ?: return
        val name = try {
            device.name?.takeIf { it.isNotBlank() } ?: addr
        } catch (_: SecurityException) {
            addr
        }
        val bonded = try {
            device.bondState == BluetoothDevice.BOND_BONDED
        } catch (_: SecurityException) {
            false
        }
        discoveredBt[addr] = BtDeviceItem(
            name = name,
            address = addr,
            bonded = bonded,
            typeLabel = if (bonded) "Paired" else "Nearby"
        )
    }

    private fun emitBtList() {
        _btDevices.value = discoveredBt.values.sortedWith(
            compareByDescending<BtDeviceItem> { it.bonded }.thenBy { it.name.lowercase() }
        )
    }

    private fun readIpv4Address(): String? {
        val cm = appContext.getSystemService(ConnectivityManager::class.java) ?: return null
        val net = cm.activeNetwork ?: return null
        val props = cm.getLinkProperties(net) ?: return null
        return props.linkAddresses
            .map { it.address }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }
}
