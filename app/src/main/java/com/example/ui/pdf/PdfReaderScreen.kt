package com.example.ui.pdf

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentFileType
import com.example.core.pdf.PdfEngine
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.processor.CropEngine
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.scanner.PerspectiveCropOverlay
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

private val ViewerEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)

@Composable
fun PdfReaderScreen(
    documentId: Long,
    viewModel: MScanAppViewModel,
    onBack: () -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenAi: (Long) -> Unit,
    onOpenEditor: (Long) -> Unit
) {
    val doc by viewModel.repository.observeDocument(documentId).collectAsStateWithLifecycle(initialValue = null)
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current

    var pageCount by remember { mutableIntStateOf(1) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var txtContent by remember { mutableStateOf<String?>(null) }
    var isLoadingPage by remember { mutableStateOf(false) }
    var renderError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    var isFullScreen by remember { mutableStateOf(false) }
    var showInDocSearch by remember { mutableStateOf(false) }
    var showPageJumpDialog by remember { mutableStateOf(false) }
    var inDocQuery by remember { mutableStateOf("") }

    // Direct typing edit state with explicit file write permission
    var isTypingEditMode by remember { mutableStateOf(false) }
    var editableTextDraft by remember { mutableStateOf("") }

    // Inline OpenCV perspective crop state for saved JPG/PNG image previews
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var isPerspectiveCropMode by remember { mutableStateOf(false) }
    var cropQuad by remember { mutableStateOf(CropEngine.defaultInsetQuad) }
    var isDetectingCropCorners by remember { mutableStateOf(false) }
    var cropDetectionConfidence by remember { mutableStateOf<Float?>(null) }
    var isCropManuallyAdjusted by remember { mutableStateOf(false) }

    fun runOpenCvDetectOnPreviewBitmap(bmp: Bitmap?) {
        if (bmp == null || bmp.isRecycled) return
        scope.launch {
            isDetectingCropCorners = true
            isCropManuallyAdjusted = false
            try {
                val result = CropEngine.analyzeDocumentBitmap(bmp, highAccuracy = true)
                cropQuad = result.detectedQuad ?: CropEngine.defaultInsetQuad
                cropDetectionConfidence = if (result.detectedQuad != null) result.confidence else null
            } finally {
                isDetectingCropCorners = false
            }
        }
    }

    BackHandler(enabled = isPerspectiveCropMode) {
        isPerspectiveCropMode = false
    }

    var zoomTarget by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val animatedZoom by animateFloatAsState(
        targetValue = zoomTarget,
        animationSpec = if (reducedMotion) tween(0) else MScanMotion.islandSpring(),
        label = "viewer_zoom"
    )
    val backdropColor by animateColorAsState(
        targetValue = if (isFullScreen) Color.Black else Color.Transparent,
        animationSpec = tween(if (reducedMotion) 0 else 240),
        label = "viewer_fullscreen_bg"
    )

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(doc?.mimeType ?: "application/pdf")
    ) { uri ->
        val d = doc
        if (uri != null && d != null) {
            viewModel.exportDocumentToUri(d, uri)
        }
    }

    // Android Storage Access Framework write-permission launcher for saving typed edits externally
    val saveEditedWithPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val d = doc
        if (uri != null && d != null) {
            viewModel.saveDocumentTextEdits(
                doc = d,
                editedText = editableTextDraft,
                externalTargetUri = uri,
                onSaved = {
                    if (d.typeEnum == DocumentFileType.TXT) txtContent = editableTextDraft
                    isTypingEditMode = false
                }
            )
        }
    }

    LaunchedEffect(doc?.filePath, doc?.fileType, doc?.ocrText, reloadNonce) {
        val d = doc ?: return@LaunchedEffect
        val file = File(d.filePath)
        renderError = null
        when (d.typeEnum) {
            DocumentFileType.PDF -> {
                if (!file.exists()) {
                    renderError = "The source PDF file is missing on device storage."
                } else {
                    pageCount = PdfEngine.getPageCount(file).coerceAtLeast(1)
                    currentPage = currentPage.coerceIn(0, pageCount - 1)
                }
                if (!isTypingEditMode) editableTextDraft = d.ocrText
            }
            DocumentFileType.TXT -> {
                val readResult = runCatching { file.readText() }
                txtContent = readResult.getOrNull()
                if (readResult.isFailure) {
                    renderError = "Unable to read this text file."
                } else if (!isTypingEditMode) {
                    editableTextDraft = txtContent.orEmpty()
                }
            }
            else -> {
                if (!file.exists()) renderError = "The source image file is missing on device storage."
                pageCount = 1
                currentPage = 0
                if (!isTypingEditMode) editableTextDraft = d.ocrText
            }
        }
    }

    LaunchedEffect(doc?.filePath, currentPage, reloadNonce) {
        val d = doc ?: return@LaunchedEffect
        if (d.typeEnum == DocumentFileType.TXT) return@LaunchedEffect
        val file = File(d.filePath)
        if (!file.exists()) {
            renderError = "File could not be found in local storage."
            pageBitmap = null
            return@LaunchedEffect
        }
        isLoadingPage = true
        renderError = null
        zoomTarget = 1f
        offset = Offset.Zero
        val rendered = runCatching {
            when (d.typeEnum) {
                DocumentFileType.PDF -> PdfEngine.renderPage(file, currentPage, targetWidthPx = 1600)
                DocumentFileType.JPG, DocumentFileType.PNG -> ImageProcessor.loadBitmapWithExif(file, maxDim = 1800)
                else -> null
            }
        }.getOrNull()
        pageBitmap = rendered
        if (rendered == null) {
            renderError = "Unable to render this document page."
        }
        isLoadingPage = false
    }

    val isTextFile = doc?.typeEnum == DocumentFileType.TXT
    val isPdfFile = doc?.typeEnum == DocumentFileType.PDF
    val isImageFile = doc?.typeEnum == DocumentFileType.JPG || doc?.typeEnum == DocumentFileType.PNG
    val showPageControls = !isFullScreen && !isTypingEditMode && !isPerspectiveCropMode && isPdfFile && pageCount > 1
    val localFile = remember(doc?.filePath) { doc?.filePath?.let { File(it) } }
    val hasDirectWritePermission = isTextFile && localFile != null && localFile.exists() && localFile.canWrite()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(backdropColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isFullScreen) 0.dp else 6.dp)
        ) {
            // Clean top header: circular glass Back, title + page subtitle, Find, Edit text, Fullscreen, Share
            AnimatedVisibility(
                visible = !isFullScreen,
                enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
                    animationSpec = tween(220, easing = ViewerEasing),
                    initialOffsetY = { -it }
                ) + fadeIn(tween(180)),
                exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                    animationSpec = tween(180),
                    targetOffsetY = { -it }
                ) + fadeOut(tween(140))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassSurface(
                        shape = MScanRadii.PillShape,
                        strong = false,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .padding(start = 4.dp, end = 8.dp)
                            .size(44.dp)
                            .pressScale(onClick = onBack)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.ArrowBack,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = doc?.name ?: "Document",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subtitle = when {
                            isTypingEditMode -> "Editing document text"
                            isPdfFile -> "Page ${currentPage + 1} of $pageCount"
                            doc != null -> doc!!.typeEnum.label
                            else -> "Loading"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = { showInDocSearch = !showInDocSearch },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.Search,
                            contentDescription = "Find in document",
                            tint = if (showInDocSearch) ext.actionAccent else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (!isTypingEditMode) {
                                editableTextDraft = if (isTextFile) txtContent.orEmpty() else doc?.ocrText.orEmpty()
                            }
                            isTypingEditMode = !isTypingEditMode
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("reader_type_edit_toggle")
                    ) {
                        Icon(
                            imageVector = MScanIcons.Edit,
                            contentDescription = if (isTypingEditMode) "Exit text edit" else "Edit text",
                            tint = if (isTypingEditMode) ext.actionAccent else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = { isFullScreen = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.Fullscreen,
                            contentDescription = "Full screen",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    IconButton(
                        onClick = {
                            val d = doc ?: return@IconButton
                            val file = File(d.filePath)
                            if (file.exists()) {
                                runCatching {
                                    context.startActivity(viewModel.storageManager.createShareIntent(file, d.mimeType))
                                }.onFailure { err ->
                                    viewModel.postStatusMessage("Unable to share: ${err.localizedMessage ?: "No share app found"}")
                                }
                            }
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.Share,
                            contentDescription = "Share document",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (!isFullScreen && !isOnline) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    GlassOfflineBanner(message = "Viewing local file offline. Editing and exporting remain available.")
                }
            }

            // Smooth expandable find-in-document bar
            AnimatedVisibility(
                visible = !isFullScreen && showInDocSearch && doc != null,
                enter = expandVertically(tween(200, easing = ViewerEasing)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(130))
            ) {
                val d = doc
                if (d != null) {
                    val searchableText = if (isTextFile) txtContent.orEmpty() else d.ocrText
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        strong = true,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            OutlinedTextField(
                                value = inDocQuery,
                                onValueChange = { inDocQuery = it },
                                label = { Text("Find inside document text") },
                                singleLine = true,
                                shape = MScanRadii.SmallShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (inDocQuery.isNotBlank()) {
                                val matches = Regex(Regex.escape(inDocQuery), RegexOption.IGNORE_CASE)
                                    .findAll(searchableText)
                                    .count()
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (searchableText.isBlank()) {
                                        "Run OCR first to search text inside scanned pages."
                                    } else {
                                        "$matches ${if (matches == 1) "match" else "matches"} found."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ext.actionAccent
                                )
                            }
                        }
                    }
                }
            }

            // Main document viewport: clean, edge-fitted paper sheet with zero dead top/bottom box margins
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(
                        horizontal = if (isFullScreen) 0.dp else 14.dp,
                        vertical = if (isFullScreen) 0.dp else 4.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(
                    targetState = Triple(doc == null, isTypingEditMode, currentPage),
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(80)) togetherWith fadeOut(tween(80))
                        } else if (initialState.first == targetState.first && initialState.second == targetState.second) {
                            val forward = targetState.third >= initialState.third
                            val enterOffset = if (forward) 48 else -48
                            val exitOffset = if (forward) -48 else 48
                            (slideInHorizontally(tween(220, easing = ViewerEasing)) { enterOffset } + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(tween(160, easing = ViewerEasing)) { exitOffset } + fadeOut(tween(120)))
                        } else {
                            fadeIn(tween(200, easing = ViewerEasing)) togetherWith fadeOut(tween(120))
                        }
                    },
                    label = "viewer_body_transition",
                    modifier = Modifier.fillMaxSize()
                ) { (isDocNull, editing, _) ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isDocNull -> {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    GlassSkeletonCard(height = 180.dp)
                                    GlassSkeletonCard(height = 84.dp)
                                }
                            }

                            editing -> {
                                val d = doc!!
                                GlassSurface(
                                    shape = MScanRadii.CardShape,
                                    strong = true,
                                    shadowElevation = 10.dp,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(18.dp)
                                    ) {
                                        Surface(
                                            shape = MScanRadii.SmallShape,
                                            color = if (hasDirectWritePermission) {
                                                ext.selectedTint
                                            } else {
                                                ext.actionAccent.copy(alpha = 0.14f)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = if (hasDirectWritePermission) MScanIcons.CheckCircle else MScanIcons.Shield,
                                                    contentDescription = null,
                                                    tint = if (hasDirectWritePermission) ext.onSelectedTint else ext.actionAccent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = if (isTextFile) {
                                                        "Edits save directly to this file in M-Scan. Tap Save as file to export a copy."
                                                    } else {
                                                        "Edit extracted text notes below. Tap Save to update this document in M-Scan, or Save as file to export a .txt copy."
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = if (hasDirectWritePermission) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }

                                        Spacer(Modifier.height(12.dp))

                                        OutlinedTextField(
                                            value = editableTextDraft,
                                            onValueChange = { editableTextDraft = it },
                                            label = {
                                                Text(if (isTextFile) "Document text" else "Editable document text")
                                            },
                                            placeholder = { Text("Start typing to edit document text") },
                                            shape = MScanRadii.SmallShape,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .weight(1f)
                                                .testTag("reader_text_editor_field")
                                        )

                                        Spacer(Modifier.height(12.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    val suggestedName = "${d.name.substringBeforeLast('.')}_edited.txt"
                                                    saveEditedWithPermissionLauncher.launch(suggestedName)
                                                },
                                                enabled = !isBusy,
                                                shape = MScanRadii.PillShape,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("reader_save_with_permission_btn")
                                            ) {
                                                Text(
                                                    text = "Save as file",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    maxLines = 1
                                                )
                                            }

                                            Button(
                                                onClick = {
                                                    viewModel.saveDocumentTextEdits(
                                                        doc = d,
                                                        editedText = editableTextDraft,
                                                        onSaved = {
                                                            if (isTextFile) txtContent = editableTextDraft
                                                            isTypingEditMode = false
                                                        }
                                                    )
                                                },
                                                enabled = !isBusy,
                                                shape = MScanRadii.PillShape,
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = ext.actionAccent,
                                                    contentColor = ext.onActionAccent
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("reader_save_local_edit_btn")
                                            ) {
                                                Icon(MScanIcons.Save, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Save", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }

                            renderError != null -> {
                                GlassErrorCard(
                                    title = "Could not open document",
                                    message = renderError ?: "File unavailable.",
                                    fixLabel = "Retry",
                                    onFix = { reloadNonce += 1 }
                                )
                            }

                            isTextFile -> {
                                GlassSurface(
                                    shape = MScanRadii.CardShape,
                                    strong = true,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp)
                                    ) {
                                        Text(
                                            text = txtContent.orEmpty().ifBlank { "This text file is empty. Tap Edit above to start typing." },
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            isLoadingPage && pageBitmap == null -> {
                                GlassSkeletonCard(height = 280.dp)
                            }

                            pageBitmap != null -> {
                                val bmp = pageBitmap!!
                                val aspectRatio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                    .coerceIn(0.35f, 3.0f)

                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clipToBounds()
                                        .then(
                                            if (!isPerspectiveCropMode) {
                                                Modifier
                                                    .pointerInput(currentPage, pageCount) {
                                                        detectTapGestures(
                                                            onDoubleTap = {
                                                                if (zoomTarget > 1.1f) {
                                                                    zoomTarget = 1f
                                                                    offset = Offset.Zero
                                                                } else {
                                                                    zoomTarget = 2.2f
                                                                }
                                                            }
                                                        )
                                                    }
                                                    .pointerInput(currentPage, pageCount) {
                                                        detectTransformGestures { _, pan, gestureZoom, _ ->
                                                            val newZoom = (zoomTarget * gestureZoom).coerceIn(1f, 4f)
                                                            zoomTarget = newZoom
                                                            offset = if (newZoom > 1.02f) offset + pan else Offset.Zero
                                                        }
                                                    }
                                                    .pointerInput(currentPage, pageCount, zoomTarget) {
                                                        if (isPdfFile && pageCount > 1 && zoomTarget <= 1.05f) {
                                                            var totalDrag = 0f
                                                            detectHorizontalDragGestures(
                                                                onDragStart = { totalDrag = 0f },
                                                                onDragEnd = {
                                                                    if (abs(totalDrag) > 96f) {
                                                                        if (totalDrag < 0f && currentPage < pageCount - 1) {
                                                                            currentPage += 1
                                                                        } else if (totalDrag > 0f && currentPage > 0) {
                                                                            currentPage -= 1
                                                                        }
                                                                    }
                                                                },
                                                                onHorizontalDrag = { _, dragAmount ->
                                                                    totalDrag += dragAmount
                                                                }
                                                            )
                                                        }
                                                    }
                                            } else Modifier
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    // Tightly fit the paper sheet to the exact rendered bitmap ratio — zero dead top/bottom space
                                    val availableW = maxWidth
                                    val availableH = maxHeight
                                    val containerRatio = if (availableH.value > 0f) availableW.value / availableH.value else 1f
                                    val sheetWidth = if (aspectRatio > containerRatio) availableW else availableH * aspectRatio
                                    val sheetHeight = if (aspectRatio > containerRatio) availableW / aspectRatio else availableH
                                    val sheetWidthPx = with(density) { sheetWidth.toPx() }.coerceAtLeast(1f)
                                    val sheetHeightPx = with(density) { sheetHeight.toPx() }.coerceAtLeast(1f)
                                    val sheetShape = if (isFullScreen) RoundedCornerShape(0.dp) else RoundedCornerShape(18.dp)

                                    Box(
                                        modifier = Modifier
                                            .size(width = sheetWidth, height = sheetHeight)
                                            .graphicsLayer(
                                                scaleX = if (isPerspectiveCropMode) 1f else animatedZoom,
                                                scaleY = if (isPerspectiveCropMode) 1f else animatedZoom,
                                                translationX = if (isPerspectiveCropMode) 0f else offset.x,
                                                translationY = if (isPerspectiveCropMode) 0f else offset.y
                                            )
                                            .then(
                                                if (isFullScreen) {
                                                    Modifier
                                                } else {
                                                    Modifier
                                                        .shadow(
                                                            elevation = 14.dp,
                                                            shape = sheetShape,
                                                            ambientColor = ext.glassShadow,
                                                            spotColor = ext.glassShadow
                                                        )
                                                        .clip(sheetShape)
                                                        .background(Color.White)
                                                        .border(1.dp, ext.glassBorder, sheetShape)
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${currentPage + 1}",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        if (isPerspectiveCropMode && isImageFile) {
                                            PerspectiveCropOverlay(
                                                bitmap = bmp,
                                                quad = cropQuad,
                                                widthPx = sheetWidthPx,
                                                heightPx = sheetHeightPx,
                                                accentColor = ext.actionAccent,
                                                selectedColor = ext.selectedTint,
                                                isDetecting = isDetectingCropCorners,
                                                detectionConfidence = cropDetectionConfidence,
                                                isManualAdjusted = isCropManuallyAdjusted,
                                                onQuadChanged = { next ->
                                                    isCropManuallyAdjusted = true
                                                    cropQuad = next
                                                },
                                                onDragCommitted = {}
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Smooth fullscreen exit button
                androidx.compose.animation.AnimatedVisibility(
                    visible = isFullScreen,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(140)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                ) {
                    IconButton(
                        onClick = { isFullScreen = false },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(MScanRadii.PillShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                    ) {
                        Icon(
                            imageVector = MScanIcons.FullscreenExit,
                            contentDescription = "Exit full screen",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Clean, centered compact glass page switcher (< 3 / 15 >) for multi-page PDFs — zero clipping
            if (showPageControls) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassSurface(
                        shape = MScanRadii.PillShape,
                        strong = true,
                        shadowElevation = 8.dp,
                        modifier = Modifier.height(44.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        ) {
                            val canPrev = currentPage > 0
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MScanRadii.PillShape)
                                    .alpha(if (canPrev) 1f else 0.35f)
                                    .then(
                                        if (canPrev) Modifier.pressScale { currentPage -= 1 } else Modifier
                                    )
                                    .testTag("reader_prev_page_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.ChevronLeft,
                                    contentDescription = "Previous page",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(ext.selectedTint)
                                    .pressScale { showPageJumpDialog = true }
                                    .padding(horizontal = 14.dp)
                                    .testTag("reader_page_indicator_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${currentPage + 1} / $pageCount",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                    color = ext.onSelectedTint,
                                    maxLines = 1
                                )
                            }

                            val canNext = currentPage < pageCount - 1
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MScanRadii.PillShape)
                                    .alpha(if (canNext) 1f else 0.35f)
                                    .then(
                                        if (canNext) Modifier.pressScale { currentPage += 1 } else Modifier
                                    )
                                    .testTag("reader_next_page_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.ChevronRight,
                                    contentDescription = "Next page",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Reserve exact clearance for the floating bottom dock or perspective crop bar
            if (!isFullScreen && !isTypingEditMode && doc != null) {
                Spacer(Modifier.height(if (isPerspectiveCropMode) 126.dp else 92.dp))
            }
        }

        // Inline Perspective Crop Bottom Bar when cropping a saved JPG/PNG preview
        AnimatedVisibility(
            visible = isPerspectiveCropMode && isImageFile && doc != null,
            enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
                animationSpec = tween(240, easing = ViewerEasing),
                initialOffsetY = { it + 32 }
            ) + fadeIn(tween(160)),
            exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                animationSpec = tween(160),
                targetOffsetY = { it + 32 }
            ) + fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            val d = doc ?: return@AnimatedVisibility
            GlassSurface(
                shape = RoundedCornerShape(28.dp),
                strong = true,
                fillColor = ext.navIslandSurface,
                borderColor = ext.navIslandBorder,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { runOpenCvDetectOnPreviewBitmap(pageBitmap) },
                            enabled = !isDetectingCropCorners && !isBusy,
                            shape = MScanRadii.PillShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("reader_crop_auto_btn")
                        ) {
                            Icon(MScanIcons.Sparkle, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = tr("Auto", "ស្វ័យប្រវត្តិ"),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                isCropManuallyAdjusted = true
                                cropQuad = NormalizedQuad(
                                    PointF(0f, 0f), PointF(1f, 0f),
                                    PointF(1f, 1f), PointF(0f, 1f)
                                )
                            },
                            enabled = !isBusy,
                            shape = MScanRadii.PillShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .testTag("reader_crop_full_btn")
                        ) {
                            Icon(MScanIcons.Fullscreen, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = tr("Full", "ពេញ"),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { isPerspectiveCropMode = false },
                            enabled = !isBusy,
                            shape = MScanRadii.PillShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .testTag("reader_crop_cancel_btn")
                        ) {
                            Text(tr("Cancel", "បោះបង់"), style = MaterialTheme.typography.labelLarge)
                        }
                        Button(
                            onClick = {
                                viewModel.applyPerspectiveCropToImageDocument(
                                    doc = d,
                                    quad = cropQuad,
                                    onCropped = {
                                        isPerspectiveCropMode = false
                                        reloadNonce += 1
                                    }
                                )
                            },
                            enabled = !isBusy && !isDetectingCropCorners,
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.actionAccent,
                                contentColor = ext.onActionAccent
                            ),
                            modifier = Modifier
                                .weight(1.35f)
                                .height(46.dp)
                                .testTag("reader_apply_crop_btn")
                        ) {
                            Icon(MScanIcons.Crop, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Apply crop", "អនុវត្តការកាត់"), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        // Single clean floating glass dock matching HTML .dock (32dp radius, vertical icon-above-label orange actions)
        AnimatedVisibility(
            visible = !isFullScreen && !isTypingEditMode && !isPerspectiveCropMode && doc != null,
            enter = if (reducedMotion) fadeIn(tween(80)) else slideInVertically(
                animationSpec = tween(260, easing = ViewerEasing),
                initialOffsetY = { it + 32 }
            ) + fadeIn(tween(180)),
            exit = if (reducedMotion) fadeOut(tween(80)) else slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it + 32 }
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            val d = doc ?: return@AnimatedVisibility
            GlassSurface(
                shape = RoundedCornerShape(32.dp),
                strong = false,
                fillColor = ext.navIslandSurface,
                borderColor = ext.navIslandBorder,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .widthIn(max = 410.dp)
                    .fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Hide OCR automatically for files that are already text; offer Edit instead
                    if (!isTextFile) {
                        ViewerDockAction(
                            icon = MScanIcons.OcrText,
                            label = "OCR",
                            tag = "reader_ocr_btn",
                            onClick = { onOpenOcr(d.id) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        ViewerDockAction(
                            icon = MScanIcons.Edit,
                            label = "Edit",
                            tag = "reader_edit_text_dock_btn",
                            onClick = {
                                editableTextDraft = txtContent.orEmpty()
                                isTypingEditMode = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    ViewerDockAction(
                        icon = MScanIcons.Sparkle,
                        label = "Ask AI",
                        tag = "reader_ai_btn",
                        onClick = { onOpenAi(d.id) },
                        modifier = Modifier.weight(1f)
                    )

                    if (isImageFile) {
                        ViewerDockAction(
                            icon = MScanIcons.Crop,
                            label = tr("Crop", "កាត់"),
                            tag = "reader_crop_btn",
                            onClick = {
                                zoomTarget = 1f
                                offset = Offset.Zero
                                isPerspectiveCropMode = true
                                runOpenCvDetectOnPreviewBitmap(pageBitmap)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (isPdfFile) {
                        ViewerDockAction(
                            icon = MScanIcons.Split,
                            label = "Studio",
                            tag = "reader_edit_btn",
                            onClick = { onOpenEditor(d.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    ViewerDockAction(
                        icon = MScanIcons.ImportFile,
                        label = "Export",
                        tag = "reader_export_btn",
                        onClick = {
                            val ext = d.typeEnum.extension
                            val suggestedFileName = if (d.name.endsWith(".$ext", ignoreCase = true)) {
                                d.name
                            } else {
                                "${d.name}.$ext"
                            }
                            runCatching {
                                exportLauncher.launch(suggestedFileName)
                            }.onFailure { err ->
                                viewModel.postStatusMessage("Export unavailable: ${err.localizedMessage ?: "File picker error"}")
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // Clean Glass Page Picker Dialog when tapping "3 / 15"
    if (showPageJumpDialog && pageCount > 1) {
        Dialog(onDismissRequest = { showPageJumpDialog = false }) {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = true,
                shadowElevation = 20.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Jump to page",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "$pageCount pages in this PDF",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { showPageJumpDialog = false },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = MScanIcons.Close,
                                contentDescription = "Close page picker",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items((0 until pageCount).toList()) { idx ->
                            val active = idx == currentPage
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (active) ext.selectedTint else ext.glassSurface)
                                    .border(
                                        1.dp,
                                        if (active) ext.selectedTint else ext.glassBorder,
                                        MScanRadii.SmallShape
                                    )
                                    .pressScale {
                                        currentPage = idx
                                        showPageJumpDialog = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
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
private fun ViewerDockAction(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .pressScale(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = ext.actionAccent,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = ext.actionAccent,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
