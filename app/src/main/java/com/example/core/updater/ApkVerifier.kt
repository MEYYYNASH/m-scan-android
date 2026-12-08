package com.example.core.updater

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.MessageDigest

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

    fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16 * 1024)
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

        // 4. Signing certificate digest comparison
        val installedDigests = extractSigningCertificateDigests(installedInfo)
        val archiveDigests = extractSigningCertificateDigests(archiveInfo)
        val sigMatches = installedDigests.isNotEmpty() &&
            archiveDigests.isNotEmpty() &&
            installedDigests.any { it in archiveDigests }

        val sigItem = VerificationCheckItem(
            id = "signature",
            label = "Signing certificate matches installed app",
            detail = if (sigMatches) {
                "Verified identical release signing key"
            } else {
                "Signing key mismatch — Android will refuse upgrade"
            },
            status = if (sigMatches) VerificationStepStatus.VERIFIED else VerificationStepStatus.FAILED
        )

        val failure = when {
            !sizeOk -> "Downloaded APK size does not match GitHub release metadata."
            !hashOk -> "SHA-256 checksum verification failed. Never install an unverified APK."
            !pkgMatches -> "APK package ID does not match ${context.packageName}."
            !sigMatches -> "APK signing certificate does not match the currently installed app."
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
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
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
                PackageManager.GET_SIGNING_CERTIFICATES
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
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> emptyArray()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners
                else -> signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures ?: emptyArray()
        }
        val sha256 = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            sha256.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
