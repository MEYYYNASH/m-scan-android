package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ai.AiChatMessage
import com.example.core.ai.DocumentAiRepository
import com.example.core.ai.DocumentAiSummary
import com.example.core.ai.LocalPlaceholderAiRepository
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderWithStats
import com.example.core.database.MScanDatabase
import com.example.core.database.SearchHistoryEntity
import com.example.core.datastore.QualityPreset
import com.example.core.datastore.UserPreferences
import com.example.core.datastore.UserPreferencesRepository
import com.example.core.pdf.PdfEditSpec
import com.example.core.pdf.PdfEngine
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.OcrEngine
import com.example.core.scanner.ScanEditConfig
import com.example.core.storage.DeviceStorageOverview
import com.example.core.storage.DocumentRepository
import com.example.core.storage.DocumentStorageManager
import com.example.core.updater.ResolvedReleaseUpdate
import com.example.core.updater.UpdateCheckWorker
import com.example.core.updater.UpdateManager
import com.example.core.updater.UpdateUiState
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class SuccessEvent(
    val title: String,
    val message: String,
    val documentId: Long? = null
)

data class ScannedPageDraft(
    val id: String = java.util.UUID.randomUUID().toString(),
    val rawFile: File,
    val processedFile: File = rawFile,
    val config: ScanEditConfig = ScanEditConfig()
)

data class AiScreenState(
    val selectedDocumentId: Long? = null,
    val isLoadingSummary: Boolean = false,
    val summary: DocumentAiSummary? = null,
    val chatMessages: List<AiChatMessage> = emptyList(),
    val isAnswering: Boolean = false,
    val error: String? = null
)

data class OcrUiState(
    val documentId: Long? = null,
    val isRunning: Boolean = false,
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
        storageManager = storageManager
    )
    val preferencesRepository = UserPreferencesRepository(application)
    val ocrEngine = OcrEngine()
    val aiRepository: DocumentAiRepository = LocalPlaceholderAiRepository()
    val updateManager = UpdateManager(application)

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val activeDocuments: StateFlow<List<DocumentEntity>> = repository.activeDocuments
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
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            storageManager.getDeviceStorageOverview(0L)
        )

    val recentSearches: StateFlow<List<SearchHistoryEntity>> = repository.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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

    private val _ocrState = MutableStateFlow(OcrUiState())
    val ocrState: StateFlow<OcrUiState> = _ocrState.asStateFlow()

    private val _aiState = MutableStateFlow(AiScreenState())
    val aiState: StateFlow<AiScreenState> = _aiState.asStateFlow()

    val installedVersionName: String
        get() = updateManager.getInstalledVersionName()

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
                add("${trashed.size} document(s) are in Trash and can be restored.")
            }
            if (count == 0) {
                add("Tap the orange Scan button to digitize your first paper document.")
            } else {
                add("Library synced locally: $count document(s) indexed for instant OCR search.")
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            repository.ensureDefaultFolders()
        }
        UpdateCheckWorker.schedulePeriodicCheck(application)
    }

    fun dismissSuccessEvent() {
        _successEvent.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun postStatusMessage(msg: String) {
        _statusMessage.value = msg
    }

    // --- Onboarding & Preferences ---
    fun completeOnboarding() {
        viewModelScope.launch { preferencesRepository.setOnboardingCompleted(true) }
    }

    fun updateUserName(name: String) {
        viewModelScope.launch { preferencesRepository.setUserName(name) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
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

    fun updateGitHubRepo(owner: String, repo: String) {
        viewModelScope.launch {
            preferencesRepository.setGitHubRepository(owner, repo)
            _statusMessage.value = "GitHub repository updated to $owner/$repo"
        }
    }

    fun setIncludeBetaUpdates(include: Boolean) {
        viewModelScope.launch { preferencesRepository.setIncludeBetaUpdates(include) }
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
    fun createFolder(name: String, colorHex: String = "#FF821F") {
        viewModelScope.launch {
            repository.createFolder(name, colorHex)
            _statusMessage.value = "Folder \"$name\" created"
        }
    }

    fun renameFolder(id: Long, newName: String) {
        viewModelScope.launch { repository.renameFolder(id, newName) }
    }

    fun deleteFolder(id: Long) {
        viewModelScope.launch {
            repository.deleteFolder(id)
            _statusMessage.value = "Folder deleted (files moved to All Files)"
        }
    }

    fun importDocuments(uris: List<Uri>, folderId: Long? = null, onFirstImported: ((Long) -> Unit)? = null) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                var firstId: Long? = null
                var count = 0
                for (uri in uris) {
                    val doc = repository.importDocument(uri, folderId)
                    if (firstId == null) firstId = doc.id
                    count++
                }
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = if (count == 1) "Document imported to your M-Scan library." else "$count documents imported to your library.",
                    documentId = firstId
                )
                firstId?.let { onFirstImported?.invoke(it) }
            } catch (e: Exception) {
                _statusMessage.value = "Import failed: ${e.localizedMessage ?: "Unsupported file"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportDocumentToUri(document: DocumentEntity, targetUri: Uri) {
        viewModelScope.launch {
            try {
                storageManager.exportFileToUri(File(document.filePath), targetUri)
                _statusMessage.value = "Exported ${document.name}"
            } catch (e: Exception) {
                _statusMessage.value = "Export failed: ${e.localizedMessage ?: "Write error"}"
            }
        }
    }

    fun renameDocument(id: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(id, newName)
            _statusMessage.value = "Renamed document"
        }
    }

    fun toggleFavorite(doc: DocumentEntity) {
        viewModelScope.launch { repository.toggleFavorite(doc.id, !doc.isFavorite) }
    }

    fun moveDocument(id: Long, folderId: Long?) {
        viewModelScope.launch {
            repository.moveDocument(id, folderId)
            _statusMessage.value = "Moved document"
        }
    }

    fun duplicateDocument(id: Long) {
        viewModelScope.launch {
            repository.duplicateDocument(id)
            _statusMessage.value = "Duplicated document"
        }
    }

    fun moveToTrash(ids: List<Long>) {
        viewModelScope.launch {
            ids.forEach { repository.moveToTrash(it) }
            _statusMessage.value = if (ids.size == 1) "Moved to Trash" else "${ids.size} files moved to Trash"
        }
    }

    fun restoreFromTrash(id: Long) {
        viewModelScope.launch {
            repository.restoreFromTrash(id)
            _statusMessage.value = "Document restored"
        }
    }

    fun permanentlyDelete(id: Long) {
        viewModelScope.launch {
            repository.permanentlyDelete(id)
            _statusMessage.value = "Permanently deleted"
        }
    }

    // --- Scanner Save ---
    fun saveScannedPages(
        pages: List<ScannedPageDraft>,
        documentTitle: String,
        format: DocumentFileType,
        folderId: Long? = null,
        runAutoOcr: Boolean = true,
        onSaved: (Long) -> Unit = {}
    ) {
        if (pages.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val quality = preferences.value.scanQuality
                val processedFiles = pages.mapIndexed { idx, draft ->
                    val rawBmp = ImageProcessor.loadBitmapWithExif(draft.rawFile, quality.maxDimensionPx)
                        ?: throw IllegalStateException("Cannot read scanned page ${idx + 1}")
                    val outBmp = ImageProcessor.processBitmap(rawBmp, draft.config)
                    rawBmp.recycle()
                    val fmt = if (format == DocumentFileType.PNG) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    val ext = if (format == DocumentFileType.PNG) "png" else "jpg"
                    val outFile = storageManager.createTargetFile("${documentTitle}_p${idx + 1}", ext, storageManager.scansDir)
                    ImageProcessor.saveBitmapToFile(outBmp, outFile, fmt, quality.jpegQuality)
                    outBmp.recycle()
                    outFile
                }

                val savedId: Long = when (format) {
                    DocumentFileType.PDF -> {
                        val pdfFile = storageManager.createTargetFile(documentTitle, "pdf")
                        PdfEngine.createPdfFromImages(processedFiles, pdfFile, preferences.value.pdfQuality)
                        val ocrText = if (runAutoOcr) {
                            runCatching {
                                ocrEngine.recognizeFile(pdfFile, isPdf = true, languageCode = "en").text
                            }.getOrDefault("")
                        } else ""
                        repository.registerSavedFile(
                            name = documentTitle,
                            file = pdfFile,
                            fileType = DocumentFileType.PDF,
                            pageCount = processedFiles.size,
                            folderId = folderId,
                            ocrText = ocrText,
                            isScanned = true
                        )
                    }
                    DocumentFileType.JPG, DocumentFileType.PNG -> {
                        var firstId = 0L
                        processedFiles.forEachIndexed { idx, imgFile ->
                            val title = if (processedFiles.size == 1) documentTitle else "${documentTitle}_Page${idx + 1}"
                            val ocrText = if (runAutoOcr) {
                                runCatching {
                                    ocrEngine.recognizeFile(imgFile, isPdf = false, languageCode = "en").text
                                }.getOrDefault("")
                            } else ""
                            val id = repository.registerSavedFile(
                                name = title,
                                file = imgFile,
                                fileType = format,
                                pageCount = 1,
                                folderId = folderId,
                                ocrText = ocrText,
                                isScanned = true
                            )
                            if (idx == 0) firstId = id
                        }
                        firstId
                    }
                    else -> throw IllegalArgumentException("Unsupported scan export format")
                }

                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Your ${pages.size}-page scan was saved as ${format.label} and indexed.",
                    documentId = savedId
                )
                onSaved(savedId)
            } catch (e: Exception) {
                _statusMessage.value = "Failed to save scan: ${e.localizedMessage ?: "Processing error"}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- PDF Studio Operations ---
    fun createPdfFromImageUris(uris: List<Uri>, title: String, onDone: (Long) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val tempImages = uris.mapIndexed { idx, uri ->
                    val dest = storageManager.createTargetFile("img_pdf_$idx", "jpg", storageManager.scansDir)
                    ImageProcessor.copyUriToFile(getApplication(), uri, dest, preferences.value.pdfQuality.maxDimensionPx)
                }
                val outPdf = storageManager.createTargetFile(title.ifBlank { "Images_Document" }, "pdf")
                PdfEngine.createPdfFromImages(tempImages, outPdf, preferences.value.pdfQuality)
                val id = repository.registerSavedFile(
                    name = title.ifBlank { "Images_Document" },
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = tempImages.size
                )
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Created validated ${tempImages.size}-page PDF from selected images.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "Images to PDF failed: ${e.localizedMessage}"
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
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Created $pageCount-page PDF from text.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "Text to PDF failed: ${e.localizedMessage}"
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
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Merged ${files.size} PDFs into a $pageCount-page document.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "Merge failed: ${e.localizedMessage}"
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
                if (pages.isEmpty()) throw IllegalArgumentException("Enter valid page numbers between 1 and $maxPages (e.g., 1-2, 4).")
                val outPdf = storageManager.createTargetFile(outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Split" }, "pdf")
                val (_, count) = PdfEngine.splitOrExtractPdf(source, pages, outPdf, preferences.value.pdfQuality)
                val id = repository.registerSavedFile(
                    name = outputTitle.ifBlank { "${doc.name.substringBeforeLast('.')}_Split" },
                    file = outPdf,
                    fileType = DocumentFileType.PDF,
                    pageCount = count,
                    folderId = doc.folderId
                )
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Extracted $count page(s) into a new validated PDF.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "Split failed: ${e.localizedMessage}"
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
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Saved edited PDF ($count pages) with your changes applied.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "PDF edit failed: ${e.localizedMessage}"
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
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Compressed PDF from $beforeStr to $afterStr.",
                    documentId = id
                )
                onDone(id)
            } catch (e: Exception) {
                _statusMessage.value = "Compression failed: ${e.localizedMessage}"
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
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Exported ${files.size} ${type.label} image(s) to your library.",
                    documentId = firstId
                )
            } catch (e: Exception) {
                _statusMessage.value = "PDF conversion failed: ${e.localizedMessage}"
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- OCR ---
    fun runOcrForDocument(doc: DocumentEntity, languageCode: String = preferences.value.ocrLanguageCode) {
        viewModelScope.launch {
            _ocrState.value = OcrUiState(
                documentId = doc.id,
                isRunning = true,
                extractedText = doc.ocrText,
                languageCode = languageCode
            )
            try {
                val result = ocrEngine.recognizeFile(
                    file = File(doc.filePath),
                    isPdf = doc.typeEnum == DocumentFileType.PDF,
                    languageCode = languageCode
                )
                repository.updateOcrText(doc.id, result.text, result.languageCode)
                _ocrState.value = OcrUiState(
                    documentId = doc.id,
                    isRunning = false,
                    extractedText = result.text,
                    languageCode = result.languageCode,
                    pagesProcessed = result.pageCountProcessed
                )
                if (result.text.isBlank()) {
                    _statusMessage.value = "OCR finished: no readable Latin text detected."
                }
            } catch (e: Exception) {
                _ocrState.value = OcrUiState(
                    documentId = doc.id,
                    isRunning = false,
                    extractedText = doc.ocrText,
                    languageCode = languageCode,
                    error = e.localizedMessage ?: "OCR failed"
                )
            }
        }
    }

    fun updateOcrDraftText(docId: Long, editedText: String, languageCode: String) {
        _ocrState.value = _ocrState.value.copy(extractedText = editedText)
        viewModelScope.launch {
            repository.updateOcrText(docId, editedText, languageCode)
            _statusMessage.value = "Extracted OCR text saved to search index"
        }
    }

    fun exportOcrAsTxt(docName: String, text: String) {
        if (text.isBlank()) {
            _statusMessage.value = "No text to export"
            return
        }
        viewModelScope.launch {
            try {
                val base = "${docName.substringBeforeLast('.')}_OCR"
                val file = storageManager.writeTextFile(base, text)
                val id = repository.registerSavedFile(
                    name = base,
                    file = file,
                    fileType = DocumentFileType.TXT,
                    pageCount = 1,
                    ocrText = text
                )
                _successEvent.value = SuccessEvent(
                    title = "Successful",
                    message = "Exported OCR text as ${file.name}.",
                    documentId = id
                )
            } catch (e: Exception) {
                _statusMessage.value = "TXT export failed: ${e.localizedMessage}"
            }
        }
    }

    // --- AI Document Assistant ---
    fun analyzeDocumentWithAi(doc: DocumentEntity) {
        viewModelScope.launch {
            _aiState.value = AiScreenState(
                selectedDocumentId = doc.id,
                isLoadingSummary = true
            )
            try {
                val summary = aiRepository.analyzeDocument(doc.name, doc.ocrText)
                _aiState.value = _aiState.value.copy(
                    isLoadingSummary = false,
                    summary = summary
                )
            } catch (e: Exception) {
                _aiState.value = _aiState.value.copy(
                    isLoadingSummary = false,
                    error = e.localizedMessage ?: "AI analysis failed"
                )
            }
        }
    }

    fun askAiAboutDocument(doc: DocumentEntity, question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val userMsg = AiChatMessage(isUser = true, text = trimmed)
            val updatedHistory = _aiState.value.chatMessages + userMsg
            _aiState.value = _aiState.value.copy(
                chatMessages = updatedHistory,
                isAnswering = true,
                error = null
            )
            try {
                val reply = aiRepository.askQuestion(doc.name, doc.ocrText, updatedHistory, trimmed)
                _aiState.value = _aiState.value.copy(
                    chatMessages = updatedHistory + AiChatMessage(isUser = false, text = reply),
                    isAnswering = false
                )
            } catch (e: Exception) {
                _aiState.value = _aiState.value.copy(
                    isAnswering = false,
                    error = e.localizedMessage ?: "Unable to answer question"
                )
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
