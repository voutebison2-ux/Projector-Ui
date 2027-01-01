package com.projector.launcher.core.icon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonochromeIconConverterTest {

    @Test
    fun outputsOnlyPureBlackOrPureWhiteWithZeroGrey() {
        val fg = 0xFFFFFFFF.toInt()
        val bg = 0xFF000000.toInt()
        // 4x2 gradient including mid-greys and a transparent pixel
        val pixels = intArrayOf(
            0xFF101010.toInt(), 0xFF555555.toInt(), 0xFF808080.toInt(), 0xFFEEEEEE.toInt(),
            0xFF202020.toInt(), 0xFF777777.toInt(), 0xFFCCCCCC.toInt(), 0x00000000
        )

        val out = MonochromeIconConverter.binarizePixelsPureBw(pixels, 4, 2, fg, bg, invert = false)
        for (i in 0 until 7) {
            assertTrue("Pixel $i was neither pure fg nor pure bg: ${out[i]}", out[i] == fg || out[i] == bg)
        }
        assertEquals(0x00000000, out[7])
        assertEquals(bg, out[0])
        assertEquals(fg, out[3])
    }

    @Test
    fun invertFlipsForegroundAndBackground() {
        val fg = 0xFFFFFFFF.toInt()
        val bg = 0xFF000000.toInt()
        val pixels = intArrayOf(0xFF111111.toInt(), 0xFFEEEEEE.toInt())

        val normal = MonochromeIconConverter.binarizePixelsPureBw(pixels, 2, 1, fg, bg, invert = false)
        val inverted = MonochromeIconConverter.binarizePixelsPureBw(pixels, 2, 1, fg, bg, invert = true)
        assertEquals(normal[0], inverted[1])
        assertEquals(normal[1], inverted[0])
    }

    @Test
    fun separatesColorIconOnSameLuminanceBackground() {
        val fg = 0xFFFFFFFF.toInt()
        val bg = 0xFF000000.toInt()
        // 3x3 solid blue background with a green center pixel of nearly equal luminance
        val blue = 0xFF2060B0.toInt()
        val redCenter = 0xFFC04030.toInt()
        val pixels = IntArray(9) { blue }
        pixels[4] = redCenter

        val out = MonochromeIconConverter.binarizePixelsPureBw(pixels, 3, 3, fg, bg, invert = false)
        assertEquals(bg, out[0])
        assertEquals(fg, out[4])
    }
}
