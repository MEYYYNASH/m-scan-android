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
import com.example.ui.MScanAppViewModel
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Unified Scanner Orchestrator supporting BOTH required entry points:
 * 1. Scan Document (Live CameraX + OpenCV SmartScanner)
 * 2. Photo to Document (Zero-permission Android Photo Picker -> Shared OpenCV Document Processing Engine -> ScanEditor)
 */
@Composable
fun ScannerScreen(
    viewModel: MScanAppViewModel,
    startPhotoImport: Boolean = false,
    onBack: () -> Unit,
    onDocumentSaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val exportProgress by viewModel.scanExportProgress.collectAsStateWithLifecycle()
    val availableTags by viewModel.availableTags.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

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
    var captureMode by remember { mutableStateOf(ScannerCaptureMode.SINGLE) }
    var inEditorMode by remember { mutableStateOf(false) }
    var openExportOnEntry by remember { mutableStateOf(false) }
    var selectedPageIndex by remember { mutableIntStateOf(0) }
    var batchImportProgress by remember { mutableStateOf<BatchImportProgress?>(null) }
    var batchImportJob by remember { mutableStateOf<Job?>(null) }
    var autoLaunchedPicker by remember { mutableStateOf(false) }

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
                    viewModel.postStatusMessage("${result.skippedCount} photo(s) could not be imported")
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
                exportProgress = exportProgress,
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
                    viewModel.postStatusMessage("Applied ${filter.label} to all ${pages.size} pages")
                },
                onAutoDetectCrop = {
                    val draft = pages[safeIndex]
                    scope.launch {
                        val bmp = ImageProcessor.loadBitmapWithExif(draft.rawFile, 1000)
                        if (bmp != null) {
                            val analysis = try {
                                CropEngine.analyzeDocumentBitmap(bmp)
                            } finally {
                                bmp.recycle()
                            }
                            val targetQuad = analysis.detectedQuad ?: CropEngine.defaultInsetQuad
                            pages[safeIndex] = draft.copy(
                                config = draft.config.copy(cropQuad = targetQuad),
                                qualityReport = analysis.qualityReport
                            )
                        }
                    }
                },
                onRetakeCurrent = {
                    pages.removeAt(safeIndex)
                    openExportOnEntry = false
                    inEditorMode = false
                },
                onAddAnotherPage = {
                    captureMode = ScannerCaptureMode.BATCH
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
                            pages.clear()
                            openExportOnEntry = false
                            inEditorMode = false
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
                onCaptureModeChange = { nextMode ->
                    captureMode = nextMode
                    viewModel.postStatusMessage(
                        if (nextMode == ScannerCaptureMode.BATCH) {
                            "Batch scanning mode enabled — capture pages sequentially"
                        } else {
                            "Single page mode enabled"
                        }
                    )
                },
                onCapturedFile = { outFile, liveQuad, liveQuality ->
                    val initialFilter = if (prefs.autoEnhanceEnabled) ScanFilter.MAGIC_COLOR else ScanFilter.ORIGINAL
                    val draft = ScannedPageDraft(
                        rawFile = outFile,
                        config = ScanEditConfig(
                            filter = initialFilter,
                            cropQuad = liveQuad ?: CropEngine.defaultInsetQuad
                        ),
                        qualityReport = liveQuality,
                        isFromGallery = false
                    )
                    pages.add(draft)
                    selectedPageIndex = pages.lastIndex
                    if (captureMode == ScannerCaptureMode.SINGLE) {
                        viewModel.postStatusMessage("Captured page — ready to review")
                        openExportOnEntry = false
                        inEditorMode = true
                    } else {
                        viewModel.postStatusMessage("Batch: captured page ${pages.size}")
                    }

                    // Refine corners & full-resolution quality check asynchronously via shared engine
                    scope.launch {
                        val dims = ImageProcessor.readImageDimensions(outFile)
                        val bmp = ImageProcessor.loadBitmapWithExif(outFile, 1000)
                        if (bmp != null) {
                            val refined = try {
                                CropEngine.analyzeDocumentBitmap(
                                    bitmap = bmp,
                                    originalWidthPx = dims.first,
                                    originalHeightPx = dims.second
                                )
                            } finally {
                                bmp.recycle()
                            }
                            val idx = pages.indexOfFirst { it.id == draft.id }
                            if (idx >= 0) {
                                val currentDraft = pages[idx]
                                pages[idx] = currentDraft.copy(
                                    config = currentDraft.config.copy(
                                        cropQuad = refined.detectedQuad ?: currentDraft.config.cropQuad
                                    ),
                                    qualityReport = refined.qualityReport
                                )
                            }
                        }
                    }
                },
                onRemovePage = { removeIdx ->
                    if (removeIdx in pages.indices) {
                        pages.removeAt(removeIdx)
                        selectedPageIndex = selectedPageIndex.coerceAtMost((pages.size - 1).coerceAtLeast(0))
                    }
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
                        Text("Processing photos", style = MaterialTheme.typography.titleMedium)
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
                            Text("Cancel")
                        }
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
                    text = if (permissionDeniedOnce) "Camera access needed" else "Ready to scan documents",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "M-Scan uses your camera for real-time OpenCV document detection and scanning. Everything stays privately on your device.",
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
                    Text("Allow camera access", style = MaterialTheme.typography.labelLarge)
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
                    Text("Photo to document")
                }
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = onBack,
                    modifier = Modifier.height(48.dp)
                ) { Text("Back") }
            }
        }
    }
}
