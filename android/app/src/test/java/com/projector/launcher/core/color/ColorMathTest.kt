package com.projector.launcher.core.color

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMathTest {

    @Test
    fun neutralProfileInItsOwnRoomChangesNothing() {
        val t = ColorMath.transform(ColorProfile(roomLight = 0.05f), 0.05f)
        assertTrue(t.distance(RgbTransform.IDENTITY) < 1e-5f)
    }

    @Test
    fun grayStaysNeutralAndSaturationKeepsWhite() {
        val t = ColorMath.transform(ColorProfile(saturation = 1.3f, roomLight = 0.05f), 0.3f)
        val gray = t.apply(0.5f, 0.5f, 0.5f)
        assertEquals(gray[0], gray[1], 1e-4f)
        assertEquals(gray[1], gray[2], 1e-4f)
        assertArrayEquals(floatArrayOf(1f, 1f, 1f), t.apply(1f, 1f, 1f), 1e-4f)
    }

    @Test
    fun whiteGainsKeepTheStrongestChannelAtFull() {
        for (w in listOf(-0.3f, 0f, 0.3f)) for (t in listOf(-0.2f, 0f, 0.2f)) {
            assertEquals(1f, ColorMath.whiteGains(w, t).max(), 1e-6f)
        }
        val warm = ColorMath.whiteGains(0.2f, 0f)
        assertTrue(warm[2] < warm[0])
    }

    @Test
    fun brighterRoomLiftsShadowsAndStrengthensColor() {
        val p = ColorProfile(roomLight = 0.05f)
        val dark = ColorMath.transform(p, 0.005f)
        val bright = ColorMath.transform(p, 0.5f)
        assertTrue(bright.apply(0f, 0f, 0f)[0] > dark.apply(0f, 0f, 0f)[0])
        fun chroma(t: RgbTransform) = t.apply(0.6f, 0.4f, 0.4f).let { it[0] - it[1] }
        assertTrue(chroma(bright) > chroma(dark))
        assertTrue(bright.apply(0f, 0f, 0f)[0] <= ColorMath.MAX_LIFT + 1e-5f)
    }

    @Test
    fun surfaceFlingerMatrixIsColumnMajorWithTranslationLast() {
        val t = RgbTransform(FloatArray(12) { it.toFloat() })
        assertArrayEquals(
            floatArrayOf(0f, 4f, 8f, 0f, 1f, 5f, 9f, 0f, 2f, 6f, 10f, 0f, 3f, 7f, 11f, 1f),
            t.toSurfaceFlingerMatrix(), 0f
        )
    }

    @Test
    fun photosGiveTheShareOfRoomLight() {
        assertEquals(0.1f, ColorMath.roomFromPhotos(1f, 11f)!!, 1e-5f)
        assertNull(ColorMath.roomFromPhotos(5f, 5f))
        assertNull(ColorMath.roomFromPhotos(Float.NaN, 5f))
        assertNull(ColorMath.roomFromPhotos(9f, 10f))
    }
}
