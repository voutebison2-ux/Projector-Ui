package com.projector.launcher.core.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun parsesStandardAndPrefixedVersions() {
        assertEquals(SemVer(1, 2, 3), SemVer.parse("v1.2.3"))
        assertEquals(SemVer(1, 2, 0), SemVer.parse("V1.2"))
        assertEquals(SemVer(0, 0, 1), SemVer.parse("v0.00.001"))
        assertEquals(SemVer(0, 1, 0, "alpha.1"), SemVer.parse("0.1.0-alpha.1"))
        assertNull(SemVer.parse("not-a-version"))
    }

    @Test
    fun comparesVersionsAndPrereleases() {
        val v010Alpha = SemVer.parse("0.1.0-alpha")
        val v010 = SemVer.parse("0.1.0")
        val v020 = SemVer.parse("0.2.0")
        val v100 = SemVer.parse("v1.0.0")

        assertNotNull(v010Alpha)
        assertNotNull(v010)
        assertNotNull(v020)
        assertNotNull(v100)

        assertTrue(v010!!.isNewerThan(v010Alpha!!))
        assertFalse(v010Alpha.isNewerThan(v010))
        assertTrue(v020!!.isNewerThan(v010))
        assertTrue(v100!!.isNewerThan(v020))
    }
}
