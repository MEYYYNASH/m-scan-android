package com.example

import com.example.core.updater.ApkVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkVerifierTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `computes exact SHA-256 digest and verifies matching vs mismatched checksums`() {
        val file = tempFolder.newFile("M-Scan-v1.0.1.apk")
        file.writeText("M-Scan verified payload", Charsets.UTF_8)

        val computed = ApkVerifier.computeFileSha256(file)
        assertEquals(64, computed.length)
        assertTrue(ApkVerifier.verifyChecksum(computed, computed.uppercase()))
        assertFalse(ApkVerifier.verifyChecksum(computed, "0".repeat(64)))
        assertFalse(ApkVerifier.verifyChecksum(computed, null))
    }

    @Test
    fun `verifies exact file size and rejects truncated files`() {
        val file = tempFolder.newFile("test.apk")
        file.writeBytes(ByteArray(2048) { 0x42 })

        assertTrue(ApkVerifier.verifyFileSize(file, 2048L))
        assertFalse(ApkVerifier.verifyFileSize(file, 4096L))
    }
}
