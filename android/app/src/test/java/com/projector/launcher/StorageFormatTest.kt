package com.projector.launcher

import com.projector.launcher.core.storage.StorageFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageFormatTest {

    @Test
    fun formatsBytesAcrossAllUnits() {
        assertEquals("0 B", StorageFormat.formatBytes(0L))
        assertEquals("0 B", StorageFormat.formatBytes(-50L))
        assertEquals("512 B", StorageFormat.formatBytes(512L))
        assertEquals("1.0 KB", StorageFormat.formatBytes(1024L))
        assertEquals("1.5 KB", StorageFormat.formatBytes(1536L))
        assertEquals("2.0 MB", StorageFormat.formatBytes(2L * 1024L * 1024L))
        assertEquals("4.20 GB", StorageFormat.formatBytes((4.2 * 1024 * 1024 * 1024).toLong()))
    }
}
