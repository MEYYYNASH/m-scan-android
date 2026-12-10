package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AiChatMessage
import com.example.core.ai.AiErrorFormatter
import com.example.core.ai.AiFailoverStrategy
import com.example.core.ai.AiModelHealthTracker
import com.example.core.ai.AiModelOption
import com.example.core.ai.AiProgressMath
import com.example.core.ai.AiProvider
import com.example.core.ai.AudioRecorderHelper
import com.example.core.ai.DeepResearchClient
import com.example.core.ai.DeepResearchUiState
import com.example.core.ai.DocumentAiRepository
import com.example.core.ai.DocumentAiSummary
import com.example.core.ai.GeminiUserKeyAiRepository
import com.example.core.ai.LiveSessionMode
import com.example.core.ai.LiveTranslationClient
import com.example.core.ai.LiveTranslationUiState
import com.example.core.ai.OfficeFileExtractor
import com.example.core.ai.TranslationLanguage
import com.example.core.ai.UploadedDocumentPayload
import com.example.core.ai.UploadedFileAnalysis
import com.example.core.database.ChatMessageEntity
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderWithStats
import com.example.core.database.MScanDatabase
import com.example.core.database.OcrHistoryEntity
import com.example.core.database.OcrHistoryWithDocument
import com.example.core.database.SearchHistoryEntity
import com.example.core.database.TagMetadata
import com.example.ui.assistant.ChatFileKey
import com.example.ui.assistant.FileChatHubState
import com.example.ui.assistant.toAiChatMessage
import com.example.core.datastore.QualityPreset
import com.example.core.datastore.UserPreferences
import com.example.core.datastore.UserPreferencesRepository
import com.example.core.network.NetworkMonitor
import com.example.core.notifications.AppNotificationHelper
import com.example.core.notifications.AppNotificationItem
import com.example.core.notifications.NotificationCategory
import com.example.core.pdf.PdfEditSpec
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.PdfPageSize
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.OcrEngine
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.processor.CropEngine
import com.example.core.scanner.processor.ScanQualityReport
import com.example.core.security.ApiKeySummary
import com.example.core.security.SecureApiKeyStore
import com.example.core.storage.DeviceStorageOverview
import com.example.core.storage.DocumentRepository
import com.example.core.storage.DocumentStorageManager
import com.example.core.updater.ResolvedReleaseUpdate
import com.example.core.updater.UpdateCheckWorker
import com.example.core.updater.UpdateManager
import com.example.core.updater.UpdateUiState
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.MScanThemePreset
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class SuccessEvent(
    val title: String,
    val message: String,
    val documentId: Long? = null
)

enum class TopIslandKind {
    IDLE,
    CHECKING_UPDATES,
    UP_TO_DATE,
    OCR_RUNNING,
    EXPORTED,
    SAVED,
    ERROR
}

data class TopIslandState(
    val kind: TopIslandKind = TopIslandKind.IDLE,
    val message: String = "M-Scan",
    val eventId: Long = 0L
)

data class ScanExportProgress(
    val fraction: Float,
    val stageLabel: String
)

data class ScannedPageDraft(
    val id: String = java.util.UUID.randomUUID().toString(),
    val rawFile: File,
    val processedFile: File = rawFile,
    val config: ScanEditConfig = ScanEditConfig(),
    val qualityReport: ScanQualityReport = ScanQualityReport(),
    val isFromGallery: Boolean = false,
    val detectionConfidence: Float? = null
)

data class AiScreenState(
    val selectedDocumentId: Long? = null,
    val isLoadingSummary: Boolean = false,
    val progressFraction: Float = 0f,
    val progressStage: String = "",
    val summary: DocumentAiSummary? = null,
    val chatMessages: List<AiChatMessage> = emptyList(),
    val streamingAnswer: String = "",
    val isAnswering: Boolean = false,
    val error: String? = null
)

data class UploadedFileAiState(
    val payload: UploadedDocumentPayload? = null,
    val isAnalyzing: Boolean = false,
    val progressFraction: Float = 0f,
    val progressStage: String = "",
    val analysis: UploadedFileAnalysis? = null,
    val chatMessages: List<AiChatMessage> = emptyList(),
    val streamingAnswer: String = "",
    val isAnswering: Boolean = false,
    val error: String? = null
)

data class AudioTranscriptionUiState(
    val sourceLabel: String = "",
    val languageHint: String = "Khmer (ភាសាខ្មែរ) and English",
    val isRecording: Boolean = false,
    val amplitude: Float = 0f,
    val elapsedSeconds: Int = 0,
    val isTranscribing: Boolean = false,
    val transcribingProgress: Float = 0f,
    val transcribingStage: String = "",
    val isLiveCaptioningChunk: Boolean = false,
    val transcriptText: String = "",
    val aiReplyPrompt: String = "",
    val aiReplyText: String = "",
    val aiReplyProgress: Float = 0f,
    val isReplyingWithAi: Boolean = false,
    val aiReplyError: String? = null,
    val error: String? = null
)

data class TextTranslationUiState(
    val sourceText: String = "",
    val translatedText: String = "",
    val isTranslating: Boolean = false,
    val error: String? = null,
    val showSettingsAction: Boolean = false
)

data class OcrUiState(
    val documentId: Long? = null,
    val isRunning: Boolean = false,
    val progressFraction: Float = 0f,
    val progressStage: String = "",
    val extractedText: String = "",
    val languageCode: String = "en",
    val pagesProcessed: Int = 0,
    val error: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class MScanAppViewModel(application: Application) : AndroidViewModel(application) {

    private val database = MScanDatabase.getInstance(application)
    val storageManager = DocumentStorageManager(application)
    val repository = DocumentRepository(
        documentDao = database.documentDao(),
        folderDao = database.folderDao(),
        searchHistoryDao = database.searchHistoryDao(),
        storageManager = storageManager,
        ocrHistoryDao = database.ocrHistoryDao(),
        documentTagDao = database.documentTagDao(),
        chatMessageDao = database.chatMessageDao()
    )
    val preferencesRepository = UserPreferencesRepository(application)
    val ocrEngine = OcrEngine()
    val apiKeyStore = SecureApiKeyStore(application)
    val userKeyAiRepo = GeminiUserKeyAiRepository(apiKeyStore)
    val aiRepository: DocumentAiRepository = userKeyAiRepo
    private val liveTranslationClient = LiveTranslationClient(application, userKeyAiRepo)
    private val transcriptionRecorder = AudioRecorderHelper()
    private val deepResearchClient = DeepResearchClient(userKeyAiRepo)
    val updateManager = UpdateManager(application)
    private val networkMonitor = NetworkMonitor(application)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    private val _hasApiKey = MutableStateFlow(apiKeyStore.hasApiKey())
    val hasApiKey: StateFlow<Boolean> = _hasApiKey.asStateFlow()

    private val _maskedApiKey = MutableStateFlow(apiKeyStore.getMaskedPreview())
    val maskedApiKey: StateFlow<String?> = _maskedApiKey.asStateFlow()

    private val _savedApiKeys = MutableStateFlow(apiKeyStore.getKeySummaries())
    val savedApiKeys: StateFlow<List<ApiKeySummary>> = _savedApiKeys.asStateFlow()

    private val _configuredProviders = MutableStateFlow(apiKeyStore.getConfiguredProviders())
    val configuredProviders: StateFlow<Set<AiProvider>> = _configuredProviders.asStateFlow()

    private val _isLibraryLoaded = MutableStateFlow(false)
    private val _isPreferencesLoaded = MutableStateFlow(false)
    val isLibraryLoaded: StateFlow<Boolean> = combine(_isLibraryLoaded, _isPreferencesLoaded) { lib, prefsLoaded ->
        lib && prefsLoaded
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _topIsland = MutableStateFlow(TopIslandState())
    val topIsland: StateFlow<TopIslandState> = _topIsland.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .onEach { _isPreferencesLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    val activeDocuments: StateFlow<List<DocumentEntity>> = repository.activeDocuments
        .onEach { _isLibraryLoaded.value = true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val scannedDocuments: StateFlow<List<DocumentEntity>> = repository.scannedDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentOcrHistory: StateFlow<List<OcrHistoryWithDocument>> = repository.recentOcrHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteDocuments: StateFlow<List<DocumentEntity>> = repository.favoriteDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val deletedDocuments: StateFlow<List<DocumentEntity>> = repository.deletedDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val foldersWithStats: StateFlow<List<FolderWithStats>> = repository.foldersWithStats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val totalStorageBytes: StateFlow<Long> = repository.totalStorageBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0L)

    val totalPages: StateFlow<Int> = repository.totalPages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val totalDocumentCount: StateFlow<Int> = repository.totalDocumentCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val storageOverview: StateFlow<DeviceStorageOverview> = totalStorageBytes
        .map { appBytes -> storageManager.getDeviceStorageOverview(appBytes) }
        .flowOn(Dispatchers.IO)
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            DeviceStorageOverview(0L, 0L, 0L)
        )

    val recentSearches: StateFlow<List<SearchHistoryEntity>> = repository.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableTags: StateFlow<List<String>> = repository.activeDistinctTags
        .map { TagMetadata.mergeAvailableTags(it) }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            TagMetadata.DEFAULT_SUGGESTED_TAGS
        )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchResults: StateFlow<List<DocumentEntity>> = _searchQuery
        .flatMapLatest { q ->
            if (q.isBlank()) flowOf(emptyList()) else repository.searchDocuments(q)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val updateState: StateFlow<UpdateUiState> = updateManager.state

    private val _showUpdateDialog = MutableStateFlow(false)
    val showUpdateDialog: StateFlow<Boolean> = _showUpdateDialog.asStateFlow()

    private val _successEvent = MutableStateFlow<SuccessEvent?>(null)
    val successEvent: StateFlow<SuccessEvent?> = _successEvent.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _scanExportProgress = MutableStateFlow<ScanExportProgress?>(null)
    val scanExportProgress: StateFlow<ScanExportProgress?> = _scanExportProgress.asStateFlow()
    private var activeScanExportJob: Job? = null

    private val _ocrState = MutableStateFlow(OcrUiState())
    val ocrState: StateFlow<OcrUiState> = _ocrState.asStateFlow()
    private var ocrJob: Job? = null

    private val _aiState = MutableStateFlow(AiScreenState())
    val aiState: StateFlow<AiScreenState> = _aiState.asStateFlow()
    private var analyzeDocumentJob: Job? = null

    private val _fileChatState = MutableStateFlow(FileChatHubState())
    val fileChatState: StateFlow<FileChatHubState> = _fileChatState.asStateFlow()
    val chatSummaries: StateFlow<Map<String, com.example.core.database.ChatFileSummary>> =
        repository.observeChatSummaries()
            .map { rows -> rows.associateBy { it.fileId } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())
    private var loadFileChatJob: Job? = null
    private val activeFileAskJobs = mutableMapOf<String, Job>()

    private val _uploadedFileAiState = MutableStateFlow(UploadedFileAiState())
    val uploadedFileAiState: StateFlow<UploadedFileAiState> = _uploadedFileAiState.asStateFlow()
    private var analyzeUploadedFileJob: Job? = null

    val liveTranslationState: StateFlow<LiveTranslationUiState> = liveTranslationClient.state
    val liveMicAmplitude: StateFlow<Float> = liveTranslationClient.micAmplitude
    val transcriptionMicAmplitude: StateFlow<Float> = transcriptionRecorder.amplitude

    private val _audioTranscriptionState = MutableStateFlow(AudioTranscriptionUiState())
    val audioTranscriptionState: StateFlow<AudioTranscriptionUiState> = _audioTranscriptionState.asStateFlow()
    private var transcriptionMeterJob: Job? = null
    private var transcriptionTaskJob: Job? = null

    private val _textTranslationState = MutableStateFlow(TextTranslationUiState())
    val textTranslationState: StateFlow<TextTranslationUiState> = _textTranslationState.asStateFlow()
    private var textTranslationJob: Job? = null

    private val _deepResearchState = MutableStateFlow(DeepResearchUiState())
    val deepResearchState: StateFlow<DeepResearchUiState> = _deepResearchState.asStateFlow()
    private var deepResearchJob: Job? = null

    val installedVersionName: String
        get() = updateManager.getInstalledVersionName()

    private val _appNotifications = MutableStateFlow(
        listOf(
            AppNotificationItem(
                id = 1001L,
                titleEn = "Continuous Batch Scanner Ready",
                titleKm = "មុខងារស្កេនច្រើនទំព័រជាប់គ្នា (Batch) រួចរាល់",
                bodyEn = "Scan multiple pages in sequence with live thumbnail previews, 60fps edge tracking, and 1-tap PDF combine.",
                bodyKm = "ស្កេនឯកសារច្រើនទំព័រជាប់គ្នា ជាមួយរូបតូចបង្ហាញផ្ទាល់ និងការបញ្ចូលជា PDF តែម្តង។",
                category = NotificationCategory.SCANS,
                isRead = false
            ),
            AppNotificationItem(
                id = 1002L,
                titleEn = "Multi-Provider AI Failover Active",
                titleKm = "មុខងារប្ដូរម៉ូដែល AI ស្វ័យប្រវត្តិបានបើក",
                bodyEn = "Backup API keys and alternative models rotate automatically when rate limits or timeouts occur.",
                bodyKm = "ប្ដូរ API Key បម្រុង និងម៉ូដែលជំនួសដោយស្វ័យប្រវត្តិ នៅពេលអស់ Quota ឬ Timeout។",
                category = NotificationCategory.AI_OCR,
                isRead = false
            )
        )
    )
    val appNotifications: StateFlow<List<AppNotificationItem>> = _appNotifications.asStateFlow()

    val homeNotifications: StateFlow<List<String>> = combine(
        totalDocumentCount,
        deletedDocuments,
        updateState
    ) { count, trashed, upd ->
        buildList {
            if (upd is UpdateUiState.Available) {
                add("Update available: M-Scan ${upd.release.tagName} is ready to download.")
            }
            if (trashed.isNotEmpty()) {
                add("${trashed.size} document(s) are in trash and can be restored.")
            }
            if (count == 0) {
                add("Tap the center scan button to digitize your first document.")
            } else {
                add("Library stored locally: $count document(s) indexed for OCR search.")
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        AppNotificationHelper.ensureChannel(application)
        viewModelScope.launch {
            try {
                repository.ensureDefaultFolders()
            } finally {
                _isLibraryLoaded.value = true
            }
        }
        UpdateCheckWorker.schedulePeriodicCheck(application)
        viewModelScope.launch {
            updateState.collect { st ->
                when (st) {
                    is UpdateUiState.Checking -> emitIsland(TopIslandKind.CHECKING_UPDATES, "Checking for updates")
                    is UpdateUiState.UpToDate -> emitIsland(TopIslandKind.UP_TO_DATE, "Up to date (v${st.installedVersion})")
                    is UpdateUiState.Available -> {
                        emitIsland(TopIslandKind.SAVED, "Update ${st.release.tagName} available")
                        pushActivityNotification(
                            titleEn = "Update ${st.release.tagName} Available",
                            titleKm = "មានកំណែថ្មី ${st.release.tagName}",
                            bodyEn = "A verified new M-Scan release is ready to download and install.",
                            bodyKm = "កំណែអាប់ដេតថ្មីរបស់ M-Scan រួចរាល់សម្រាប់ទាញយក និងដំឡើង។",
                            category = NotificationCategory.UPDATES,
                            isUpdateAlert = true
                        )
                    }
                    is UpdateUiState.Error -> emitIsland(TopIslandKind.ERROR, st.message)
                    else -> Unit
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        liveTranslationClient.release()
        transcriptionRecorder.cancelRecording()
        transcriptionMeterJob?.cancel()
        transcriptionTaskJob?.cancel()
        analyzeDocumentJob?.cancel()
        analyzeUploadedFileJob?.cancel()
        ocrJob?.cancel()
        deepResearchJob?.cancel()
        networkMonitor.unregister()
    }

    fun emitIsland(kind: TopIslandKind, message: String) {
        _topIsland.value = TopIslandState(
            kind = kind,
            message = message,
            eventId = System.nanoTime()
        )
    }

    fun resetIslandToIdle() {
        _topIsland.value = TopIslandState(kind = TopIslandKind.IDLE, message = "M-Scan")
    }

    fun dismissSuccessEvent() {
        _successEvent.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun clearLastError() {
        _lastError.value = null
    }

    fun postStatusMessage(msg: String) {
        _statusMessage.value = msg
        emitIsland(TopIslandKind.SAVED, msg)
    }

    // --- Themes & API Key ---
    fun updateUserName(name: String) {
        viewModelScope.launch { preferencesRepository.setUserName(name) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
    }

    fun setThemePreset(preset: MScanThemePreset) {
        viewModelScope.launch {
            preferencesRepository.setThemePreset(preset)
            emitIsland(TopIslandKind.SAVED, "Theme: ${preset.displayName}")
        }
    }

    fun setCustomThemeColors(actionHex: String, selectedHex: String) {
        viewModelScope.launch {
            preferencesRepository.setCustomThemeColors(actionHex, selectedHex)
            emitIsland(TopIslandKind.SAVED, "Custom theme applied")
        }
    }

    fun addAiApiKey(provider: AiProvider, token: String) {
        val cleaned = token.trim()
        if (cleaned.isEmpty()) return
        val added = apiKeyStore.addKey(provider, cleaned)
        refreshApiKeyStates()
        if (added) {
            // Auto-align selected model if the current selection belongs to an unconfigured provider
            val activeProviders = _configuredProviders.value
            val currentModel = AiModelOption.fromStored(preferences.value.aiModelId)
            val resolved = AiModelOption.resolveForProviders(preferences.value.aiModelId, activeProviders)
            if (resolved != currentModel) {
                setAiModel(resolved)
            }
            val countForProvider = _savedApiKeys.value.count { it.provider == provider }
            emitIsland(TopIslandKind.SAVED, "${provider.displayName} key #$countForProvider added")
        }
    }

    fun removeAiApiKey(keyId: String) {
        apiKeyStore.removeKey(keyId)
        refreshApiKeyStates()
        val activeProviders = _configuredProviders.value
        if (activeProviders.isNotEmpty()) {
            val currentModel = AiModelOption.fromStored(preferences.value.aiModelId)
            val resolved = AiModelOption.resolveForProviders(preferences.value.aiModelId, activeProviders)
            if (resolved != currentModel) {
                setAiModel(resolved)
            }
        }
        emitIsland(TopIslandKind.SAVED, "API key removed")
    }

    fun saveAiApiKey(token: String) {
        val cleaned = token.trim()
        if (cleaned.isEmpty()) {
            clearAiApiKey()
            return
        }
        val detected = AiProvider.detectFromKey(cleaned) ?: AiProvider.GEMINI
        addAiApiKey(detected, cleaned)
    }

    fun clearAiApiKey() {
        apiKeyStore.clearApiKey()
        refreshApiKeyStates()
        emitIsland(TopIslandKind.SAVED, "All API keys removed")
    }

    fun promoteAiApiKeyToPrimary(keyId: String) {
        apiKeyStore.promoteKeyToPrimary(keyId)
        refreshApiKeyStates()
        val isKm = AppLanguage.fromCode(preferences.value.appLanguage) == AppLanguage.KHMER
        emitIsland(
            TopIslandKind.SAVED,
            if (isKm) "បានដាក់ API Key ជាគោល (#1)" else "Promoted key to Primary (#1)"
        )
    }

    fun resetAiCooldowns() {
        AiModelHealthTracker.clearAll()
        val isKm = AppLanguage.fromCode(preferences.value.appLanguage) == AppLanguage.KHMER
        emitIsland(
            TopIslandKind.SAVED,
            if (isKm) "បានសម្អាត Cooldown ម៉ូដែល និង Key" else "Reset all key & model cooldowns"
        )
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferencesRepository.setAppLanguage(language.code)
            emitIsland(
                TopIslandKind.SAVED,
                if (language == AppLanguage.KHMER) "ភាសាខ្មែរបានបើក (Khmer enabled)" else "Language: English"
            )
        }
    }

    fun setAiAutoModelFailover(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAiAutoModelFailover(enabled) }
    }

    fun setAiCrossProviderFailover(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAiCrossProviderFailover(enabled) }
    }

    fun setAiFailoverStrategy(strategy: AiFailoverStrategy) {
        viewModelScope.launch { preferencesRepository.setAiFailoverStrategy(strategy) }
    }

    fun setAiFailoverTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { preferencesRepository.setAiFailoverTimeoutSeconds(seconds) }
    }

    fun moveFailoverModelPriority(model: AiModelOption, delta: Int) {
        viewModelScope.launch {
            val currentOrder = AiModelOption.parseCustomOrder(preferences.value.aiCustomFailoverOrder).toMutableList()
            val index = currentOrder.indexOf(model)
            if (index < 0) return@launch
            val targetIndex = (index + delta).coerceIn(0, currentOrder.lastIndex)
            if (targetIndex == index) return@launch
            val item = currentOrder.removeAt(index)
            currentOrder.add(targetIndex, item)
            preferencesRepository.setAiCustomFailoverOrder(currentOrder)
        }
    }

    fun resetFailoverModelPriority() {
        viewModelScope.launch {
            preferencesRepository.setAiCustomFailoverOrder(AiModelOption.entries.toList())
            val isKm = AppLanguage.fromCode(preferences.value.appLanguage) == AppLanguage.KHMER
            emitIsland(
                TopIslandKind.SAVED,
                if (isKm) "បានកំណត់លំដាប់ម៉ូដែលឡើងវិញ" else "Reset model failover priority"
            )
        }
    }

    private fun refreshApiKeyStates() {
        _hasApiKey.value = apiKeyStore.hasApiKey()
        _maskedApiKey.value = apiKeyStore.getMaskedPreview()
        _savedApiKeys.value = apiKeyStore.getKeySummaries()
        _configuredProviders.value = apiKeyStore.getConfiguredProviders()
    }

    fun setScanQuality(preset: QualityPreset) {
        viewModelScope.launch { preferencesRepository.setScanQuality(preset) }
    }

    fun setPdfQuality(preset: QualityPreset) {
        viewModelScope.launch { preferencesRepository.setPdfQuality(preset) }
    }

    fun setOcrLanguage(code: String) {
        viewModelScope.launch { preferencesRepository.setOcrLanguage(code) }
    }

    fun setAutoCapture(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoCapture(enabled) }
    }

    fun setAutoEnhance(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoEnhance(enabled) }
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setNotificationsEnabled(enabled) }
    }

    fun pushActivityNotification(
        titleEn: String,
        titleKm: String,
        bodyEn: String,
        bodyKm: String,
        category: NotificationCategory,
        documentId: Long? = null,
        isUpdateAlert: Boolean = false,
        postSystemAlert: Boolean = true
    ) {
        val item = AppNotificationItem(
            id = System.nanoTime(),
            titleEn = titleEn,
            titleKm = titleKm,
            bodyEn = bodyEn,
            bodyKm = bodyKm,
            category = category,
            timestampMs = System.currentTimeMillis(),
            documentId = documentId,
            isUpdateAlert = isUpdateAlert,
            isRead = false
        )
        _appNotifications.update { current ->
            (listOf(item) + current).take(35)
        }
        if (postSystemAlert && preferences.value.notificationsEnabled) {
            val isKm = AppLanguage.fromCode(preferences.value.appLanguage) == AppLanguage.KHMER
            AppNotificationHelper.postSystemNotification(
                context = getApplication(),
                notificationId = (item.id and 0x7FFFFFFFL).toInt(),
                title = if (isKm) titleKm else titleEn,
                body = if (isKm) bodyKm else bodyEn
            )
        }
    }

    fun markNotificationRead(id: Long) {
        _appNotifications.update { list ->
            list.map { if (it.id == id) it.copy(isRead = true) else it }
        }
    }

    fun markAllNotificationsRead() {
        _appNotifications.update { list ->
            list.map { it.copy(isRead = true) }
        }
    }

    fun dismissNotification(id: Long) {
        _appNotifications.update { list ->
            list.filterNot { it.id == id }
        }
    }

    fun clearAllNotifications() {
        _appNotifications.value = emptyList()
    }

    fun sendTestNotification() {
        val isKm = AppLanguage.fromCode(preferences.value.appLanguage) == AppLanguage.KHMER
        pushActivityNotification(
            titleEn = "M-Scan Notifications Active",
            titleKm = "ការជូនដំណឹង M-Scan ដំណើរការល្អ",
            bodyEn = "You will receive instant alerts when batch scans, PDF exports, OCR, and updates complete.",
            bodyKm = "អ្នកនឹងទទួលបានដំណឹងភ្លាមៗនៅពេលការស្កេន PDF, OCR និងកំណែអាប់ដេតរួចរាល់។",
            category = NotificationCategory.SCANS,
            postSystemAlert = true
        )
        emitIsland(
            TopIslandKind.SAVED,
            if (isKm) "បានផ្ញើការជូនដំណឹងសាកល្បង" else "Test notification sent"
        )
    }

    fun updateGitHubRepo(owner: String, repo: String) {
        viewModelScope.launch {
            preferencesRepository.setGitHubRepository(owner, repo)
            emitIsland(TopIslandKind.SAVED, "Repo updated")
        }
    }

    fun setIncludeBetaUpdates(include: Boolean) {
        viewModelScope.launch { preferencesRepository.setIncludeBetaUpdates(include) }
    }

    fun setLibrarySortOption(optionName: String) {
        viewModelScope.launch { preferencesRepository.setLibrarySortOption(optionName) }
    }

    fun setLibraryGridView(isGrid: Boolean) {
        viewModelScope.launch { preferencesRepository.setLibraryGridView(isGrid) }
    }

    // --- Search ---
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun submitSearch(query: String) {
        _searchQuery.value = query
        viewModelScope.launch { repository.recordSearch(query) }
    }

    fun removeSearchHistory(query: String) {
        viewModelScope.launch { repository.removeSearchHistory(query) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { repository.clearSearchHistory() }
    }

    // --- Folders & File Management ---
    fun createFolder(name: String, colorHex: String = "#FF7A1A") {
        viewModelScope.launch {
            repository.createFolder(name, colorHex)
            emitIsland(TopIslandKind.SAVED, "Folder \"$name\" created")
        }
    }

    fun renameFolder(id: Long, newName: String) {
        viewModelScope.launch { repository.renameFolder(id, newName) }
    }

    fun deleteFolder(id: Long) {
        viewModelScope.launch {
            repository.deleteFolder(id)
            emitIsland(TopIslandKind.SAVED, "Folder deleted")
        }
    }

    fun importDocuments(
        uris: List<Uri>,
        folderId: Long? = null,
        tags: List<String> = emptyList(),
        onFirstImported: ((Long) -> Unit)? = null
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            _lastError.value = null
            try {
                var firstId: Long? = null
                var count = 0
                for (uri in uris) {
                    val doc = repository.importDocument(uri, folderId, tags = tags)
                    if (firstId == null) firstId = doc.id
                    count++
                }
                emitIsland(
                    TopIslandKind.SAVED,
                    if (count == 1) "Document imported" else "$count documents imported"
                )
                pushActivityNotification(
                    titleEn = if (count == 1) "Document Imported" else "$count Documents Imported",
                    titleKm = if (count == 1) "បានបញ្ចូលឯកសារ ១" else "បានបញ្ចូលឯកសារចំនួន $count",
                    bodyEn = if (count == 1) "Imported 1 file into your local M-Scan library." else "Imported $count files into your local M-Scan library.",
                    bodyKm = "ឯកសារត្រូវបានរក្សាទុកក្នុងបណ្ណាល័យ M-Scan របស់អ្នក។",
                    category = NotificationCategory.SCANS,
                    documentId = firstId
                )
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = if (count == 1) "Document imported to your library." else "$count documents imported to your library.",
                    documentId = firstId
                )
                firstId?.let { onFirstImported?.invoke(it) }
            } catch (e: Exception) {
                val msg = "Import failed: ${e.localizedMessage ?: "Unsupported file"}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportDocumentToUri(document: DocumentEntity, targetUri: Uri) {
        viewModelScope.launch {
            try {
                storageManager.exportFileToUri(File(document.filePath), targetUri)
                emitIsland(TopIslandKind.EXPORTED, "Exported ${document.name}")
            } catch (e: Exception) {
                val msg = "Export failed: ${e.localizedMessage ?: "Write permission required"}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    /**
     * Edits document text by typing.
     * Writes directly to local TXT files (after path confinement check) or updates document notes/text index,
     * and supports saving directly to any user-granted SAF file URI when file permission is granted.
     */
    fun saveDocumentTextEdits(
        doc: DocumentEntity,
        editedText: String,
        externalTargetUri: Uri? = null,
        onSaved: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                if (externalTargetUri != null) {
                    withContext(Dispatchers.IO) {
                        getApplication<Application>().contentResolver
                            .openOutputStream(externalTargetUri, "wt")
                            ?.use { out ->
                                out.write(editedText.toByteArray(Charsets.UTF_8))
                                out.flush()
                            } ?: throw SecurityException("Write permission was not granted for the selected file.")
                    }
                    repository.updateDocumentTextContent(doc.id, editedText)
                    emitIsland(TopIslandKind.EXPORTED, "Saved edits with file permission")
                } else {
                    repository.updateDocumentTextContent(doc.id, editedText)
                    emitIsland(
                        TopIslandKind.SAVED,
                        if (doc.typeEnum == DocumentFileType.TXT) "Document saved" else "Document text updated"
                    )
                }
                onSaved()
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Unable to write document edits"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    /**
     * Applies OpenCV perspective crop to a saved JPG/PNG document file in place,
     * regenerates its thumbnail, and updates file metadata in Room.
     */
    fun applyPerspectiveCropToImageDocument(
        doc: DocumentEntity,
        quad: com.example.core.scanner.NormalizedQuad,
        onCropped: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val targetFile = File(doc.filePath)
                if (!targetFile.exists()) {
                    throw IllegalStateException("Source image file not found")
                }
                val isPng = doc.typeEnum == DocumentFileType.PNG
                val compressFormat = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val quality = if (isPng) 100 else 94
                val maxDim = preferences.value.scanQuality.maxDimensionPx.coerceAtLeast(2000)

                withContext(Dispatchers.IO) {
                    val rawBmp = ImageProcessor.loadBitmapWithExif(targetFile, maxDim)
                        ?: throw IllegalStateException("Could not decode image")
                    var warped: Bitmap? = null
                    try {
                        warped = com.example.core.scanner.processor.PerspectiveCorrector
                            .warpToFlatDocument(rawBmp, quad)
                        val tmpFile = File(targetFile.parentFile, "crop_${System.nanoTime()}.tmp")
                        try {
                            ImageProcessor.saveBitmapToFile(warped, tmpFile, compressFormat, quality)
                            if (!tmpFile.renameTo(targetFile)) {
                                tmpFile.copyTo(targetFile, overwrite = true)
                                tmpFile.delete()
                            }
                        } catch (t: Throwable) {
                            if (tmpFile.exists()) tmpFile.delete()
                            throw t
                        }
                    } finally {
                        if (warped != null && warped !== rawBmp && !warped.isRecycled) {
                            runCatching { warped.recycle() }
                        }
                        if (!rawBmp.isRecycled) {
                            runCatching { rawBmp.recycle() }
                        }
                    }
                }
                repository.refreshImageDocumentAfterCrop(doc.id)
                emitIsland(TopIslandKind.SAVED, "Perspective crop applied")
                onCropped()
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Failed to apply perspective crop"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun renameDocument(id: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(id, newName)
            emitIsland(TopIslandKind.SAVED, "Document renamed")
        }
    }

    fun updateDocumentTags(id: Long, tags: List<String>) {
        viewModelScope.launch {
            repository.updateDocumentTags(id, tags)
            emitIsland(TopIslandKind.SAVED, "Tags updated")
        }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch { repository.toggleFavorite(doc.id, !doc.isFavorite) }
    }

    fun moveDocument(id: Long, folderId: Long?) {
        viewModelScope.launch {
            repository.moveDocument(id, folderId)
            emitIsland(TopIslandKind.SAVED, "Moved document")
        }
    }

    fun duplicateDocument(id: Long) {
        viewModelScope.launch {
            repository.duplicateDocument(id)
            emitIsland(TopIslandKind.SAVED, "Document duplicated")
        }
    }

    fun moveToTrash(ids: List<Long>) {
        viewModelScope.launch {
            ids.forEach { id ->
                repository.moveToTrash(id)
                val fileKey = ChatFileKey.forDocument(id)
                activeFileAskJobs.remove(fileKey)?.cancel()
                _fileChatState.update { cur ->
                    cur.copy(
                        selectedFileId = if (cur.selectedFileId == fileKey) null else cur.selectedFileId,
                        answeringFileIds = cur.answeringFileIds - fileKey,
                        streamingByFile = cur.streamingByFile - fileKey,
                        unreadFileIds = cur.unreadFileIds - fileKey
                    )
                }
            }
            emitIsland(
                TopIslandKind.SAVED,
                if (ids.size == 1) "Moved to trash" else "${ids.size} files moved to trash"
            )
        }
    }

    fun restoreFromTrash(id: Long) {
        viewModelScope.launch {
            repository.restoreFromTrash(id)
            emitIsland(TopIslandKind.SAVED, "Document restored")
        }
    }

    fun permanentlyDelete(id: Long) {
        viewModelScope.launch {
            val fileKey = ChatFileKey.forDocument(id)
            activeFileAskJobs.remove(fileKey)?.cancel()
            repository.permanentlyDelete(id)
            _fileChatState.update { cur ->
                cur.copy(
                    selectedFileId = if (cur.selectedFileId == fileKey) null else cur.selectedFileId,
                    chatsByFile = cur.chatsByFile - fileKey,
                    draftsByFile = cur.draftsByFile - fileKey,
                    streamingByFile = cur.streamingByFile - fileKey,
                    answeringFileIds = cur.answeringFileIds - fileKey,
                    unreadFileIds = cur.unreadFileIds - fileKey,
                    loadedFileIds = cur.loadedFileIds - fileKey
                )
            }
            emitIsland(TopIslandKind.SAVED, "Deleted permanently")
        }
    }

    // --- Scanner Save (Shared OpenCV Pipeline + Progress + Cancellation + PDF Page Size) ---
    fun cancelScanExport() {
        activeScanExportJob?.cancel()
        activeScanExportJob = null
        _scanExportProgress.value = null
        _isBusy.value = false
        emitIsland(TopIslandKind.SAVED, "Export cancelled")
    }

    fun saveScannedPages(
        pages: List<ScannedPageDraft>,
        documentTitle: String,
        format: DocumentFileType,
        folderId: Long? = null,
        pdfPageSize: PdfPageSize = PdfPageSize.A4,
        runAutoOcr: Boolean = true,
        tags: List<String> = emptyList(),
        overlays: List<com.example.core.pdf.PdfOverlayPlacement> = emptyList(),
        onSaved: (Long) -> Unit = {}
    ) {
        if (pages.isEmpty()) return
        val normalizedTags = TagMetadata.normalizeTagList(tags)
        activeScanExportJob?.cancel()
        activeScanExportJob = viewModelScope.launch {
            _isBusy.value = true
            _scanExportProgress.value = ScanExportProgress(0.05f, "Preparing ${pages.size} page(s)...")
            if (runAutoOcr) emitIsland(TopIslandKind.OCR_RUNNING, "Saving and running OCR")
            val tempProcessedFiles = mutableListOf<File>()
            try {
                val quality = preferences.value.scanQuality
                val fmt = if (format == DocumentFileType.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                val ext = if (format == DocumentFileType.PNG) "png" else "jpg"

                val processedFiles = pages.mapIndexed { idx, draft ->
                    ensureActive()
                    val baseFrac = (idx.toFloat() / pages.size.toFloat()) * 0.55f
                    _scanExportProgress.value = ScanExportProgress(
                        fraction = (0.05f + baseFrac).coerceIn(0.05f, 0.60f),
                        stageLabel = "Enhancing page ${idx + 1} of ${pages.size}..."
                    )
                    val outFile = storageManager.createTargetFile("${documentTitle}_p${idx + 1}", ext, storageManager.scansDir)
                    CropEngine.processFileToOutput(
                        rawFile = draft.rawFile,
                        config = draft.config,
                        outputFile = outFile,
                        maxDimensionPx = quality.maxDimensionPx,
                        compressFormat = fmt,
                        jpegQuality = quality.jpegQuality
                    )
                    tempProcessedFiles.add(outFile)
                    outFile
                }

                ensureActive()
                val defaultScansFolderId = folderId
                    ?: foldersWithStats.value.firstOrNull {
                        it.name.equals("My Scans", ignoreCase = true)
                    }?.id
                val useAiVisionOcr = isOnline.value && apiKeyStore.hasKeyFor(AiProvider.GEMINI)
                val autoOcrLang = if (useAiVisionOcr) "km" else "en"
                val visionExtractor: (suspend (ByteArray) -> String)? = if (useAiVisionOcr) {
                    { jpeg ->
                        userKeyAiRepo.extractTextFromImage(jpeg, "Khmer and English")
                    }
                } else {
                    null
                }

                val savedId: Long = when (format) {
                    DocumentFileType.PDF -> {
                        val pdfFile = storageManager.createTargetFile(documentTitle, "pdf")
                        var detectedLanguage = autoOcrLang
                        val ocrText = if (runAutoOcr) {
                            val combined = StringBuilder()
                            processedFiles.forEachIndexed { idx, imgFile ->
                                ensureActive()
                                val ocrFrac = 0.60f + (idx.toFloat() / processedFiles.size.coerceAtLeast(1)) * 0.20f
                                _scanExportProgress.value = ScanExportProgress(
                                    fraction = ocrFrac.coerceIn(0.60f, 0.80f),
                                    stageLabel = "Recognizing text page ${idx + 1} of ${processedFiles.size}..."
                                )
                                val pageOcr = runCatching {
                                    ocrEngine.recognizeFile(
                                        file = imgFile,
                                        isPdf = false,
                                        languageCode = autoOcrLang,
                                        visionExtractor = visionExtractor
                                    ).text
                                }.getOrElse {
                                    detectedLanguage = "en"
                                    runCatching {
                                        ocrEngine.recognizeFile(imgFile, isPdf = false, languageCode = "en").text
                                    }.getOrDefault("")
                                }
                                if (pageOcr.isNotBlank()) {
                                    if (combined.isNotEmpty()) combined.append("\n\n--- Page ${idx + 1} ---\n\n")
                                    combined.append(pageOcr.trim())
                                }
                            }
                            combined.toString()
                        } else ""

                        ensureActive()
                        _scanExportProgress.value = ScanExportProgress(0.80f, "Building searchable ${pdfPageSize.label} PDF...")
                        PdfEngine.createPdfFromScanAndOcr(
                            imageFiles = processedFiles,
                            title = documentTitle,
                            ocrText = ocrText,
                            outputFile = pdfFile,
                            quality = preferences.value.pdfQuality,
                            pageSize = pdfPageSize,
                            ocrLanguage = detectedLanguage,
                            includeOcrTranscriptPages = false,
                            embedSearchableLayer = true,
                            overlays = overlays,
                            onProgress = { done, total ->
                                val pdfFrac = 0.80f + (done.toFloat() / total.coerceAtLeast(1)) * 0.16f
                                _scanExportProgress.value = ScanExportProgress(
                                    fraction = pdfFrac.coerceIn(0.80f, 0.96f),
                                    stageLabel = "Writing PDF page $done of $total..."
                                )
                            }
                        )
                        repository.registerSavedFile(
                            name = documentTitle,
                            file = pdfFile,
                            fileType = DocumentFileType.PDF,
                            pageCount = processedFiles.size,
                            folderId = defaultScansFolderId,
                            ocrText = ocrText,
                            ocrLanguage = detectedLanguage,
                            isScanned = true,
                            ocrEngineName = if (detectedLanguage == "km") "Khmer AI Vision" else "ML Kit On-Device",
                            tags = normalizedTags
                        )
                    }
                    DocumentFileType.JPG, DocumentFileType.PNG -> {
                        var firstId = 0L
                        processedFiles.forEachIndexed { idx, imgFile ->
                            ensureActive()
                            val title = if (processedFiles.size == 1) documentTitle else "${documentTitle}_Page${idx + 1}"
                            val ocrText = if (runAutoOcr) {
                                _scanExportProgress.value = ScanExportProgress(
                                    fraction = 0.65f + (idx.toFloat() / processedFiles.size) * 0.30f,
                                    stageLabel = "Extracting OCR for page ${idx + 1} of ${processedFiles.size}..."
                                )
                                runCatching {
                                    ocrEngine.recognizeFile(
                                        file = imgFile,
                                        isPdf = false,
                                        languageCode = autoOcrLang,
                                        visionExtractor = visionExtractor
                                    ).text
                                }.getOrElse {
                                    runCatching {
                                        ocrEngine.recognizeFile(imgFile, isPdf = false, languageCode = "en").text
                                    }.getOrDefault("")
                                }
                            } else ""
                            val id = repository.registerSavedFile(
                                name = title,
                                file = imgFile,
                                fileType = format,
                                pageCount = 1,
                                folderId = defaultScansFolderId,
                                ocrText = ocrText,
                                isScanned = true,
                                tags = normalizedTags
                            )
                            if (idx == 0) firstId = id
                        }
                        firstId
                    }
                    else -> throw IllegalArgumentException("Unsupported scan export format")
                }

                _scanExportProgress.value = ScanExportProgress(1f, "Done")
                emitIsland(TopIslandKind.SAVED, "Scan saved as ${format.label}")
                pushActivityNotification(
                    titleEn = "Batch Scan Saved (${pages.size} ${if (pages.size == 1) "page" else "pages"})",
                    titleKm = "បានរក្សាទុកឯកសារស្កេន (${pages.size} ទំព័រ)",
                    bodyEn = "\"$documentTitle\" was exported as ${format.label}${if (runAutoOcr) " with searchable OCR text" else ""}.",
                    bodyKm = "ឯកសារ \"$documentTitle\" ត្រូវបានរក្សាទុកជា ${format.label} រួចរាល់។",
                    category = NotificationCategory.SCANS,
                    documentId = savedId
                )
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Your ${pages.size}-page scan was saved as ${format.label}.",
                    documentId = savedId
                )
                onSaved(savedId)
            } catch (ce: CancellationException) {
                if (format == DocumentFileType.PDF) {
                    tempProcessedFiles.forEach { runCatching { it.delete() } }
                }
                throw ce
            } catch (e: Exception) {
                val msg = "Failed to save scan: ${e.localizedMessage ?: "Processing error"}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _scanExportProgress.value = null
                _isBusy.value = false
                activeScanExportJob = null
            }
        }
    }

    // --- PDF Studio Operations ---
    fun createPdfFromImageUris(
        uris: List<Uri>,
        title: String,
        recognizedText: String = "",
        onDone: (Long) -> Unit = {}
    ) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val tempImages = uris.mapIndexed { idx, uri ->
                    val dest = storageManager.createTargetFile("img_pdf_$idx", "jpg", storageManager.scansDir)
                    ImageProcessor.copyUriToFile(getApplication(), uri, dest, preferences.value.pdfQuality.maxDimensionPx)
                }
                val safeTitle = title.ifBlank { "Images_Document" }
                val outPdf = storageManager.createTargetFile(safeTitle, "pdf")
                val cleanOcr = recognizedText.trim()
                val totalPages = if (cleanOcr.isNotBlank()) {
                    PdfEngine.createPdfFromScanAndOcr(
                        imageFiles = tempImages,
                        title = safeTitle,
                        ocrText = cleanOcr,
                        outputFile = outPdf,
                        quality = preferences.value.pdfQuality,
                        includeOcrTranscriptPages = true,
                        embedSearchableLayer = true
                    ).second
                } else {
                    PdfEngine.createPdfFromImages(tempImages, outPdf, preferences.value.pdfQuality)
                    tempImages.size
                }
                val id = repository.registerSavedFile(
                    name = safeTitle,
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = totalPages,
                    ocrText = cleanOcr,
                    ocrLanguage = if (cleanOcr.any { it in '\u1780'..'\u17FF' }) "km" else "en",
                    isScanned = false,
                    ocrEngineName = if (cleanOcr.isNotBlank()) "Manual + Image PDF" else null
                )
                emitIsland(TopIslandKind.EXPORTED, "Created $totalPages-page PDF")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Created validated $totalPages-page PDF from selected images.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "Images to PDF failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun createPdfFromText(title: String, text: String, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val safeTitle = title.ifBlank { "Text_Document" }
                val outPdf = storageManager.createTargetFile(safeTitle, "pdf")
                PdfEngine.createPdfFromText(safeTitle, text, outPdf)
                val pageCount = PdfEngine.getPageCount(outPdf).coerceAtLeast(1)
                val id = repository.registerSavedFile(
                    name = safeTitle,
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = pageCount,
                    ocrText = text
                )
                emitIsland(TopIslandKind.EXPORTED, "Created PDF from text")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Created $pageCount-page PDF from text.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "Text to PDF failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun mergePdfDocuments(docs: List<DocumentEntity>, outputTitle: String, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val files = docs.filter { it.typeEnum == DocumentFileType.PDF }.map { File(it.filePath) }
                val outPdf = storageManager.createTargetFile(outputTitle.ifBlank { "Merged_Document" }, "pdf")
                val (_, pageCount) = PdfEngine.mergePdfs(files, outPdf, preferences.value.pdfQuality)
                val id = repository.registerSavedFile(
                    name = outputTitle.ifBlank { "Merged_Document" },
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = pageCount
                )
                emitIsland(TopIslandKind.EXPORTED, "Merged ${files.size} PDFs")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Merged ${files.size} PDFs into a $pageCount-page document.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "Merge failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun splitPdfDocument(doc: DocumentEntity, pageExpr: String, outputTitle: String, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val source = File(doc.filePath)
                val maxPages = PdfEngine.getPageCount(source).coerceAtLeast(doc.pageCount)
                val pages = PdfEngine.parsePageSelection(pageExpr, maxPages)
                if (pages.isEmpty()) throw IllegalArgumentException("Enter valid page numbers between 1 and $maxPages.")
                val outPdf = storageManager.createTargetFile(outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Split" }, "pdf")
                val (_, count) = PdfEngine.splitOrExtractPdf(source, pages, outPdf, preferences.value.pdfQuality)
                val id = repository.registerSavedFile(
                    name = outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Split" },
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = count,
                    folderId = doc.folderId
                )
                emitIsland(TopIslandKind.EXPORTED, "Extracted $count page(s)")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Extracted $count page(s) into a new PDF.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "Split failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun applyPdfEdits(doc: DocumentEntity, spec: PdfEditSpec, outputTitle: String, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val outPdf = storageManager.createTargetFile(
                    outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Edited" },
                    "pdf"
                )
                val (_, count) = PdfEngine.editPdf(File(doc.filePath), spec, outPdf, preferences.value.pdfQuality)
                val id = repository.registerSavedFile(
                    name = outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Edited" },
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = count,
                    folderId = doc.folderId,
                    ocrText = doc.ocrText
                )
                emitIsland(TopIslandKind.SAVED, "Saved edited PDF")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Saved edited PDF ($count pages) with your changes applied.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "PDF edit failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun compressPdfDocument(doc: DocumentEntity, preset: QualityPreset, onDone: (Long) -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val base = "${doc.name.substringBeforeLast('.')}_Compressed"
                val outPdf = storageManager.createTargetFile(base, "pdf")
                val result = PdfEngine.compressPdf(File(doc.filePath), preset, outPdf)
                val id = repository.registerSavedFile(
                    name = base,
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = result.pageCount,
                    folderId = doc.folderId,
                    ocrText = doc.ocrText
                )
                val beforeStr = DocumentStorageManager.formatBytes(result.originalBytes)
                val afterStr = DocumentStorageManager.formatBytes(result.compressedBytes)
                emitIsland(TopIslandKind.EXPORTED, "Compressed to $afterStr")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Compressed PDF from $beforeStr to $afterStr.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                val msg = "Compression failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun convertPdfToImages(doc: DocumentEntity, asPng: Boolean = false) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val base = doc.name.substringBeforeLast('.')
                val files = PdfEngine.pdfToImages(File(doc.filePath), storageManager.exportsDir, base, asPng)
                val type = if (asPng) DocumentFileType.PNG else DocumentFileType.JPG
                var firstId: Long? = null
                files.forEachIndexed { idx, img ->
                    val id = repository.registerSavedFile(
                        name = "${base}_p${idx + 1}",
                        file = img,
                        fileType = type,
                        pageCount = 1,
                        folderId = doc.folderId
                    )
                    if (firstId == null) firstId = id
                }
                emitIsland(TopIslandKind.EXPORTED, "Exported ${files.size} ${type.label} image(s)")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Exported ${files.size} ${type.label} image(s) to your library.",
                    documentId = firstId
                )
            } catch (e: Exception) {
                val msg = "PDF conversion failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- OCR & History ---
    fun observeOcrHistoryForDocument(documentId: Long): Flow<List<OcrHistoryEntity>> =
        repository.observeOcrHistory(documentId)

    fun restoreOcrHistory(documentId: Long, historyId: Long) {
        viewModelScope.launch {
            val restored = repository.restoreOcrHistoryEntry(documentId, historyId)
            if (restored != null) {
                _ocrState.value = _ocrState.value.copy(
                    documentId = documentId,
                    extractedText = restored.extractedText,
                    languageCode = restored.languageCode,
                    error = null
                )
                emitIsland(TopIslandKind.SAVED, "Restored OCR snapshot")
            }
        }
    }

    fun deleteOcrHistoryEntry(historyId: Long) {
        viewModelScope.launch {
            repository.deleteOcrHistoryEntry(historyId)
            emitIsland(TopIslandKind.SAVED, "Removed OCR entry")
        }
    }

    fun runOcrForDocument(doc: DocumentEntity, languageCode: String = preferences.value.ocrLanguageCode) {
        ocrJob?.cancel()
        ocrJob = viewModelScope.launch {
            emitIsland(
                TopIslandKind.OCR_RUNNING,
                if (languageCode == "km") "Running Khmer AI Vision OCR" else "Extracting OCR text"
            )
            _ocrState.value = OcrUiState(
                documentId = doc.id,
                isRunning = true,
                progressFraction = 0.08f,
                progressStage = if (languageCode == "km") "Initializing Khmer AI Vision..." else "Initializing ML Kit OCR...",
                extractedText = doc.ocrText,
                languageCode = languageCode
            )
            val tickerJob = launch {
                while (isActive && _ocrState.value.isRunning) {
                    delay(450)
                    val cur = _ocrState.value
                    val nextPct = AiProgressMath.asymptoticTick(cur.progressFraction, ceiling = 0.88f, stepRatio = 0.12f)
                    if (nextPct > cur.progressFraction) {
                        _ocrState.value = cur.copy(progressFraction = nextPct)
                    }
                }
            }
            try {
                val visionExtractor: (suspend (ByteArray) -> String)? = if (languageCode == "km") {
                    if (!isOnline.value) {
                        throw IllegalStateException("Khmer AI Vision OCR requires an internet connection.")
                    }
                    { jpegBytes ->
                        userKeyAiRepo.extractTextFromImage(jpegBytes, "Khmer and English")
                    }
                } else {
                    null
                }
                val result = ocrEngine.recognizeFile(
                    file = File(doc.filePath),
                    isPdf = doc.typeEnum == DocumentFileType.PDF,
                    languageCode = languageCode,
                    visionExtractor = visionExtractor,
                    onProgress = { pct, stage ->
                        val cur = _ocrState.value
                        _ocrState.value = cur.copy(
                            progressFraction = maxOf(cur.progressFraction, AiProgressMath.clampFraction(pct)),
                            progressStage = stage
                        )
                    }
                )
                tickerJob.cancel()
                _ocrState.value = _ocrState.value.copy(
                    progressFraction = 0.99f,
                    progressStage = "Saving OCR history..."
                )
                repository.updateOcrText(
                    id = doc.id,
                    ocrText = result.text,
                    language = result.languageCode,
                    engineName = if (result.languageCode == "km") "Khmer AI Vision" else "ML Kit On-Device",
                    pageCountProcessed = result.pageCountProcessed,
                    recordHistory = true
                )
                _ocrState.value = OcrUiState(
                    documentId = doc.id,
                    isRunning = false,
                    progressFraction = 1.0f,
                    progressStage = "Complete",
                    extractedText = result.text,
                    languageCode = result.languageCode,
                    pagesProcessed = result.pageCountProcessed
                )
                emitIsland(
                    TopIslandKind.SAVED,
                    if (result.text.isBlank()) "OCR done (no text found)" else "OCR extracted"
                )
            } catch (e: CancellationException) {
                tickerJob.cancel()
                throw e
            } catch (e: Exception) {
                tickerJob.cancel()
                val msg = e.localizedMessage ?: "OCR failed"
                _ocrState.value = OcrUiState(
                    documentId = doc.id,
                    isRunning = false,
                    progressFraction = 0f,
                    progressStage = "",
                    extractedText = doc.ocrText,
                    languageCode = languageCode,
                    error = msg
                )
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun updateOcrDraftText(docId: Long, editedText: String, languageCode: String) {
        _ocrState.value = _ocrState.value.copy(extractedText = editedText)
        viewModelScope.launch {
            repository.updateOcrText(
                id = docId,
                ocrText = editedText,
                language = languageCode,
                engineName = "Manual Edit",
                recordHistory = true
            )
            emitIsland(TopIslandKind.SAVED, "OCR text saved")
        }
    }

    fun exportOcrAsTxt(docName: String, text: String) {
        if (text.isBlank()) {
            emitIsland(TopIslandKind.ERROR, "No text to export")
            return
        }
        viewModelScope.launch {
            try {
                val base = "${docName.substringBeforeLast('.')}_OCR"
                val file = storageManager.writeTextFile(base, text)
                val defaultFolderId = foldersWithStats.value.firstOrNull {
                    it.name.equals("My Scans", ignoreCase = true)
                }?.id
                val id = repository.registerSavedFile(
                    name = base,
                    file = file,
                    fileType = DocumentFileType.TXT,
                    pageCount = 1,
                    folderId = defaultFolderId,
                    ocrText = text,
                    ocrEngineName = "OCR TXT Export"
                )
                emitIsland(TopIslandKind.EXPORTED, "Exported ${file.name}")
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Exported text as ${file.name}.",
                    documentId = id
                )
            } catch (e: Exception) {
                val msg = "TXT export failed: ${e.localizedMessage}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun exportScanAndOcrToPdf(
        doc: DocumentEntity,
        ocrText: String,
        ocrLanguage: String,
        includeOcrTranscriptPages: Boolean = true,
        onPdfReady: (file: File, newDocumentId: Long) -> Unit = { _, _ -> }
    ) {
        if (ocrText.isBlank()) {
            emitIsland(TopIslandKind.ERROR, "Extract or enter OCR text first")
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            emitIsland(TopIslandKind.OCR_RUNNING, "Building searchable PDF...")
            try {
                val base = "${doc.name.substringBeforeLast('.')}_Searchable_OCR"
                val outPdf = storageManager.createTargetFile(base, "pdf")
                val (_, totalPages) = PdfEngine.createPdfFromDocumentAndOcr(
                    sourceFile = File(doc.filePath),
                    isSourcePdf = doc.typeEnum == DocumentFileType.PDF,
                    title = doc.name.substringBeforeLast('.'),
                    ocrText = ocrText,
                    ocrLanguage = ocrLanguage,
                    outputFile = outPdf,
                    quality = preferences.value.pdfQuality,
                    pageSize = PdfPageSize.A4,
                    includeOcrTranscriptPages = includeOcrTranscriptPages
                )
                val id = repository.registerSavedFile(
                    name = base,
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = totalPages,
                    folderId = doc.folderId,
                    ocrText = ocrText,
                    ocrLanguage = ocrLanguage,
                    isScanned = doc.isScanned,
                    ocrEngineName = if (ocrLanguage == "km") "Khmer AI Vision" else "ML Kit On-Device"
                )
                emitIsland(TopIslandKind.EXPORTED, "Created ${outPdf.name}")
                _successEvent.value = SuccessEvent(
                    title = "Shareable PDF ready",
                    message = "Saved $totalPages-page PDF combining scanned pages and recognized text.",
                    documentId = id
                )
                onPdfReady(outPdf, id)
            } catch (e: Exception) {
                val msg = "Scan + OCR PDF failed: ${e.localizedMessage ?: "Export error"}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            } finally {
                _isBusy.value = false
            }
        }
    }

    /**
     * Runs quick on-device OCR on a compact 1024px thumbnail of the first scanned page
     * and returns an instant smart filename + tag suggestion without requiring network access.
     */
    suspend fun suggestSmartNameForPage(
        pageFile: File,
        pageCount: Int,
        isIdCardMode: Boolean
    ): com.example.core.scanner.SmartNamingSuggestion {
        if (isIdCardMode) {
            return com.example.core.scanner.SmartDocumentNamer.suggestFromText(
                ocrText = "",
                pageCount = pageCount,
                isIdCardMode = true
            )
        }
        val quickText = runCatching {
            val thumb = ImageProcessor.loadBitmapWithExif(pageFile, maxDim = 1024)
            if (thumb != null) {
                ocrEngine.recognizeBitmap(
                    bitmap = thumb,
                    languageCode = "en",
                    recycleWhenDone = true
                ).text
            } else {
                ""
            }
        }.getOrDefault("")
        return com.example.core.scanner.SmartDocumentNamer.suggestFromText(
            ocrText = quickText,
            pageCount = pageCount,
            isIdCardMode = false
        )
    }

    // --- AI Hub: Library Documents & Uploaded Office/PDF Files ---
    fun analyzeDocumentWithAi(doc: DocumentEntity) {
        analyzeDocumentJob?.cancel()
        analyzeDocumentJob = viewModelScope.launch {
            val prevChat = if (_aiState.value.selectedDocumentId == doc.id) _aiState.value.chatMessages else emptyList()
            _aiState.value = AiScreenState(
                selectedDocumentId = doc.id,
                isLoadingSummary = true,
                progressFraction = 0.08f,
                progressStage = "Preparing ${doc.name}...",
                chatMessages = prevChat
            )
            val tickerJob = launch {
                while (isActive && _aiState.value.isLoadingSummary) {
                    delay(340)
                    val cur = _aiState.value
                    val nextPct = AiProgressMath.asymptoticTick(cur.progressFraction, ceiling = 0.88f, stepRatio = 0.13f)
                    if (nextPct > cur.progressFraction) {
                        _aiState.value = cur.copy(progressFraction = nextPct)
                    }
                }
            }
            try {
                val summary = if (!isOnline.value) {
                    _aiState.value = _aiState.value.copy(
                        progressFraction = 0.45f,
                        progressStage = "Scanning document text offline..."
                    )
                    com.example.core.ai.LocalPlaceholderAiRepository().analyzeDocument(doc.name, doc.ocrText)
                } else {
                    userKeyAiRepo.analyzeDocument(doc.name, doc.ocrText) { pct, stage ->
                        val cur = _aiState.value
                        _aiState.value = cur.copy(
                            progressFraction = maxOf(cur.progressFraction, AiProgressMath.clampFraction(pct)),
                            progressStage = stage
                        )
                    }
                }
                tickerJob.cancel()
                _aiState.value = _aiState.value.copy(
                    isLoadingSummary = false,
                    progressFraction = 1.0f,
                    progressStage = "Analysis complete",
                    summary = summary
                )
            } catch (e: CancellationException) {
                tickerJob.cancel()
                throw e
            } catch (e: Exception) {
                tickerJob.cancel()
                _aiState.value = _aiState.value.copy(
                    isLoadingSummary = false,
                    progressFraction = 0f,
                    progressStage = "",
                    error = AiErrorFormatter.formatFriendlyAiError(e)
                )
            }
        }
    }

    fun setAiModel(option: AiModelOption) {
        viewModelScope.launch { preferencesRepository.setAiModelId(option.id) }
    }

    fun setAiDeepThinking(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAiDeepThinking(enabled) }
    }

    fun selectAiDocumentForChat(docId: Long?) {
        if (docId == null) {
            selectChatFile(null)
            return
        }
        selectChatFile(ChatFileKey.forDocument(docId))
    }

    /**
     * Switches the active AI Hub conversation to [fileId], cancelling any stale Room load
     * so rapid tapping never mixes messages across files, and clears the unread badge for [fileId].
     */
    fun selectChatFile(fileId: String?) {
        if (fileId == null) {
            loadFileChatJob?.cancel()
            _fileChatState.update { it.copy(selectedFileId = null) }
            return
        }
        val previousSelected = _fileChatState.value.selectedFileId
        if (previousSelected == fileId && fileId in _fileChatState.value.loadedFileIds) {
            if (fileId in _fileChatState.value.unreadFileIds) {
                _fileChatState.update { it.copy(unreadFileIds = it.unreadFileIds - fileId) }
            }
            return
        }
        _fileChatState.update { cur ->
            cur.copy(
                selectedFileId = fileId,
                unreadFileIds = cur.unreadFileIds - fileId
            )
        }
        loadFileChatJob?.cancel()
        if (fileId in _fileChatState.value.loadedFileIds) {
            return
        }
        loadFileChatJob = viewModelScope.launch {
            val savedRows = withContext(Dispatchers.IO) {
                repository.getChatMessages(fileId)
            }
            ensureActive()
            // Guard against rapid-tap race: only commit if this file is still selected or needs cache hydration
            _fileChatState.update { cur ->
                if (cur.selectedFileId != fileId && fileId in cur.loadedFileIds) {
                    return@update cur
                }
                val existingInFlight = if (fileId in cur.answeringFileIds) {
                    cur.chatsByFile[fileId]
                } else {
                    null
                }
                val resolvedMessages = existingInFlight ?: savedRows.map { it.toAiChatMessage(fromHistory = true) }
                cur.copy(
                    chatsByFile = cur.chatsByFile + (fileId to resolvedMessages),
                    loadedFileIds = cur.loadedFileIds + fileId,
                    unreadFileIds = if (cur.selectedFileId == fileId) cur.unreadFileIds - fileId else cur.unreadFileIds
                )
            }
        }
    }

    fun updateChatDraft(fileId: String?, text: String) {
        if (fileId == null) return
        _fileChatState.update { cur ->
            val nextDrafts = if (text.isEmpty()) {
                cur.draftsByFile - fileId
            } else {
                cur.draftsByFile + (fileId to text)
            }
            cur.copy(draftsByFile = nextDrafts)
        }
    }

    fun clearChatForFile(fileId: String) {
        activeFileAskJobs.remove(fileId)?.cancel()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repository.clearChatMessagesForFile(fileId)
            }
            _fileChatState.update { cur ->
                cur.copy(
                    chatsByFile = cur.chatsByFile + (fileId to emptyList()),
                    streamingByFile = cur.streamingByFile - fileId,
                    answeringFileIds = cur.answeringFileIds - fileId,
                    unreadFileIds = cur.unreadFileIds - fileId,
                    uploadedErrors = cur.uploadedErrors - fileId,
                    loadedFileIds = cur.loadedFileIds + fileId
                )
            }
            emitIsland(TopIslandKind.SAVED, "Chat cleared")
        }
    }

    /**
     * Cancels an in-flight AI reply for [fileId] immediately when the user taps the Stop button.
     */
    fun cancelActiveFileQuestion(fileId: String?) {
        if (fileId == null) return
        val activeJob = activeFileAskJobs.remove(fileId) ?: return
        activeJob.cancel()
        _fileChatState.update { cur ->
            cur.copy(
                streamingByFile = cur.streamingByFile - fileId,
                statusByFile = cur.statusByFile - fileId,
                answeringFileIds = cur.answeringFileIds - fileId,
                unreadFileIds = cur.unreadFileIds - fileId
            )
        }
        emitIsland(TopIslandKind.SAVED, "Generation stopped")
    }

    fun clearAiDocsError() {
        _aiState.value = _aiState.value.copy(error = null)
        _uploadedFileAiState.value = _uploadedFileAiState.value.copy(error = null)
        val activeId = _fileChatState.value.selectedFileId
        if (activeId != null) {
            _fileChatState.update { it.copy(uploadedErrors = it.uploadedErrors - activeId) }
        }
    }

    /**
     * Sends a question scoped strictly to [doc] (keyed by doc:<id>) or an uploaded file (keyed by uri:<uri>).
     * If the user switches to another file while Gemini is answering, the request finishes in the background,
     * writes ONLY to the original file's Room table & state, and marks that chip with an unread dot.
     */
    fun askAiAboutDocument(doc: DocumentEntity?, question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || doc == null) return
        val fileId = ChatFileKey.forDocument(doc.id)
        dispatchPerFileQuestion(
            fileId = fileId,
            documentName = doc.name,
            documentText = doc.ocrText,
            uploadedPayload = null,
            question = trimmed
        )
    }

    fun askAboutUploadedFile(question: String, uploadedFileId: String? = null) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        val state = _fileChatState.value
        val resolvedId = uploadedFileId
            ?: state.selectedFileId?.takeIf { ChatFileKey.isUploadedKey(it) }
            ?: return
        val payload = state.uploadedPayloads[resolvedId] ?: return
        dispatchPerFileQuestion(
            fileId = resolvedId,
            documentName = payload.fileName,
            documentText = payload.extractedOfficeText.orEmpty(),
            uploadedPayload = payload,
            question = trimmed
        )
    }

    private fun dispatchPerFileQuestion(
        fileId: String,
        documentName: String,
        documentText: String,
        uploadedPayload: UploadedDocumentPayload?,
        question: String
    ) {
        // Prevent duplicate concurrent sends on the exact same file while allowing other files to run
        if (fileId in _fileChatState.value.answeringFileIds) return

        // Clear only this file's draft
        _fileChatState.update { cur ->
            cur.copy(
                draftsByFile = cur.draftsByFile - fileId,
                unreadFileIds = cur.unreadFileIds - fileId,
                uploadedErrors = cur.uploadedErrors - fileId
            )
        }

        if (!isOnline.value) {
            val userMsg = AiChatMessage(isUser = true, text = question, isFromHistory = false)
            val errMsg = AiChatMessage(
                isUser = false,
                text = "You are offline. Connect to the internet to ask Gemini AI about $documentName.",
                isError = true,
                isFromHistory = false
            )
            _fileChatState.update { cur ->
                val existing = cur.chatsByFile[fileId].orEmpty()
                cur.copy(chatsByFile = cur.chatsByFile + (fileId to (existing + userMsg + errMsg)))
            }
            return
        }

        val selectedModel = AiModelOption.resolveForProviders(
            storedId = preferences.value.aiModelId,
            configuredProviders = _configuredProviders.value
        )
        val deepMode = preferences.value.aiDeepThinking

        val job = viewModelScope.launch {
            // Ensure Room history for THIS file is hydrated before sending context to AI
            val priorHistory = if (fileId in _fileChatState.value.loadedFileIds) {
                _fileChatState.value.chatsByFile[fileId].orEmpty()
            } else {
                withContext(Dispatchers.IO) {
                    repository.getChatMessages(fileId).map { it.toAiChatMessage(fromHistory = true) }
                }
            }

            val userTimestamp = System.currentTimeMillis()
            val savedUserId = withContext(Dispatchers.IO) {
                repository.insertChatMessage(
                    ChatMessageEntity(
                        fileId = fileId,
                        role = "user",
                        text = question,
                        createdAt = userTimestamp,
                        modelName = selectedModel.displayName
                    )
                )
            }
            val userMsg = AiChatMessage(
                id = if (savedUserId > 0L) savedUserId else System.nanoTime(),
                isUser = true,
                text = question,
                timestampMs = userTimestamp,
                modelName = selectedModel.displayName,
                isFromHistory = false
            )
            val updatedHistory = priorHistory + userMsg

            _fileChatState.update { cur ->
                cur.copy(
                    chatsByFile = cur.chatsByFile + (fileId to updatedHistory),
                    streamingByFile = cur.streamingByFile + (fileId to ""),
                    statusByFile = cur.statusByFile - fileId,
                    answeringFileIds = cur.answeringFileIds + fileId,
                    loadedFileIds = cur.loadedFileIds + fileId
                )
            }

            try {
                if (!apiKeyStore.hasApiKey()) {
                    throw IllegalStateException("Add your API key in Settings (Gemini, ChatGPT, or Claude) to chat with your documents.")
                }

                val contextHistory = priorHistory.filterNot { it.isError }
                val onChunk: (String) -> Unit = { partial ->
                    _fileChatState.update { cur ->
                        if (fileId !in cur.answeringFileIds) cur
                        else cur.copy(streamingByFile = cur.streamingByFile + (fileId to partial))
                    }
                }
                val onStatusUpdate: (String) -> Unit = { status ->
                    _fileChatState.update { cur ->
                        if (fileId !in cur.answeringFileIds) cur
                        else cur.copy(statusByFile = cur.statusByFile + (fileId to status))
                    }
                }
                var resolvedModelId = selectedModel.id
                val onModelResolved: (String) -> Unit = { modelId ->
                    resolvedModelId = modelId
                }

                val prefsSnap = preferences.value
                val failoverStrategy = AiFailoverStrategy.fromId(prefsSnap.aiFailoverStrategy)
                val autoModelFailover = prefsSnap.aiAutoModelFailover
                val crossProviderFailover = prefsSnap.aiCrossProviderFailover
                val failoverTimeoutSeconds = prefsSnap.aiFailoverTimeoutSeconds
                val customOrderCsv = prefsSnap.aiCustomFailoverOrder

                val fullOptionChain = AiModelOption.buildFailoverOptionChain(
                    primary = selectedModel,
                    strategy = failoverStrategy,
                    customPriorityCsv = customOrderCsv,
                    configuredProviders = _configuredProviders.value,
                    autoModelFailover = autoModelFailover,
                    crossProviderFailover = crossProviderFailover
                )
                val providerOrder = fullOptionChain.map { it.provider }.distinct().ifEmpty {
                    listOf(selectedModel.provider)
                }

                suspend fun runWithUserKey(
                    modelOpt: AiModelOption = selectedModel,
                    deep: Boolean = deepMode,
                    hist: List<AiChatMessage> = contextHistory,
                    overrideText: String? = null,
                    candidateModelsOverride: List<String>? = null,
                    autoFailoverOverride: Boolean = autoModelFailover,
                    timeoutOverride: Int = failoverTimeoutSeconds
                ): String {
                    val candidates = candidateModelsOverride ?: AiModelOption.buildRestCandidatesForStrategy(
                        primary = modelOpt,
                        strategy = failoverStrategy,
                        customPriorityCsv = customOrderCsv,
                        autoModelFailover = autoFailoverOverride
                    )
                    return if (uploadedPayload != null && overrideText == null) {
                        userKeyAiRepo.askAboutUploadedFileStreaming(
                            payload = uploadedPayload,
                            history = hist,
                            question = question,
                            modelOption = modelOpt,
                            deepThinking = deep,
                            candidateModels = candidates,
                            autoModelFailover = autoFailoverOverride,
                            timeoutSeconds = timeoutOverride,
                            onStatusUpdate = onStatusUpdate,
                            onModelResolved = onModelResolved,
                            onChunk = onChunk
                        )
                    } else {
                        userKeyAiRepo.askQuestionStreaming(
                            documentName = documentName,
                            extractedText = overrideText ?: documentText,
                            history = hist,
                            question = question,
                            modelOption = modelOpt,
                            deepThinking = deep,
                            candidateModels = candidates,
                            autoModelFailover = autoFailoverOverride,
                            timeoutSeconds = timeoutOverride,
                            onStatusUpdate = onStatusUpdate,
                            onModelResolved = onModelResolved,
                            onChunk = onChunk
                        )
                    }
                }

                val sourceTextForRescue = documentText.ifBlank {
                    uploadedPayload?.extractedOfficeText.orEmpty()
                }
                var primaryError: Exception? = null
                var reply: String? = null

                // Tier 1: User API key with unlimited backup key rotation, priority model failover & optional cross-provider failover
                for ((providerIndex, provider) in providerOrder.withIndex()) {
                    val providerModels = fullOptionChain.filter { it.provider == provider }
                    val providerPrimaryOpt = providerModels.firstOrNull() ?: selectedModel
                    val providerCandidateIds = if (providerIndex == 0) {
                        AiModelOption.buildRestCandidatesForStrategy(
                            primary = providerPrimaryOpt,
                            strategy = failoverStrategy,
                            customPriorityCsv = customOrderCsv,
                            autoModelFailover = autoModelFailover
                        )
                    } else {
                        providerModels.flatMap { it.restCandidates }.distinct()
                    }
                    if (providerIndex > 0) {
                        onStatusUpdate("${selectedModel.provider.shortTag} quota/timeout — switching to ${provider.displayName}…")
                    }
                    try {
                        reply = runWithUserKey(
                            modelOpt = providerPrimaryOpt,
                            candidateModelsOverride = providerCandidateIds,
                            autoFailoverOverride = autoModelFailover,
                            timeoutOverride = failoverTimeoutSeconds
                        )
                        primaryError = null
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        primaryError = e
                    }
                }

                // Tier 2: Compact-context fast rescue retry when huge documents cause timeouts or token limits
                if (reply == null && autoModelFailover && sourceTextForRescue.length > 1_200) {
                    onStatusUpdate("All models slow — retrying fast compact mode…")
                    val compactExcerpt = AiModelHealthTracker.buildSmartTrimmedExcerpt(
                        fullText = sourceTextForRescue,
                        question = question,
                        maxChars = 4_200
                    )
                    val rescueProvider = providerOrder.firstOrNull() ?: selectedModel.provider
                    val fastRescueModel = when (rescueProvider) {
                        AiProvider.GROQ -> AiModelOption.GROQ_LLAMA_3_1_8B
                        AiProvider.OPENROUTER -> AiModelOption.OPENROUTER_GEMMA_3_FREE
                        AiProvider.OPENAI -> AiModelOption.GPT_4_1_MINI
                        AiProvider.CLAUDE -> AiModelOption.CLAUDE_3_5_HAIKU
                        AiProvider.GEMINI -> AiModelOption.GEMINI_3_5_FLASH_LITE
                    }
                    try {
                        reply = runWithUserKey(
                            modelOpt = fastRescueModel,
                            deep = false,
                            hist = emptyList(),
                            overrideText = compactExcerpt,
                            autoFailoverOverride = true,
                            timeoutOverride = failoverTimeoutSeconds
                        )
                        primaryError = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (primaryError == null) primaryError = e
                    }
                }

                if (reply != null) {
                    val prettyResolved = AiModelHealthTracker.formatModelDisplayName(resolvedModelId)
                    val autoSwitched = !resolvedModelId.equals(selectedModel.id, ignoreCase = true)
                    val finalModelLabel = if (autoSwitched) "$prettyResolved (auto)" else prettyResolved

                    val assistantTimestamp = System.currentTimeMillis()
                    val savedAssistantId = withContext(Dispatchers.IO) {
                        repository.insertChatMessage(
                            ChatMessageEntity(
                                fileId = fileId,
                                role = "assistant",
                                text = reply,
                                createdAt = assistantTimestamp,
                                modelName = finalModelLabel
                            )
                        )
                    }
                    val assistantMsg = AiChatMessage(
                        id = if (savedAssistantId > 0L) savedAssistantId else System.nanoTime(),
                        isUser = false,
                        text = reply,
                        timestampMs = assistantTimestamp,
                        modelName = finalModelLabel,
                        isFromHistory = false
                    )

                    _fileChatState.update { cur ->
                        val currentList = cur.chatsByFile[fileId] ?: updatedHistory
                        val markUnread = cur.selectedFileId != fileId
                        cur.copy(
                            chatsByFile = cur.chatsByFile + (fileId to (currentList + assistantMsg)),
                            streamingByFile = cur.streamingByFile - fileId,
                            statusByFile = cur.statusByFile - fileId,
                            answeringFileIds = cur.answeringFileIds - fileId,
                            unreadFileIds = if (markUnread) cur.unreadFileIds + fileId else cur.unreadFileIds - fileId
                        )
                    }
                } else {
                    // Tier 3: All cloud models timed out or exhausted quota -> instant on-device match + 1-tap Retry
                    val err = primaryError ?: IllegalStateException("All AI models timed out. Please try again.")
                    val recoverable = AiErrorFormatter.isSettingsRecoverableError(err)
                    if (sourceTextForRescue.isNotBlank() && !recoverable) {
                        val localMatch = com.example.core.ai.LocalPlaceholderAiRepository().askQuestion(
                            documentName = documentName,
                            extractedText = sourceTextForRescue,
                            history = emptyList(),
                            question = question
                        )
                        val rescueText = "All cloud AI models timed out or reached their limit. Instant on-device match from $documentName:\n\n$localMatch"
                        val rescueMsg = AiChatMessage(
                            isUser = false,
                            text = rescueText,
                            isError = false,
                            showSettingsAction = true,
                            modelName = "Offline quick match",
                            isFromHistory = false,
                            retryPrompt = question
                        )
                        _fileChatState.update { cur ->
                            val currentList = cur.chatsByFile[fileId] ?: updatedHistory
                            val markUnread = cur.selectedFileId != fileId
                            cur.copy(
                                chatsByFile = cur.chatsByFile + (fileId to (currentList + rescueMsg)),
                                streamingByFile = cur.streamingByFile - fileId,
                                statusByFile = cur.statusByFile - fileId,
                                answeringFileIds = cur.answeringFileIds - fileId,
                                unreadFileIds = if (markUnread) cur.unreadFileIds + fileId else cur.unreadFileIds - fileId
                            )
                        }
                    } else {
                        throw err
                    }
                }
            } catch (e: CancellationException) {
                _fileChatState.update { cur ->
                    cur.copy(
                        streamingByFile = cur.streamingByFile - fileId,
                        statusByFile = cur.statusByFile - fileId,
                        answeringFileIds = cur.answeringFileIds - fileId
                    )
                }
                throw e
            } catch (e: Exception) {
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                val recoverable = AiErrorFormatter.isSettingsRecoverableError(e)
                val errMsg = AiChatMessage(
                    isUser = false,
                    text = msg,
                    isError = true,
                    showSettingsAction = recoverable,
                    isFromHistory = false,
                    retryPrompt = question
                )
                _fileChatState.update { cur ->
                    val currentList = cur.chatsByFile[fileId] ?: updatedHistory
                    val markUnread = cur.selectedFileId != fileId
                    cur.copy(
                        chatsByFile = cur.chatsByFile + (fileId to (currentList + errMsg)),
                        streamingByFile = cur.streamingByFile - fileId,
                        statusByFile = cur.statusByFile - fileId,
                        answeringFileIds = cur.answeringFileIds - fileId,
                        unreadFileIds = if (markUnread) cur.unreadFileIds + fileId else cur.unreadFileIds - fileId
                    )
                }
            } finally {
                activeFileAskJobs.remove(fileId)
            }
        }
        activeFileAskJobs[fileId] = job
    }

    fun analyzeUploadedOfficeFile(uri: Uri) {
        val fileId = ChatFileKey.forUploadedUri(uri.toString())
        if (!isOnline.value) {
            _fileChatState.update { cur ->
                cur.copy(
                    selectedFileId = fileId,
                    uploadedErrors = cur.uploadedErrors + (fileId to "Connect to the internet to analyze uploaded files with Gemini AI.")
                )
            }
            return
        }
        analyzeUploadedFileJob?.cancel()
        analyzeUploadedFileJob = viewModelScope.launch {
            _fileChatState.update { cur ->
                cur.copy(
                    selectedFileId = fileId,
                    analyzingUploadedFileId = fileId,
                    uploadedErrors = cur.uploadedErrors - fileId
                )
            }
            emitIsland(TopIslandKind.OCR_RUNNING, "Opening uploaded file")
            try {
                val payload = OfficeFileExtractor.loadFromUri(getApplication(), uri) { _, _ -> }
                val savedRows = withContext(Dispatchers.IO) {
                    repository.getChatMessages(fileId)
                }
                _fileChatState.update { cur ->
                    val existing = cur.chatsByFile[fileId]
                        ?: savedRows.map { it.toAiChatMessage(fromHistory = true) }
                    cur.copy(
                        selectedFileId = fileId,
                        analyzingUploadedFileId = null,
                        uploadedPayloads = cur.uploadedPayloads + (fileId to payload),
                        chatsByFile = cur.chatsByFile + (fileId to existing),
                        loadedFileIds = cur.loadedFileIds + fileId,
                        unreadFileIds = cur.unreadFileIds - fileId
                    )
                }
                emitIsland(TopIslandKind.SAVED, "Loaded ${payload.fileName}")
            } catch (e: CancellationException) {
                _fileChatState.update { it.copy(analyzingUploadedFileId = null) }
                throw e
            } catch (e: Exception) {
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                _fileChatState.update { cur ->
                    cur.copy(
                        analyzingUploadedFileId = null,
                        uploadedErrors = cur.uploadedErrors + (fileId to msg)
                    )
                }
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun clearUploadedFileAnalysis() {
        analyzeUploadedFileJob?.cancel()
        analyzeUploadedFileJob = null
        _uploadedFileAiState.value = UploadedFileAiState()
        _fileChatState.update { it.copy(analyzingUploadedFileId = null) }
    }

    // --- AI Hub: Live Translation ---
    fun toggleLiveTranslationSession() {
        if (!isOnline.value) {
            emitIsland(TopIslandKind.ERROR, "Live Translation requires an internet connection")
            return
        }
        liveTranslationClient.startOrToggleSession(viewModelScope, apiKeyStore.getApiKey())
    }

    fun stopLiveTranslationSession() {
        liveTranslationClient.stopSession()
    }

    fun setLiveSessionMode(mode: LiveSessionMode) {
        liveTranslationClient.setSessionMode(mode)
    }

    fun setLiveTranslationLanguages(source: TranslationLanguage, target: TranslationLanguage) {
        liveTranslationClient.setLanguages(source, target)
    }

    fun swapLiveTranslationLanguages() {
        liveTranslationClient.swapLanguages()
    }

    fun toggleLiveTranslationMute() {
        liveTranslationClient.toggleMute()
    }

    fun clearLiveTranslationHistory() {
        liveTranslationClient.clearHistory()
    }

    fun clearLiveTranslationError() {
        liveTranslationClient.clearError()
    }

    fun translateInputText(
        text: String,
        source: TranslationLanguage,
        target: TranslationLanguage,
        immediate: Boolean = false
    ) {
        textTranslationJob?.cancel()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _textTranslationState.value = TextTranslationUiState(sourceText = text)
            return
        }
        _textTranslationState.value = _textTranslationState.value.copy(
            sourceText = text,
            isTranslating = true,
            error = null,
            showSettingsAction = false
        )
        if (!isOnline.value) {
            _textTranslationState.value = _textTranslationState.value.copy(
                isTranslating = false,
                error = "Connect to the internet to translate text with Gemini AI."
            )
            return
        }
        textTranslationJob = viewModelScope.launch {
            if (!immediate) delay(420L)
            try {
                val srcName = "${source.label} (${source.nativeLabel})"
                val dstName = "${target.label} (${target.nativeLabel})"
                val result = userKeyAiRepo.translateTextStreaming(
                    text = trimmed,
                    sourceLanguageName = srcName,
                    targetLanguageName = dstName,
                    onChunk = { partial ->
                        _textTranslationState.value = _textTranslationState.value.copy(
                            translatedText = partial
                        )
                    }
                )
                _textTranslationState.value = _textTranslationState.value.copy(
                    translatedText = result,
                    isTranslating = false,
                    error = null,
                    showSettingsAction = false
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                _textTranslationState.value = _textTranslationState.value.copy(
                    isTranslating = false,
                    error = msg,
                    showSettingsAction = AiErrorFormatter.isSettingsRecoverableError(e)
                )
            }
        }
    }

    // --- AI Hub: Audio Transcription (Live VAD Captions + Inline AI Reply) ---
    fun setTranscriptionLanguageHint(hint: String) {
        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(languageHint = hint)
    }

    fun updateTranscriptionDraft(text: String) {
        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(transcriptText = text)
    }

    fun clearAudioTranscriptionError() {
        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
            error = null,
            aiReplyError = null
        )
    }

    fun startAudioTranscriptionRecording() {
        if (_audioTranscriptionState.value.isRecording) return
        if (!apiKeyStore.hasKeyFor(AiProvider.GEMINI)) {
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                error = "Add your free Gemini API key in Settings to use live audio transcription."
            )
            return
        }
        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
            sourceLabel = "Live microphone captions",
            isRecording = true,
            elapsedSeconds = 0,
            amplitude = 0f,
            isTranscribing = false,
            isLiveCaptioningChunk = false,
            transcriptText = "",
            aiReplyText = "",
            aiReplyError = null,
            error = null
        )
        transcriptionRecorder.startRecording(
            scope = viewModelScope,
            onSpeechSegmentWav = { segmentWav ->
                if (!isOnline.value) return@startRecording
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isLiveCaptioningChunk = true
                )
                try {
                    val hint = _audioTranscriptionState.value.languageHint
                    val caption = userKeyAiRepo.transcribeLiveSegmentFast(
                        wavBytes = segmentWav,
                        languageHint = hint
                    )
                    if (caption.isNotBlank()) {
                        val existing = _audioTranscriptionState.value.transcriptText.trim()
                        val joined = if (existing.isEmpty()) caption else "$existing\n$caption"
                        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                            transcriptText = joined
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                        error = AiErrorFormatter.formatFriendlyAiError(e)
                    )
                } finally {
                    _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                        isLiveCaptioningChunk = false
                    )
                }
            },
            onError = { err ->
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isRecording = false,
                    isLiveCaptioningChunk = false,
                    error = err
                )
                emitIsland(TopIslandKind.ERROR, err)
            }
        )
        transcriptionMeterJob?.cancel()
        transcriptionMeterJob = viewModelScope.launch {
            transcriptionRecorder.elapsedSeconds.collect { sec ->
                if (_audioTranscriptionState.value.isRecording && _audioTranscriptionState.value.elapsedSeconds != sec) {
                    _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                        elapsedSeconds = sec
                    )
                }
            }
        }
    }

    fun stopAndTranscribeAudioRecording() {
        if (!_audioTranscriptionState.value.isRecording) return
        transcriptionTaskJob?.cancel()
        transcriptionTaskJob = viewModelScope.launch {
            transcriptionMeterJob?.cancel()
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                isRecording = false,
                amplitude = 0f,
                isTranscribing = true,
                transcribingProgress = 0.20f,
                transcribingStage = "Finalizing live audio segments...",
                error = null
            )
            emitIsland(TopIslandKind.OCR_RUNNING, "Finalizing live captions")
            val tickerJob = launch {
                while (isActive && _audioTranscriptionState.value.isTranscribing) {
                    delay(350)
                    val cur = _audioTranscriptionState.value
                    val nextPct = AiProgressMath.asymptoticTick(cur.transcribingProgress, ceiling = 0.90f, stepRatio = 0.13f)
                    if (nextPct > cur.transcribingProgress) {
                        _audioTranscriptionState.value = cur.copy(transcribingProgress = nextPct)
                    }
                }
            }
            try {
                transcriptionRecorder.awaitLiveSegmentsDrain()
                val currentLive = _audioTranscriptionState.value.transcriptText.trim()
                if (currentLive.isNotBlank()) {
                    tickerJob.cancel()
                    _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                        isTranscribing = false,
                        transcribingProgress = 1.0f,
                        transcribingStage = "Live captions ready",
                        isLiveCaptioningChunk = false,
                        transcriptText = currentLive
                    )
                    emitIsland(TopIslandKind.SAVED, "Live captions finalized")
                    return@launch
                }

                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    transcribingProgress = maxOf(_audioTranscriptionState.value.transcribingProgress, 0.30f),
                    transcribingStage = "Encoding recorded audio..."
                )
                val wavBytes = transcriptionRecorder.getFullRecordedWavOrNull()
                    ?: throw IllegalStateException("No speech was detected in the recording.")
                val transcript = userKeyAiRepo.transcribeAudioStreaming(
                    audioBytes = wavBytes,
                    mimeType = "audio/wav",
                    languageHint = _audioTranscriptionState.value.languageHint,
                    onProgress = { pct, stage ->
                        val cur = _audioTranscriptionState.value
                        _audioTranscriptionState.value = cur.copy(
                            transcribingProgress = maxOf(cur.transcribingProgress, AiProgressMath.clampFraction(pct)),
                            transcribingStage = stage
                        )
                    },
                    onChunk = { partial ->
                        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                            transcriptText = partial
                        )
                    }
                )
                tickerJob.cancel()
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isTranscribing = false,
                    transcribingProgress = 1.0f,
                    transcribingStage = "Transcription complete",
                    isLiveCaptioningChunk = false,
                    transcriptText = transcript
                )
                emitIsland(TopIslandKind.SAVED, "Audio transcribed")
            } catch (e: CancellationException) {
                tickerJob.cancel()
                throw e
            } catch (e: Exception) {
                tickerJob.cancel()
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isTranscribing = false,
                    transcribingProgress = 0f,
                    transcribingStage = "",
                    isLiveCaptioningChunk = false,
                    error = msg
                )
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun transcribeUploadedAudioFile(uri: Uri) {
        if (!isOnline.value) {
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                error = "Connect to the internet to transcribe audio with Gemini AI."
            )
            return
        }
        transcriptionTaskJob?.cancel()
        transcriptionTaskJob = viewModelScope.launch {
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                isRecording = false,
                isTranscribing = true,
                transcribingProgress = 0.12f,
                transcribingStage = "Loading audio file...",
                transcriptText = "",
                aiReplyText = "",
                aiReplyProgress = 0f,
                aiReplyError = null,
                error = null
            )
            emitIsland(TopIslandKind.OCR_RUNNING, "Transcribing audio file")
            val tickerJob = launch {
                while (isActive && _audioTranscriptionState.value.isTranscribing) {
                    delay(350)
                    val cur = _audioTranscriptionState.value
                    val nextPct = AiProgressMath.asymptoticTick(cur.transcribingProgress, ceiling = 0.90f, stepRatio = 0.12f)
                    if (nextPct > cur.transcribingProgress) {
                        _audioTranscriptionState.value = cur.copy(transcribingProgress = nextPct)
                    }
                }
            }
            try {
                val payload = AudioRecorderHelper.loadAudioFromUri(getApplication(), uri)
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    sourceLabel = payload.fileName,
                    transcribingProgress = maxOf(_audioTranscriptionState.value.transcribingProgress, 0.28f),
                    transcribingStage = "Preparing ${payload.fileName}..."
                )
                val transcript = userKeyAiRepo.transcribeAudioStreaming(
                    audioBytes = payload.bytes,
                    mimeType = payload.mimeType,
                    languageHint = _audioTranscriptionState.value.languageHint,
                    onProgress = { pct, stage ->
                        val cur = _audioTranscriptionState.value
                        _audioTranscriptionState.value = cur.copy(
                            transcribingProgress = maxOf(cur.transcribingProgress, AiProgressMath.clampFraction(pct)),
                            transcribingStage = stage
                        )
                    },
                    onChunk = { partial ->
                        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                            transcriptText = partial
                        )
                    }
                )
                tickerJob.cancel()
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isTranscribing = false,
                    transcribingProgress = 1.0f,
                    transcribingStage = "Transcription complete",
                    transcriptText = transcript
                )
                emitIsland(TopIslandKind.SAVED, "Transcribed ${payload.fileName}")
            } catch (e: CancellationException) {
                tickerJob.cancel()
                throw e
            } catch (e: Exception) {
                tickerJob.cancel()
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isTranscribing = false,
                    transcribingProgress = 0f,
                    transcribingStage = "",
                    error = msg
                )
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun askAiReplyForTranscript(instruction: String) {
        val transcript = _audioTranscriptionState.value.transcriptText.trim()
        val trimmedPrompt = instruction.trim()
        if (transcript.isBlank() || trimmedPrompt.isEmpty()) return
        if (!isOnline.value) {
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                aiReplyError = "Connect to the internet to generate an AI reply."
            )
            return
        }
        viewModelScope.launch {
            _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                aiReplyPrompt = trimmedPrompt,
                aiReplyText = "",
                aiReplyProgress = 0.14f,
                isReplyingWithAi = true,
                aiReplyError = null
            )
            val tickerJob = launch {
                while (isActive && _audioTranscriptionState.value.isReplyingWithAi) {
                    delay(320)
                    val cur = _audioTranscriptionState.value
                    val nextPct = AiProgressMath.asymptoticTick(cur.aiReplyProgress, ceiling = 0.90f, stepRatio = 0.14f)
                    if (nextPct > cur.aiReplyProgress) {
                        _audioTranscriptionState.value = cur.copy(aiReplyProgress = nextPct)
                    }
                }
            }
            try {
                val reply = userKeyAiRepo.replyToTranscriptStreaming(
                    transcriptText = transcript,
                    instruction = trimmedPrompt,
                    languageHint = _audioTranscriptionState.value.languageHint,
                    onChunk = { partial ->
                        val cur = _audioTranscriptionState.value
                        val pct = AiProgressMath.streamProgress(
                            base = 0.34f,
                            maxCap = 0.95f,
                            charsReceived = partial.length,
                            expectedChars = 700
                        )
                        _audioTranscriptionState.value = cur.copy(
                            aiReplyText = partial,
                            aiReplyProgress = maxOf(cur.aiReplyProgress, pct)
                        )
                    }
                )
                tickerJob.cancel()
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    aiReplyText = reply,
                    aiReplyProgress = 1.0f,
                    isReplyingWithAi = false
                )
            } catch (ce: CancellationException) {
                tickerJob.cancel()
                throw ce
            } catch (e: Exception) {
                tickerJob.cancel()
                val msg = AiErrorFormatter.formatFriendlyAiError(e)
                _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
                    isReplyingWithAi = false,
                    aiReplyProgress = 0f,
                    aiReplyError = msg
                )
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun clearTranscriptionAiReply() {
        _audioTranscriptionState.value = _audioTranscriptionState.value.copy(
            aiReplyPrompt = "",
            aiReplyText = "",
            aiReplyProgress = 0f,
            aiReplyError = null
        )
    }

    // --- AI Hub: Deep Research ---
    fun startDeepResearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        if (!isOnline.value) {
            _deepResearchState.value = _deepResearchState.value.copy(
                error = "Deep Research requires an internet connection."
            )
            return
        }
        val apiKey = apiKeyStore.getApiKey()
        deepResearchJob?.cancel()
        deepResearchJob = viewModelScope.launch {
            val startMs = System.currentTimeMillis()
            _deepResearchState.value = DeepResearchUiState(
                query = trimmed,
                isRunning = true,
                phaseIndex = 0,
                phaseLabel = if (apiKey.isNullOrBlank()) {
                    "Launching Search-Grounded Gemini research..."
                } else {
                    "Starting Deep Research..."
                },
                elapsedSeconds = 0,
                progressFraction = 0.08f
            )
            emitIsland(TopIslandKind.OCR_RUNNING, "Running Deep Research")
            val tickerJob = launch {
                while (isActive && _deepResearchState.value.isRunning) {
                    delay(500)
                    val cur = _deepResearchState.value
                    val liveElapsed = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    val nextPct = AiProgressMath.asymptoticTick(cur.progressFraction, ceiling = 0.88f, stepRatio = 0.08f)
                    _deepResearchState.value = cur.copy(
                        elapsedSeconds = maxOf(cur.elapsedSeconds, liveElapsed),
                        progressFraction = maxOf(cur.progressFraction, nextPct)
                    )
                }
            }
            try {
                val result = deepResearchClient.runResearch(
                    apiKey = apiKey,
                    query = trimmed,
                    onProgress = { phaseIdx, label, elapsed, pct ->
                        val cur = _deepResearchState.value
                        _deepResearchState.value = cur.copy(
                            phaseIndex = maxOf(cur.phaseIndex, phaseIdx),
                            phaseLabel = label,
                            elapsedSeconds = maxOf(cur.elapsedSeconds, elapsed),
                            progressFraction = maxOf(cur.progressFraction, AiProgressMath.clampFraction(pct))
                        )
                    }
                )
                tickerJob.cancel()
                _deepResearchState.value = _deepResearchState.value.copy(
                    isRunning = false,
                    phaseIndex = 3,
                    phaseLabel = "Completed in ${result.durationSeconds}s",
                    progressFraction = 1.0f,
                    result = result,
                    error = null
                )
                emitIsland(TopIslandKind.SAVED, "Deep Research complete")
            } catch (e: CancellationException) {
                tickerJob.cancel()
                _deepResearchState.value = _deepResearchState.value.copy(
                    isRunning = false,
                    progressFraction = 0f,
                    phaseLabel = "Cancelled"
                )
                throw e
            } catch (e: Exception) {
                tickerJob.cancel()
                val msg = e.localizedMessage ?: "Deep Research failed."
                _deepResearchState.value = _deepResearchState.value.copy(
                    isRunning = false,
                    progressFraction = 0f,
                    error = msg
                )
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    fun cancelDeepResearch() {
        deepResearchJob?.cancel()
        deepResearchJob = null
        _deepResearchState.value = _deepResearchState.value.copy(
            isRunning = false,
            progressFraction = 0f,
            phaseLabel = "Cancelled"
        )
        emitIsland(TopIslandKind.SAVED, "Deep Research cancelled")
    }

    /**
     * Saves any AI-generated output (transcript, translation log, uploaded file summary, or Deep Research report)
     * as a searchable TXT document inside My Scans, optionally invoking onSaved with the new document ID.
     */
    fun saveAiTextToLibrary(
        baseTitle: String,
        bodyText: String,
        onSaved: (Long) -> Unit = {}
    ) {
        if (bodyText.isBlank()) {
            emitIsland(TopIslandKind.ERROR, "Nothing to save yet")
            return
        }
        viewModelScope.launch {
            try {
                val safeBase = baseTitle.trim().ifBlank { "AI_Note" }
                val file = storageManager.writeTextFile(safeBase, bodyText)
                val defaultFolderId = foldersWithStats.value.firstOrNull {
                    it.name.equals("My Scans", ignoreCase = true)
                }?.id
                val id = repository.registerSavedFile(
                    name = safeBase,
                    file = file,
                    fileType = DocumentFileType.TXT,
                    pageCount = 1,
                    folderId = defaultFolderId,
                    ocrText = bodyText
                )
                emitIsland(TopIslandKind.SAVED, "Saved ${file.name}")
                _successEvent.value = SuccessEvent(
                    title = "Saved to My Scans",
                    message = "Saved \"${file.name}\" to your local library.",
                    documentId = id
                )
                onSaved(id)
            } catch (e: Exception) {
                val msg = "Save failed: ${e.localizedMessage ?: "Storage error"}"
                _lastError.value = msg
                emitIsland(TopIslandKind.ERROR, msg)
            }
        }
    }

    // --- GitHub In-App Update Checker ---
    fun openUpdateCheckerAndCheck() {
        _showUpdateDialog.value = true
        val prefs = preferences.value
        viewModelScope.launch {
            updateManager.checkForUpdates(
                owner = prefs.githubOwner,
                repo = prefs.githubRepo,
                includePrereleases = prefs.includeBetaUpdates
            )
            preferencesRepository.recordUpdateCheck()
        }
    }

    fun dismissUpdateDialog() {
        _showUpdateDialog.value = false
    }

    fun downloadAndVerifyRelease(release: ResolvedReleaseUpdate) {
        viewModelScope.launch {
            updateManager.downloadAndVerify(release)
        }
    }
}
