package com.projector.launcher.core.color

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** One known room state: how much sun there was ([sun], 0..1) and the light on the screen. */
data class RoomReading(val sun: Float, val room: Float)

/** Estimates room light without a sensor: steady lamps plus daylight that follows the sun. */
object DaylightModel {

    /** Sine of the sun's elevation, clamped to 0 below the horizon. */
    fun sunFactor(timeMs: Long, latitude: Double, longitude: Double): Float {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = timeMs }
        val day = cal.get(Calendar.DAY_OF_YEAR)
        val utcHours = cal.get(Calendar.HOUR_OF_DAY) + cal.get(Calendar.MINUTE) / 60.0
        val declination = -23.44 * PI / 180 * cos(2 * PI * (day + 10) / 365.0)
        val hourAngle = (utcHours + longitude / 15.0 - 12.0) * PI / 12
        val lat = latitude * PI / 180
        val s = sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle)
        return s.coerceIn(0.0, 1.0).toFloat()
    }

    /** Predicts room light for [sun] with a non-negative least-squares fit of the readings. */
    fun predict(readings: List<RoomReading>, sun: Float): Float? {
        if (readings.isEmpty()) return null
        val n = readings.size
        val meanSun = readings.sumOf { it.sun.toDouble() } / n
        val meanRoom = readings.sumOf { it.room.toDouble() } / n
        val spread = readings.sumOf { (it.sun - meanSun) * (it.sun - meanSun) }

        var daylight: Double
        var lamps: Double
        if (spread < 0.01) {
            // All taken under the same sun: treat daytime light as daylight, night light as lamps.
            if (meanSun > 0.05) {
                lamps = min(meanRoom, RoomPreset.DARK.ratio.toDouble())
                daylight = (meanRoom - lamps) / meanSun
            } else {
                lamps = meanRoom
                daylight = 0.0
            }
        } else {
            daylight = readings.sumOf { (it.sun - meanSun) * (it.room - meanRoom) } / spread
            lamps = meanRoom - daylight * meanSun
            if (daylight < 0) {
                daylight = 0.0
                lamps = meanRoom
            } else if (lamps < 0) {
                lamps = 0.0
                daylight = readings.sumOf { it.sun.toDouble() * it.room } /
                    readings.sumOf { it.sun.toDouble() * it.sun }
            }
        }
        return (lamps + daylight * sun).toFloat().coerceIn(0f, ColorMath.MAX_ROOM)
    }
}

/** Converts a lux sensor to a room-light ratio, anchored to the reading taken at calibration. */
object LuxModel {
    private const val MIN_ANCHOR_LUX = 5f

    // Typical home projector: white puts roughly 400 lux on the screen.
    private const val TYPICAL_WHITE_LUX = 400f

    fun room(lux: Float, anchorLux: Float?, anchorRoom: Float): Float {
        val value = when {
            anchorLux == null -> lux / TYPICAL_WHITE_LUX
            anchorLux >= MIN_ANCHOR_LUX -> anchorRoom * lux / anchorLux
            else -> anchorRoom + (lux - anchorLux) / TYPICAL_WHITE_LUX
        }
        return value.coerceIn(0f, ColorMath.MAX_ROOM)
    }

    /** Ignores flicker from the picture itself; only a clear change in the room counts. */
    fun isRealChange(from: Float, to: Float): Boolean = abs(to - from) > 0.01f + from * 0.15f
}
