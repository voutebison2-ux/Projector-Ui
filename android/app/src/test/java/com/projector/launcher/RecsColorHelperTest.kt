package com.projector.launcher

import com.projector.launcher.core.recs.Verdict
import com.projector.launcher.ui.RecsColorHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RecsColorHelperTest {

    @Test
    fun verdictColorsMapLovedToGreenAndDislikedToRed() {
        assertEquals(0xFF22C55E.toInt(), RecsColorHelper.verdictColor(Verdict.LOVED, isLight = false))
        assertEquals(0xFFEF4444.toInt(), RecsColorHelper.verdictColor(Verdict.DISLIKED, isLight = false))
        assertNotEquals(
            RecsColorHelper.verdictColor(Verdict.LOVED, isLight = true),
            RecsColorHelper.verdictColor(Verdict.DISLIKED, isLight = true)
        )
        assertNotEquals(
            RecsColorHelper.verdictColor(Verdict.LIKED, isLight = false),
            RecsColorHelper.verdictColor(Verdict.OKAY, isLight = false)
        )
    }

    @Test
    fun percentColorsTransitionFromGreenThroughAmberToRed() {
        assertEquals(0xFF22C55E.toInt(), RecsColorHelper.percentColor(90, isLight = false))
        assertEquals(0xFF84CC16.toInt(), RecsColorHelper.percentColor(70, isLight = false))
        assertEquals(0xFFF59E0B.toInt(), RecsColorHelper.percentColor(55, isLight = false))
        assertEquals(0xFFF97316.toInt(), RecsColorHelper.percentColor(40, isLight = false))
        assertEquals(0xFFEF4444.toInt(), RecsColorHelper.percentColor(20, isLight = false))
    }
}
