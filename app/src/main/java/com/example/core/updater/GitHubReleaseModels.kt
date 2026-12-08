package com.example.core.updater

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class GitHubReleaseDto(
    @Json(name = "tag_name") val tagName: String,
    @Json(name = "name") val name: String? = null,
    @Json(name = "body") val body: String? = null,
    @Json(name = "draft") val draft: Boolean = false,
    @Json(name = "prerelease") val prerelease: Boolean = false,
    @Json(name = "published_at") val publishedAt: String? = null,
    @Json(name = "html_url") val htmlUrl: String? = null,
    @Json(name = "assets") val assets: List<GitHubAssetDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubAssetDto(
    @Json(name = "name") val name: String,
    @Json(name = "size") val size: Long = 0L,
    @Json(name = "content_type") val contentType: String? = null,
    @Json(name = "browser_download_url") val browserDownloadUrl: String
)

data class ResolvedReleaseUpdate(
    val tagName: String,
    val version: SemanticVersion,
    val title: String,
    val releaseNotes: String,
    val publishedAt: String,
    val isPrerelease: Boolean,
    val apkAsset: GitHubAssetDto,
    val checksumAsset: GitHubAssetDto?
)

object GitHubReleaseSelector {

    /**
     * Selects the latest eligible release (ignoring drafts, and ignoring prereleases unless enabled)
     * that contains a valid .apk release asset (never GitHub source ZIPs).
     */
    fun selectBestRelease(
        releases: List<GitHubReleaseDto>,
        includePrereleases: Boolean
    ): ResolvedReleaseUpdate? {
        return releases
            .asSequence()
            .filter { !it.draft }
            .filter { includePrereleases || !it.prerelease }
            .mapNotNull { resolveRelease(it) }
            .maxByOrNull { it.version }
    }

    fun resolveRelease(release: GitHubReleaseDto): ResolvedReleaseUpdate? {
        if (release.draft) return null
        val parsedVersion = SemanticVersion.parse(release.tagName) ?: return null
        val apkAsset = selectApkAsset(release.assets) ?: return null
        val checksumAsset = selectChecksumAsset(release.assets, apkAsset.name)
        return ResolvedReleaseUpdate(
            tagName = release.tagName,
            version = parsedVersion,
            title = release.name?.takeIf { it.isNotBlank() } ?: "M-Scan ${release.tagName}",
            releaseNotes = release.body?.takeIf { it.isNotBlank() } ?: "Bug fixes and performance improvements.",
            publishedAt = release.publishedAt?.substringBefore('T').orEmpty(),
            isPrerelease = release.prerelease,
            apkAsset = apkAsset,
            checksumAsset = checksumAsset
        )
    }

    fun selectApkAsset(assets: List<GitHubAssetDto>): GitHubAssetDto? {
        val apks = assets.filter { asset ->
            val lower = asset.name.lowercase()
            lower.endsWith(".apk") && !lower.contains("unsigned") && !lower.contains("androidtest")
        }
        if (apks.isEmpty()) return null
        // Prefer M-Scan-named release APK first
        return apks.firstOrNull { it.name.contains("m-scan", ignoreCase = true) }
            ?: apks.firstOrNull { !it.name.contains("debug", ignoreCase = true) }
            ?: apks.first()
    }

    fun selectChecksumAsset(assets: List<GitHubAssetDto>, apkName: String): GitHubAssetDto? {
        val base = apkName.removeSuffix(".apk").lowercase()
        return assets.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            (lower.contains("sha256") || lower.endsWith(".sha256") || lower.endsWith(".sha256.txt")) &&
                lower.contains(base)
        } ?: assets.firstOrNull { asset ->
            val lower = asset.name.lowercase()
            lower.contains("sha256") && (lower.endsWith(".txt") || lower.endsWith(".sha256"))
        }
    }

    /**
     * Parses a standard sha256sum file line like:
     * "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855  M-Scan-v1.0.1.apk"
     */
    fun parseSha256Text(rawText: String, expectedFileName: String? = null): String? {
        val hexRegex = Regex("""\b([a-fA-F0-9]{64})\b""")
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (!expectedFileName.isNullOrBlank()) {
            val matchingLine = lines.firstOrNull { it.contains(expectedFileName, ignoreCase = true) }
            if (matchingLine != null) {
                hexRegex.find(matchingLine)?.groupValues?.get(1)?.let { return it.lowercase() }
            }
        }
        return lines.firstNotNullOfOrNull { line ->
            hexRegex.find(line)?.groupValues?.get(1)?.lowercase()
        }
    }
}
