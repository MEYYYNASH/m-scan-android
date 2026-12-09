package com.example.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.ai.AiFailoverStrategy
import com.example.core.ai.AiModelOption
import com.example.ui.theme.MScanThemePreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.mScanDataStore: DataStore<Preferences> by preferencesDataStore(name = "mscan_prefs")

enum class QualityPreset(val label: String, val jpegQuality: Int, val maxDimensionPx: Int) {
    COMPACT("Compact (smallest PDF)", 65, 1400),
    BALANCED("Balanced (recommended)", 82, 2000),
    HIGH("High (archival)", 94, 2800)
}

data class UserPreferences(
    val hasCompletedOnboarding: Boolean = false,
    val userName: String = "Mey Astra",
    val appLanguage: String = "en",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePreset: MScanThemePreset = MScanThemePreset.CITRUS_GLASS,
    val customActionHex: String = MScanThemePreset.CITRUS_GLASS.actionHex,
    val customSelectedHex: String = MScanThemePreset.CITRUS_GLASS.selectedHex,
    val scanQuality: QualityPreset = QualityPreset.BALANCED,
    val pdfQuality: QualityPreset = QualityPreset.BALANCED,
    val ocrLanguageCode: String = "en",
    val autoCaptureEnabled: Boolean = true,
    val autoEnhanceEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val githubOwner: String = BuildConfig.GITHUB_OWNER,
    val githubRepo: String = BuildConfig.GITHUB_REPO,
    val includeBetaUpdates: Boolean = false,
    val lastUpdateCheckTimestamp: Long = 0L,
    val librarySortOption: String = "DATE_DESC",
    val libraryGridView: Boolean = false,
    val aiModelId: String = "gemini-3.8-flash",
    val aiDeepThinking: Boolean = false,
    val aiAutoModelFailover: Boolean = true,
    val aiCrossProviderFailover: Boolean = true,
    val aiFailoverStrategy: String = AiFailoverStrategy.FASTEST_FIRST.id,
    val aiFailoverTimeoutSeconds: Int = 20,
    val aiCustomFailoverOrder: String = AiModelOption.defaultCustomOrderCsv()
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val USER_NAME = stringPreferencesKey("user_name")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val CUSTOM_ACTION_HEX = stringPreferencesKey("custom_action_hex")
        val CUSTOM_SELECTED_HEX = stringPreferencesKey("custom_selected_hex")
        val SCAN_QUALITY = stringPreferencesKey("scan_quality")
        val PDF_QUALITY = stringPreferencesKey("pdf_quality")
        val OCR_LANG = stringPreferencesKey("ocr_lang")
        val AUTO_CAPTURE = booleanPreferencesKey("auto_capture")
        val AUTO_ENHANCE = booleanPreferencesKey("auto_enhance")
        val NOTIFICATIONS = booleanPreferencesKey("notifications")
        val GITHUB_OWNER = stringPreferencesKey("github_owner")
        val GITHUB_REPO = stringPreferencesKey("github_repo")
        val INCLUDE_BETA = booleanPreferencesKey("include_beta")
        val LAST_UPDATE_CHECK = longPreferencesKey("last_update_check")
        val LIBRARY_SORT_OPTION = stringPreferencesKey("library_sort_option")
        val LIBRARY_GRID_VIEW = booleanPreferencesKey("library_grid_view")
        val AI_MODEL_ID = stringPreferencesKey("ai_model_id")
        val AI_DEEP_THINKING = booleanPreferencesKey("ai_deep_thinking")
        val AI_AUTO_MODEL_FAILOVER = booleanPreferencesKey("ai_auto_model_failover")
        val AI_CROSS_PROVIDER_FAILOVER = booleanPreferencesKey("ai_cross_provider_failover")
        val AI_FAILOVER_STRATEGY = stringPreferencesKey("ai_failover_strategy")
        val AI_FAILOVER_TIMEOUT_SEC = intPreferencesKey("ai_failover_timeout_sec")
        val AI_CUSTOM_FAILOVER_ORDER = stringPreferencesKey("ai_custom_failover_order")
    }

    val preferencesFlow: Flow<UserPreferences> = context.mScanDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
        UserPreferences(
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false,
            userName = prefs[Keys.USER_NAME] ?: "Mey Astra",
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "en",
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            themePreset = prefs[Keys.THEME_PRESET]?.let { runCatching { MScanThemePreset.valueOf(it) }.getOrNull() }
                ?: MScanThemePreset.CITRUS_GLASS,
            customActionHex = prefs[Keys.CUSTOM_ACTION_HEX] ?: MScanThemePreset.CITRUS_GLASS.actionHex,
            customSelectedHex = prefs[Keys.CUSTOM_SELECTED_HEX] ?: MScanThemePreset.CITRUS_GLASS.selectedHex,
            scanQuality = prefs[Keys.SCAN_QUALITY]?.let { runCatching { QualityPreset.valueOf(it) }.getOrNull() }
                ?: QualityPreset.BALANCED,
            pdfQuality = prefs[Keys.PDF_QUALITY]?.let { runCatching { QualityPreset.valueOf(it) }.getOrNull() }
                ?: QualityPreset.BALANCED,
            ocrLanguageCode = prefs[Keys.OCR_LANG] ?: "en",
            autoCaptureEnabled = prefs[Keys.AUTO_CAPTURE] ?: true,
            autoEnhanceEnabled = prefs[Keys.AUTO_ENHANCE] ?: true,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            githubOwner = prefs[Keys.GITHUB_OWNER]?.ifBlank { BuildConfig.GITHUB_OWNER }
                ?: BuildConfig.GITHUB_OWNER,
            githubRepo = prefs[Keys.GITHUB_REPO]?.ifBlank { BuildConfig.GITHUB_REPO }
                ?: BuildConfig.GITHUB_REPO,
            includeBetaUpdates = prefs[Keys.INCLUDE_BETA] ?: false,
            lastUpdateCheckTimestamp = prefs[Keys.LAST_UPDATE_CHECK] ?: 0L,
            librarySortOption = prefs[Keys.LIBRARY_SORT_OPTION] ?: "DATE_DESC",
            libraryGridView = prefs[Keys.LIBRARY_GRID_VIEW] ?: false,
            aiModelId = prefs[Keys.AI_MODEL_ID] ?: "gemini-3.8-flash",
            aiDeepThinking = prefs[Keys.AI_DEEP_THINKING] ?: false,
            aiAutoModelFailover = prefs[Keys.AI_AUTO_MODEL_FAILOVER] ?: true,
            aiCrossProviderFailover = prefs[Keys.AI_CROSS_PROVIDER_FAILOVER] ?: true,
            aiFailoverStrategy = prefs[Keys.AI_FAILOVER_STRATEGY] ?: AiFailoverStrategy.FASTEST_FIRST.id,
            aiFailoverTimeoutSeconds = (prefs[Keys.AI_FAILOVER_TIMEOUT_SEC] ?: 20).coerceIn(8, 60),
            aiCustomFailoverOrder = prefs[Keys.AI_CUSTOM_FAILOVER_ORDER]?.ifBlank {
                AiModelOption.defaultCustomOrderCsv()
            } ?: AiModelOption.defaultCustomOrderCsv()
        )
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.mScanDataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }

    suspend fun setUserName(name: String) {
        context.mScanDataStore.edit { it[Keys.USER_NAME] = name.trim().ifEmpty { "Mey Astra" } }
    }

    suspend fun setAppLanguage(languageCode: String) {
        context.mScanDataStore.edit { it[Keys.APP_LANGUAGE] = languageCode.lowercase() }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.mScanDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setThemePreset(preset: MScanThemePreset) {
        context.mScanDataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun setCustomThemeColors(actionHex: String, selectedHex: String) {
        context.mScanDataStore.edit {
            it[Keys.THEME_PRESET] = MScanThemePreset.CUSTOM.name
            it[Keys.CUSTOM_ACTION_HEX] = actionHex.trim().uppercase()
            it[Keys.CUSTOM_SELECTED_HEX] = selectedHex.trim().uppercase()
        }
    }

    suspend fun setScanQuality(preset: QualityPreset) {
        context.mScanDataStore.edit { it[Keys.SCAN_QUALITY] = preset.name }
    }

    suspend fun setPdfQuality(preset: QualityPreset) {
        context.mScanDataStore.edit { it[Keys.PDF_QUALITY] = preset.name }
    }

    suspend fun setOcrLanguage(code: String) {
        context.mScanDataStore.edit { it[Keys.OCR_LANG] = code }
    }

    suspend fun setAutoCapture(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.AUTO_CAPTURE] = enabled }
    }

    suspend fun setAutoEnhance(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.AUTO_ENHANCE] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    suspend fun setGitHubRepository(owner: String, repo: String) {
        context.mScanDataStore.edit {
            it[Keys.GITHUB_OWNER] = owner.trim()
            it[Keys.GITHUB_REPO] = repo.trim()
        }
    }

    suspend fun setIncludeBetaUpdates(include: Boolean) {
        context.mScanDataStore.edit { it[Keys.INCLUDE_BETA] = include }
    }

    suspend fun recordUpdateCheck(timestampMs: Long = System.currentTimeMillis()) {
        context.mScanDataStore.edit { it[Keys.LAST_UPDATE_CHECK] = timestampMs }
    }

    suspend fun setLibrarySortOption(optionName: String) {
        context.mScanDataStore.edit { it[Keys.LIBRARY_SORT_OPTION] = optionName }
    }

    suspend fun setLibraryGridView(isGrid: Boolean) {
        context.mScanDataStore.edit { it[Keys.LIBRARY_GRID_VIEW] = isGrid }
    }

    suspend fun setAiModelId(modelId: String) {
        context.mScanDataStore.edit { it[Keys.AI_MODEL_ID] = modelId }
    }

    suspend fun setAiDeepThinking(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.AI_DEEP_THINKING] = enabled }
    }

    suspend fun setAiAutoModelFailover(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.AI_AUTO_MODEL_FAILOVER] = enabled }
    }

    suspend fun setAiCrossProviderFailover(enabled: Boolean) {
        context.mScanDataStore.edit { it[Keys.AI_CROSS_PROVIDER_FAILOVER] = enabled }
    }

    suspend fun setAiFailoverStrategy(strategy: AiFailoverStrategy) {
        context.mScanDataStore.edit { it[Keys.AI_FAILOVER_STRATEGY] = strategy.id }
    }

    suspend fun setAiFailoverTimeoutSeconds(seconds: Int) {
        context.mScanDataStore.edit { it[Keys.AI_FAILOVER_TIMEOUT_SEC] = seconds.coerceIn(8, 60) }
    }

    suspend fun setAiCustomFailoverOrder(order: List<AiModelOption>) {
        val csv = order.distinct().joinToString(",") { it.id }
        context.mScanDataStore.edit { it[Keys.AI_CUSTOM_FAILOVER_ORDER] = csv }
    }
}

