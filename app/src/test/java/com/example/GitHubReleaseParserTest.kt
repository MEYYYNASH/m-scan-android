package com.example

import com.example.core.updater.GitHubAssetDto
import com.example.core.updater.GitHubReleaseDto
import com.example.core.updater.GitHubReleaseSelector
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class GitHubReleaseParserTest {

    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()

    @Test
    fun `parse GitHub Release JSON and pick signed APK plus sha256 checksum`() {
        val sampleJson = """
            {
              "tag_name": "v1.0.1",
              "name": "M-Scan v1.0.1",
              "body": "Improved scanner edge detection and PDF compression.",
              "draft": false,
              "prerelease": false,
              "published_at": "2026-12-07T10:15:00Z",
              "assets": [
                {
                  "name": "source-code.zip",
                  "size": 1200000,
                  "browser_download_url": "https://example.com/source.zip"
                },
                {
                  "name": "M-Scan-v1.0.1.apk",
                  "size": 24500123,
                  "browser_download_url": "https://example.com/M-Scan-v1.0.1.apk"
                },
                {
                  "name": "M-Scan-v1.0.1-sha256.txt",
                  "size": 92,
                  "browser_download_url": "https://example.com/M-Scan-v1.0.1-sha256.txt"
                }
              ]
            }
        """.trimIndent()

        val dto = moshi.adapter(GitHubReleaseDto::class.java).fromJson(sampleJson)!!
        val resolved = GitHubReleaseSelector.resolveRelease(dto)

        assertNotNull(resolved)
        assertEquals("v1.0.1", resolved!!.tagName)
        assertEquals("M-Scan-v1.0.1.apk", resolved.apkAsset.name)
        assertEquals("M-Scan-v1.0.1-sha256.txt", resolved.checksumAsset?.name)
        assertEquals("2026-12-07", resolved.publishedAt)
    }

    @Test
    fun `ignores drafts, unsigned APKs, and source ZIPs`() {
        val releases = listOf(
            GitHubReleaseDto(
                tagName = "v2.0.0",
                draft = true,
                assets = listOf(GitHubAssetDto("M-Scan-v2.0.0.apk", 1000, null, "https://example.com/2.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.2.0-beta.1",
                prerelease = true,
                assets = listOf(GitHubAssetDto("M-Scan-v1.2.0-beta.1.apk", 1000, null, "https://example.com/beta.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.1.0",
                prerelease = false,
                assets = listOf(
                    GitHubAssetDto("app-release-unsigned.apk", 1000, null, "https://example.com/u.apk"),
                    GitHubAssetDto("M-Scan-v1.1.0.apk", 2000, null, "https://example.com/110.apk")
                )
            )
        )

        val stable = GitHubReleaseSelector.selectBestRelease(releases, includePrereleases = false)
        assertEquals("v1.1.0", stable?.tagName)
        assertEquals("M-Scan-v1.1.0.apk", stable?.apkAsset?.name)

        val withBeta = GitHubReleaseSelector.selectBestRelease(releases, includePrereleases = true)
        assertEquals("v1.2.0-beta.1", withBeta?.tagName)
    }

    @Test
    fun `returns null when release has no APK asset`() {
        val zipOnly = GitHubReleaseDto(
            tagName = "v1.0.5",
            assets = listOf(GitHubAssetDto("M-Scan-v1.0.5.zip", 5000, null, "https://example.com/src.zip"))
        )
        assertNull(GitHubReleaseSelector.resolveRelease(zipOnly))
    }

    @Test
    fun `parses standard sha256sum output for matching APK filename`() {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val txt = "$hash  M-Scan-v1.0.1.apk\n"
        assertEquals(hash, GitHubReleaseSelector.parseSha256Text(txt, "M-Scan-v1.0.1.apk"))
    }
}
