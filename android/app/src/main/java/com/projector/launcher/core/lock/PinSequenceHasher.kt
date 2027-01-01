package com.projector.launcher.core.lock

import java.security.MessageDigest
import java.util.Locale

/**
 * Pure-Kotlin SHA-256 hasher for optional D-pad or numeric PIN unlock sequences.
 */
object PinSequenceHasher {

    private const val DPAD_SALT = "projector_launcher_dpad_pin_v1:"
    private const val NUMERIC_SALT = "projector_launcher_numeric_pin_v1:"
    private const val PATTERN_SALT = "projector_launcher_pattern_v1:"

    fun hash(sequence: List<DpadKey>): String {
        val payload = DPAD_SALT + sequence.joinToString("-") { it.name }
        return sha256Hex(payload)
    }

    fun verify(sequence: List<DpadKey>, expectedHash: String): Boolean {
        if (sequence.isEmpty() || expectedHash.isBlank()) return false
        return hash(sequence).equals(expectedHash, ignoreCase = true)
    }

    fun hashNumericPin(pin: String): String {
        return sha256Hex(NUMERIC_SALT + pin.trim())
    }

    fun verifyNumericPin(pin: String, expectedHash: String): Boolean {
        val normalized = pin.trim()
        if (normalized.isEmpty() || expectedHash.isBlank()) return false
        return hashNumericPin(normalized).equals(expectedHash, ignoreCase = true)
    }

    fun hashPattern(dots: List<Int>): String {
        val payload = PATTERN_SALT + dots.joinToString("-")
        return sha256Hex(payload)
    }

    fun verifyPattern(dots: List<Int>, expectedHash: String): Boolean {
        if (dots.isEmpty() || expectedHash.isBlank()) return false
        return hashPattern(dots).equals(expectedHash, ignoreCase = true)
    }

    private fun sha256Hex(payload: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
    }
}
