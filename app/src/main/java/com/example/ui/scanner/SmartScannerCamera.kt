package com.example.ui.scanner

import android.graphics.PointF
import android.view.HapticFeedbackConstants
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.processor.ScanQualityReport
import com.example.core.scanner.smart.AutoCaptureController
import com.example.core.scanner.smart.AutoCaptureDecision
import com.example.core.scanner.smart.DocumentDetector
import com.example.core.scanner.smart.StabilityDetector
import com.example.core.storage.DocumentStorageManager
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanAccentOrange
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

enum class ScannerFlashMode(val label: String, val labelKm: String) {
    OFF("Off", "បិទ"),
    AUTO("Auto", "ស្វ័យប្រវត្តិ"),
    ON("On", "បើក"),
    TORCH("Torch", "ពិល");

    fun next(): ScannerFlashMode = when (this) {
        OFF -> AUTO
        AUTO -> ON
        ON -> TORCH
        TORCH -> OFF
    }
}

enum class ScannerCaptureMode(val label: String, val labelKm: String) {
    SINGLE("Single", "១ ទំព័រ"),
    BATCH("Batch", "ច្រើនទំព័រ"),
    ID_CARD("ID Card", "កាត ID")
}

/**
 * Module 1-3 SmartScanner Live Camera View with Continuous Multi-Page Batch Scanning,
 * Guided ID Card Dual-Side A4 Mode, & Live Thumbnail Previews:
 * - Hardware-accelerated CameraX PreviewView + 60fps interpolated OpenCV quad overlay
 * - Alignment grid overlay toggle, tap-to-focus ring, exposure slider, pinch & preset zoom, flash & torch
 * - Guided ID Card A4 Mode: ISO ID-1 viewfinder frame, Step 1/2 Front -> Step 2/2 Back flow with Front preview
 * - Continuous Multi-Page Batch Mode: auto-scrolling live thumbnail filmstrip with page badges, quality dots,
 *   batch filter preset selector (Magic Color / Original / B&W), and in-camera thumbnail preview lightbox.
 */
@Composable
fun SmartScannerCamera(
    pages: List<ScannedPageDraft>,
    storageManager: DocumentStorageManager,
    initialAutoCapture: Boolean,
    captureMode: ScannerCaptureMode,
    idCardFrontDraft: ScannedPageDraft? = null,
    onRetakeIdFront: () -> Unit = {},
    batchFilter: ScanFilter = ScanFilter.MAGIC_COLOR,
    onBatchFilterChange: (ScanFilter) -> Unit = {},
    onCaptureModeChange: (ScannerCaptureMode) -> Unit,
    onCapturedFile: (file: File, detectedQuad: NormalizedQuad?, qualityReport: ScanQualityReport) -> Unit,
    onMovePage: (fromIdx: Int, toIdx: Int) -> Unit = { _, _ -> },
    onRetakePage: (Int) -> Unit = {},
    onRemovePage: (Int) -> Unit,
    onClearAllPages: () -> Unit = {},
    onOpenGalleryImport: () -> Unit,
    onOpenReview: (Int) -> Unit,
    onBatchProcessNow: () -> Unit,
    onStatusMessage: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val isKhmer = LocalAppLanguage.current == AppLanguage.KHMER
    val scope = rememberCoroutineScope()

    var flashMode by remember { mutableStateOf(ScannerFlashMode.OFF) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var autoCaptureEnabled by remember(initialAutoCapture) { mutableStateOf(initialAutoCapture) }
    var isFrameLocked by remember { mutableStateOf(false) }
    var showAlignmentGrid by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var showExposureSlider by remember { mutableStateOf(false) }
    var previewModalIndex by remember { mutableStateOf<Int?>(null) }

    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4f) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(0..0) }
    var focusTapPoint by remember { mutableStateOf<Offset?>(null) }

    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

    // Crisp shutter flash animation when a page is captured
    val shutterFlashAlpha = remember { Animatable(0f) }
    val filmstripListState = rememberLazyListState()

    // Auto-scroll thumbnail strip to newest page whenever a new page is captured in batch mode
    LaunchedEffect(pages.size) {
        if (pages.isNotEmpty()) {
            runCatching {
                filmstripListState.animateScrollToItem(pages.lastIndex)
            }
        }
    }

    // Real-time OpenCV detection & stability state
    val stabilityDetector = remember { StabilityDetector() }
    val autoCaptureController = remember { AutoCaptureController() }
    var previewQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    var sensorQuad by remember { mutableStateOf<NormalizedQuad?>(null) }
    var frameState by remember { mutableStateOf(FrameDetectionState.HIDDEN) }
    var latestQuality by remember { mutableStateOf(ScanQualityReport()) }
    var captureDecision by remember { mutableStateOf(AutoCaptureDecision()) }

    val animatedRingProgress by animateFloatAsState(
        targetValue = captureDecision.progress,
        animationSpec = tween(if (reducedMotion) 0 else 140),
        label = "auto_capture_ring"
    )

    // Auto-clear tap-to-focus ring after 1.1s
    LaunchedEffect(focusTapPoint) {
        if (focusTapPoint != null) {
            delay(1100L)
            focusTapPoint = null
        }
    }

    fun applyFlashMode(mode: ScannerFlashMode) {
        val cam = cameraRef
        val cap = imageCaptureRef
        cam?.cameraControl?.enableTorch(mode == ScannerFlashMode.TORCH)
        cap?.flashMode = when (mode) {
            ScannerFlashMode.OFF -> ImageCapture.FLASH_MODE_OFF
            ScannerFlashMode.AUTO -> ImageCapture.FLASH_MODE_AUTO
            ScannerFlashMode.ON, ScannerFlashMode.TORCH -> ImageCapture.FLASH_MODE_ON
        }
    }

    fun triggerCapture(manual: Boolean) {
        val capture = imageCaptureRef ?: return
        if (isCapturing) return
        isCapturing = true
        autoCaptureController.notifyCaptureTriggered()
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)

        if (!reducedMotion) {
            scope.launch {
                shutterFlashAlpha.snapTo(0.45f)
                shutterFlashAlpha.animateTo(0f, tween(170))
            }
        }

        val outFile = storageManager.createTargetFile("scan_cam", "jpg", storageManager.scansDir)
        val outputOptions = ImageCapture.OutputFileOptions.Builder(outFile).build()
        applyFlashMode(flashMode)

        val capturedQuadSnapshot = sensorQuad
        val qualitySnapshot = latestQuality

        capture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    isCapturing = false
                    if (isFrameLocked) {
                        stabilityDetector.setFrameLocked(false)
                        isFrameLocked = false
                    }
                    onCapturedFile(outFile, capturedQuadSnapshot, qualitySnapshot)
                }

                override fun onError(exception: ImageCaptureException) {
                    isCapturing = false
                    onStatusMessage(
                        if (manual) "Capture failed: ${exception.localizedMessage ?: "Camera error"}"
                        else "Auto-capture interrupted. Tap shutter to retry."
                    )
                }
            }
        )
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose {
            analysisExecutor.shutdown()
            cameraRef?.cameraControl?.enableTorch(false)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // CameraX Preview with tap-to-focus & pinch-to-zoom
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    previewViewRef = this
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { previewSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { tapOffset ->
                        val pv = previewViewRef ?: return@detectTapGestures
                        val cam = cameraRef ?: return@detectTapGestures
                        focusTapPoint = tapOffset
                        val point = pv.meteringPointFactory.createPoint(tapOffset.x, tapOffset.y)
                        val action = FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                            .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
                            .build()
                        cam.cameraControl.startFocusAndMetering(action)
                    }
                }
                .pointerInput(maxZoomRatio) {
                    detectTransformGestures { _, _, gestureZoom, _ ->
                        val cam = cameraRef ?: return@detectTransformGestures
                        if (gestureZoom != 1f) {
                            val nextZoom = (zoomRatio * gestureZoom).coerceIn(1f, maxZoomRatio)
                            zoomRatio = nextZoom
                            cam.cameraControl.setZoomRatio(nextZoom)
                        }
                    }
                }
        )

        // Bind CameraX Preview + ImageCapture + OpenCV Real-Time ImageAnalysis
        LaunchedEffect(useFrontCamera) {
            val pv = previewViewRef ?: return@LaunchedEffect
            stabilityDetector.reset()
            autoCaptureController.reset()
            isFrameLocked = false

            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener({
                runCatching {
                    val cameraProvider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = pv.surfaceProvider
                    }
                    // Minimize latency so continuous multi-page batch scanning snaps rapidly
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .build()
                    imageCaptureRef = imageCapture

                    var lastAnalyzeMs = 0L
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(analysisExecutor) { proxy ->
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzeMs >= 100L) {
                            lastAnalyzeMs = now
                            val detection = DocumentDetector.analyzeCameraFrame(proxy)
                            val stability = stabilityDetector.update(
                                rawQuad = detection.uprightQuad,
                                confidence = detection.confidence
                            )
                            val mapped = stability.trackedQuad?.let { upright ->
                                DocumentDetector.mapUprightQuadToPreview(
                                    quad = upright,
                                    uprightWidth = detection.uprightWidth,
                                    uprightHeight = detection.uprightHeight,
                                    previewWidth = previewSize.width,
                                    previewHeight = previewSize.height,
                                    mirrorHorizontally = useFrontCamera
                                )
                            }
                            val decision = autoCaptureController.evaluate(
                                autoCaptureEnabled = autoCaptureEnabled &&
                                    captureMode != ScannerCaptureMode.ID_CARD &&
                                    previewModalIndex == null,
                                isCapturing = isCapturing,
                                stability = stability,
                                quality = detection.qualityReport,
                                nowMs = now
                            )
                            ContextCompat.getMainExecutor(context).execute {
                                sensorQuad = stability.trackedQuad
                                previewQuad = mapped
                                frameState = stability.state
                                latestQuality = detection.qualityReport
                                captureDecision = decision
                                if (decision.shouldCaptureNow &&
                                    captureMode != ScannerCaptureMode.ID_CARD &&
                                    !isCapturing &&
                                    previewModalIndex == null
                                ) {
                                    triggerCapture(manual = false)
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
                    val bound = cameraProvider.bindToLifecycle(
                        lifecycleOwner, selector, preview, imageCapture, analysis
                    )
                    cameraRef = bound
                    val zoomState = bound.cameraInfo.zoomState.value
                    maxZoomRatio = (zoomState?.maxZoomRatio ?: 4f).coerceIn(1.5f, 6f)
                    zoomRatio = 1f
                    val expState = bound.cameraInfo.exposureState
                    exposureRange = if (expState.isExposureCompensationSupported) {
                        expState.exposureCompensationRange.lower..expState.exposureCompensationRange.upper
                    } else {
                        0..0
                    }
                    exposureIndex = 0
                    applyFlashMode(flashMode)
                    cameraError = null
                }.onFailure { err ->
                    cameraError = err.localizedMessage ?: "Camera unavailable on this device"
                }
            }, ContextCompat.getMainExecutor(context))
        }

        // FrameOverlay: ISO ID-1 guided frame for ID Card A4 mode, or live OpenCV quadrilateral
        if (captureMode == ScannerCaptureMode.ID_CARD) {
            IdCardGuideOverlay(
                isCapturingBackSide = idCardFrontDraft != null,
                focusPoint = focusTapPoint,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            FrameOverlayCanvas(
                quad = previewQuad,
                state = frameState,
                isLocked = isFrameLocked,
                showGrid = showAlignmentGrid,
                focusPoint = focusTapPoint,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Subtle shutter flash overlay on page capture
        if (shutterFlashAlpha.value > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = shutterFlashAlpha.value))
            )
        }

        // Center capture countdown badge (3 -> 2 -> 1) when auto-capture is locking on
        AnimatedVisibility(
            visible = captureDecision.countdownNumber != null && frameState == FrameDetectionState.STABLE_GREEN,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.85f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC111314))
                    .border(2.5.dp, Color(0xFF34D399), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${captureDecision.countdownNumber ?: ""}",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }

        // Top controls bar: Back, Auto/Manual pill, Lock Frame pill, Grid toggle, Flash mode, Flip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                CameraOverlayButton(
                    icon = MScanIcons.ArrowBack,
                    description = "Back",
                    onClick = onBack
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Auto Capture toggle pill
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (autoCaptureEnabled) ext.selectedTint else Color(0xB3111314))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                            .clickable {
                                autoCaptureEnabled = !autoCaptureEnabled
                                autoCaptureController.reset()
                            }
                            .padding(horizontal = 12.dp)
                            .testTag("scanner_auto_capture_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (autoCaptureEnabled) {
                                tr("Auto", "ស្វ័យប្រវត្តិ")
                            } else {
                                tr("Manual", "ចុចថត")
                            },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = if (autoCaptureEnabled) ext.onSelectedTint else Color.White
                        )
                    }

                    // Frame Lock pill
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (isFrameLocked) Color(0xFF34D399) else Color(0xB3111314))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                            .clickable {
                                val locked = stabilityDetector.toggleFrameLock()
                                isFrameLocked = locked
                                if (!locked && previewQuad == null) {
                                    onStatusMessage(
                                        if (isKhmer) "សូមដាក់ឯកសារឱ្យកាមេរ៉ាចាប់គែមមុននឹងចាក់សោ"
                                        else "Detect a document before locking frame"
                                    )
                                }
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("scanner_frame_lock_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = MScanIcons.Lock,
                                contentDescription = "Lock detected frame",
                                tint = if (isFrameLocked) Color(0xFF111314) else Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = if (isFrameLocked) tr("Locked", "បានចាក់សោ") else tr("Lock", "ចាក់សោ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isFrameLocked) Color(0xFF111314) else Color.White
                            )
                        }
                    }

                    // Alignment Grid toggle pill
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (showAlignmentGrid) ext.selectedTint else Color(0xB3111314))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                            .clickable { showAlignmentGrid = !showAlignmentGrid }
                            .padding(horizontal = 10.dp)
                            .testTag("scanner_grid_toggle"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MScanIcons.Grid,
                            contentDescription = "Toggle alignment grid",
                            tint = if (showAlignmentGrid) ext.onSelectedTint else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Flash Off / Auto / On / Torch button
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(MScanRadii.PillShape)
                            .background(
                                if (flashMode != ScannerFlashMode.OFF) ext.selectedTint
                                else Color(0xB3111314)
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.24f), MScanRadii.PillShape)
                            .pressScale {
                                flashMode = flashMode.next()
                                applyFlashMode(flashMode)
                            }
                            .padding(horizontal = 10.dp)
                            .testTag("scanner_flash_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (flashMode == ScannerFlashMode.OFF) MScanIcons.FlashOff else MScanIcons.FlashOn,
                                contentDescription = "Flash mode: ${flashMode.label}",
                                tint = if (flashMode != ScannerFlashMode.OFF) ext.onSelectedTint else Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = if (isKhmer) flashMode.labelKm else flashMode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (flashMode != ScannerFlashMode.OFF) ext.onSelectedTint else Color.White
                            )
                        }
                    }

                    CameraOverlayButton(
                        icon = MScanIcons.CameraFlip,
                        description = "Flip camera",
                        onClick = { useFrontCamera = !useFrontCamera }
                    )
                }
            }

            // Live status & Quality Assistant guidance pill
            val statusColor = when {
                captureDecision.activeWarning != null && frameState != FrameDetectionState.HIDDEN -> Color(0xFFFACC15)
                frameState == FrameDetectionState.STABLE_GREEN -> Color(0xFF34D399)
                frameState == FrameDetectionState.UNSTABLE_YELLOW -> Color(0xFFFACC15)
                else -> Color.White
            }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(MScanRadii.PillShape)
                        .background(Color(0xBF111314))
                        .border(1.dp, statusColor.copy(alpha = 0.55f), MScanRadii.PillShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = captureDecision.statusHint,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                }
            }

            if (captureMode == ScannerCaptureMode.ID_CARD) {
                val isStepTwo = idCardFrontDraft != null
                val badgeBg = if (isStepTwo) Color(0xE610B981) else ext.actionAccent.copy(alpha = 0.94f)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(MScanRadii.PillShape)
                            .background(badgeBg)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .testTag("scanner_id_card_hud_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.IdCard,
                            contentDescription = "ID Card A4 mode",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (!isStepTwo) {
                                tr(
                                    "ID Card 1/2 • Align FRONT side & tap shutter",
                                    "អត្តសញ្ញាណប័ណ្ណ ១/២ • ដាក់ផ្នែកខាងមុខ រួចចុចថត"
                                )
                            } else {
                                tr(
                                    "ID Card 2/2 • Flip & capture BACK side",
                                    "អត្តសញ្ញាណប័ណ្ណ ២/២ • បង្វិលថតផ្នែកខាងក្រោយ"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White
                        )
                    }

                    if (idCardFrontDraft != null) {
                        Row(
                            modifier = Modifier
                                .clip(MScanRadii.PillShape)
                                .background(Color(0xCC111314))
                                .border(1.dp, Color(0xFF34D399).copy(alpha = 0.65f), MScanRadii.PillShape)
                                .padding(start = 6.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                                .testTag("scanner_id_front_preview_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AsyncImage(
                                model = idCardFrontDraft.rawFile,
                                contentDescription = "Captured front ID side",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(width = 40.dp, height = 26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Text(
                                text = tr("Front saved ✓", "បានថតផ្នែកមុខ ✓"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFF34D399)
                            )
                            Box(
                                modifier = Modifier
                                    .clip(MScanRadii.PillShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable { onRetakeIdFront() }
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                                    .testTag("scanner_id_retake_front"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("Retake", "ថតម្តងទៀត"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            } else if (captureMode == ScannerCaptureMode.BATCH) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(MScanRadii.PillShape)
                            .background(ext.selectedTint.copy(alpha = 0.94f))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag("scanner_batch_hud_badge"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.BatchScan,
                            contentDescription = "Batch scanning active",
                            tint = ext.onSelectedTint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (pages.isEmpty()) {
                                tr(
                                    "Batch mode • Capture pages in sequence",
                                    "ស្កេនច្រើនទំព័រ • ថតទំព័របន្តបន្ទាប់គ្នា"
                                )
                            } else {
                                tr(
                                    "Batch mode • ${pages.size} ${if (pages.size == 1) "page" else "pages"} queued",
                                    "ស្កេនច្រើនទំព័រ • បានថត ${pages.size} ទំព័រ"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ext.onSelectedTint
                        )
                    }
                }
            }

            // Optional exposure slider when toggled
            AnimatedVisibility(visible = showExposureSlider && exposureRange.first < exposureRange.last) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MScanRadii.PillShape)
                        .background(Color(0xC8111314))
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("EV", style = MaterialTheme.typography.labelMedium, color = Color.White)
                    Slider(
                        value = exposureIndex.toFloat(),
                        onValueChange = { value ->
                            val idx = value.roundToInt().coerceIn(exposureRange.first, exposureRange.last)
                            exposureIndex = idx
                            cameraRef?.cameraControl?.setExposureCompensationIndex(idx)
                        },
                        valueRange = exposureRange.first.toFloat()..exposureRange.last.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = ext.actionAccent,
                            activeTrackColor = ext.actionAccent
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (exposureIndex >= 0) "+$exposureIndex" else "$exposureIndex",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }

        cameraError?.let { err ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                GlassErrorCard(
                    title = tr("Camera unavailable", "មិនអាចបើកកាមេរ៉ាបានទេ"),
                    message = err,
                    fixLabel = tr("Photo to document", "ជ្រើសរើសរូបភាព"),
                    onFix = onOpenGalleryImport
                )
            }
        }

        // Bottom Frosted Dock: Continuous Batch Thumbnail Filmstrip, Single/Batch + Filter strip, Zoom/EV, Shutter & Combine PDF
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD8111314), Color(0xF20D0F10))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.Transparent)
                    ),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                )
                .navigationBarsPadding()
                .padding(top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Continuous Multi-Page Thumbnail Strip with instant tap-to-preview & page badges
            AnimatedVisibility(visible = pages.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = MScanRadii.PillShape,
                                color = ext.actionAccent
                            ) {
                                Text(
                                    text = tr(
                                        "${pages.size} ${if (pages.size == 1) "page" else "pages"}",
                                        "${pages.size} ទំព័រ"
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ext.onActionAccent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = tr(
                                    "Tap thumbnail to preview or reorder",
                                    "ចុចលើរូបតូចដើម្បីមើល ឬប្ដូរលំដាប់"
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.78f)
                            )
                        }
                        if (pages.size > 1) {
                            Text(
                                text = tr("Clear all", "លុបទាំងអស់"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = Color(0xFFF87171),
                                modifier = Modifier
                                    .clip(MScanRadii.PillShape)
                                    .clickable { onClearAllPages() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                    .testTag("scanner_clear_batch_button")
                            )
                        }
                    }

                    LazyRow(
                        state = filmstripListState,
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.testTag("scanner_batch_thumbnail_strip")
                    ) {
                        itemsIndexed(pages, key = { _, d -> d.id }) { idx, draft ->
                            val isLatest = idx == pages.lastIndex
                            val hasQualityWarning = draft.qualityReport.primaryWarning != null
                            Box(
                                modifier = Modifier
                                    .size(width = 62.dp, height = 78.dp)
                                    .shadow(
                                        elevation = if (isLatest) 8.dp else 3.dp,
                                        shape = MScanRadii.SmallShape
                                    )
                                    .clip(MScanRadii.SmallShape)
                                    .border(
                                        width = if (isLatest) 2.dp else 1.dp,
                                        color = if (isLatest) ext.selectedTint else Color.White.copy(alpha = 0.35f),
                                        shape = MScanRadii.SmallShape
                                    )
                                    .clickable { previewModalIndex = idx }
                                    .testTag("scanner_thumb_$idx")
                            ) {
                                AsyncImage(
                                    model = draft.rawFile,
                                    contentDescription = "Captured page ${idx + 1}",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Top-start quality indicator dot
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(4.dp)
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (hasQualityWarning) Color(0xFFFACC15) else Color(0xFF34D399)
                                        )
                                )

                                // Top-end quick remove button
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(2.dp)
                                        .size(21.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.76f))
                                        .clickable { onRemovePage(idx) }
                                        .testTag("scanner_remove_thumb_$idx"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = MScanIcons.Close,
                                        contentDescription = "Remove page ${idx + 1}",
                                        tint = Color.White,
                                        modifier = Modifier.size(11.dp)
                                    )
                                }

                                // Bottom page index badge
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                                            )
                                        )
                                        .padding(vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "#${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = if (isLatest) ext.selectedTint else Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Single / Batch / ID Card mode selector strip + Default Batch Filter pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(MScanRadii.PillShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), MScanRadii.PillShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    ScannerCaptureMode.entries.forEach { mode ->
                        val active = captureMode == mode
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(MScanRadii.PillShape)
                                .background(if (active) ext.selectedTint else Color.Transparent)
                                .clickable { onCaptureModeChange(mode) }
                                .padding(horizontal = 10.dp)
                                .testTag("scanner_mode_${mode.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                when (mode) {
                                    ScannerCaptureMode.BATCH -> Icon(
                                        imageVector = MScanIcons.BatchScan,
                                        contentDescription = null,
                                        tint = if (active) ext.onSelectedTint else Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    ScannerCaptureMode.ID_CARD -> Icon(
                                        imageVector = MScanIcons.IdCard,
                                        contentDescription = null,
                                        tint = if (active) ext.onSelectedTint else Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    else -> Unit
                                }
                                Text(
                                    text = if (isKhmer) mode.labelKm else mode.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (active) ext.onSelectedTint else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Quick cycle filter preset for incoming batch pages (Magic Color / Original / B&W)
                val quickFilters = listOf(ScanFilter.MAGIC_COLOR, ScanFilter.ORIGINAL, ScanFilter.BLACK_AND_WHITE)
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(MScanRadii.PillShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), MScanRadii.PillShape)
                        .clickable {
                            val currentIdx = quickFilters.indexOf(batchFilter).coerceAtLeast(0)
                            val nextFilter = quickFilters[(currentIdx + 1) % quickFilters.size]
                            onBatchFilterChange(nextFilter)
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("scanner_batch_filter_preset_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.Sparkle,
                            contentDescription = null,
                            tint = ext.selectedTint,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = batchFilter.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = Color.White
                        )
                    }
                }
            }

            // Zoom & Exposure quick controls strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(1f, 1.5f, 2f).filter { it <= maxZoomRatio }.forEach { preset ->
                    val active = kotlin.math.abs(zoomRatio - preset) < 0.2f
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(30.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (active) ext.selectedTint else Color.White.copy(alpha = 0.14f))
                            .clickable {
                                zoomRatio = preset
                                cameraRef?.cameraControl?.setZoomRatio(preset)
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (preset == 1.5f) "1.5x" else "${preset.toInt()}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) ext.onSelectedTint else Color.White
                        )
                    }
                }
                if (exposureRange.first < exposureRange.last) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (showExposureSlider) ext.actionAccent else Color.White.copy(alpha = 0.14f))
                            .clickable { showExposureSlider = !showExposureSlider }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (exposureIndex == 0) "EV" else "EV ${if (exposureIndex > 0) "+$exposureIndex" else exposureIndex}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }

            // Main shutter row: Gallery Photos | Shutter with Auto-Capture Ring + Page Badge | Combine PDF & Edit
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Entry point 2: Photo to Document (Gallery Photo Picker)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .pressScale(onClick = onOpenGalleryImport)
                        .testTag("scanner_import_gallery_button")
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(MScanRadii.PillShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), MScanRadii.PillShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MScanIcons.Image,
                            contentDescription = "Photo to document",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        tr("Photos", "រូបភាព"),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                // Manual Shutter wrapped in Auto-Capture progress ring (always clickable)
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
                        if (animatedRingProgress > 0.01f) {
                            val ringColor = if (frameState == FrameDetectionState.STABLE_GREEN) {
                                Color(0xFF34D399)
                            } else {
                                Color(0xFFFACC15)
                            }
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedRingProgress,
                                useCenter = false,
                                style = Stroke(width = strokePx + 1.5.dp.toPx(), cap = StrokeCap.Round),
                                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                size = Size(size.width - strokePx, size.height - strokePx)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .shadow(12.dp, CircleShape, spotColor = ext.actionAccent)
                            .clip(CircleShape)
                            .background(ext.actionAccent)
                            .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                            .pressScale(enabled = !isCapturing) { triggerCapture(manual = true) }
                            .testTag("scanner_shutter_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCapturing) {
                            CircularProgressIndicator(
                                color = ext.onActionAccent,
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.4.dp
                            )
                        } else if (captureMode == ScannerCaptureMode.BATCH && pages.isNotEmpty()) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = MScanIcons.Plus,
                                    contentDescription = null,
                                    tint = ext.onActionAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${pages.size + 1}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = ext.onActionAccent
                                )
                            }
                        }
                    }
                }

                // Review & Edit or Batch OCR & PDF actions
                if (pages.isNotEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (captureMode == ScannerCaptureMode.BATCH) {
                            Row(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(ext.selectedTint)
                                    .pressScale(onClick = onBatchProcessNow)
                                    .padding(horizontal = 14.dp)
                                    .testTag("scanner_batch_process_button"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.BatchScan,
                                    contentDescription = "Combine batch pages into PDF",
                                    tint = ext.onSelectedTint,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = tr("Combine PDF (${pages.size})", "រក្សាទុក PDF (${pages.size})"),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ext.onSelectedTint
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .height(if (captureMode == ScannerCaptureMode.BATCH) 38.dp else 48.dp)
                                .clip(MScanRadii.PillShape)
                                .background(
                                    if (captureMode == ScannerCaptureMode.BATCH) {
                                        Color.White.copy(alpha = 0.16f)
                                    } else {
                                        ext.selectedTint
                                    }
                                )
                                .border(
                                    width = if (captureMode == ScannerCaptureMode.BATCH) 1.dp else 0.dp,
                                    color = Color.White.copy(alpha = 0.24f),
                                    shape = MScanRadii.PillShape
                                )
                                .pressScale { onOpenReview(pages.lastIndex) }
                                .padding(horizontal = 14.dp)
                                .testTag("scanner_review_pages_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = tr("Edit (${pages.size})", "កែសម្រួល (${pages.size})"),
                                style = if (captureMode == ScannerCaptureMode.BATCH) {
                                    MaterialTheme.typography.labelMedium
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                                color = if (captureMode == ScannerCaptureMode.BATCH) Color.White else ext.onSelectedTint
                            )
                            Icon(
                                imageVector = MScanIcons.Edit,
                                contentDescription = "Edit captured pages",
                                tint = if (captureMode == ScannerCaptureMode.BATCH) Color.White else ext.onSelectedTint,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(54.dp))
                }
            }
        }

        // In-Camera Thumbnail Preview Lightbox Modal (inspect, reorder ← / →, retake, remove, or open Crop/Filter editor)
        val activeModalIdx = previewModalIndex?.takeIf { it in pages.indices }
        if (activeModalIdx != null) {
            val modalDraft = pages[activeModalIdx]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.78f))
                    .clickable { previewModalIndex = null }
                    .padding(horizontal = 22.dp, vertical = 32.dp)
                    .testTag("scanner_thumbnail_preview_modal"),
                contentAlignment = Alignment.Center
            ) {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = false) {}
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = tr(
                                        "Page ${activeModalIdx + 1} of ${pages.size}",
                                        "ទំព័រទី ${activeModalIdx + 1} នៃ ${pages.size}"
                                    ),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val warning = modalDraft.qualityReport.primaryWarning
                                Text(
                                    text = warning?.title ?: tr(
                                        "Sharp edges & balanced lighting",
                                        "គែមច្បាស់ និងពន្លឺល្អ"
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (warning != null) ext.warningAmber else ext.verifiedGreen
                                )
                            }
                            IconButton(
                                onClick = { previewModalIndex = null },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Close,
                                    contentDescription = "Close preview",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp)
                                .clip(MScanRadii.SmallShape)
                                .background(Color.Black.copy(alpha = 0.25f))
                                .border(1.dp, ext.glassBorder, MScanRadii.SmallShape),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = modalDraft.rawFile,
                                contentDescription = "Page ${activeModalIdx + 1} full preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Page reorder controls (← Prev | Move Left / Right | Next →)
                        if (pages.size > 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        if (activeModalIdx > 0) {
                                            onMovePage(activeModalIdx, activeModalIdx - 1)
                                            previewModalIndex = activeModalIdx - 1
                                        }
                                    },
                                    enabled = activeModalIdx > 0,
                                    shape = MScanRadii.PillShape,
                                    modifier = Modifier.height(44.dp)
                                ) {
                                    Text(tr("← Move Earlier", "← រំកិលមុន"))
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (activeModalIdx < pages.lastIndex) {
                                            onMovePage(activeModalIdx, activeModalIdx + 1)
                                            previewModalIndex = activeModalIdx + 1
                                        }
                                    },
                                    enabled = activeModalIdx < pages.lastIndex,
                                    shape = MScanRadii.PillShape,
                                    modifier = Modifier.height(44.dp)
                                ) {
                                    Text(tr("Move Later →", "រំកិលក្រោយ →"))
                                }
                            }
                        }

                        // Action buttons: Retake | Remove | Edit Crop & Filter
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val idxToRetake = activeModalIdx
                                    previewModalIndex = null
                                    onRetakePage(idxToRetake)
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(tr("Retake", "ថតម្ដងទៀត"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val idxToRemove = activeModalIdx
                                    onRemovePage(idxToRemove)
                                    previewModalIndex = if (pages.size <= 1) null else (idxToRemove - 1).coerceAtLeast(0)
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                            ) {
                                Text(tr("Delete", "លុបទំព័រ"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = {
                                    val idxToEdit = activeModalIdx
                                    previewModalIndex = null
                                    onOpenReview(idxToEdit)
                                },
                                shape = MScanRadii.PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ext.actionAccent,
                                    contentColor = ext.onActionAccent
                                ),
                                modifier = Modifier
                                    .weight(1.2f)
                                    .height(48.dp)
                            ) {
                                Text(
                                    tr("Crop & Filter", "កាត់គែម & ពណ៌"),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrameOverlayCanvas(
    quad: NormalizedQuad?,
    state: FrameDetectionState,
    isLocked: Boolean,
    showGrid: Boolean,
    focusPoint: Offset?,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val isDetected = state != FrameDetectionState.HIDDEN && quad != null
    val cornerSnap = remember { Animatable(1f) }
    var wasDetected by remember { mutableStateOf(false) }

    // 60fps spring-interpolated corner coordinates so polygon edges glide smoothly
    val targetQuad = quad ?: NormalizedQuad(
        topLeft = PointF(0.12f, 0.20f),
        topRight = PointF(0.88f, 0.20f),
        bottomRight = PointF(0.88f, 0.80f),
        bottomLeft = PointF(0.12f, 0.80f)
    )
    val cornerSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    val tlX by animateFloatAsState(targetQuad.topLeft.x, if (reducedMotion) tween(0) else cornerSpring, label = "tl_x")
    val tlY by animateFloatAsState(targetQuad.topLeft.y, if (reducedMotion) tween(0) else cornerSpring, label = "tl_y")
    val trX by animateFloatAsState(targetQuad.topRight.x, if (reducedMotion) tween(0) else cornerSpring, label = "tr_x")
    val trY by animateFloatAsState(targetQuad.topRight.y, if (reducedMotion) tween(0) else cornerSpring, label = "tr_y")
    val brX by animateFloatAsState(targetQuad.bottomRight.x, if (reducedMotion) tween(0) else cornerSpring, label = "br_x")
    val brY by animateFloatAsState(targetQuad.bottomRight.y, if (reducedMotion) tween(0) else cornerSpring, label = "br_y")
    val blX by animateFloatAsState(targetQuad.bottomLeft.x, if (reducedMotion) tween(0) else cornerSpring, label = "bl_x")
    val blY by animateFloatAsState(targetQuad.bottomLeft.y, if (reducedMotion) tween(0) else cornerSpring, label = "bl_y")

    LaunchedEffect(isDetected) {
        if (isDetected && !wasDetected) {
            wasDetected = true
            if (reducedMotion) {
                cornerSnap.snapTo(1f)
            } else {
                cornerSnap.snapTo(0f)
                cornerSnap.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = MScanMotion.CornerSnapDurationMs,
                        easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
                    )
                )
            }
        } else if (!isDetected) {
            wasDetected = false
        }
    }

    Canvas(modifier = modifier) {
        // Optional document alignment grid (rule-of-thirds)
        if (showGrid) {
            val gridColor = Color.White.copy(alpha = 0.24f)
            val gridStroke = 1.dp.toPx()
            drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), gridStroke)
            drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), gridStroke)
            drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), gridStroke)
            drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), gridStroke)
        }

        // Subtle alignment guide brackets (only shown when no document is detected yet)
        if (state == FrameDetectionState.HIDDEN || quad == null) {
            val padX = size.width * 0.10f
            val padY = size.height * 0.20f
            val corner = 34.dp.toPx()
            val guideColor = Color.White.copy(alpha = 0.48f)
            val strokeW = 2.5.dp.toPx()
            drawLine(guideColor, Offset(padX, padY), Offset(padX + corner, padY), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(padX, padY), Offset(padX, padY + corner), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX - corner, padY), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(size.width - padX, padY), Offset(size.width - padX, padY + corner), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX + corner, size.height - padY), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(padX, size.height - padY), Offset(padX, size.height - padY - corner), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX - corner, size.height - padY), strokeW, StrokeCap.Round)
            drawLine(guideColor, Offset(size.width - padX, size.height - padY), Offset(size.width - padX, size.height - padY - corner), strokeW, StrokeCap.Round)
        } else {
            // Smooth 60fps interpolated OpenCV document polygon + 200ms #FF5A36 orange corner-snap brackets
            val strokeColor = when (state) {
                FrameDetectionState.STABLE_GREEN -> Color(0xFF34D399)
                FrameDetectionState.UNSTABLE_YELLOW -> MScanAccentOrange
                FrameDetectionState.HIDDEN -> Color.Transparent
            }
            val p1 = Offset(tlX * size.width, tlY * size.height)
            val p2 = Offset(trX * size.width, trY * size.height)
            val p3 = Offset(brX * size.width, brY * size.height)
            val p4 = Offset(blX * size.width, blY * size.height)

            val path = Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                lineTo(p4.x, p4.y)
                close()
            }
            drawPath(path, color = strokeColor.copy(alpha = if (isLocked) 0.24f else 0.16f))
            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Quick #FF5A36 orange corner-snap brackets (18dp expand -> settle over 200 ms)
            val snapFrac = cornerSnap.value
            val outwardOffset = (1f - snapFrac) * 18.dp.toPx()
            val centerPt = Offset(
                (p1.x + p2.x + p3.x + p4.x) / 4f,
                (p1.y + p2.y + p3.y + p4.y) / 4f
            )
            val bracketLen = 20.dp.toPx()
            val snapStroke = 3.5.dp.toPx()
            val corners = listOf(
                Triple(p1, p2, p4),
                Triple(p2, p1, p3),
                Triple(p3, p2, p4),
                Triple(p4, p1, p3)
            )
            corners.forEach { (cornerPt, adjA, adjB) ->
                val dirFromCenter = (cornerPt - centerPt).let { v ->
                    val len = kotlin.math.hypot(v.x, v.y).coerceAtLeast(1f)
                    Offset(v.x / len, v.y / len)
                }
                val snapped = cornerPt + dirFromCenter * outwardOffset
                val dirA = (adjA - cornerPt).let { v ->
                    val len = kotlin.math.hypot(v.x, v.y).coerceAtLeast(1f)
                    Offset(v.x / len, v.y / len)
                }
                val dirB = (adjB - cornerPt).let { v ->
                    val len = kotlin.math.hypot(v.x, v.y).coerceAtLeast(1f)
                    Offset(v.x / len, v.y / len)
                }
                drawLine(MScanAccentOrange, snapped, snapped + dirA * bracketLen, snapStroke, StrokeCap.Round)
                drawLine(MScanAccentOrange, snapped, snapped + dirB * bracketLen, snapStroke, StrokeCap.Round)
            }
        }

        // Tap-to-focus ring
        focusPoint?.let { fp ->
            drawCircle(
                color = MScanAccentOrange,
                radius = 28.dp.toPx(),
                center = fp,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@Composable
private fun IdCardGuideOverlay(
    isCapturingBackSide: Boolean,
    focusPoint: Offset?,
    modifier: Modifier = Modifier
) {
    val accent = if (isCapturingBackSide) Color(0xFF34D399) else MScanAccentOrange

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val id1Ratio = 1.586f
        val frameW = (w * 0.86f).coerceAtMost((h * 0.44f) * id1Ratio)
        val frameH = frameW / id1Ratio
        val left = (w - frameW) * 0.5f
        val top = (h * 0.46f) - (frameH * 0.5f)
        val right = left + frameW
        val bottom = top + frameH
        val cornerR = 18.dp.toPx()

        // Dim outer area around the ISO ID-1 card frame using even-odd path
        val maskPath = Path().apply {
            addRect(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
            addRoundRect(
                androidx.compose.ui.geometry.RoundRect(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerR, cornerR)
                )
            )
            fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        }
        drawPath(maskPath, color = Color.Black.copy(alpha = 0.48f))

        // Crisp translucent white card border
        drawRoundRect(
            color = Color.White.copy(alpha = 0.55f),
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(frameW, frameH),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerR, cornerR),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Subtle alignment guide inside the card (photo box on Front, stripe/lines on Back)
        if (!isCapturingBackSide) {
            val photoSize = frameH * 0.42f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                topLeft = Offset(left + frameW * 0.07f, top + frameH * 0.26f),
                size = androidx.compose.ui.geometry.Size(photoSize * 0.82f, photoSize),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                style = Stroke(width = 1.3.dp.toPx())
            )
            val lineStartX = left + frameW * 0.36f
            val lineEndX = right - frameW * 0.09f
            listOf(0.34f, 0.49f, 0.64f).forEachIndexed { idx, yFrac ->
                val endX = if (idx == 2) lineStartX + (lineEndX - lineStartX) * 0.68f else lineEndX
                drawLine(
                    color = Color.White.copy(alpha = 0.22f),
                    start = Offset(lineStartX, top + frameH * yFrac),
                    end = Offset(endX, top + frameH * yFrac),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        } else {
            // Back side guide: top bar + MRZ / info lines at bottom
            drawRect(
                color = Color.White.copy(alpha = 0.16f),
                topLeft = Offset(left + frameW * 0.04f, top + frameH * 0.16f),
                size = androidx.compose.ui.geometry.Size(frameW * 0.92f, frameH * 0.14f)
            )
            listOf(0.68f, 0.79f).forEach { yFrac ->
                drawLine(
                    color = Color.White.copy(alpha = 0.24f),
                    start = Offset(left + frameW * 0.08f, top + frameH * yFrac),
                    end = Offset(right - frameW * 0.08f, top + frameH * yFrac),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // Accent glowing corner brackets
        val bLen = 26.dp.toPx()
        val stroke = 3.5.dp.toPx()
        // Top-Left
        drawLine(accent, Offset(left, top + bLen), Offset(left, top + cornerR * 0.35f), stroke, StrokeCap.Round)
        drawLine(accent, Offset(left + cornerR * 0.35f, top), Offset(left + bLen, top), stroke, StrokeCap.Round)
        // Top-Right
        drawLine(accent, Offset(right - bLen, top), Offset(right - cornerR * 0.35f, top), stroke, StrokeCap.Round)
        drawLine(accent, Offset(right, top + cornerR * 0.35f), Offset(right, top + bLen), stroke, StrokeCap.Round)
        // Bottom-Right
        drawLine(accent, Offset(right, bottom - bLen), Offset(right, bottom - cornerR * 0.35f), stroke, StrokeCap.Round)
        drawLine(accent, Offset(right - cornerR * 0.35f, bottom), Offset(right - bLen, bottom), stroke, StrokeCap.Round)
        // Bottom-Left
        drawLine(accent, Offset(left + bLen, bottom), Offset(left + cornerR * 0.35f, bottom), stroke, StrokeCap.Round)
        drawLine(accent, Offset(left, bottom - cornerR * 0.35f), Offset(left, bottom - bLen), stroke, StrokeCap.Round)

        focusPoint?.let { fp ->
            drawCircle(
                color = accent,
                radius = 28.dp.toPx(),
                center = fp,
                style = Stroke(width = 2.dp.toPx())
            )
        }
    }
}

@Composable
private fun CameraOverlayButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(MScanRadii.PillShape)
            .background(Color(0xB3111314))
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
