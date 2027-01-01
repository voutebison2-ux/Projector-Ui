package com.projector.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayPrefsTest {

    @Test
    fun defaultsAndEnumModesAreDefined() {
        val defaults = DisplayPrefs()
        assertEquals(AppThemeMode.DARK, defaults.themeMode)
        assertEquals(SeriesBackdropMode.DEPTH_DETACHED, defaults.seriesBackdropMode)
        assertEquals(2, AppThemeMode.entries.size)
        assertEquals(3, SeriesBackdropMode.entries.size)
    }
}
