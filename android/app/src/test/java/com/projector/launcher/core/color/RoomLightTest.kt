package com.projector.launcher.core.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class RoomLightTest {

    private fun sun(time: String, lat: Double, lon: Double) =
        DaylightModel.sunFactor(Instant.parse(time).toEpochMilli(), lat, lon)

    @Test
    fun sunFollowsTimeSeasonAndPlace() {
        assertEquals(0f, sun("2027-06-21T00:00:00Z", 48.0, 0.0), 0f)
        val summer = sun("2027-06-21T12:00:00Z", 48.0, 0.0)
        val winter = sun("2027-12-21T12:00:00Z", 48.0, 0.0)
        assertEquals(0.91f, summer, 0.02f)
        assertEquals(0.32f, winter, 0.02f)
        assertTrue(sun("2027-06-21T12:00:00Z", 48.0, 180.0) < 0.01f)
    }

    @Test
    fun dayAndNightReadingsAreBothReproduced() {
        val readings = listOf(RoomReading(0f, 0.02f), RoomReading(0.6f, 0.32f))
        assertEquals(0.02f, DaylightModel.predict(readings, 0f)!!, 1e-4f)
        assertEquals(0.32f, DaylightModel.predict(readings, 0.6f)!!, 1e-4f)
        assertEquals(0.17f, DaylightModel.predict(readings, 0.3f)!!, 1e-4f)
    }

    @Test
    fun oneReadingIsReproducedAndDaytimeOneFadesAtNight() {
        val day = listOf(RoomReading(0.5f, 0.3f))
        assertEquals(0.3f, DaylightModel.predict(day, 0.5f)!!, 1e-4f)
        assertTrue(DaylightModel.predict(day, 0f)!! < 0.02f)
        assertNull(DaylightModel.predict(emptyList(), 0.5f))
    }

    @Test
    fun brighterAtNightNeverPredictsNegativeDaylight() {
        val readings = listOf(RoomReading(0f, 0.4f), RoomReading(0.6f, 0.1f))
        assertEquals(0.25f, DaylightModel.predict(readings, 0.3f)!!, 1e-4f)
    }

    @Test
    fun luxScalesFromTheAnchor() {
        assertEquals(0.2f, LuxModel.room(100f, 50f, 0.1f), 1e-5f)
        assertEquals(0.01f, LuxModel.room(1f, 1f, 0.01f), 1e-5f)
        assertEquals(0.25f, LuxModel.room(100f, null, 0.1f), 1e-5f)
    }
}
