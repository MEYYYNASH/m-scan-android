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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.theme.LocalMScanColors
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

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
    var exposureFraction by remember { mutableFloatStateOf(0.5f) }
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

    // Gallery import using zero-permission Android Photo Picker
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
                        PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)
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
                        if (detected != null) {
                            pages[safeIndex] = currentDraft.copy(
                                config = currentDraft.config.copy(cropQuad = detected)
                            )
                            viewModel.postStatusMessage("Document edges auto-detected")
                        } else {
                            pages[safeIndex] = currentDraft.copy(
                                config = currentDraft.config.copy(
                                    cropQuad = NormalizedQuad(PointF(0.05f, 0.05f), PointF(0.95f, 0.05f), PointF(0.95f, 0.95f), PointF(0.05f, 0.95f))
                                )
                            )
                            viewModel.postStatusMessage("Applied clean margin crop")
                        }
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
            onMovePageLeft = {
                if (safeIndex > 0) {
                    val item = pages.removeAt(safeIndex)
                    pages.add(safeIndex - 1, item)
                    selectedPageIndex = safeIndex - 1
                }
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
        // Live CameraX Scanner View
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (!hasCameraPermission) {
                // Friendly camera permission gate + gallery fallback
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = CircleShape,
                        color = ext.limeSoftHeader,
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Crop,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = if (permissionDeniedOnce) "Camera Access Needed" else "Ready to Scan Paper Documents",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "M-Scan uses your camera solely for live document scanning and edge detection. All scans stay locally on your phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("scanner_grant_camera_button")
                    ) {
                        Text("Allow Camera Access")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("scanner_gallery_fallback_button")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Import Images from Gallery Instead")
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = onBack) { Text("Back") }
                }
            } else {
                val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
                DisposableEffect(Unit) {
                    onDispose { analysisExecutor.shutdown() }
                }

                // Live CameraX Preview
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
                                val action = FocusMeteringAction.Builder(point).build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                )

                // Bind CameraX whenever lens changes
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
                                            bytes,
                                            proxy.width,
                                            proxy.height,
                                            yPlane.rowStride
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
                                lifecycleOwner,
                                selector,
                                preview,
                                imageCapture,
                                analysis
                            )
                            cameraError = null
                        }.onFailure { err ->
                            cameraError = err.localizedMessage ?: "Camera unavailable on this device"
                        }
                    }, ContextCompat.getMainExecutor(context))
                }

                // Live Document Boundary Detection Overlay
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
                        drawPath(path, color = Color(0x28D8EE86))
                        drawPath(path, color = Color(0xFFD8EE86), style = Stroke(width = 6f))
                    } else {
                        // Subtle corner framing guide
                        val padX = size.width * 0.1f
                        val padY = size.height * 0.18f
                        val corner = 42f
                        val stroke = Stroke(width = 5f)
                        val guideColor = Color.White.copy(alpha = 0.7f)
                        drawLine(guideColor, Offset(padX, padY), Offset(padX + corner, padY), 5f)
                        drawLine(guideColor, Offset(padX, padY), Offset(padX, padY + corner), 5f)
                        drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX - corner, padY), 5f)
                        drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX, padY + corner), 5f)
                        drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX + corner, size.height - padY), 5f)
                        drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX, size.height - padY - corner), 5f)
                        drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX - corner, size.height - padY), 5f)
                        drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX, size.height - padY - corner), 5f)
                    }
                }

                // Top Camera Controls Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }

                    // Auto capture toggle pill
                    Surface(
                        shape = CircleShape,
                        color = if (autoCaptureActive) Color(0xFFD8EE86) else Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.clickable { autoCaptureActive = !autoCaptureActive }
                    ) {
                        Text(
                            text = if (autoCaptureActive) {
                                if (detectedQuad != null) "Auto • Hold steady…" else "Auto Capture ON"
                            } else "Manual Mode",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (autoCaptureActive) Color(0xFF141414) else Color.White,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = {
                                flashEnabled = !flashEnabled
                                cameraRef?.cameraControl?.enableTorch(flashEnabled)
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            Icon(
                                if (flashEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                                "Toggle Flash",
                                tint = if (flashEnabled) Color(0xFFD8EE86) else Color.White
                            )
                        }
                        IconButton(
                            onClick = { useFrontCamera = !useFrontCamera },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Filled.Cameraswitch, "Switch Camera", tint = Color.White)
                        }
                    }
                }

                cameraError?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.78f),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(err, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(10.dp))
                            Button(onClick = {
                                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }) {
                                Text("Import Photo from Gallery")
                            }
                        }
                    }
                }

                // Bottom Exposure + Shutter + Multi-page Dock
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.72f))
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    // Exposure slider where supported
                    val exposureRange = cameraRef?.cameraInfo?.exposureState?.exposureCompensationRange
                    if (exposureRange != null && exposureRange.upper > exposureRange.lower) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Exposure", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.width(10.dp))
                            Slider(
                                value = exposureFraction,
                                onValueChange = { f ->
                                    exposureFraction = f
                                    val idx = exposureRange.lower + ((exposureRange.upper - exposureRange.lower) * f).toInt()
                                    cameraRef?.cameraControl?.setExposureCompensationIndex(idx)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Gallery Import
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                                .padding(8.dp)
                                .testTag("scanner_import_gallery_button")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, "Gallery", tint = Color.White, modifier = Modifier.size(26.dp))
                            Spacer(Modifier.height(2.dp))
                            Text("Gallery", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }

                        // Manual Orange Shutter Button
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .border(4.dp, Color.White, CircleShape)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .clickable(enabled = !isCapturing) { triggerCapture() }
                                .testTag("scanner_shutter_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                            }
                        }

                        // Review captured pages badge
                        if (pages.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = ext.limeAccent,
                                modifier = Modifier
                                    .clickable {
                                        selectedPageIndex = pages.lastIndex
                                        inReviewMode = true
                                    }
                                    .testTag("scanner_review_pages_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${pages.size}p",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = ext.onLimeAccent
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(Icons.Filled.Check, "Review", tint = ext.onLimeAccent, modifier = Modifier.size(18.dp))
                                }
                            }
                        } else {
                            Spacer(Modifier.width(64.dp))
                        }
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("Save Scanned Document") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = docTitleInput,
                        onValueChange = { docTitleInput = it },
                        label = { Text("Document Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Export Format", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(DocumentFileType.PDF, DocumentFileType.JPG, DocumentFileType.PNG).forEach { fmt ->
                            FilterChip(
                                selected = saveFormat == fmt,
                                onClick = { saveFormat = fmt },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto OCR Indexing", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Extract searchable text automatically",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = runAutoOcr, onCheckedChange = { runAutoOcr = it })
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
                    }
                ) { Text("Save ${pages.size} Page(s)") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
            }
        )
    }
}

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
    onMovePageLeft: () -> Unit,
    onDeletePage: () -> Unit,
    onSaveClick: () -> Unit,
    onBack: () -> Unit
) {
    val current = pages[selectedIndex]
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRenderingPreview by remember { mutableStateOf(false) }

    LaunchedEffect(current.id, current.config) {
        isRenderingPreview = true
        val raw = ImageProcessor.loadBitmapWithExif(current.rawFile, 1100)
        if (raw != null) {
            val processed = ImageProcessor.processBitmap(raw, current.config)
            raw.recycle()
            previewBitmap = processed
        }
        isRenderingPreview = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to Camera")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Review Scan", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Page ${selectedIndex + 1} of ${pages.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Button(
                onClick = onSaveClick,
                enabled = !isBusy,
                shape = CircleShape,
                modifier = Modifier.testTag("scan_review_save_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                } else {
                    Text("Save")
                }
            }
        }

        // Main Processed Preview Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xFF1A1A1A)),
            contentAlignment = Alignment.Center
        ) {
            val bmp = previewBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Processed page preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (isRenderingPreview) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        // Page Strip for multi-page reordering & adding
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(pages, key = { _, p -> p.id }) { idx, draft ->
                Box(
                    modifier = Modifier
                        .size(width = 56.dp, height = 72.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(
                            width = if (idx == selectedIndex) 2.5.dp else 1.dp,
                            color = if (idx == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectPage(idx) }
                ) {
                    AsyncImage(
                        model = draft.rawFile,
                        contentDescription = "Page ${idx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(topStart = 6.dp),
                        modifier = Modifier.align(Alignment.BottomEnd)
                    ) {
                        Text(
                            "${idx + 1}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .size(width = 56.dp, height = 72.dp)
                        .clickable(onClick = onAddAnotherPage)
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Filled.Add, "Add Page", tint = MaterialTheme.colorScheme.primary)
                        Text("Scan", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(width = 56.dp, height = 72.dp)
                        .clickable(onClick = onImportMore)
                ) {
                    Column(
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, "Import", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Add", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        // Editing Controls Sheet (Filters, Rotate, Auto-Crop, Shadow Removal, Brightness/Contrast, Reorder/Delete)
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Filter chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ScanFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = current.config.filter == filter,
                            onClick = { onUpdateConfig(current.config.copy(filter = filter)) },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                // Tool action buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SmallEditAction(Icons.Filled.Crop, "Auto Crop", onClick = onAutoDetectCrop)
                    SmallEditAction(Icons.AutoMirrored.Filled.RotateRight, "Rotate") {
                        onUpdateConfig(current.config.copy(rotationDegrees = (current.config.rotationDegrees + 90) % 360))
                    }
                    SmallEditAction(
                        Icons.Filled.AutoFixHigh,
                        if (current.config.removeShadows) "Shadow ON" else "Shadow",
                        highlighted = current.config.removeShadows
                    ) {
                        onUpdateConfig(current.config.copy(removeShadows = !current.config.removeShadows))
                    }
                    if (pages.size > 1 && selectedIndex > 0) {
                        SmallEditAction(Icons.Filled.SwapHoriz, "Move Left", onClick = onMovePageLeft)
                    }
                    SmallEditAction(Icons.Filled.Refresh, "Retake", onClick = onRetakeCurrent)
                    SmallEditAction(Icons.Filled.Delete, "Delete", onClick = onDeletePage)
                }

                // Brightness & Contrast Sliders
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bright", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(52.dp))
                    Slider(
                        value = current.config.brightness,
                        onValueChange = { onUpdateConfig(current.config.copy(brightness = it)) },
                        valueRange = -50f..50f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Contrast", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(58.dp))
                    Slider(
                        value = current.config.contrast,
                        onValueChange = { onUpdateConfig(current.config.copy(contrast = it)) },
                        valueRange = 0.7f..1.6f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SmallEditAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
