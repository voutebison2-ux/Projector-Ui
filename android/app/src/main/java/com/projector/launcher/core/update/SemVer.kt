package com.projector.launcher.core.update

/**
 * Pure-Kotlin semantic version parser and comparator.
 * Accepts optional leading 'v'/'V', major.minor or major.minor.patch, and optional -prerelease.
 */
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String? = null
) : Comparable<SemVer> {

    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        val thisPre = prerelease
        val otherPre = other.prerelease
        if (thisPre == otherPre) return 0
        // Stable release (no prerelease tag) is newer than a prerelease of the same version.
        if (thisPre == null) return 1
        if (otherPre == null) return -1
        return comparePrerelease(thisPre, otherPre)
    }

    fun isNewerThan(other: SemVer): Boolean = this > other

    override fun toString(): String {
        val base = "$major.$minor.$patch"
        return if (prerelease.isNullOrBlank()) base else "$base-$prerelease"
    }

    private fun comparePrerelease(a: String, b: String): Int {
        val aParts = a.split('.')
        val bParts = b.split('.')
        val len = minOf(aParts.size, bParts.size)
        for (i in 0 until len) {
            val ap = aParts[i]
            val bp = bParts[i]
            if (ap == bp) continue
            val an = ap.toIntOrNull()
            val bn = bp.toIntOrNull()
            return when {
                an != null && bn != null -> an.compareTo(bn)
                an != null -> -1
                bn != null -> 1
                else -> ap.compareTo(bp)
            }
        }
        return aParts.size.compareTo(bParts.size)
    }

    companion object {
        private val pattern = Regex("^[vV]?(\\d+)\\.(\\d+)(?:\\.(\\d+))?(?:-([0-9A-Za-z.-]+))?(?:\\+.*)?$")

        fun parse(raw: String): SemVer? {
            val trimmed = raw.trim()
            val match = pattern.matchEntire(trimmed) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
            val pre = match.groupValues[4].takeIf { it.isNotEmpty() }
            return SemVer(major, minor, patch, pre)
        }
    }
}
