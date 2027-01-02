package com.projector.launcher

import com.projector.launcher.core.BuiltinApps
import com.projector.launcher.core.storage.ExplorerEntry
import com.projector.launcher.core.storage.ExplorerEntryKind
import com.projector.launcher.core.storage.FileExplorerRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuiltinAppsAndExplorerTest {

    @Test
    fun builtinAppsCatalogContainsAllSixAppsWithStorageLast() {
        assertEquals(6, BuiltinApps.all.size)
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_RECS))
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_BROWSER))
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_GALLERY))
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_FILES))
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_REMOTE))
        assertTrue(BuiltinApps.isBuiltin(BuiltinApps.PKG_STORAGE))
        assertEquals(BuiltinApps.PKG_STORAGE, BuiltinApps.all.last().packageName)
        assertFalse(BuiltinApps.isBuiltin("com.netflix.ninja"))
        assertNotNull(BuiltinApps.find(BuiltinApps.PKG_GALLERY))
        assertNull(BuiltinApps.find("com.example.unknown"))
    }

    @Test
    fun explorerClassifiesKindsCorrectly() {
        assertEquals(ExplorerEntryKind.FOLDER, FileExplorerRepository.classifyKind("Movies", true))
        assertEquals(ExplorerEntryKind.PHOTO, FileExplorerRepository.classifyKind("sunset.JPG", false))
        assertEquals(ExplorerEntryKind.VIDEO, FileExplorerRepository.classifyKind("clip.mp4", false))
        assertEquals(ExplorerEntryKind.APK, FileExplorerRepository.classifyKind("pic-v2.apk", false))
        assertEquals(ExplorerEntryKind.FILE, FileExplorerRepository.classifyKind("notes.txt", false))
    }

    @Test
    fun explorerSortsFoldersFirstThenFilesAlphabetically() {
        val sorted = FileExplorerRepository.sortEntries(
            listOf(
                ExplorerEntry("zeta.txt", "/zeta.txt", ExplorerEntryKind.FILE, 10L, 1L),
                ExplorerEntry("Pictures", "/Pictures", ExplorerEntryKind.FOLDER, 0L, 1L),
                ExplorerEntry("alpha.mp4", "/alpha.mp4", ExplorerEntryKind.VIDEO, 20L, 1L),
                ExplorerEntry("download", "/download", ExplorerEntryKind.FOLDER, 0L, 1L)
            )
        )
        assertEquals(listOf("download", "Pictures", "alpha.mp4", "zeta.txt"), sorted.map { it.name })
    }
}
