package com.projector.launcher.core.sleep

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimerFormatterTest {

    @Test
    fun formatsSecondsMinutesAndHours() {
        assertEquals("00:00", SleepTimerController.formatRemaining(0))
        assertEquals("00:00", SleepTimerController.formatRemaining(-10))
        assertEquals("01:05", SleepTimerController.formatRemaining(65))
        assertEquals("1:01:01", SleepTimerController.formatRemaining(3661))
    }

    @Test
    fun cyclesPresetsInOrderAndWraps() {
        assertEquals(15, SleepTimerController.nextPreset(0))
        assertEquals(30, SleepTimerController.nextPreset(15))
        assertEquals(60, SleepTimerController.nextPreset(30))
        assertEquals(90, SleepTimerController.nextPreset(60))
        assertEquals(0, SleepTimerController.nextPreset(90))
    }
}
