package com.example

import com.example.core.updater.SemanticVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticVersionTest {

    @Test
    fun `parse supports standard v-prefixed and bare semver strings`() {
        assertEquals(SemanticVersion(1, 0, 0), SemanticVersion.parse("1.0.0"))
        assertEquals(SemanticVersion(1, 0, 1), SemanticVersion.parse("v1.0.1"))
        assertEquals(SemanticVersion(2, 10, 3), SemanticVersion.parse("V2.10.3"))
        assertEquals(SemanticVersion(1, 2, 0, "beta.1"), SemanticVersion.parse("v1.2.0-beta.1"))
    }

    @Test
    fun `parse rejects invalid tags`() {
        assertNull(SemanticVersion.parse("release-latest"))
        assertNull(SemanticVersion.parse(""))
        assertNull(SemanticVersion.parse("v1"))
    }

    @Test
    fun `semantic comparison avoids string sorting bugs`() {
        val v102 = SemanticVersion.parse("1.0.2")!!
        val v1010 = SemanticVersion.parse("1.0.10")!!
        val v110 = SemanticVersion.parse("1.1.0")!!
        val v200 = SemanticVersion.parse("2.0.0")!!

        assertTrue(v1010 > v102)
        assertTrue(v110 > v1010)
        assertTrue(v200 > v110)
    }

    @Test
    fun `stable version is newer than prerelease of same version`() {
        assertTrue(SemanticVersion.isNewer("v1.1.0", "1.1.0-beta.2"))
        assertFalse(SemanticVersion.isNewer("v1.1.0-beta.1", "1.1.0"))
        assertTrue(SemanticVersion.isNewer("v1.1.0-beta.10", "1.1.0-beta.2"))
    }

    @Test
    fun `equal or older releases are not treated as updates`() {
        assertFalse(SemanticVersion.isNewer("v1.0.0", "1.0.0"))
        assertFalse(SemanticVersion.isNewer("v0.9.9", "1.0.0"))
        assertTrue(SemanticVersion.isNewer("v1.0.1", "1.0.0"))
        assertNotNull(SemanticVersion.parse("1.0.0+build.42"))
    }
}
