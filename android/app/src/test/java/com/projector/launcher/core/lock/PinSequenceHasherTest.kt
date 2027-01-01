package com.projector.launcher.core.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinSequenceHasherTest {

    @Test
    fun hashesDeterministicallyAndVerifiesSequence() {
        val sequence = listOf(DpadKey.UP, DpadKey.UP, DpadKey.DOWN, DpadKey.RIGHT)
        val hash1 = PinSequenceHasher.hash(sequence)
        val hash2 = PinSequenceHasher.hash(sequence)

        assertEquals(hash1, hash2)
        assertEquals(64, hash1.length)
        assertTrue(PinSequenceHasher.verify(sequence, hash1))
        assertFalse(PinSequenceHasher.verify(listOf(DpadKey.UP, DpadKey.DOWN, DpadKey.DOWN, DpadKey.RIGHT), hash1))
        assertFalse(PinSequenceHasher.verify(emptyList(), hash1))
    }

    @Test
    fun hashesAndVerifiesNumericPin() {
        val hash = PinSequenceHasher.hashNumericPin("1111")
        assertEquals(64, hash.length)
        assertTrue(PinSequenceHasher.verifyNumericPin("1111", hash))
        assertFalse(PinSequenceHasher.verifyNumericPin("1234", hash))
        assertFalse(PinSequenceHasher.verifyNumericPin("", hash))
    }

    @Test
    fun hashesAndVerifiesDotPattern() {
        val pattern = listOf(0, 1, 2, 5)
        val hash = PinSequenceHasher.hashPattern(pattern)
        assertEquals(64, hash.length)
        assertTrue(PinSequenceHasher.verifyPattern(pattern, hash))
        assertFalse(PinSequenceHasher.verifyPattern(listOf(0, 1, 5, 2), hash))
        assertFalse(PinSequenceHasher.verifyPattern(emptyList(), hash))
    }
}
