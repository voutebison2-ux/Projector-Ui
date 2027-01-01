package com.projector.launcher.core.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationSessionTest {

    private fun CalibrationSession.press(vararg actions: CalibrationAction) = actions.forEach(::act)
    private val ok = CalibrationAction.OK
    private val back = CalibrationAction.BACK
    private val left = CalibrationAction.LEFT
    private val right = CalibrationAction.RIGHT

    @Test
    fun fullRunKeepsEveryAdjustment() {
        val s = CalibrationSession()
        s.press(ok)
        s.submitPhotos(1f, 11f)
        s.press(ok, right, right, CalibrationAction.UP, ok, right, ok, left, ok)
        assertEquals(CalibrationStep.COLOR, s.state.step)
        repeat(CalibrationSession.COLOR_ROUNDS) { s.press(ok) }
        assertEquals(CalibrationStep.REVIEW, s.state.step)
        s.press(ok)
        val p = s.state.profile
        assertTrue(s.state.finished)
        assertEquals(0.1f, p.roomLight, 1e-5f)
        assertEquals(0.02f, p.warmth, 1e-5f)
        assertEquals(0.01f, p.tint, 1e-5f)
        assertEquals(0.004f, p.blackLift, 1e-5f)
        assertEquals(0.99f, p.whiteLevel, 1e-5f)
    }

    /** A viewer with a fixed taste must end up near it, whichever side it is shown on. */
    @Test
    fun colorTestConvergesOnTheViewersTaste() {
        for (taste in listOf(0.95f, 1.1f, 1.2f, 1.35f)) {
            val s = CalibrationSession()
            s.press(ok, ok, ok, ok, ok)
            while (s.state.step == CalibrationStep.COLOR) {
                val st = s.state
                val preferRight = kotlin.math.abs(st.rightSaturation - taste) < kotlin.math.abs(st.leftSaturation - taste)
                s.press(if (preferRight) right else left, ok)
            }
            assertEquals(taste, s.state.profile.saturation, 0.06f)
        }
    }

    @Test
    fun backStepsOutAndCancels() {
        val s = CalibrationSession()
        s.press(ok, ok, back)
        assertEquals(CalibrationStep.ROOM, s.state.step)
        s.showRoomPattern(RoomPattern.WHITE)
        s.press(back)
        assertEquals(CalibrationStep.ROOM, s.state.step)
        assertEquals(RoomPattern.MENU, s.state.roomPattern)
        s.press(back, back)
        assertTrue(s.state.cancelled)
    }

    @Test
    fun roomOnlyRunLeavesTheProfileAlone() {
        val existing = ColorProfile(warmth = 0.1f, roomLight = 0.05f)
        val s = CalibrationSession(roomOnly = true, existing = existing)
        s.press(right, ok)
        assertTrue(s.state.finished)
        assertEquals(RoomPreset.BRIGHT.ratio, s.state.measuredRoom!!, 0f)
        assertEquals(existing, s.state.profile)
    }

    @Test
    fun badPhotosAreReportedNotUsed() {
        val s = CalibrationSession(roomOnly = true)
        s.submitPhotos(5f, 4f)
        assertTrue(s.state.photoError)
        s.press(left)
        assertFalse(s.state.photoError)
    }
}
