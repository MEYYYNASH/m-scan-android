package com.example.core.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val installedVersion: String) : UpdateUiState
    data class Available(
        val installedVersion: String,
        val release: ResolvedReleaseUpdate
    ) : UpdateUiState
    data class Downloading(
        val installedVersion: String,
        val release: ResolvedReleaseUpdate,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateUiState
    data class Verifying(
        val installedVersion: String,
        val release: ResolvedReleaseUpdate
    ) : UpdateUiState
    data class ReadyToInstall(
        val installedVersion: String,
        val release: ResolvedReleaseUpdate,
        val apkFile: File,
        val report: ApkVerificationReport
    ) : UpdateUiState
    data class VerificationFailed(
        val installedVersion: String,
        val release: ResolvedReleaseUpdate,
        val report: ApkVerificationReport
    ) : UpdateUiState
    data class Error(val message: String, val isRateLimited: Boolean = false) : UpdateUiState
}

class UpdateManager(
    private val context: Context,
    private val api: GitHubReleaseApi = createDefaultApi()
) {
    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    fun getInstalledVersionName(): String {
        return runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            info.versionName ?: BuildConfig.VERSION_NAME
        }.getOrDefault(BuildConfig.VERSION_NAME)
    }

    suspend fun checkForUpdates(
        owner: String,
        repo: String,
        includePrereleases: Boolean
    ): UpdateUiState = withContext(Dispatchers.IO) {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        if (cleanOwner.isEmpty() || cleanRepo.isEmpty()) {
            val err = UpdateUiState.Error("Configure your GitHub repository owner and name in Settings.")
            _state.value = err
            return@withContext err
        }

        _state.value = UpdateUiState.Checking
        val installed = getInstalledVersionName()
        try {
            val resolved: ResolvedReleaseUpdate? = if (!includePrereleases) {
                val resp = api.getLatestRelease(cleanOwner, cleanRepo)
                if (resp.code() == 403 && resp.headers()["X-RateLimit-Remaining"] == "0") {
                    val err = UpdateUiState.Error(
                        "GitHub API rate limit reached. Try again in a few minutes.",
                        isRateLimited = true
                    )
                    _state.value = err
                    return@withContext err
                }
                if (resp.code() == 404) {
                    val upToDate = UpdateUiState.UpToDate(installed)
                    _state.value = upToDate
                    return@withContext upToDate
                }
                if (!resp.isSuccessful) {
                    val err = UpdateUiState.Error("Unable to check for updates (HTTP ${resp.code()}). Try again later.")
                    _state.value = err
                    return@withContext err
                }
                resp.body()?.let { GitHubReleaseSelector.resolveRelease(it) }
            } else {
                val resp = api.getReleases(cleanOwner, cleanRepo)
                if (resp.code() == 403 && resp.headers()["X-RateLimit-Remaining"] == "0") {
                    val err = UpdateUiState.Error(
                        "GitHub API rate limit reached. Try again later.",
                        isRateLimited = true
                    )
                    _state.value = err
                    return@withContext err
                }
                if (!resp.isSuccessful) {
                    val err = UpdateUiState.Error("Unable to check for updates (HTTP ${resp.code()}). Try again later.")
                    _state.value = err
                    return@withContext err
                }
                GitHubReleaseSelector.selectBestRelease(resp.body().orEmpty(), includePrereleases = true)
            }

            if (resolved == null) {
                val upToDate = UpdateUiState.UpToDate(installed)
                _state.value = upToDate
                return@withContext upToDate
            }

            val nextState = if (SemanticVersion.isNewer(resolved.tagName, installed)) {
                UpdateUiState.Available(installed, resolved)
            } else {
                UpdateUiState.UpToDate(installed)
            }
            _state.value = nextState
            nextState
        } catch (e: Exception) {
            val err = UpdateUiState.Error("Unable to check for updates. Check your internet connection and try again.")
            _state.value = err
            err
        }
    }

    suspend fun downloadAndVerify(release: ResolvedReleaseUpdate) = withContext(Dispatchers.IO) {
        val installed = getInstalledVersionName()
        try {
            // 1. Download SHA-256 checksum text asset first (mandatory for integrity verification)
            val expectedSha256: String? = release.checksumAsset?.let { checksumAsset ->
                val resp = api.downloadTextAsset(checksumAsset.browserDownloadUrl)
                if (resp.isSuccessful) {
                    val bodyText = resp.body()?.string().orEmpty()
                    GitHubReleaseSelector.parseSha256Text(bodyText, release.apkAsset.name)
                } else {
                    null
                }
            }

            // 2. Stream APK download with real progress
            val targetApk = File(updatesDir, release.apkAsset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))
            if (targetApk.exists()) targetApk.delete()

            val response = api.downloadBinaryAsset(release.apkAsset.browserDownloadUrl)
            val body = response.body()
            if (!response.isSuccessful || body == null) {
                _state.value = UpdateUiState.Error("Failed to download APK (HTTP ${response.code()}).")
                return@withContext
            }

            val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkAsset.size
            var downloaded = 0L
            var lastEmitMs = 0L
            _state.value = UpdateUiState.Downloading(
                installedVersion = installed,
                release = release,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = totalBytes
            )
            body.byteStream().buffered(64 * 1024).use { input ->
                FileOutputStream(targetApk).buffered(64 * 1024).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read = input.read(buffer)
                    while (read != -1) {
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - lastEmitMs >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastEmitMs = now
                            val progress = if (totalBytes > 0L) {
                                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            _state.value = UpdateUiState.Downloading(
                                installedVersion = installed,
                                release = release,
                                progress = progress,
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes
                            )
                        }
                        read = input.read(buffer)
                    }
                    output.flush()
                }
            }

            // 3. Run 4-step verification
            _state.value = UpdateUiState.Verifying(installed, release)
            val report = ApkVerifier.verifyDownloadedApk(
                context = context,
                apkFile = targetApk,
                expectedSizeBytes = release.apkAsset.size,
                expectedSha256 = expectedSha256,
                expectedVersionLabel = release.version.toString()
            )

            if (report.isAllVerified) {
                _state.value = UpdateUiState.ReadyToInstall(
                    installedVersion = installed,
                    release = release,
                    apkFile = targetApk,
                    report = report
                )
            } else {
                // Delete unverified APK immediately for security
                targetApk.delete()
                _state.value = UpdateUiState.VerificationFailed(
                    installedVersion = installed,
                    release = release,
                    report = report
                )
            }
        } catch (e: Exception) {
            _state.value = UpdateUiState.Error("APK download failed: ${e.localizedMessage ?: "Network error"}")
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createInstallApkIntent(apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun resetState() {
        _state.value = UpdateUiState.Idle
    }

    companion object {
        fun createDefaultApi(): GitHubReleaseApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
            val moshi = Moshi.Builder()
                .addLast(KotlinJsonAdapterFactory())
                .build()
            return Retrofit.Builder()
                .baseUrl("https://api.github.com/")
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(GitHubReleaseApi::class.java)
        }
    }
}
