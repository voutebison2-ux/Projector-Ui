package com.projector.launcher

import com.projector.launcher.ui.SeenImpressionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeenImpressionPolicyTest {

    @Test
    fun guessedTitleAutoDeniesOnThirdIgnoredVisit() {
        var counts = emptyMap<String, Int>()

        val r1 = SeenImpressionPolicy.applyIgnoredVisit(counts, mapOf("tt1" to false), emptySet(), emptySet())
        assertTrue(r1.toDeny.isEmpty())
        assertEquals(1, r1.updatedCounts["tt1"])
        counts = r1.updatedCounts

        val r2 = SeenImpressionPolicy.applyIgnoredVisit(counts, mapOf("tt1" to false), emptySet(), emptySet())
        assertTrue(r2.toDeny.isEmpty())
        assertEquals(2, r2.updatedCounts["tt1"])
        counts = r2.updatedCounts

        val r3 = SeenImpressionPolicy.applyIgnoredVisit(counts, mapOf("tt1" to false), emptySet(), emptySet())
        assertEquals(listOf("tt1"), r3.toDeny)
        assertNull(r3.updatedCounts["tt1"])
    }

    @Test
    fun evidenceBackedTitleRequiresFiveIgnoredVisits() {
        var counts = emptyMap<String, Int>()
        repeat(4) { attempt ->
            val r = SeenImpressionPolicy.applyIgnoredVisit(counts, mapOf("tt2" to true), emptySet(), emptySet())
            assertTrue("Should not deny on visit ${attempt + 1}", r.toDeny.isEmpty())
            assertEquals(attempt + 1, r.updatedCounts["tt2"])
            counts = r.updatedCounts
        }
        val r5 = SeenImpressionPolicy.applyIgnoredVisit(counts, mapOf("tt2" to true), emptySet(), emptySet())
        assertEquals(listOf("tt2"), r5.toDeny)
        assertNull(r5.updatedCounts["tt2"])
    }

    @Test
    fun reactingResetsCountAndPreventsDenial() {
        val counts = mapOf("tt1" to 2, SeenImpressionPolicy.promptKey("tt1") to 2)
        val r = SeenImpressionPolicy.applyIgnoredVisit(
            currentCounts = counts,
            shownInVisit = mapOf("tt1" to false),
            reactedIds = setOf("tt1"),
            alreadyResolvedIds = emptySet()
        )
        assertTrue(r.toDeny.isEmpty())
        assertNull(r.updatedCounts["tt1"])
        assertNull(r.updatedCounts[SeenImpressionPolicy.promptKey("tt1")])
    }

    @Test
    fun alreadyResolvedTitlesArePurgedAndNeverReDenied() {
        val counts = mapOf("rated" to 2, "denied" to 4, "fresh" to 1)
        val r = SeenImpressionPolicy.applyIgnoredVisit(
            currentCounts = counts,
            shownInVisit = mapOf("rated" to false, "denied" to true, "fresh" to false),
            reactedIds = emptySet(),
            alreadyResolvedIds = setOf("rated", "denied")
        )
        assertTrue(r.toDeny.isEmpty())
        assertNull(r.updatedCounts["rated"])
        assertNull(r.updatedCounts["denied"])
        assertEquals(2, r.updatedCounts["fresh"])
    }

    @Test
    fun postWatchPromptAutoDeniesOnThirdDismissal() {
        var counts = emptyMap<String, Int>()
        val (c1, d1) = SeenImpressionPolicy.applyIgnoredPrompt(counts, "tt9")
        assertFalse(d1)
        counts = c1

        val (c2, d2) = SeenImpressionPolicy.applyIgnoredPrompt(counts, "tt9")
        assertFalse(d2)
        counts = c2

        val (c3, d3) = SeenImpressionPolicy.applyIgnoredPrompt(counts, "tt9")
        assertTrue(d3)
        assertNull(c3[SeenImpressionPolicy.promptKey("tt9")])
    }
}
