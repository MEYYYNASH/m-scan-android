package com.example.ui.scanner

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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.processor.QualityIssueKind
import com.example.core.scanner.processor.ScanQualityReport
import com.example.core.scanner.smart.AutoCaptureController
import com.example.core.scanner.smart.AutoCaptureDecision
import com.example.core.scanner.smart.DocumentDetector
import com.example.core.scanner.smart.StabilityDetector
import com.example.core.storage.DocumentStorageManager
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanAccentOrange
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

enum class ScannerFlashMode(val label: String) {
    OFF("Off"),
    AUTO("Auto"),
    ON("On"),
    TORCH("Torch");

    fun next(): ScannerFlashMode = when (this) {
        OFF -> AUTO
        AUTO -> ON
        ON -> TORCH
        TORCH -> OFF
    }
}

enum class ScannerCaptureMode(val label: String) {
    SINGLE("Single"),
    BATCH("Batch")
}

/**
 * Module 1-3 SmartScanner Live Camera View:
 * - CameraController: Flash (Off/Auto/On/Torch), Tap-to-Focus with ring, Exposure slider, Pinch & Pill Zoom, Flip
 * - CameraPreview: CameraX PreviewView + real-time OpenCV ImageAnalysis
 * - FrameOverlay: Green (stable), Yellow (unstable), Hidden (no reliable document) with exact coordinate mapping
 * - StabilityDetector + Frame Lock + AutoCapture countdown & anti-duplicate cooldown
 * - Single vs Batch Scanning Mode: capture multiple pages sequentially before launching OCR & PDF generation
 */
@Composable
fun SmartScannerCamera(
    pages: List<ScannedPageDraft>,
    storageManager: DocumentStorageManager,
    initialAutoCapture: Boolean,
    captureMode: ScannerCaptureMode,
    onCaptureModeChange: (ScannerCaptureMode) -> Unit,
    onCapturedFile: (file: File, detectedQuad: NormalizedQuad?, qualityReport: ScanQualityReport) -> Unit,
    onRemovePage: (Int) -> Unit,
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

    var flashMode by remember { mutableStateOf(ScannerFlashMode.OFF) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var autoCaptureEnabled by remember(initialAutoCapture) { mutableStateOf(initialAutoCapture) }
    var isFrameLocked by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var showExposureSlider by remember { mutableStateOf(false) }

    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(4f) }
    var exposureIndex by remember { mutableIntStateOf(0) }
    var exposureRange by remember { mutableStateOf(0..0) }
    var focusTapPoint by remember { mutableStateOf<Offset?>(null) }

    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }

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
        animationSpec = tween(if (reducedMotion) 0 else 160),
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
                    val imageCapture = ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                        .build()
                    imageCaptureRef = imageCapture

                    var lastAnalyzeMs = 0L
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()

                    analysis.setAnalyzer(analysisExecutor) { proxy ->
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzeMs >= 130L) {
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
                                autoCaptureEnabled = autoCaptureEnabled,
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
                                if (decision.shouldCaptureNow && !isCapturing) {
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

        // FrameOverlay: Real detected OpenCV quadrilateral (Green = stable, Yellow = unstable, Hidden = no reliable doc)
        FrameOverlayCanvas(
            quad = previewQuad,
            state = frameState,
            isLocked = isFrameLocked,
            focusPoint = focusTapPoint,
            modifier = Modifier.fillMaxSize()
        )

        // Center capture countdown badge (3 -> 2 -> 1) when auto-capture is locking on
        AnimatedVisibility(
            visible = captureDecision.countdownNumber != null && frameState == FrameDetectionState.STABLE_GREEN,
            enter = fadeIn(tween(120)),
            exit = fadeOut(tween(120)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color(0xB8111314))
                    .border(2.dp, Color(0xFF34D399), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${captureDecision.countdownNumber ?: ""}",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White
                )
            }
        }

        // Top controls bar: Back, Auto/Manual pill, Lock Frame pill, Flash mode, Exposure, Flip
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                            .background(if (autoCaptureEnabled) ext.selectedTint else Color(0xA6111314))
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
                            text = if (autoCaptureEnabled) "Auto" else "Manual",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (autoCaptureEnabled) ext.onSelectedTint else Color.White
                        )
                    }

                    // Frame Lock pill
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            .clip(MScanRadii.PillShape)
                            .background(if (isFrameLocked) Color(0xFF34D399) else Color(0xA6111314))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), MScanRadii.PillShape)
                            .clickable {
                                val locked = stabilityDetector.toggleFrameLock()
                                isFrameLocked = locked
                                if (!locked && previewQuad == null) {
                                    onStatusMessage("Detect a document before locking frame")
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
                                text = if (isFrameLocked) "Locked" else "Lock",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isFrameLocked) Color(0xFF111314) else Color.White
                            )
                        }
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
                                else Color(0xA6111314)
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
                                text = flashMode.label,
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
                        .background(Color(0xA6111314))
                        .border(1.dp, statusColor.copy(alpha = 0.45f), MScanRadii.PillShape)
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

            if (captureMode == ScannerCaptureMode.BATCH) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(MScanRadii.PillShape)
                            .background(ext.selectedTint.copy(alpha = 0.92f))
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
                                "Batch mode • Capture pages in sequence"
                            } else {
                                "Batch mode • ${pages.size} ${if (pages.size == 1) "page" else "pages"} queued"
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
                        .background(Color(0xB8111314))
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
                    title = "Camera unavailable",
                    message = err,
                    fixLabel = "Photo to document",
                    onFix = onOpenGalleryImport
                )
            }
        }

        // Bottom dock: Single/Batch toggle, Zoom + Exposure pills, live captured filmstrip, Photo-to-Document, Shutter + Auto Ring, Review/Batch OCR & PDF
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0xCC111314))
                .navigationBarsPadding()
                .padding(top = 10.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Single vs Batch mode selector strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(MScanRadii.PillShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), MScanRadii.PillShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ScannerCaptureMode.entries.forEach { mode ->
                        val active = captureMode == mode
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(MScanRadii.PillShape)
                                .background(if (active) ext.selectedTint else Color.Transparent)
                                .clickable { onCaptureModeChange(mode) }
                                .padding(horizontal = 14.dp)
                                .testTag("scanner_mode_${mode.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (mode == ScannerCaptureMode.BATCH) {
                                    Icon(
                                        imageVector = MScanIcons.BatchScan,
                                        contentDescription = null,
                                        tint = if (active) ext.onSelectedTint else Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (active) ext.onSelectedTint else Color.White
                                )
                            }
                        }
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

            if (pages.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(pages, key = { _, d -> d.id }) { idx, draft ->
                        Box(
                            modifier = Modifier
                                .size(width = 54.dp, height = 68.dp)
                                .clip(MScanRadii.SmallShape)
                                .border(
                                    width = if (idx == pages.lastIndex) 2.dp else 1.dp,
                                    color = if (idx == pages.lastIndex) ext.selectedTint else Color.White.copy(alpha = 0.35f),
                                    shape = MScanRadii.SmallShape
                                )
                                .clickable { onOpenReview(idx) }
                        ) {
                            AsyncImage(
                                model = draft.rawFile,
                                contentDescription = "Captured page ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.72f))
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
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(3.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(Color.Black.copy(alpha = 0.72f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White)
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
                    Text("Photos", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                }

                // Manual Shutter wrapped in Auto-Capture progress ring (always clickable)
                Box(
                    modifier = Modifier.size(84.dp),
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
                                style = Stroke(width = strokePx + 1.dp.toPx(), cap = StrokeCap.Round),
                                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                size = Size(size.width - strokePx, size.height - strokePx)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(ext.actionAccent)
                            .pressScale(enabled = !isCapturing) { triggerCapture(manual = true) }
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
                                    text = "Combine PDF (${pages.size})",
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
                                text = "Edit (${pages.size})",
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
    }
}

@Composable
private fun FrameOverlayCanvas(
    quad: NormalizedQuad?,
    state: FrameDetectionState,
    isLocked: Boolean,
    focusPoint: Offset?,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val isDetected = state != FrameDetectionState.HIDDEN && quad != null
    val cornerSnap = remember { Animatable(1f) }
    var wasDetected by remember { mutableStateOf(false) }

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
        // Subtle alignment guide brackets (only shown when no document is detected yet)
        if (state == FrameDetectionState.HIDDEN || quad == null) {
            val padX = size.width * 0.10f
            val padY = size.height * 0.20f
            val corner = 34.dp.toPx()
            val guideColor = Color.White.copy(alpha = 0.45f)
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
            // Real OpenCV detected document polygon + 200ms #FF5A36 orange corner-snap brackets
            val strokeColor = when (state) {
                FrameDetectionState.STABLE_GREEN -> Color(0xFF34D399)
                FrameDetectionState.UNSTABLE_YELLOW -> MScanAccentOrange
                FrameDetectionState.HIDDEN -> Color.Transparent
            }
            val p1 = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
            val p2 = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
            val p3 = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
            val p4 = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)

            val path = Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                lineTo(p4.x, p4.y)
                close()
            }
            drawPath(path, color = strokeColor.copy(alpha = if (isLocked) 0.22f else 0.14f))
            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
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
            .background(Color(0xA6111314))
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
