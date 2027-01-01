package com.projector.launcher.core.color

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.TimeZone

enum class RoomMode(val label: String, val preset: RoomPreset?) {
    AUTO("Auto", null),
    DARK("Dark", RoomPreset.DARK),
    DIM("Dim", RoomPreset.DIM),
    BRIGHT("Bright", RoomPreset.BRIGHT)
}

data class ColorStatus(
    val calibrated: Boolean = false,
    val enabled: Boolean = true,
    val roomMode: RoomMode = RoomMode.AUTO,
    val room: Float = RoomPreset.DIM.ratio,
    val hasLightSensor: Boolean = false,
    val systemWide: Boolean = false
)

/**
 * Keeps the calibrated color correct all the time. The room light comes from the light sensor when
 * there is one, otherwise from measured readings and the position of the sun.
 */
class ColorManager private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = appContext.getSharedPreferences("projector_color", Context.MODE_PRIVATE)
    private val sink = SystemColorSink(appContext)
    private val sensorManager = appContext.getSystemService(SensorManager::class.java)
    private val lightSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)

    var profile: ColorProfile = ColorProfile()
        private set
    private var readings: List<RoomReading> = emptyList()
    private var anchorLux: Float? = null
    private var anchorRoom = RoomPreset.DIM.ratio
    private var smoothLux: Float? = null
    private var previewing = false

    private val target = MutableStateFlow(RgbTransform.IDENTITY)
    private val _transform = MutableStateFlow(RgbTransform.IDENTITY)

    /** The transform on screen right now; it glides to new room conditions. */
    val transform: StateFlow<RgbTransform> = _transform.asStateFlow()

    private val _status = MutableStateFlow(ColorStatus(hasLightSensor = lightSensor != null))
    val status: StateFlow<ColorStatus> = _status.asStateFlow()

    private val lightListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val lux = event.values.firstOrNull()?.takeIf { it.isFinite() && it >= 0f } ?: return
            val previous = smoothLux
            smoothLux = if (previous == null) lux else previous + (lux - previous) * 0.15f
            if (previous == null) refreshRoom()
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    init {
        load()
        lightSensor?.let { sensorManager?.registerListener(lightListener, it, SensorManager.SENSOR_DELAY_NORMAL) }
        refreshRoom(force = true)
        _transform.value = target.value
        scope.launch { target.collectLatest { glideTo(it) } }
        scope.launch {
            while (true) {
                delay(if (lightSensor != null) SENSOR_POLL_MS else MODEL_POLL_MS)
                refreshRoom()
            }
        }
        scope.launch {
            _transform.collect { value -> withContext(Dispatchers.IO) { sink.write(value) } }
        }
        scope.launch {
            while (true) {
                val active = withContext(Dispatchers.IO) { sink.isActive() }
                if (active != _status.value.systemWide) {
                    _status.value = _status.value.copy(systemWide = active)
                }
                delay(STATUS_POLL_MS)
            }
        }
        scope.launch { if (!withContext(Dispatchers.IO) { sink.isActive() }) sink.tryStartWithRoot() }
    }

    fun setEnabled(enabled: Boolean) {
        _status.value = _status.value.copy(enabled = enabled)
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
        updateTarget()
    }

    fun cycleRoomMode() {
        val modes = RoomMode.entries
        val next = modes[(_status.value.roomMode.ordinal + 1) % modes.size]
        _status.value = _status.value.copy(roomMode = next)
        prefs.edit().putString(KEY_MODE, next.name).apply()
        refreshRoom(force = true)
    }

    /** Shows a wizard step immediately, without room adaptation on top. */
    fun preview(transform: RgbTransform) {
        previewing = true
        // Current value first: the glide then finds nothing to do, and a running one is cancelled.
        _transform.value = transform
        target.value = transform
    }

    fun endPreview() {
        previewing = false
        refreshRoom(force = true)
    }

    fun saveCalibration(newProfile: ColorProfile) {
        profile = newProfile.sanitized()
        _status.value = _status.value.copy(calibrated = true, enabled = true)
        addReading(profile.roomLight)
    }

    /** Teaches the adaptation how bright the room is now. */
    fun addReading(room: Float) {
        readings = (readings + RoomReading(currentSun(), room)).takeLast(MAX_READINGS)
        anchorLux = smoothLux
        anchorRoom = room
        _status.value = _status.value.copy(roomMode = RoomMode.AUTO)
        save()
        refreshRoom(force = true)
    }

    private fun refreshRoom(force: Boolean = false) {
        val s = _status.value
        val lux = smoothLux
        val room = s.roomMode.preset?.ratio
            ?: lux?.let { LuxModel.room(it, anchorLux, anchorRoom) }
            ?: DaylightModel.predict(readings, currentSun())
            ?: profile.roomLight
        if (force || LuxModel.isRealChange(s.room, room)) {
            _status.value = s.copy(room = room)
            updateTarget()
        }
    }

    private fun updateTarget() {
        if (previewing) return
        val s = _status.value
        target.value = if (s.calibrated && s.enabled) ColorMath.transform(profile, s.room) else RgbTransform.IDENTITY
    }

    private suspend fun glideTo(goal: RgbTransform) {
        val start = _transform.value
        if (start.distance(goal) < 0.0005f) {
            _transform.value = goal
            return
        }
        for (i in 1..GLIDE_STEPS) {
            delay(GLIDE_STEP_MS)
            _transform.value = if (i == GLIDE_STEPS) goal else start.lerp(goal, i / GLIDE_STEPS.toFloat())
        }
    }

    private fun currentSun(): Float {
        val now = System.currentTimeMillis()
        val (lat, lon) = lastLocation()
            ?: (DEFAULT_LATITUDE to TimeZone.getDefault().rawOffset / 3_600_000.0 * 15.0)
        return DaylightModel.sunFactor(now, lat, lon)
    }

    /** Uses a location Android already has; never asks for a new fix. */
    private fun lastLocation(): Pair<Double, Double>? {
        val granted = appContext.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return null
        return try {
            val lm = appContext.getSystemService(LocationManager::class.java) ?: return null
            lm.getProviders(true).firstNotNullOfOrNull { lm.getLastKnownLocation(it) }
                ?.let { it.latitude to it.longitude }
        } catch (_: SecurityException) {
            null
        }
    }

    private fun save() {
        val json = JSONObject()
            .put("warmth", profile.warmth.toDouble())
            .put("tint", profile.tint.toDouble())
            .put("blackLift", profile.blackLift.toDouble())
            .put("whiteLevel", profile.whiteLevel.toDouble())
            .put("saturation", profile.saturation.toDouble())
            .put("roomLight", profile.roomLight.toDouble())
            .put("anchorRoom", anchorRoom.toDouble())
            .put("readings", JSONArray().apply {
                readings.forEach { put(JSONArray().put(it.sun.toDouble()).put(it.room.toDouble())) }
            })
        anchorLux?.let { json.put("anchorLux", it.toDouble()) }
        prefs.edit()
            .putString(KEY_DATA, json.toString())
            .putBoolean(KEY_CALIBRATED, _status.value.calibrated)
            .putBoolean(KEY_ENABLED, _status.value.enabled)
            .putString(KEY_MODE, _status.value.roomMode.name)
            .apply()
    }

    private fun load() {
        val mode = prefs.getString(KEY_MODE, null)
        _status.value = _status.value.copy(
            calibrated = prefs.getBoolean(KEY_CALIBRATED, false),
            enabled = prefs.getBoolean(KEY_ENABLED, true),
            roomMode = RoomMode.entries.firstOrNull { it.name == mode } ?: RoomMode.AUTO
        )
        val raw = prefs.getString(KEY_DATA, null) ?: return
        try {
            val json = JSONObject(raw)
            fun float(key: String, default: Float) = json.optDouble(key, default.toDouble()).toFloat()
            profile = ColorProfile(
                warmth = float("warmth", 0f),
                tint = float("tint", 0f),
                blackLift = float("blackLift", 0f),
                whiteLevel = float("whiteLevel", 1f),
                saturation = float("saturation", 1f),
                roomLight = float("roomLight", RoomPreset.DIM.ratio)
            ).sanitized()
            anchorRoom = float("anchorRoom", profile.roomLight)
            anchorLux = if (json.has("anchorLux")) float("anchorLux", 0f) else null
            val list = json.optJSONArray("readings") ?: JSONArray()
            readings = (0 until list.length()).map { i ->
                val pair = list.getJSONArray(i)
                RoomReading(pair.getDouble(0).toFloat(), pair.getDouble(1).toFloat())
            }
        } catch (_: JSONException) {
            _status.value = _status.value.copy(calibrated = false)
        }
    }

    companion object {
        private const val KEY_DATA = "data"
        private const val KEY_CALIBRATED = "calibrated"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_MODE = "room_mode"
        private const val MAX_READINGS = 12
        private const val DEFAULT_LATITUDE = 45.0
        private const val SENSOR_POLL_MS = 3_000L
        private const val MODEL_POLL_MS = 60_000L
        private const val STATUS_POLL_MS = 5_000L
        private const val GLIDE_STEPS = 20
        private const val GLIDE_STEP_MS = 200L

        @Volatile
        private var instance: ColorManager? = null

        fun get(context: Context): ColorManager = instance ?: synchronized(this) {
            instance ?: ColorManager(context).also { instance = it }
        }
    }
}
