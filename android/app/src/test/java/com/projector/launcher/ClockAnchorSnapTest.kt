package com.projector.launcher

import com.projector.launcher.core.lock.ClockAnchor
import org.junit.Assert.assertEquals
import org.junit.Test

class ClockAnchorSnapTest {

    @Test
    fun snapsAcrossSidesCornersAndCenter() {
        assertEquals(ClockAnchor.TOP_LEFT, ClockAnchor.TOP_CENTER.snap(-1, 0))
        assertEquals(ClockAnchor.TOP_RIGHT, ClockAnchor.TOP_CENTER.snap(1, 0))
        assertEquals(ClockAnchor.CENTER, ClockAnchor.TOP_CENTER.snap(0, 1))
        assertEquals(ClockAnchor.CENTER_LEFT, ClockAnchor.CENTER.snap(-1, 0))
        assertEquals(ClockAnchor.CENTER_RIGHT, ClockAnchor.CENTER.snap(1, 0))
        assertEquals(ClockAnchor.BOTTOM_CENTER, ClockAnchor.CENTER.snap(0, 1))
        assertEquals(ClockAnchor.BOTTOM_RIGHT, ClockAnchor.CENTER.snap(1, 1))
        assertEquals(ClockAnchor.BOTTOM_LEFT, ClockAnchor.CENTER_LEFT.snap(0, 1))
        assertEquals(ClockAnchor.TOP_RIGHT, ClockAnchor.CENTER_RIGHT.snap(0, -1))
    }

    @Test
    fun clampsAtEdgesWithoutWrapping() {
        assertEquals(ClockAnchor.TOP_LEFT, ClockAnchor.TOP_LEFT.snap(-1, 0))
        assertEquals(ClockAnchor.TOP_LEFT, ClockAnchor.TOP_LEFT.snap(0, -1))
        assertEquals(ClockAnchor.TOP_RIGHT, ClockAnchor.TOP_RIGHT.snap(1, 0))
        assertEquals(ClockAnchor.TOP_RIGHT, ClockAnchor.TOP_RIGHT.snap(0, -1))
        assertEquals(ClockAnchor.BOTTOM_LEFT, ClockAnchor.BOTTOM_LEFT.snap(-1, 0))
        assertEquals(ClockAnchor.BOTTOM_LEFT, ClockAnchor.BOTTOM_LEFT.snap(0, 1))
        assertEquals(ClockAnchor.BOTTOM_RIGHT, ClockAnchor.BOTTOM_RIGHT.snap(1, 0))
        assertEquals(ClockAnchor.BOTTOM_RIGHT, ClockAnchor.BOTTOM_RIGHT.snap(0, 1))
    }
}
