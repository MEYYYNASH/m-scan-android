package com.example.core.updater

/**
 * Semantic Version parser and comparator supporting tags like "v1.0.0", "1.0.1", "2.0.0-beta.1".
 * Never relies on lexicographical string comparison.
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemanticVersion> {

    override fun compareTo(other: SemanticVersion): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)

        // Stable release (no prerelease) is newer than a prerelease of the same version
        if (preRelease == null && other.preRelease == null) return 0
        if (preRelease == null) return 1
        if (other.preRelease == null) return -1

        val aParts = preRelease.split(".")
        val bParts = other.preRelease.split(".")
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val a = aParts.getOrNull(i) ?: return -1
            val b = bParts.getOrNull(i) ?: return 1
            val aInt = a.toIntOrNull()
            val bInt = b.toIntOrNull()
            val cmp = when {
                aInt != null && bInt != null -> aInt.compareTo(bInt)
                aInt != null -> -1 // numeric identifiers have lower precedence than non-numeric
                bInt != null -> 1
                else -> a.compareTo(b)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    override fun toString(): String = buildString {
        append("$major.$minor.$patch")
        if (!preRelease.isNullOrBlank()) {
            append("-$preRelease")
        }
    }

    companion object {
        private val SEMVER_REGEX = Regex(
            """^[vV]?(\d+)\.(\d+)(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$"""
        )

        fun parse(raw: String): SemanticVersion? {
            val match = SEMVER_REGEX.matchEntire(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].ifBlank { "0" }.toIntOrNull() ?: return null
            val pre = match.groupValues[4].ifBlank { null }
            return SemanticVersion(major, minor, patch, pre)
        }

        fun isNewer(candidateTag: String, installedVersion: String): Boolean {
            val candidate = parse(candidateTag) ?: return false
            val installed = parse(installedVersion) ?: return false
            return candidate > installed
        }
    }
}
