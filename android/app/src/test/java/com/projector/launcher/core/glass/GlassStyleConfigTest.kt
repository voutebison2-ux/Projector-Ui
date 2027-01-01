package com.projector.launcher.core.glass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GlassStyleConfigTest {

    @Test
    fun cacheKeyDependsOnBackgroundIdAndStyle() {
        val base = GlassStyleConfig()
        val keyA = base.cacheKey("wallpaper_1")
        val keyB = base.cacheKey("wallpaper_1")
        val keyC = base.cacheKey("wallpaper_2")
        val keyD = base.copy(blurRadius = 18).cacheKey("wallpaper_1")

        assertEquals(keyA, keyB)
        assertNotEquals(keyA, keyC)
        assertNotEquals(keyA, keyD)
    }

    @Test
    fun computeScaledSizeDownsamplesAndClampsSafely() {
        val cfg = GlassStyleConfig(downsampleScale = 0.25f)
        assertEquals(480 to 270, cfg.computeScaledSize(1920, 1080))
        assertEquals(16 to 16, cfg.computeScaledSize(20, 20))
    }
}
