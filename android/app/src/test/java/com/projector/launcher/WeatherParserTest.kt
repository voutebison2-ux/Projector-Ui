package com.projector.launcher

import com.projector.launcher.core.weather.WeatherParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherParserTest {

    @Test
    fun parsesClearWeatherAndRoundsTemp() {
        val json = """{"current_weather":{"temperature":21.6,"weathercode":0}}"""
        val snap = WeatherParser.parseOpenMeteo(json, "Paris", nowMs = 1234L)
        assertNotNull(snap)
        assertEquals(22, snap!!.tempC)
        assertEquals("☀", snap.icon)
        assertEquals("Clear", snap.condition)
        assertEquals("Paris", snap.city)
        assertEquals(1234L, snap.fetchedAtMs)
        assertEquals("☀ 22°C · Paris", snap.pillText())
        assertEquals("22°C", snap.minimalText())
    }

    @Test
    fun mapsRainSnowAndStormWmoCodes() {
        val rain = WeatherParser.parseOpenMeteo("""{"current_weather":{"temperature":11.2,"weathercode":61}}""", "London")
        assertEquals("🌧", rain!!.icon)
        assertEquals("Rain", rain.condition)

        val snow = WeatherParser.parseOpenMeteo("""{"current_weather":{"temperature":-2.4,"weathercode":73}}""", "Oslo")
        assertEquals(-2, snow!!.tempC)
        assertEquals("❄", snow.icon)
        assertEquals("Snow", snow.condition)

        val storm = WeatherParser.parseOpenMeteo("""{"current_weather":{"temperature":19.0,"weathercode":95}}""", "Miami")
        assertEquals("⛈", storm!!.icon)
        assertEquals("Storm", storm.condition)
    }

    @Test
    fun returnsNullOnMalformedOrIncompleteJson() {
        assertNull(WeatherParser.parseOpenMeteo("not-json", "Paris"))
        assertNull(WeatherParser.parseOpenMeteo("""{}""", "Paris"))
        assertNull(WeatherParser.parseOpenMeteo("""{"current_weather":{"weathercode":0}}""", "Paris"))
    }
}
