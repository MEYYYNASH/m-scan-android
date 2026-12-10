package com.example.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.photo.BatchImportProgress
import com.example.core.scanner.photo.BatchImporter
import com.example.core.scanner.processor.CropEngine
import com.example.core.scanner.processor.IdCardCompositeEngine
import com.example.ui.MScanAppViewModel
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Unified Scanner Orchestrator supporting BOTH required entry points:
 * 1. Scan Document (Live CameraX + OpenCV SmartScanner with Continuous Multi-Page Batch Mode & Thumbnail Previews)
 * 2. Photo to Document (Zero-permission Android Photo Picker -> Shared OpenCV Document Processing Engine -> ScanEditor)
 */
@Composable
fun ScannerScreen(
    viewModel: MScanAppViewModel,
    startPhotoImport: Boolean = false,
    startIdCardMode: Boolean = false,
    onBack: () -> Unit,
    onDocumentSaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val exportProgress by viewModel.scanExportProgress.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val isKhmer = LocalAppLanguage.current == AppLanguage.KHMER

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val pages = remember { mutableStateListOf<ScannedPageDraft>() }
    // Support direct launch into ID Card A4 mode or default to continuous multi-page Batch mode
    var captureMode by remember(startIdCardMode) {
        mutableStateOf(if (startIdCardMode) ScannerCaptureMode.ID_CARD else ScannerCaptureMode.BATCH)
    }
    var idCardFrontDraft by remember { mutableStateOf<ScannedPageDraft?>(null) }
    var isComposingIdCard by remember { mutableStateOf(false) }
    var isCurrentDocIdCard by remember { mutableStateOf(startIdCardMode) }
    var defaultBatchFilter by remember(prefs.autoEnhanceEnabled) {
        mutableStateOf(if (prefs.autoEnhanceEnabled) ScanFilter.MAGIC_COLOR else ScanFilter.ORIGINAL)
    }
    var inEditorMode by remember { mutableStateOf(false) }
    var openExportOnEntry by remember { mutableStateOf(false) }
    var selectedPageIndex by remember { mutableIntStateOf(0) }
    var retakeTargetIndex by remember { mutableStateOf<Int?>(null) }
    var batchImportProgress by remember { mutableStateOf<BatchImportProgress?>(null) }
    var batchImportJob by remember { mutableStateOf<Job?>(null) }
    var autoLaunchedPicker by remember { mutableStateOf(false) }
    var isDetectingCorners by remember { mutableStateOf(false) }

    // Zero-permission Android Photo Picker (single & batch multi-image selection)
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) {
            if (startPhotoImport && pages.isEmpty()) {
                onBack()
            }
            return@rememberLauncherForActivityResult
        }
        batchImportJob?.cancel()
        batchImportJob = scope.launch {
            try {
                val result = BatchImporter.importPhotosAsScannedPages(
                    context = context,
                    uris = uris,
                    storageManager = viewModel.storageManager,
                    autoEnhanceEnabled = prefs.autoEnhanceEnabled,
                    maxDimensionPx = prefs.scanQuality.maxDimensionPx,
                    onProgress = { progress -> batchImportProgress = progress }
                )
                if (result.importedPages.isNotEmpty()) {
                    pages.addAll(result.importedPages)
                    selectedPageIndex = pages.lastIndex
                    inEditorMode = true
                }
                if (result.skippedCount > 0) {
                    viewModel.postStatusMessage(
                        if (isKhmer) "${result.skippedCount} រូបភាពមិនអាចបញ្ចូលបានទេ"
                        else "${result.skippedCount} photo(s) could not be imported"
                    )
                }
            } finally {
                batchImportProgress = null
            }
        }
    }

    // Launch Photo Picker automatically when entered via "Photo to Document"
    LaunchedEffect(startPhotoImport) {
        if (startPhotoImport && !autoLaunchedPicker) {
            autoLaunchedPicker = true
            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    BackHandler {
        when {
            batchImportJob?.isActive == true -> {
                batchImportJob?.cancel()
                batchImportProgress = null
            }
            inEditorMode -> inEditorMode = false
            else -> onBack()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (inEditorMode && pages.isNotEmpty()) {
            val safeIndex = selectedPageIndex.coerceIn(0, pages.lastIndex)
            ScanEditorScreen(
                pages = pages,
                selectedIndex = safeIndex,
                availableTags = availableTags,
                initialShowExportDialog = openExportOnEntry,
                isIdCardComposite = isCurrentDocIdCard,
                onSuggestSmartName = {
                    val firstFile = pages.firstOrNull()?.rawFile
                    if (firstFile != null) {
                        viewModel.suggestSmartNameForPage(
                            pageFile = firstFile,
                            pageCount = pages.size,
                            isIdCardMode = isCurrentDocIdCard
                        )
                    } else null
                },
                exportProgress = exportProgress,
                isDetectingCorners = isDetectingCorners,
                onSelectPage = { selectedPageIndex = it },
                onUpdateConfig = { newConfig ->
                    pages[safeIndex] = pages[safeIndex].copy(config = newConfig)
                },
                onApplyFilterToAllPages = { filter, removeShadows ->
                    for (i in pages.indices) {
                        pages[i] = pages[i].copy(
                            config = pages[i].config.copy(
                                filter = filter,
                                removeShadows = removeShadows
                            )
                        )
                    }
                    viewModel.postStatusMessage(
                        if (isKhmer) "បានអនុវត្ត ${filter.label} លើទំព័រទាំង ${pages.size}"
                        else "Applied ${filter.label} to all ${pages.size} pages"
                    )
                },
                onAutoDetectCrop = {
                    val draft = pages[safeIndex]
                    scope.launch {
                        isDetectingCorners = true
                        try {
                            val bmp = withContext(Dispatchers.IO) {
                                ImageProcessor.loadBitmapWithExif(draft.rawFile, 1200)
                            }
                            if (bmp != null) {
                                val analysis = withContext(Dispatchers.Default) {
                                    try {
                                        CropEngine.analyzeDocumentBitmap(bmp, highAccuracy = true)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                val targetQuad = analysis.detectedQuad ?: CropEngine.defaultInsetQuad
                                val idxNow = pages.indexOfFirst { it.id == draft.id }
                                if (idxNow >= 0) {
                                    val latest = pages[idxNow]
                                    pages[idxNow] = latest.copy(
                                        config = latest.config.copy(cropQuad = targetQuad),
                                        qualityReport = analysis.qualityReport,
                                        detectionConfidence = if (analysis.detectedQuad != null) analysis.confidence else null
                                    )
                                }
                                if (analysis.detectedQuad != null) {
                                    val pct = (analysis.confidence * 100f).toInt().coerceIn(1, 99)
                                    viewModel.postStatusMessage(
                                        if (isKhmer) "OpenCV រកឃើញជ្រុងឯកសារ ($pct%)"
                                        else "OpenCV detected document corners ($pct%)"
                                    )
                                } else {
                                    viewModel.postStatusMessage(
                                        if (isKhmer) "មិនឃើញគែមច្បាស់ — សូមអូសជ្រុងតម្រឹមដោយដៃ"
                                        else "No crisp border found — adjust corner handles manually"
                                    )
                                }
                            }
                        } finally {
                            isDetectingCorners = false
                        }
                    }
                },
                onRetakeCurrent = {
                    retakeTargetIndex = safeIndex
                    pages.removeAt(safeIndex)
                    openExportOnEntry = false
                    inEditorMode = false
                },
                onAddAnotherPage = {
                    captureMode = ScannerCaptureMode.BATCH
                    retakeTargetIndex = null
                    openExportOnEntry = false
                    inEditorMode = false
                },
                onImportMore = {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onMovePage = { from, to ->
                    if (from in pages.indices && to in pages.indices && from != to) {
                        val item = pages.removeAt(from)
                        pages.add(to, item)
                        selectedPageIndex = to
                    }
                },
                onDeletePage = {
                    pages.removeAt(safeIndex)
                    if (pages.isEmpty()) {
                        openExportOnEntry = false
                        inEditorMode = false
                    } else {
                        selectedPageIndex = safeIndex.coerceAtMost(pages.lastIndex)
                    }
                },
                onExport = { title, format, pageSize, runAutoOcr, tags, overlays ->
                    viewModel.saveScannedPages(
                        pages = pages.toList(),
                        documentTitle = title,
                        format = format,
                        pdfPageSize = pageSize,
                        runAutoOcr = runAutoOcr,
                        tags = tags,
                        overlays = overlays,
                        onSaved = { docId ->
                            openExportOnEntry = false
                            onDocumentSaved(docId)
                        }
                    )
                },
                onCancelExport = { viewModel.cancelScanExport() },
                onBack = {
                    openExportOnEntry = false
                    inEditorMode = false
                }
            )
        } else if (!hasCameraPermission) {
            CameraPermissionPrompt(
                permissionDeniedOnce = permissionDeniedOnce,
                onGrantCamera = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                onImportFromPhotos = {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onBack = onBack
            )
        } else {
            SmartScannerCamera(
                pages = pages,
                storageManager = viewModel.storageManager,
                initialAutoCapture = prefs.autoCaptureEnabled,
                captureMode = captureMode,
                idCardFrontDraft = idCardFrontDraft,
                onRetakeIdFront = {
                    idCardFrontDraft = null
                    viewModel.postStatusMessage(
                        if (isKhmer) "ថតផ្នែកខាងមុខអត្តសញ្ញាណប័ណ្ណម្តងទៀត"
                        else "Retake front side of ID card"
                    )
                },
                batchFilter = defaultBatchFilter,
                onBatchFilterChange = { nextFilter ->
                    defaultBatchFilter = nextFilter
                },
                onCaptureModeChange = { nextMode ->
                    captureMode = nextMode
                    if (nextMode != ScannerCaptureMode.ID_CARD) {
                        idCardFrontDraft = null
                    }
                    viewModel.postStatusMessage(
                        when (nextMode) {
                            ScannerCaptureMode.ID_CARD ->
                                if (isKhmer) "ស្កេនអត្តសញ្ញាណប័ណ្ណ មុខ-ក្រោយ លើ ១ ទំព័រ A4"
                                else "ID Card A4 mode — capture Front then Back side"
                            ScannerCaptureMode.BATCH ->
                                if (isKhmer) "បានបើកមុខងារស្កេនច្រើនទំព័រជាប់គ្នា (Batch)"
                                else "Batch scanning mode enabled — capture pages sequentially"
                            ScannerCaptureMode.SINGLE ->
                                if (isKhmer) "បានបើកមុខងារស្កេនមួយទំព័រ (Single)"
                                else "Single page mode enabled"
                        }
                    )
                },
                onCapturedFile = { outFile, liveQuad, liveQuality ->
                    if (captureMode == ScannerCaptureMode.ID_CARD) {
                        val existingFront = idCardFrontDraft
                        if (existingFront == null) {
                            // Step 1/2: Save Front side and prompt user to flip card
                            scope.launch {
                                val dims = withContext(Dispatchers.IO) {
                                    ImageProcessor.readImageDimensions(outFile)
                                }
                                val guideQuad = IdCardCompositeEngine.defaultGuideCropQuad(dims.first, dims.second)
                                idCardFrontDraft = ScannedPageDraft(
                                    rawFile = outFile,
                                    config = ScanEditConfig(
                                        filter = ScanFilter.COLOR,
                                        cropQuad = guideQuad,
                                        removeShadows = true
                                    ),
                                    qualityReport = liveQuality,
                                    isFromGallery = false
                                )
                                viewModel.postStatusMessage(
                                    if (isKhmer) "បានថតផ្នែកខាងមុខ! សូមបង្វិលកាត រួចថតផ្នែកខាងក្រោយ"
                                    else "Front captured! Flip card and snap the Back side"
                                )
                            }
                        } else {
                            // Step 2/2: Stitch Front & Back cleanly onto a single print-ready A4 sheet
                            isComposingIdCard = true
                            scope.launch {
                                try {
                                    val backDims = withContext(Dispatchers.IO) {
                                        ImageProcessor.readImageDimensions(outFile)
                                    }
                                    val backConfig = ScanEditConfig(
                                        filter = ScanFilter.COLOR,
                                        cropQuad = IdCardCompositeEngine.defaultGuideCropQuad(backDims.first, backDims.second),
                                        removeShadows = true
                                    )
                                    val sheetFile = viewModel.storageManager.createTargetFile(
                                        "id_card_a4",
                                        "jpg",
                                        viewModel.storageManager.scansDir
                                    )
                                    IdCardCompositeEngine.composeDualSideA4Sheet(
                                        frontFile = existingFront.rawFile,
                                        frontConfig = existingFront.config,
                                        backFile = outFile,
                                        backConfig = backConfig,
                                        outputFile = sheetFile
                                    )
                                    val compositeDraft = ScannedPageDraft(
                                        rawFile = sheetFile,
                                        config = ScanEditConfig(
                                            filter = ScanFilter.ORIGINAL,
                                            cropQuad = IdCardCompositeEngine.fullBleedQuad(),
                                            removeShadows = false
                                        ),
                                        qualityReport = liveQuality,
                                        isFromGallery = false
                                    )
                                    pages.add(compositeDraft)
                                    selectedPageIndex = pages.lastIndex
                                    idCardFrontDraft = null
                                    isCurrentDocIdCard = true
                                    openExportOnEntry = false
                                    inEditorMode = true
                                    viewModel.postStatusMessage(
                                        if (isKhmer) "បានផ្គុំអត្តសញ្ញាណប័ណ្ណ មុខ-ក្រោយ លើទំព័រ A4 រួចរាល់!"
                                        else "ID Card Front & Back arranged on A4 sheet!"
                                    )
                                } catch (e: Exception) {
                                    viewModel.postStatusMessage(
                                        if (isKhmer) "មិនអាចផ្គុំកាតបានទេ សូមសាកល្បងម្តងទៀត"
                                        else "Could not compose ID Card sheet: ${e.localizedMessage ?: "error"}"
                                    )
                                } finally {
                                    isComposingIdCard = false
                                }
                            }
                        }
                        return@SmartScannerCamera
                    }

                    isCurrentDocIdCard = false
                    val draft = ScannedPageDraft(
                        rawFile = outFile,
                        config = ScanEditConfig(
                            filter = defaultBatchFilter,
                            cropQuad = liveQuad ?: CropEngine.defaultInsetQuad
                        ),
                        qualityReport = liveQuality,
                        isFromGallery = false
                    )
                    val insertIdx = retakeTargetIndex?.coerceIn(0, pages.size)
                    if (insertIdx != null) {
                        pages.add(insertIdx, draft)
                        selectedPageIndex = insertIdx
                        retakeTargetIndex = null
                    } else {
                        pages.add(draft)
                        selectedPageIndex = pages.lastIndex
                    }

                    if (captureMode == ScannerCaptureMode.SINGLE) {
                        viewModel.postStatusMessage(
                            if (isKhmer) "បានថតទំព័រ — រួចរាល់សម្រាប់ពិនិត្យ"
                            else "Captured page — ready to review"
                        )
                        openExportOnEntry = false
                        inEditorMode = true
                    } else {
                        viewModel.postStatusMessage(
                            if (isKhmer) "ស្កេនបន្តបន្ទាប់៖ ទំព័រទី ${pages.size}"
                            else "Batch: captured page ${pages.size}"
                        )
                    }

                    // Refine corners & full-resolution quality check asynchronously on background dispatcher
                    scope.launch {
                        val refined = withContext(Dispatchers.IO) {
                            val dims = ImageProcessor.readImageDimensions(outFile)
                            val bmp = ImageProcessor.loadBitmapWithExif(outFile, 1000) ?: return@withContext null
                            try {
                                CropEngine.analyzeDocumentBitmap(
                                    bitmap = bmp,
                                    originalWidthPx = dims.first,
                                    originalHeightPx = dims.second
                                )
                            } finally {
                                bmp.recycle()
                            }
                        }
                        if (refined != null) {
                            val idx = pages.indexOfFirst { it.id == draft.id }
                            if (idx >= 0) {
                                val currentDraft = pages[idx]
                                pages[idx] = currentDraft.copy(
                                    config = currentDraft.config.copy(
                                        cropQuad = refined.detectedQuad ?: currentDraft.config.cropQuad
                                    ),
                                    qualityReport = refined.qualityReport,
                                    detectionConfidence = if (refined.detectedQuad != null) refined.confidence else currentDraft.detectionConfidence
                                )
                            }
                        }
                    }
                },
                onMovePage = { from, to ->
                    if (from in pages.indices && to in pages.indices && from != to) {
                        val item = pages.removeAt(from)
                        pages.add(to, item)
                        selectedPageIndex = to
                    }
                },
                onRetakePage = { idx ->
                    if (idx in pages.indices) {
                        retakeTargetIndex = idx
                        pages.removeAt(idx)
                        viewModel.postStatusMessage(
                            if (isKhmer) "កំពុងថតទំព័រទី ${idx + 1} ឡើងវិញ"
                            else "Retaking page ${idx + 1}…"
                        )
                    }
                },
                onRemovePage = { removeIdx ->
                    if (removeIdx in pages.indices) {
                        pages.removeAt(removeIdx)
                        selectedPageIndex = selectedPageIndex.coerceAtMost((pages.size - 1).coerceAtLeast(0))
                    }
                },
                onClearAllPages = {
                    pages.clear()
                    selectedPageIndex = 0
                    retakeTargetIndex = null
                },
                onOpenGalleryImport = {
                    galleryPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onOpenReview = { idx ->
                    selectedPageIndex = idx
                    openExportOnEntry = false
                    inEditorMode = true
                },
                onBatchProcessNow = {
                    if (pages.isNotEmpty()) {
                        selectedPageIndex = pages.lastIndex
                        openExportOnEntry = true
                        inEditorMode = true
                    }
                },
                onStatusMessage = { msg -> viewModel.postStatusMessage(msg) },
                onBack = onBack
            )
        }

        // Batch Photo-to-Document Processing Progress Overlay
        batchImportProgress?.let { progress ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            tr("Processing photos", "កំពុងដំណើរការរូបភាព"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = progress.currentLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            progress = {
                                if (progress.total > 0) progress.processed.toFloat() / progress.total.toFloat() else 0f
                            },
                            color = ext.actionAccent,
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(MScanRadii.PillShape)
                        )
                        TextButton(
                            onClick = {
                                batchImportJob?.cancel()
                                batchImportProgress = null
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text(tr("Cancel", "បោះបង់"))
                        }
                    }
                }
            }
        }

        if (isComposingIdCard) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = tr("Creating A4 ID Sheet", "កំពុងផ្គុំទំព័រ A4 អត្តសញ្ញាណប័ណ្ណ"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = tr(
                                "Aligning Front & Back sides cleanly onto 1 print-ready A4 page…",
                                "កំពុងតម្រឹមផ្នែកខាងមុខ និងខាងក្រោយលើទំព័រ A4 តែមួយ…"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LinearProgressIndicator(
                            color = ext.actionAccent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(MScanRadii.PillShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraPermissionPrompt(
    permissionDeniedOnce: Boolean,
    onGrantCamera: () -> Unit,
    onImportFromPhotos: () -> Unit,
    onBack: () -> Unit
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(ext.selectedTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = MScanIcons.Scan,
                        contentDescription = null,
                        tint = ext.onSelectedTint,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = if (permissionDeniedOnce) {
                        tr("Camera access needed", "ត្រូវការសិទ្ធិប្រើកាមេរ៉ា")
                    } else {
                        tr("Ready to scan documents", "រួចរាល់សម្រាប់ស្កេនឯកសារ")
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = tr(
                        "M-Scan uses your camera for real-time OpenCV document detection and continuous multi-page batch scanning. Everything stays privately on your device.",
                        "M-Scan ប្រើកាមេរ៉ារបស់អ្នកសម្រាប់ចាប់គែមឯកសារស្វ័យប្រវត្តិ និងស្កេនច្រើនទំព័រជាប់គ្នា។ ទិន្នន័យទាំងអស់រក្សាទុកក្នុងទូរស័ព្ទដោយសុវត្ថិភាព។"
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = onGrantCamera,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("scanner_grant_camera_button")
                ) {
                    Text(
                        tr("Allow camera access", "អនុញ្ញាតឱ្យប្រើកាមេរ៉ា"),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onImportFromPhotos,
                    shape = MScanRadii.PillShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("scanner_gallery_fallback_button")
                ) {
                    Icon(MScanIcons.Image, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Photo to document", "បំប្លែងរូបភាពជាឯកសារ"))
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.height(48.dp)
                ) { Text(tr("Back", "ត្រឡប់ក្រោយ")) }
            }
        }
    }
}
