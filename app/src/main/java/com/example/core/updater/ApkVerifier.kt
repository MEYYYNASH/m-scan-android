package com.example.core.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.jar.JarFile

enum class VerificationStepStatus {
    PENDING, CHECKING, VERIFIED, FAILED
}

data class VerificationCheckItem(
    val id: String,
    val label: String,
    val detail: String = "",
    val status: VerificationStepStatus = VerificationStepStatus.PENDING
)

data class ApkVerificationReport(
    val fileSizeCheck: VerificationCheckItem,
    val sha256Check: VerificationCheckItem,
    val packageCheck: VerificationCheckItem,
    val signatureCheck: VerificationCheckItem,
    val computedSha256: String = "",
    val failureSummary: String? = null
) {
    val allItems: List<VerificationCheckItem>
        get() = listOf(fileSizeCheck, sha256Check, packageCheck, signatureCheck)

    val isAllVerified: Boolean
        get() = allItems.all { it.status == VerificationStepStatus.VERIFIED }
}

object ApkVerifier {

    private const val ZIP_EOCD_SIG = 0x06054b50
    private const val APK_SIG_BLOCK_MAGIC_LO = 0x20676953204b5041L // "APK Sig "
    private const val APK_SIG_BLOCK_MAGIC_HI = 0x3234206b636f6c42L // "Block 42"
    private const val APK_SIG_SCHEME_V2_ID = 0x7109871a
    private const val APK_SIG_SCHEME_V3_ID = 0xf05368c0.toInt()
    private const val APK_SIG_SCHEME_V31_ID = 0x1b93ad61

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(64 * 1024).use { input ->
            val buffer = ByteArray(64 * 1024)
            var bytesRead = input.read(buffer)
            while (bytesRead != -1) {
                digest.update(buffer, 0, bytesRead)
                bytesRead = input.read(buffer)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyFileSize(file: File, expectedSizeBytes: Long): Boolean {
        if (!file.exists()) return false
        return if (expectedSizeBytes > 0L) file.length() == expectedSizeBytes else file.length() > 0L
    }

    fun verifyChecksum(computedHex: String, expectedHex: String?): Boolean {
        if (expectedHex.isNullOrBlank()) return false
        return computedHex.equals(expectedHex.trim(), ignoreCase = true)
    }

    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSizeBytes: Long,
        expectedSha256: String?,
        expectedVersionLabel: String
    ): ApkVerificationReport {
        // 1. File size check
        val sizeOk = verifyFileSize(apkFile, expectedSizeBytes)
        val sizeItem = VerificationCheckItem(
            id = "size",
            label = "File size verified",
            detail = if (sizeOk) "${apkFile.length()} bytes" else "Expected $expectedSizeBytes bytes, got ${apkFile.length()}",
            status = if (sizeOk) VerificationStepStatus.VERIFIED else VerificationStepStatus.FAILED
        )

        // 2. SHA-256 checksum check
        val computedHash = runCatching { computeFileSha256(apkFile) }.getOrDefault("")
        val hashOk = verifyChecksum(computedHash, expectedSha256)
        val shaItem = VerificationCheckItem(
            id = "sha256",
            label = "SHA-256 matches release checksum",
            detail = when {
                expectedSha256.isNullOrBlank() -> "Missing .sha256.txt checksum asset in release"
                hashOk -> computedHash.take(16) + "…"
                else -> "Checksum mismatch — download rejected"
            },
            status = if (hashOk) VerificationStepStatus.VERIFIED else VerificationStepStatus.FAILED
        )

        // 3. Package ID & version check via PackageManager
        val pm = context.packageManager
        val archiveInfo = readArchivePackageInfo(pm, apkFile.absolutePath)
        val installedInfo = readInstalledPackageInfo(pm, context.packageName)

        val archivePkg = archiveInfo?.packageName
        val archiveVer = archiveInfo?.versionName ?: expectedVersionLabel
        val pkgMatches = archivePkg != null && archivePkg == context.packageName
        val packageItem = VerificationCheckItem(
            id = "package",
            label = if (archivePkg != null) "Package: $archivePkg v$archiveVer" else "Package verification failed",
            detail = if (pkgMatches) "Matches installed package" else "Expected ${context.packageName}, got ${archivePkg ?: "invalid APK"}",
            status = if (pkgMatches) VerificationStepStatus.VERIFIED else VerificationStepStatus.FAILED
        )

        // 4. Signing certificate digest comparison.
        // Combines PackageManager signatures with direct APK Signing Block (v2/v3/v3.1) + v1 JAR fallback
        // to avoid the Android 13-15 getPackageArchiveInfo() quirk where signingInfo can return null.
        val installedDigests = extractSigningCertificateDigests(installedInfo)
        val pmArchiveDigests = extractSigningCertificateDigests(archiveInfo)
        val directArchiveDigests = if (pmArchiveDigests.isEmpty()) {
            extractApkFileSigningCertificateDigests(apkFile)
        } else {
            pmArchiveDigests + extractApkFileSigningCertificateDigests(apkFile)
        }

        val matchingDigest = installedDigests.firstOrNull { it in directArchiveDigests }
        val sigMatches = matchingDigest != null

        val sigItem = VerificationCheckItem(
            id = "signature",
            label = "Signing certificate matches installed app",
            detail = when {
                matchingDigest != null -> "Verified identical signing key (${matchingDigest.take(12)}…)"
                directArchiveDigests.isEmpty() -> "Could not read signing certificate from downloaded APK"
                installedDigests.isEmpty() -> "Could not read signing certificate from installed app"
                else -> {
                    val installedShort = installedDigests.first().take(10)
                    val archiveShort = directArchiveDigests.first().take(10)
                    "Key mismatch (installed $installedShort… vs APK $archiveShort…) — Android requires matching signing key"
                }
            },
            status = if (sigMatches) VerificationStepStatus.VERIFIED else VerificationStepStatus.FAILED
        )

        val failure = when {
            !sizeOk -> "Downloaded APK size does not match GitHub release metadata."
            !hashOk -> "SHA-256 checksum verification failed. Never install an unverified APK."
            !pkgMatches -> "APK package ID does not match ${context.packageName}."
            !sigMatches -> "APK signing certificate does not match the currently installed app. If switching between debug and release builds, uninstall the previous build first."
            else -> null
        }

        return ApkVerificationReport(
            fileSizeCheck = sizeItem,
            sha256Check = shaItem,
            packageCheck = packageItem,
            signatureCheck = sigItem,
            computedSha256 = computedHash,
            failureSummary = failure
        )
    }

    @Suppress("DEPRECATION")
    private fun readArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        return runCatching {
            // Combining GET_SIGNING_CERTIFICATES and GET_SIGNATURES works around an Android 13-15
            // PackageManager quirk where passing only GET_SIGNING_CERTIFICATES leaves signingInfo null.
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            } else {
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, flags)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun readInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        return runCatching {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            } else {
                PackageManager.GET_SIGNATURES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    fun extractSigningCertificateDigests(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val certBytesList = mutableListOf<ByteArray>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.let { signingInfo ->
                signingInfo.apkContentsSigners?.forEach { certBytesList.add(it.toByteArray()) }
                signingInfo.signingCertificateHistory?.forEach { certBytesList.add(it.toByteArray()) }
            }
        }
        info.signatures?.forEach { certBytesList.add(it.toByteArray()) }
        return certBytesList.map { sha256Hex(it) }.toSet()
    }

    /**
     * Reads X.509 signing certificate SHA-256 digests directly from an APK file's
     * APK Signing Block (Scheme v2, v3, v3.1) and falls back to v1 JAR certificates.
     * Digests are byte-for-byte identical to Android PackageManager signing cert SHA-256 digests.
     */
    fun extractApkFileSigningCertificateDigests(apkFile: File): Set<String> {
        if (!apkFile.exists() || apkFile.length() < 64L) return emptySet()
        val digests = linkedSetOf<String>()
        runCatching { digests.addAll(extractApkSigningBlockCertDigests(apkFile)) }
        if (digests.isEmpty()) {
            runCatching { digests.addAll(extractJarV1CertDigests(apkFile)) }
        }
        return digests
    }

    private fun extractApkSigningBlockCertDigests(apkFile: File): Set<String> {
        val digests = linkedSetOf<String>()
        RandomAccessFile(apkFile, "r").use { raf ->
            val fileLen = raf.length()
            val maxTail = minOf(fileLen, 65_557L).toInt()
            val tailOffset = fileLen - maxTail
            val tail = ByteArray(maxTail)
            raf.seek(tailOffset)
            raf.readFully(tail)

            val tailBuf = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
            var eocdRelative = -1
            for (i in maxTail - 22 downTo 0) {
                if (tailBuf.getInt(i) == ZIP_EOCD_SIG) {
                    val commentLen = tailBuf.getShort(i + 20).toInt() and 0xFFFF
                    if (i + 22 + commentLen == maxTail) {
                        eocdRelative = i
                        break
                    }
                }
            }
            if (eocdRelative < 0) return emptySet()

            val centralDirOffset = tailBuf.getInt(eocdRelative + 16).toLong() and 0xFFFFFFFFL
            if (centralDirOffset < 32L || centralDirOffset > fileLen) return emptySet()

            // APK Signing Block footer: 8-byte size + 16-byte magic right before Central Directory.
            val footer = ByteArray(24)
            raf.seek(centralDirOffset - 24L)
            raf.readFully(footer)
            val footerBuf = ByteBuffer.wrap(footer).order(ByteOrder.LITTLE_ENDIAN)
            val blockSizeFooter = footerBuf.getLong(0)
            val magicLo = footerBuf.getLong(8)
            val magicHi = footerBuf.getLong(16)
            if (magicLo != APK_SIG_BLOCK_MAGIC_LO || magicHi != APK_SIG_BLOCK_MAGIC_HI) {
                return emptySet()
            }
            if (blockSizeFooter < 24L || blockSizeFooter > 16L * 1024L * 1024L) return emptySet()

            val totalSize = blockSizeFooter + 8L
            val blockStart = centralDirOffset - totalSize
            if (blockStart < 0L) return emptySet()

            val blockBytes = ByteArray(totalSize.toInt())
            raf.seek(blockStart)
            raf.readFully(blockBytes)
            val buf = ByteBuffer.wrap(blockBytes).order(ByteOrder.LITTLE_ENDIAN)
            val blockSizeHeader = buf.getLong(0)
            if (blockSizeHeader != blockSizeFooter) return emptySet()

            // Parse ID-value pairs between header (8 bytes) and footer (24 bytes).
            val pairsEnd = blockBytes.size - 24
            var pos = 8
            while (pos + 12 <= pairsEnd) {
                val pairLen = buf.getLong(pos)
                pos += 8
                if (pairLen < 4L || pos + pairLen > pairsEnd) break
                val id = buf.getInt(pos)
                val valueOffset = pos + 4
                val valueLen = (pairLen - 4L).toInt()
                if (id == APK_SIG_SCHEME_V2_ID || id == APK_SIG_SCHEME_V3_ID || id == APK_SIG_SCHEME_V31_ID) {
                    val schemeSlice = ByteBuffer.wrap(blockBytes, valueOffset, valueLen)
                        .order(ByteOrder.LITTLE_ENDIAN)
                    digests.addAll(parseV2OrV3SignerCertificates(schemeSlice))
                }
                pos += pairLen.toInt()
            }
        }
        return digests
    }

    private fun parseV2OrV3SignerCertificates(schemeBuf: ByteBuffer): Set<String> {
        val digests = linkedSetOf<String>()
        val signers = readLengthPrefixedSlice(schemeBuf) ?: return emptySet()
        while (signers.hasRemaining()) {
            val signer = readLengthPrefixedSlice(signers) ?: break
            val signedData = readLengthPrefixedSlice(signer) ?: continue
            // Skip digests sequence
            if (readLengthPrefixedSlice(signedData) == null) continue
            // Read certificates sequence
            val certs = readLengthPrefixedSlice(signedData) ?: continue
            while (certs.hasRemaining()) {
                val certBytes = readLengthPrefixedBytes(certs) ?: break
                if (certBytes.isNotEmpty()) {
                    digests.add(sha256Hex(certBytes))
                }
            }
        }
        return digests
    }

    private fun readLengthPrefixedSlice(buf: ByteBuffer): ByteBuffer? {
        if (buf.remaining() < 4) return null
        val len = buf.getInt()
        if (len < 0 || len > buf.remaining()) return null
        val slice = buf.slice().order(ByteOrder.LITTLE_ENDIAN)
        slice.limit(len)
        buf.position(buf.position() + len)
        return slice
    }

    private fun readLengthPrefixedBytes(buf: ByteBuffer): ByteArray? {
        if (buf.remaining() < 4) return null
        val len = buf.getInt()
        if (len < 0 || len > buf.remaining()) return null
        val out = ByteArray(len)
        buf.get(out)
        return out
    }

    private fun extractJarV1CertDigests(apkFile: File): Set<String> {
        val digests = linkedSetOf<String>()
        JarFile(apkFile, true).use { jar ->
            val entries = jar.entries()
            val buffer = ByteArray(8192)
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                jar.getInputStream(entry).use { input ->
                    while (input.read(buffer) != -1) {
                        // Reading the entry triggers JarFile signature verification & populates certificates
                    }
                }
                entry.certificates?.forEach { cert ->
                    digests.add(sha256Hex(cert.encoded))
                }
                if (digests.isNotEmpty()) break
            }
        }
        return digests
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
