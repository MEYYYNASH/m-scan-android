package com.example

import com.example.core.updater.ApkVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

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

    @Test
    fun `extracts exact X509 certificate SHA-256 digest from APK Signing Block v2`() {
        val fakeCertBytes = "M-Scan-Test-X509-Certificate-DER-Payload".toByteArray(Charsets.UTF_8)
        val expectedDigest = MessageDigest.getInstance("SHA-256")
            .digest(fakeCertBytes)
            .joinToString("") { "%02x".format(it) }

        val apk = tempFolder.newFile("signed-v2.apk")
        apk.writeBytes(buildMinimalV2SignedApkBytes(fakeCertBytes))

        val extracted = ApkVerifier.extractApkFileSigningCertificateDigests(apk)
        assertEquals(setOf(expectedDigest), extracted)
    }

    private fun buildMinimalV2SignedApkBytes(certBytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        // Dummy ZIP local file payload before signing block
        val zipContent = ByteArray(64) { 0x11 }
        out.write(zipContent)

        // Build APK Signature Scheme v2 value:
        // signers -> signer -> signedData -> [digests (empty), certificates -> [certBytes]]
        val certEntry = lengthPrefixed(certBytes)
        val certsSeq = lengthPrefixed(certEntry)
        val digestsSeq = lengthPrefixed(ByteArray(0))
        val signedData = lengthPrefixed(digestsSeq + certsSeq)
        val signer = lengthPrefixed(signedData)
        val signers = lengthPrefixed(signer)

        // ID-value pair: uint64 len + uint32 id (0x7109871a) + value
        val pairBuf = ByteBuffer.allocate(8 + 4 + signers.size).order(ByteOrder.LITTLE_ENDIAN)
        pairBuf.putLong((4 + signers.size).toLong())
        pairBuf.putInt(0x7109871a)
        pairBuf.put(signers)
        val pairBytes = pairBuf.array()

        // APK Signing Block: uint64 size + pairs + uint64 size + 16-byte magic ("APK Sig Block 42")
        val sizeOfBlock = (pairBytes.size + 8 + 16).toLong()
        val blockBuf = ByteBuffer.allocate(8 + pairBytes.size + 8 + 16).order(ByteOrder.LITTLE_ENDIAN)
        blockBuf.putLong(sizeOfBlock)
        blockBuf.put(pairBytes)
        blockBuf.putLong(sizeOfBlock)
        blockBuf.put("APK Sig Block 42".toByteArray(Charsets.US_ASCII))
        out.write(blockBuf.array())

        val centralDirOffset = out.size()
        // Minimal dummy Central Directory (16 bytes) + EOCD (22 bytes)
        out.write(ByteArray(16) { 0x22 })
        val eocd = ByteBuffer.allocate(22).order(ByteOrder.LITTLE_ENDIAN)
        eocd.putInt(0x06054b50) // EOCD signature
        eocd.putShort(0) // disk number
        eocd.putShort(0) // start disk
        eocd.putShort(0) // entries on disk
        eocd.putShort(0) // total entries
        eocd.putInt(16) // central dir size
        eocd.putInt(centralDirOffset) // central dir offset
        eocd.putShort(0) // comment length
        out.write(eocd.array())

        return out.toByteArray()
    }

    private fun lengthPrefixed(bytes: ByteArray): ByteArray {
        return ByteBuffer.allocate(4 + bytes.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(bytes.size)
            .put(bytes)
            .array()
    }
}
