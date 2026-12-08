package com.example.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.PointF
import android.net.Uri
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.database.DocumentFileType
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.ui.MScanAppViewModel
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanSpringSwitch
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.hypot
import kotlin.math.min

@Composable
fun ScannerScreen(
    viewModel: MScanAppViewModel,
    onBack: () -> Unit,
    onDocumentSaved: (Long) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current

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
    var inReviewMode by remember { mutableStateOf(false) }
    var selectedPageIndex by remember { mutableIntStateOf(0) }

    // Camera controls state
    var flashEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var autoCaptureActive by remember(prefs.autoCaptureEnabled) { mutableStateOf(prefs.autoCaptureEnabled) }
    var detectedQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    var stableFrames by remember { mutableIntStateOf(0) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    // Save dialog state
    var showSaveDialog by remember { mutableStateOf(false) }
    val defaultDocTitle = remember {
        "MScan_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())}"
    }
    var docTitleInput by remember { mutableStateOf(defaultDocTitle) }
    var saveFormat by remember { mutableStateOf(DocumentFileType.PDF) }
    var runAutoOcr by remember { mutableStateOf(true) }

    val autoCaptureProgress by animateFloatAsState(
        targetValue = (stableFrames / 5f).coerceIn(0f, 1f),
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "auto_capture_ring"
    )

    // Zero-permission Android Photo Picker
    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch {
                uris.forEachIndexed { idx, uri ->
                    runCatching {
                        val dest = viewModel.storageManager.createTargetFile(
                            "scan_import_$idx",
                            "jpg",
                            viewModel.storageManager.scansDir
                        )
                        ImageProcessor.copyUriToFile(context, uri, dest)
                        val initialFilter = if (prefs.autoEnhanceEnabled) ScanFilter.ENHANCED else ScanFilter.ORIGINAL
                        pages.add(
                            ScannedPageDraft(
                                rawFile = dest,
                                config = ScanEditConfig(filter = initialFilter)
                            )
                        )
                    }
                }
                if (pages.isNotEmpty()) {
                    selectedPageIndex = pages.lastIndex
                    inReviewMode = true
                }
            }
        }
    }

    fun triggerCapture() {
        val capture = imageCaptureRef ?: return
        if (isCapturing) return
        isCapturing = true
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)

        val outFile = viewModel.storageManager.createTargetFile("scan_cam", "jpg", viewModel.storageManager.scansDir)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        capture.flashMode = if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    stableFrames = 0
                    val quad = detectedQuad ?: NormalizedQuad(
                        PointF(0.06f, 0.06f), PointF(0.94f, 0.06f),
                        PointF(0.94f, 0.94f), PointF(0.06f, 0.94f)
                    )
                    val initialFilter = if (prefs.autoEnhanceEnabled) ScanFilter.ENHANCED else ScanFilter.ORIGINAL
                    pages.add(
                        ScannedPageDraft(
                            rawFile = outFile,
                            config = ScanEditConfig(filter = initialFilter, cropQuad = quad)
                        )
                    )
                    selectedPageIndex = pages.lastIndex
                    viewModel.postStatusMessage("Captured page ${pages.size}")
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    viewModel.postStatusMessage("Capture failed: ${exception.localizedMessage ?: "Camera error"}")
                }
            }
        )
    }

    BackHandler {
        if (inReviewMode) {
            inReviewMode = false
        } else {
            onBack()
        }
    }

    if (inReviewMode && pages.isNotEmpty()) {
        val safeIndex = selectedPageIndex.coerceIn(0, pages.lastIndex)
        val currentDraft = pages[safeIndex]
        ScanReviewStudio(
            pages = pages,
            selectedIndex = safeIndex,
            isBusy = isBusy,
            onSelectPage = { selectedPageIndex = it },
            onUpdateConfig = { newConfig ->
                pages[safeIndex] = currentDraft.copy(config = newConfig)
            },
            onAutoDetectCrop = {
                scope.launch {
                    val bmp = ImageProcessor.loadBitmapWithExif(currentDraft.rawFile, 900)
                    if (bmp != null) {
                        val detected = ImageProcessor.detectDocumentBounds(bmp)
                        bmp.recycle()
                        val targetQuad = detected ?: NormalizedQuad(
                            PointF(0.05f, 0.05f), PointF(0.95f, 0.05f),
                            PointF(0.95f, 0.95f), PointF(0.05f, 0.95f)
                        )
                        pages[safeIndex] = currentDraft.copy(
                            config = currentDraft.config.copy(cropQuad = targetQuad)
                        )
                    }
                }
            },
            onRetakeCurrent = {
                pages.removeAt(safeIndex)
                inReviewMode = false
            },
            onAddAnotherPage = { inReviewMode = false },
            onImportMore = {
                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDeletePage = {
                pages.removeAt(safeIndex)
                if (pages.isEmpty()) {
                    inReviewMode = false
                } else {
                    selectedPageIndex = safeIndex.coerceAtMost(pages.lastIndex)
                }
            },
            onSaveClick = { showSaveDialog = true },
            onBack = { inReviewMode = false }
        )
    } else {
        // Full-screen CameraX Scanner
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (!hasCameraPermission) {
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
                        shadowElevation = 12.dp,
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
                                text = "M-Scan uses your camera for live edge detection and scanning. Everything stays privately on your device.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(20.dp))
                            Button(
                                onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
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
                                onClick = {
                                    galleryPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("scanner_gallery_fallback_button")
                            ) {
                                Icon(MScanIcons.Image, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Import from photos")
                            }
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = onBack,
                                modifier = Modifier.height(48.dp)
                            ) { Text("Back") }
                        }
                    }
                }
            } else {
                val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
                DisposableEffect(Unit) {
                    onDispose { analysisExecutor.shutdown() }
                }

                AndroidView(
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            scaleType = PreviewView.ScaleType.FILL_CENTER
                            previewViewRef = this
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures { tapOffset ->
                                val pv = previewViewRef ?: return@detectTapGestures
                                val cam = cameraRef ?: return@detectTapGestures
                                val point = pv.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                                cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                            }
                        }
                )

                LaunchedEffect(useFrontCamera, hasCameraPermission) {
                    val pv = previewViewRef ?: return@LaunchedEffect
                    val providerFuture = ProcessCameraProvider.getInstance(context)
                    providerFuture.addListener({
                        runCatching {
                            val cameraProvider = providerFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = pv.surfaceProvider
                            }
                            val imageCapture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            imageCaptureRef = imageCapture

                            var lastQuad: NormalizedQuad? = null
                            var lastAnalyzeMs = 0L
                            val analysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()
                            analysis.setAnalyzer(analysisExecutor) { proxy ->
                                val now = System.currentTimeMillis()
                                if (now - lastAnalyzeMs >= 260L) {
                                    lastAnalyzeMs = now
                                    val yPlane = proxy.planes.firstOrNull()
                                    if (yPlane != null) {
                                        val buf = yPlane.buffer
                                        val bytes = ByteArray(buf.remaining())
                                        buf.get(bytes)
                                        val quad = ImageProcessor.detectDocumentBoundsFromYPlane(
                                            bytes, proxy.width, proxy.height, yPlane.rowStride
                                        )
                                        val prev = lastQuad
                                        lastQuad = quad
                                        val isStable = quad != null && prev != null && quad.maxCornerDelta(prev) < 0.045f
                                        ContextCompat.getMainExecutor(context).execute {
                                            detectedQuad = quad
                                            if (isStable && autoCaptureActive && !isCapturing) {
                                                stableFrames += 1
                                                if (stableFrames >= 5) {
                                                    stableFrames = 0
                                                    triggerCapture()
                                                }
                                            } else {
                                                stableFrames = 0
                                            }
                                        }
                                    }
                                }
                                proxy.close()
                            }

                            val selector = if (useFrontCamera && cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) {
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            } else {
                                CameraSelector.DEFAULT_BACK_CAMERA
                            }
                            cameraProvider.unbindAll()
                            cameraRef = cameraProvider.bindToLifecycle(
                                lifecycleOwner, selector, preview, imageCapture, analysis
                            )
                            cameraError = null
                        }.onFailure { err ->
                            cameraError = err.localizedMessage ?: "Camera unavailable on this device"
                        }
                    }, ContextCompat.getMainExecutor(context))
                }

                // Live edge detection outline overlay
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val quad = detectedQuad
                    if (quad != null) {
                        val path = Path().apply {
                            moveTo(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                            lineTo(quad.topRight.x * size.width, quad.topRight.y * size.height)
                            lineTo(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                            lineTo(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)
                            close()
                        }
                        drawPath(path, color = ext.selectedTint.copy(alpha = 0.22f))
                        drawPath(path, color = ext.selectedTint, style = Stroke(width = 5.5f, cap = StrokeCap.Round))
                    } else {
                        val padX = size.width * 0.1f
                        val padY = size.height * 0.18f
                        val corner = 40f
                        val guideColor = Color.White.copy(alpha = 0.72f)
                        drawLine(guideColor, Offset(padX, padY), Offset(padX + corner, padY), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(padX, padY), Offset(padX, padY + corner), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX - corner, padY), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX, padY + corner), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX + corner, size.height - padY), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX, size.height - padY - corner), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX - corner, size.height - padY), 4.5f, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX, size.height - padY - corner), 4.5f, StrokeCap.Round)
                    }
                }

                // Top floating glass controls: back, auto-capture status + page counter, flash, flip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    CameraGlassIconButton(
                        icon = MScanIcons.ArrowBack,
                        description = "Back",
                        onClick = onBack
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(MScanRadii.PillShape)
                                .background(
                                    if (autoCaptureActive) ext.selectedTint
                                    else Color(0x99111314)
                                )
                                .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                                .clickable { autoCaptureActive = !autoCaptureActive }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (autoCaptureActive) {
                                    if (detectedQuad != null) "Hold steady" else "Auto capture"
                                } else {
                                    "Manual"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (autoCaptureActive) ext.onSelectedTint else Color.White
                            )
                        }

                        if (pages.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .height(40.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(Color(0x99111314))
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${pages.size} ${if (pages.size == 1) "page" else "pages"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CameraGlassIconButton(
                            icon = if (flashEnabled) MScanIcons.FlashOn else MScanIcons.FlashOff,
                            description = "Toggle flash",
                            tint = if (flashEnabled) ext.selectedTint else Color.White,
                            onClick = {
                                flashEnabled = !flashEnabled
                                cameraRef?.cameraControl?.enableTorch(flashEnabled)
                            }
                        )
                        CameraGlassIconButton(
                            icon = MScanIcons.CameraFlip,
                            description = "Flip camera",
                            onClick = { useFrontCamera = !useFrontCamera }
                        )
                    }
                }

                cameraError?.let { err ->
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        GlassErrorCard(
                            title = "Camera unavailable",
                            message = err,
                            fixLabel = "Import from photos",
                            onFix = {
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }

                // Bottom dock: live filmstrip of captured pages + shutter with auto-capture progress ring
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xC2111314))
                        .navigationBarsPadding()
                        .padding(top = 12.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (pages.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            itemsIndexed(pages, key = { _, d -> d.id }) { idx, draft ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 52.dp, height = 66.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .border(
                                            width = if (idx == pages.lastIndex) 2.dp else 1.dp,
                                            color = if (idx == pages.lastIndex) ext.selectedTint else Color.White.copy(alpha = 0.35f),
                                            shape = MScanRadii.SmallShape
                                        )
                                        .clickable {
                                            selectedPageIndex = idx
                                            inReviewMode = true
                                        }
                                ) {
                                    AsyncImage(
                                        model = draft.rawFile,
                                        contentDescription = "Captured page ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .padding(3.dp)
                                            .clip(MScanRadii.PillShape)
                                            .background(Color.Black.copy(alpha = 0.7f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Import photo button
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(MScanRadii.PillShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), MScanRadii.PillShape)
                                .pressScale {
                                    galleryPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .testTag("scanner_import_gallery_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.Image,
                                contentDescription = "Import photos",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        // Shutter button wrapped with animated auto-capture progress ring
                        Box(
                            modifier = Modifier.size(86.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokePx = 4.dp.toPx()
                                drawArc(
                                    color = Color.White.copy(alpha = 0.28f),
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                    topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                    size = Size(size.width - strokePx, size.height - strokePx)
                                )
                                if (autoCaptureProgress > 0.01f) {
                                    drawArc(
                                        color = ext.selectedTint,
                                        startAngle = -90f,
                                        sweepAngle = 360f * autoCaptureProgress,
                                        useCenter = false,
                                        style = Stroke(width = strokePx + 1.dp.toPx(), cap = StrokeCap.Round),
                                        topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                        size = Size(size.width - strokePx, size.height - strokePx)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(66.dp)
                                    .clip(CircleShape)
                                    .background(ext.actionAccent)
                                    .pressScale(enabled = !isCapturing) { triggerCapture() }
                                    .testTag("scanner_shutter_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isCapturing) {
                                    CircularProgressIndicator(
                                        color = ext.onActionAccent,
                                        modifier = Modifier.size(22.dp),
                                        strokeWidth = 2.2.dp
                                    )
                                }
                            }
                        }

                        // Review & crop pill
                        if (pages.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(ext.selectedTint)
                                    .pressScale {
                                        selectedPageIndex = pages.lastIndex
                                        inReviewMode = true
                                    }
                                    .padding(horizontal = 16.dp)
                                    .testTag("scanner_review_pages_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Crop (${pages.size})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.onSelectedTint
                                )
                                Icon(
                                    imageVector = MScanIcons.Check,
                                    contentDescription = "Review captured pages",
                                    tint = ext.onSelectedTint,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            Spacer(Modifier.width(52.dp))
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            shape = MScanRadii.CardShape,
            title = { Text("Save scan", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = docTitleInput,
                        onValueChange = { docTitleInput = it },
                        label = { Text("Document name") },
                        singleLine = true,
                        shape = MScanRadii.SmallShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Format", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(DocumentFileType.PDF, DocumentFileType.JPG, DocumentFileType.PNG).forEach { fmt ->
                            val selected = saveFormat == fmt
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                    .clickable { saveFormat = fmt }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = fmt.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Extract OCR text", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Index text automatically for search",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        MScanSpringSwitch(
                            checked = runAutoOcr,
                            onCheckedChange = { runAutoOcr = it },
                            labelDescription = "Extract OCR text automatically"
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSaveDialog = false
                        viewModel.saveScannedPages(
                            pages = pages.toList(),
                            documentTitle = docTitleInput.ifBlank { defaultDocTitle },
                            format = saveFormat,
                            runAutoOcr = runAutoOcr,
                            onSaved = { docId ->
                                pages.clear()
                                inReviewMode = false
                                onDocumentSaved(docId)
                            }
                        )
                    },
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Save ${pages.size} ${if (pages.size == 1) "page" else "pages"}")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSaveDialog = false },
                    modifier = Modifier.height(48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CameraGlassIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(MScanRadii.PillShape)
            .background(Color(0x99111314))
            .border(1.dp, Color.White.copy(alpha = 0.24f), MScanRadii.PillShape)
            .pressScale(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Post-capture crop & filter studio featuring interactive draggable 4-corner handles
 * and Original, Enhanced, and Black and white filters.
 */
@Composable
private fun ScanReviewStudio(
    pages: List<ScannedPageDraft>,
    selectedIndex: Int,
    isBusy: Boolean,
    onSelectPage: (Int) -> Unit,
    onUpdateConfig: (ScanEditConfig) -> Unit,
    onAutoDetectCrop: () -> Unit,
    onRetakeCurrent: () -> Unit,
    onAddAnotherPage: () -> Unit,
    onImportMore: () -> Unit,
    onDeletePage: () -> Unit,
    onSaveClick: () -> Unit,
    onBack: () -> Unit
) {
    val current = pages[selectedIndex]
    val ext = LocalMScanColors.current

    var showCornerHandles by remember { mutableStateOf(true) }
    var rawBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }

    LaunchedEffect(current.id) {
        rawBitmap = ImageProcessor.loadBitmapWithExif(current.rawFile, 1100)
    }

    LaunchedEffect(current.id, current.config, showCornerHandles) {
        if (!showCornerHandles) {
            isRenderingPreview = true
            val raw = ImageProcessor.loadBitmapWithExif(current.rawFile, 1100)
            if (raw != null) {
                val processed = ImageProcessor.processBitmap(raw, current.config)
                raw.recycle()
                previewBitmap = processed
            }
            isRenderingPreview = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top studio bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(MScanIcons.ArrowBack, "Back to camera", modifier = Modifier.size(21.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Crop and filter", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Page ${selectedIndex + 1} of ${pages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onSaveClick,
                enabled = !isBusy,
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ext.actionAccent,
                    contentColor = ext.onActionAccent
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("scan_review_save_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = ext.onActionAccent
                    )
                } else {
                    Text("Save", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Crop corners / Preview toggle pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioModePill(
                label = "Crop corners",
                selected = showCornerHandles,
                onClick = { showCornerHandles = true },
                modifier = Modifier.weight(1f)
            )
            StudioModePill(
                label = "Filtered preview",
                selected = !showCornerHandles,
                onClick = { showCornerHandles = false },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(8.dp))

        // Main canvas: draggable 4-corner handles over raw image OR perspective-warped filtered preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .clip(MScanRadii.CardShape)
                .background(Color(0xFF15181A)),
            contentAlignment = Alignment.Center
        ) {
            if (showCornerHandles) {
                val bmp = rawBitmap
                if (bmp != null) {
                    DraggableQuadCropper(
                        bitmap = bmp,
                        quad = current.config.cropQuad,
                        onQuadChanged = { updated ->
                            onUpdateConfig(current.config.copy(cropQuad = updated))
                        }
                    )
                } else {
                    CircularProgressIndicator(color = ext.actionAccent)
                }
            } else {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Filtered scan preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (isRenderingPreview) {
                    CircularProgressIndicator(color = ext.actionAccent)
                }
            }
        }

        // Filmstrip of pages
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { idx, draft ->
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 68.dp)
                        .clip(MScanRadii.SmallShape)
                        .border(
                            width = if (idx == selectedIndex) 2.dp else 1.dp,
                            color = if (idx == selectedIndex) ext.actionAccent else ext.glassBorder,
                            shape = MScanRadii.SmallShape
                        )
                        .clickable { onSelectPage(idx) }
                ) {
                    AsyncImage(
                        model = draft.rawFile,
                        contentDescription = "Page ${idx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 68.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(ext.selectedTint)
                        .pressScale(onClick = onAddAnotherPage),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(MScanIcons.Plus, "Scan another page", tint = ext.onSelectedTint, modifier = Modifier.size(20.dp))
                }
            }
            item {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 68.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(ext.glassSurface)
                        .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                        .pressScale(onClick = onImportMore),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(MScanIcons.Image, "Import image", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
                }
            }
        }

        // Glass bottom filter & action sheet: Original, Enhanced, Black and white + tools
        GlassSurface(
            shape = MScanRadii.CardShape,
            strong = true,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        ScanFilter.ORIGINAL to "Original",
                        ScanFilter.ENHANCED to "Enhanced",
                        ScanFilter.BLACK_AND_WHITE to "Black and white"
                    ).forEach { (filter, label) ->
                        val active = current.config.filter == filter
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(MScanRadii.SmallShape)
                                .background(if (active) ext.selectedTint else ext.glassSurface)
                                .border(1.dp, if (active) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                .pressScale {
                                    onUpdateConfig(current.config.copy(filter = filter))
                                    showCornerHandles = false
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StudioToolButton(MScanIcons.Crop, "Auto edges", onClick = onAutoDetectCrop)
                    StudioToolButton(MScanIcons.RotateRight, "Rotate") {
                        onUpdateConfig(current.config.copy(rotationDegrees = (current.config.rotationDegrees + 90) % 360))
                    }
                    StudioToolButton(MScanIcons.Restore, "Retake", onClick = onRetakeCurrent)
                    StudioToolButton(
                        icon = MScanIcons.Trash,
                        label = "Delete",
                        tint = MaterialTheme.colorScheme.error,
                        onClick = onDeletePage
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(MScanRadii.SmallShape)
            .background(if (selected) ext.selectedTint else ext.glassSurface)
            .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
            .pressScale(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun StudioToolButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(MScanRadii.SmallShape)
            .pressScale(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

/**
 * Interactive 4-corner draggable crop quad overlaid accurately on the aspect-fitted photo.
 */
@Composable
private fun DraggableQuadCropper(
    bitmap: Bitmap,
    quad: NormalizedQuad,
    onQuadChanged: (NormalizedQuad) -> Unit
) {
    val ext = LocalMScanColors.current
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeCorner by remember { mutableIntStateOf(-1) }

    val imageRect = remember(boxSize, bitmap.width, bitmap.height) {
        if (boxSize.width <= 0 || boxSize.height <= 0) {
            floatArrayOf(0f, 0f, 1f, 1f)
        } else {
            val scale = min(
                boxSize.width.toFloat() / bitmap.width.coerceAtLeast(1),
                boxSize.height.toFloat() / bitmap.height.coerceAtLeast(1)
            )
            val drawnW = bitmap.width * scale
            val drawnH = bitmap.height * scale
            val left = (boxSize.width - drawnW) / 2f
            val top = (boxSize.height - drawnH) / 2f
            floatArrayOf(left, top, drawnW.coerceAtLeast(1f), drawnH.coerceAtLeast(1f))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it }
            .pointerInput(quad, imageRect) {
                detectDragGestures(
                    onDragStart = { start ->
                        val left = imageRect[0]
                        val top = imageRect[1]
                        val w = imageRect[2]
                        val h = imageRect[3]
                        val corners = listOf(
                            Offset(left + quad.topLeft.x * w, top + quad.topLeft.y * h),
                            Offset(left + quad.topRight.x * w, top + quad.topRight.y * h),
                            Offset(left + quad.bottomRight.x * w, top + quad.bottomRight.y * h),
                            Offset(left + quad.bottomLeft.x * w, top + quad.bottomLeft.y * h)
                        )
                        var nearest = -1
                        var bestDist = 110f
                        corners.forEachIndexed { idx, pt ->
                            val d = hypot((pt.x - start.x).toDouble(), (pt.y - start.y).toDouble()).toFloat()
                            if (d < bestDist) {
                                bestDist = d
                                nearest = idx
                            }
                        }
                        activeCorner = nearest
                    },
                    onDragEnd = { activeCorner = -1 },
                    onDragCancel = { activeCorner = -1 },
                    onDrag = { change, _ ->
                        if (activeCorner < 0) return@detectDragGestures
                        change.consume()
                        val left = imageRect[0]
                        val top = imageRect[1]
                        val w = imageRect[2]
                        val h = imageRect[3]
                        val nx = ((change.position.x - left) / w).coerceIn(0.02f, 0.98f)
                        val ny = ((change.position.y - top) / h).coerceIn(0.02f, 0.98f)
                        val updated = when (activeCorner) {
                            0 -> quad.copy(topLeft = PointF(nx.coerceAtMost(quad.topRight.x - 0.1f), ny.coerceAtMost(quad.bottomLeft.y - 0.1f)))
                            1 -> quad.copy(topRight = PointF(nx.coerceAtLeast(quad.topLeft.x + 0.1f), ny.coerceAtMost(quad.bottomRight.y - 0.1f)))
                            2 -> quad.copy(bottomRight = PointF(nx.coerceAtLeast(quad.bottomLeft.x + 0.1f), ny.coerceAtLeast(quad.topRight.y + 0.1f)))
                            3 -> quad.copy(bottomLeft = PointF(nx.coerceAtMost(quad.bottomRight.x - 0.1f), ny.coerceAtLeast(quad.topLeft.y + 0.1f)))
                            else -> quad
                        }
                        onQuadChanged(updated)
                    }
                )
            }
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Crop document preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val left = imageRect[0]
            val top = imageRect[1]
            val w = imageRect[2]
            val h = imageRect[3]

            val p0 = Offset(left + quad.topLeft.x * w, top + quad.topLeft.y * h)
            val p1 = Offset(left + quad.topRight.x * w, top + quad.topRight.y * h)
            val p2 = Offset(left + quad.bottomRight.x * w, top + quad.bottomRight.y * h)
            val p3 = Offset(left + quad.bottomLeft.x * w, top + quad.bottomLeft.y * h)

            val quadPath = Path().apply {
                moveTo(p0.x, p0.y)
                lineTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                close()
            }
            drawPath(quadPath, color = ext.selectedTint.copy(alpha = 0.18f))
            drawPath(quadPath, color = ext.selectedTint, style = Stroke(width = 4.5f, cap = StrokeCap.Round))

            listOf(p0, p1, p2, p3).forEachIndexed { idx, pt ->
                val isActive = idx == activeCorner
                drawCircle(
                    color = if (isActive) ext.actionAccent else ext.selectedTint,
                    radius = if (isActive) 15.dp.toPx() else 12.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.dp.toPx(),
                    center = pt
                )
            }
        }
    }
}
