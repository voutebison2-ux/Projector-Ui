package com.projector.launcher

import com.projector.launcher.core.WallpaperRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class WallpaperDefaultsTest {

    @Test
    fun shipsWithOnlySixBuiltInWallpapers() {
        val live = WallpaperRepository.BUILT_IN_LIVE
        val presets = WallpaperRepository.BUILT_IN_PRESETS
        assertEquals(3, live.size)
        assertEquals(3, presets.size)
        assertTrue((live + presets).all { it.filePath == null })
    }

    @Test
    fun filtersAllRemovedDevWallpapersButAllowsUserImports() {
        val devFiles = listOf(
            "676102962843462610.jpeg",
            "1097822846706322815.jpeg",
            "705446729177536054.jpeg",
            "716213147056589343.jpeg",
            "973692381956132415.jpeg",
            "Wallpaper 4k.jpeg",
            "1096133996828695458.jpeg",
            "958703839435427812.jpeg"
        )
        devFiles.forEach { name ->
            assertTrue("Expected $name to be filtered", WallpaperRepository.isRemovedDevWallpaper(name))
        }
        assertFalse(WallpaperRepository.isRemovedDevWallpaper("picked_12345.jpg"))
        assertFalse(WallpaperRepository.isRemovedDevWallpaper("my_vacation.png"))
    }

    @Test
    fun assetsFolderContainsNoBundledMediaWallpapers() {
        val mediaExts = setOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "webm", "mkv")
        val candidates = listOf(File("src/main/assets"), File("app/src/main/assets"))
        val assetsDir = candidates.firstOrNull { it.exists() && it.isDirectory }
        if (assetsDir != null) {
            val mediaFiles = assetsDir.walkTopDown()
                .filter { it.isFile && it.extension.lowercase(Locale.ROOT) in mediaExts }
                .toList()
            assertTrue("Found unexpected bundled media in assets: $mediaFiles", mediaFiles.isEmpty())
        }
    }
}
