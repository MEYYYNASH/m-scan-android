package com.example.ui.scanner

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.database.DocumentFileType
import com.example.core.database.TagMetadata
import com.example.core.pdf.PdfPageSize
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.SmartDocumentNamer
import com.example.core.scanner.SmartNamingSuggestion
import com.example.core.scanner.processor.CropEngine
import com.example.ui.ScanExportProgress
import com.example.ui.ScannedPageDraft
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanSpringSwitch
import com.example.ui.components.TagSelectorSection
import com.example.ui.components.pressScale
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import com.example.core.pdf.PdfOverlayPlacement
import com.example.ui.pdf.DigitalSignatureDialog
import com.example.ui.pdf.RubberStampDialog
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private enum class EditorToolTab(val label: String) {
    CROP("Crop"),
    FILTERS("Filters"),
    ADJUST("Adjust"),
    SIGN("Sign"),
    PAGES("Pages")
}

/**
 * Modules 6, 7, 8 & 9 — Complete ScanEditor:
 * - CornerEditor (draggable 4-corner perspective adjustment over exact fitted image bounds + Auto Detect + Full Page)
 * - Quality Assistant warnings banner with non-blocking manual override & Rescan option
 * - FilterEditor (Original, Color, Magic Color, Grayscale, B&W + Brightness, Contrast, Sharpness, Shadow correction)
 * - RotateTool (90° left/right), Undo / Redo stack, Original vs Processed compare toggle
 * - PageManager (thumbnails, capture another, import photo, reorder left/right, delete)
 * - ExportHandler (PDF with Auto Fit / A4 / Letter / Legal page sizes, JPG, PNG, progress bar & cancel)
 */
@Composable
fun ScanEditorScreen(
    pages: List<ScannedPageDraft>,
    selectedIndex: Int,
    availableTags: List<String> = TagMetadata.DEFAULT_SUGGESTED_TAGS,
    initialShowExportDialog: Boolean = false,
    isIdCardComposite: Boolean = false,
    onSuggestSmartName: (suspend () -> SmartNamingSuggestion?)? = null,
    exportProgress: ScanExportProgress?,
    onSelectPage: (Int) -> Unit,
    onUpdateConfig: (ScanEditConfig) -> Unit,
    onApplyFilterToAllPages: (ScanFilter, Boolean) -> Unit = { _, _ -> },
    onAutoDetectCrop: () -> Unit,
    onRetakeCurrent: () -> Unit,
    onAddAnotherPage: () -> Unit,
    onImportMore: () -> Unit,
    onMovePage: (fromIdx: Int, toIdx: Int) -> Unit,
    onDeletePage: () -> Unit,
    onExport: (
        title: String,
        format: DocumentFileType,
        pageSize: PdfPageSize,
        runAutoOcr: Boolean,
        tags: List<String>,
        overlays: List<PdfOverlayPlacement>
    ) -> Unit,
    onCancelExport: () -> Unit,
    onBack: () -> Unit
) {
    val safeIndex = selectedIndex.coerceIn(0, pages.lastIndex)
    val current = pages[safeIndex]
    val ext = LocalMScanColors.current
    val density = LocalDensity.current

    var activeTab by remember { mutableStateOf(EditorToolTab.CROP) }
    var compareOriginal by remember { mutableStateOf(false) }
    var dismissQualityBannerForId by remember(current.id) { mutableStateOf(false) }
    var showExportDialog by remember(initialShowExportDialog) { mutableStateOf(initialShowExportDialog) }
    val placedOverlays = remember { mutableStateListOf<PdfOverlayPlacement>() }
    var selectedOverlayId by remember { mutableStateOf<String?>(null) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showStampDialog by remember { mutableStateOf(false) }

    // Per-page Undo / Redo stacks
    val undoStack = remember(current.id) { mutableStateListOf<ScanEditConfig>() }
    val redoStack = remember(current.id) { mutableStateListOf<ScanEditConfig>() }

    fun pushConfig(next: ScanEditConfig) {
        if (next == current.config) return
        undoStack.add(current.config)
        if (undoStack.size > 25) undoStack.removeAt(0)
        redoStack.clear()
        onUpdateConfig(next)
    }

    var rawBitmap by remember(current.id) { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember(current.id) { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(false) }

    LaunchedEffect(current.id) {
        rawBitmap = runCatching {
            ImageProcessor.loadBitmapWithExif(current.rawFile, 1200)
        }.getOrNull()
    }

    LaunchedEffect(current.id, current.config, activeTab, compareOriginal) {
        if (activeTab != EditorToolTab.CROP && !compareOriginal) {
            isRendering = true
            val raw = rawBitmap?.takeIf { !it.isRecycled }
                ?: runCatching { ImageProcessor.loadBitmapWithExif(current.rawFile, 1200) }.getOrNull()
            if (raw != null && !raw.isRecycled) {
                val out = runCatching {
                    CropEngine.processDocument(raw, current.config)
                }.getOrNull()
                if (out != null && !out.isRecycled) {
                    processedBitmap = out
                }
            }
            isRendering = false
        }
    }

    val displayedBitmap = when {
        activeTab == EditorToolTab.CROP -> rawBitmap?.takeIf { !it.isRecycled }
        compareOriginal -> rawBitmap?.takeIf { !it.isRecycled }
        else -> processedBitmap?.takeIf { !it.isRecycled } ?: rawBitmap?.takeIf { !it.isRecycled }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Top header: Back, Page indicator, Undo/Redo, Compare Original, Export
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSurface(
                shape = MScanRadii.PillShape,
                modifier = Modifier
                    .size(44.dp)
                    .pressScale(onClick = onBack)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MScanIcons.ArrowBack, "Back to camera", modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Scan editor",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Page ${safeIndex + 1} of ${pages.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Undo & Redo
            IconButton(
                enabled = undoStack.isNotEmpty(),
                onClick = {
                    val prev = undoStack.removeAt(undoStack.lastIndex)
                    redoStack.add(current.config)
                    onUpdateConfig(prev)
                },
                modifier = Modifier.size(40.dp).testTag("editor_undo_btn")
            ) {
                Icon(
                    imageVector = MScanIcons.ChevronLeft,
                    contentDescription = "Undo",
                    tint = if (undoStack.isNotEmpty()) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                enabled = redoStack.isNotEmpty(),
                onClick = {
                    val next = redoStack.removeAt(redoStack.lastIndex)
                    undoStack.add(current.config)
                    onUpdateConfig(next)
                },
                modifier = Modifier.size(40.dp).testTag("editor_redo_btn")
            ) {
                Icon(
                    imageVector = MScanIcons.ChevronRight,
                    contentDescription = "Redo",
                    tint = if (redoStack.isNotEmpty()) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.size(20.dp)
                )
            }

            // Compare Original vs Processed toggle (when not in Crop mode)
            if (activeTab != EditorToolTab.CROP) {
                Box(
                    modifier = Modifier
                        .height(36.dp)
                        .clip(MScanRadii.PillShape)
                        .background(if (compareOriginal) ext.selectedTint else ext.glassSurface)
                        .border(1.dp, ext.glassBorder, MScanRadii.PillShape)
                        .clickable { compareOriginal = !compareOriginal }
                        .padding(horizontal = 10.dp)
                        .testTag("editor_compare_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (compareOriginal) "Original" else "Compare",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (compareOriginal) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.width(6.dp))
            }

            Button(
                onClick = { showExportDialog = true },
                enabled = exportProgress == null,
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ext.actionAccent,
                    contentColor = ext.onActionAccent
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(42.dp)
                    .testTag("editor_export_open_btn")
            ) {
                Text("Export", style = MaterialTheme.typography.labelLarge)
            }
        }

        // Module 6: Non-blocking Quality Assistant Warning Banner (always allows manual override)
        val primaryWarning = current.qualityReport.primaryWarning
        if (primaryWarning != null && !dismissQualityBannerForId) {
            GlassSurface(
                shape = MScanRadii.SmallShape,
                borderColor = ext.warningAmber.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = MScanIcons.AlertCircle,
                        contentDescription = "Quality warning",
                        tint = ext.warningAmber,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = primaryWarning.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = primaryWarning.suggestion,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                    TextButton(onClick = onRetakeCurrent) {
                        Text("Rescan", color = ext.actionAccent, style = MaterialTheme.typography.labelMedium)
                    }
                    TextButton(onClick = { dismissQualityBannerForId = true }) {
                        Text("Keep", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // Main preview canvas + accurate CornerEditor mapped 1:1 to fitted bitmap rect
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = displayedBitmap
            if (bmp != null) {
                val imgAspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat()).coerceIn(0.3f, 3f)
                val boxAspect = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
                val fittedW = if (imgAspect > boxAspect) maxWidth else maxHeight * imgAspect
                val fittedH = if (imgAspect > boxAspect) maxWidth / imgAspect else maxHeight

                val fittedWPx = with(density) { fittedW.toPx() }.coerceAtLeast(1f)
                val fittedHPx = with(density) { fittedH.toPx() }.coerceAtLeast(1f)

                Box(
                    modifier = Modifier
                        .size(width = fittedW, height = fittedH)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(1.dp, ext.glassBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Scanned page preview",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (activeTab == EditorToolTab.CROP) {
                        CornerEditorOverlay(
                            quad = current.config.cropQuad,
                            widthPx = fittedWPx,
                            heightPx = fittedHPx,
                            accentColor = ext.actionAccent,
                            selectedColor = ext.selectedTint,
                            onQuadChanged = { newQuad ->
                                onUpdateConfig(current.config.copy(cropQuad = newQuad))
                            },
                            onDragCommitted = { startQuad ->
                                undoStack.add(current.config.copy(cropQuad = startQuad))
                                redoStack.clear()
                            }
                        )
                    } else if (!compareOriginal) {
                        // Render placed digital signatures & stamps on this page (draggable in Sign mode)
                        val pageOverlays = placedOverlays.filter { it.pageIndex == -1 || it.pageIndex == safeIndex }
                        pageOverlays.forEach { item ->
                            val isSel = item.id == selectedOverlayId && activeTab == EditorToolTab.SIGN
                            val itemW = fittedW * item.widthFraction.coerceIn(0.12f, 0.78f)
                            val aspect = item.bitmap.height.toFloat() / item.bitmap.width.coerceAtLeast(1).toFloat()
                            val itemH = itemW * aspect
                            val itemWPx = with(density) { itemW.toPx() }
                            val itemHPx = with(density) { itemH.toPx() }
                            val leftPx = (item.normalizedX * fittedWPx - itemWPx / 2f).roundToInt()
                            val topPx = (item.normalizedY * fittedHPx - itemHPx / 2f).roundToInt()
                            var liveItem by remember(item) { mutableStateOf(item) }

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(leftPx, topPx) }
                                    .size(width = itemW, height = itemH)
                                    .graphicsLayer {
                                        rotationZ = item.rotationDeg
                                        alpha = item.opacity
                                    }
                                    .then(
                                        if (isSel) {
                                            Modifier.border(1.8.dp, ext.actionAccent, RoundedCornerShape(6.dp))
                                        } else Modifier
                                    )
                                    .then(
                                        if (activeTab == EditorToolTab.SIGN) {
                                            Modifier.pointerInput(item.id, fittedWPx, fittedHPx) {
                                                detectDragGestures(
                                                    onDragStart = { selectedOverlayId = item.id },
                                                    onDrag = { change, drag ->
                                                        change.consume()
                                                        val nx = (liveItem.normalizedX + drag.x / fittedWPx).coerceIn(0.08f, 0.92f)
                                                        val ny = (liveItem.normalizedY + drag.y / fittedHPx).coerceIn(0.06f, 0.94f)
                                                        val next = liveItem.copy(normalizedX = nx, normalizedY = ny)
                                                        liveItem = next
                                                        val idx = placedOverlays.indexOfFirst { it.id == next.id }
                                                        if (idx >= 0) placedOverlays[idx] = next
                                                    }
                                                )
                                            }.clickable { selectedOverlayId = item.id }
                                        } else Modifier
                                    )
                            ) {
                                Image(
                                    bitmap = item.bitmap.asImageBitmap(),
                                    contentDescription = item.label,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    if (isRendering) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ext.actionAccent)
                        }
                    }

                    if (compareOriginal && activeTab != EditorToolTab.CROP) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(10.dp)
                                .clip(MScanRadii.PillShape)
                                .background(Color(0xB8111314))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Original", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            } else {
                CircularProgressIndicator(color = ext.actionAccent)
            }
        }

        // Bottom Glass Editor Panel (Crop / Filters / Adjust / Pages)
        GlassSurface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            strong = true,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Tool tabs row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditorToolTab.entries.forEach { tab ->
                        val active = activeTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(MScanRadii.PillShape)
                                .background(if (active) ext.selectedTint else ext.glassSurface)
                                .border(1.dp, if (active) ext.selectedTint else ext.glassBorder, MScanRadii.PillShape)
                                .clickable {
                                    activeTab = tab
                                    compareOriginal = false
                                }
                                .testTag("editor_tab_${tab.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                when (activeTab) {
                    EditorToolTab.CROP -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EditorPillButton(
                                label = "Auto detect",
                                icon = MScanIcons.Crop,
                                onClick = onAutoDetectCrop,
                                modifier = Modifier.weight(1f)
                            )
                            EditorPillButton(
                                label = "Full page",
                                icon = MScanIcons.Fullscreen,
                                onClick = {
                                    pushConfig(
                                        current.config.copy(
                                            cropQuad = NormalizedQuad(
                                                PointF(0f, 0f), PointF(1f, 0f),
                                                PointF(1f, 1f), PointF(0f, 1f)
                                            )
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            EditorPillButton(
                                label = "Rotate",
                                icon = MScanIcons.RotateRight,
                                onClick = {
                                    pushConfig(
                                        current.config.copy(
                                            rotationDegrees = (current.config.rotationDegrees + 90) % 360
                                        )
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    EditorToolTab.FILTERS -> {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ScanFilter.editorFilters) { filter ->
                                val selected = current.config.filter == filter ||
                                    (filter == ScanFilter.MAGIC_COLOR && current.config.filter == ScanFilter.ENHANCED)
                                Box(
                                    modifier = Modifier
                                        .height(42.dp)
                                        .clip(MScanRadii.PillShape)
                                        .background(if (selected) ext.selectedTint else ext.glassSurface)
                                        .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.PillShape)
                                        .pressScale { pushConfig(current.config.copy(filter = filter)) }
                                        .padding(horizontal = 16.dp)
                                        .testTag("editor_filter_${filter.name.lowercase()}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = filter.label,
                                        style = MaterialTheme.typography.labelMedium,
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
                                Text("Shadow correction", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "Normalize uneven lighting and shadows",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            MScanSpringSwitch(
                                checked = current.config.removeShadows,
                                onCheckedChange = { checked ->
                                    pushConfig(current.config.copy(removeShadows = checked))
                                },
                                labelDescription = "Shadow correction"
                            )
                        }

                        if (pages.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    onApplyFilterToAllPages(current.config.filter, current.config.removeShadows)
                                },
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("editor_apply_filter_all_btn")
                            ) {
                                Text("Apply ${current.config.filter.label} to all ${pages.size} pages")
                            }
                        }
                    }

                    EditorToolTab.ADJUST -> {
                        EditorSliderRow(
                            label = "Brightness",
                            value = current.config.brightness,
                            range = -50f..50f,
                            displayValue = "${current.config.brightness.toInt()}",
                            onValueChange = { onUpdateConfig(current.config.copy(brightness = it)) }
                        )
                        EditorSliderRow(
                            label = "Contrast",
                            value = current.config.contrast,
                            range = 0.6f..1.8f,
                            displayValue = "${(current.config.contrast * 100).toInt()}%",
                            onValueChange = { onUpdateConfig(current.config.copy(contrast = it)) }
                        )
                        EditorSliderRow(
                            label = "Sharpness",
                            value = current.config.sharpness,
                            range = 0f..1.2f,
                            displayValue = "${(current.config.sharpness * 100).toInt()}%",
                            onValueChange = { onUpdateConfig(current.config.copy(sharpness = it)) }
                        )
                    }

                    EditorToolTab.SIGN -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EditorPillButton(
                                label = "Add signature",
                                icon = MScanIcons.Edit,
                                onClick = { showSignatureDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_add_signature_btn")
                            )
                            EditorPillButton(
                                label = "Add stamp",
                                icon = MScanIcons.CheckCircle,
                                onClick = { showStampDialog = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("editor_add_stamp_btn")
                            )
                        }
                        val selOverlay = placedOverlays.firstOrNull { it.id == selectedOverlayId }
                        if (selOverlay != null) {
                            EditorSliderRow(
                                label = "Size",
                                value = selOverlay.widthFraction,
                                range = 0.14f..0.72f,
                                displayValue = "${(selOverlay.widthFraction * 100).toInt()}%",
                                onValueChange = { nextSize ->
                                    val idx = placedOverlays.indexOfFirst { it.id == selOverlay.id }
                                    if (idx >= 0) placedOverlays[idx] = selOverlay.copy(widthFraction = nextSize)
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (pages.size > 1) {
                                    OutlinedButton(
                                        onClick = {
                                            val idx = placedOverlays.indexOfFirst { it.id == selOverlay.id }
                                            if (idx >= 0) {
                                                val nextPage = if (selOverlay.pageIndex == -1) safeIndex else -1
                                                placedOverlays[idx] = selOverlay.copy(pageIndex = nextPage)
                                            }
                                        },
                                        shape = MScanRadii.PillShape,
                                        modifier = Modifier.weight(1f).height(40.dp)
                                    ) {
                                        Text(if (selOverlay.pageIndex == -1) "On all pages" else "Only page ${safeIndex + 1}")
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        placedOverlays.removeAll { it.id == selOverlay.id }
                                        selectedOverlayId = null
                                    },
                                    shape = MScanRadii.PillShape,
                                    modifier = Modifier.weight(1f).height(40.dp)
                                ) {
                                    Text("Remove", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        } else {
                            Text(
                                text = if (placedOverlays.isEmpty()) {
                                    "Add a signature or rubber stamp, then drag it anywhere on the page before exporting."
                                } else {
                                    "${placedOverlays.size} item(s) added — tap or drag on the page to resize or move."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    EditorToolTab.PAGES -> {
                        // PageManager thumbnail strip
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            itemsIndexed(pages, key = { _, p -> p.id }) { idx, draft ->
                                val isSel = idx == safeIndex
                                Box(
                                    modifier = Modifier
                                        .size(width = 52.dp, height = 66.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .border(
                                            width = if (isSel) 2.dp else 1.dp,
                                            color = if (isSel) ext.actionAccent else ext.glassBorder,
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

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            EditorPillButton(
                                label = "Camera",
                                icon = MScanIcons.Scan,
                                onClick = onAddAnotherPage,
                                modifier = Modifier.weight(1f)
                            )
                            EditorPillButton(
                                label = "Photo",
                                icon = MScanIcons.Image,
                                onClick = onImportMore,
                                modifier = Modifier.weight(1f)
                            )
                            EditorPillButton(
                                label = "Move <",
                                icon = MScanIcons.ChevronLeft,
                                enabled = safeIndex > 0,
                                onClick = { onMovePage(safeIndex, safeIndex - 1) },
                                modifier = Modifier.weight(1f)
                            )
                            EditorPillButton(
                                label = "Move >",
                                icon = MScanIcons.ChevronRight,
                                enabled = safeIndex < pages.lastIndex,
                                onClick = { onMovePage(safeIndex, safeIndex + 1) },
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onDeletePage,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Trash,
                                    contentDescription = "Delete page",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Module 9: ExportHandler Dialog (PDF + Page Size, JPG, PNG, Tags, Smart Naming, OCR, Progress + Cancel)
    if (showExportDialog || exportProgress != null) {
        ExportScanDialog(
            pageCount = pages.size,
            overlayCount = placedOverlays.size,
            availableTags = availableTags,
            isIdCardComposite = isIdCardComposite,
            onSuggestSmartName = onSuggestSmartName,
            exportProgress = exportProgress,
            onDismiss = { if (exportProgress == null) showExportDialog = false },
            onExport = { title, format, pageSize, autoOcr, tags ->
                onExport(title, format, pageSize, autoOcr, tags, placedOverlays.toList())
            },
            onCancelExport = {
                onCancelExport()
                showExportDialog = false
            }
        )
    }

    if (showSignatureDialog) {
        DigitalSignatureDialog(
            onDismiss = { showSignatureDialog = false },
            onSignatureReady = { bmp, label ->
                val item = PdfOverlayPlacement(
                    label = label,
                    bitmap = bmp,
                    pageIndex = safeIndex,
                    normalizedX = 0.72f,
                    normalizedY = 0.84f,
                    widthFraction = 0.34f,
                    isStamp = false
                )
                placedOverlays.add(item)
                selectedOverlayId = item.id
                showSignatureDialog = false
            }
        )
    }

    if (showStampDialog) {
        RubberStampDialog(
            onDismiss = { showStampDialog = false },
            onStampReady = { bmp, label ->
                val item = PdfOverlayPlacement(
                    label = label,
                    bitmap = bmp,
                    pageIndex = safeIndex,
                    normalizedX = 0.32f,
                    normalizedY = 0.24f,
                    widthFraction = 0.34f,
                    rotationDeg = -10f,
                    isStamp = true
                )
                placedOverlays.add(item)
                selectedOverlayId = item.id
                showStampDialog = false
            }
        )
    }
}

@Composable
private fun CornerEditorOverlay(
    quad: NormalizedQuad,
    widthPx: Float,
    heightPx: Float,
    accentColor: Color,
    selectedColor: Color,
    onQuadChanged: (NormalizedQuad) -> Unit,
    onDragCommitted: (startQuad: NormalizedQuad) -> Unit
) {
    var activeCorner by remember { mutableIntStateOf(-1) }
    var dragStartQuad by remember { mutableStateOf(quad) }
    var currentQuad by remember(quad) { mutableStateOf(quad) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(widthPx, heightPx) {
                detectDragGestures(
                    onDragStart = { start ->
                        dragStartQuad = currentQuad
                        val corners = listOf(
                            Offset(currentQuad.topLeft.x * widthPx, currentQuad.topLeft.y * heightPx),
                            Offset(currentQuad.topRight.x * widthPx, currentQuad.topRight.y * heightPx),
                            Offset(currentQuad.bottomRight.x * widthPx, currentQuad.bottomRight.y * heightPx),
                            Offset(currentQuad.bottomLeft.x * widthPx, currentQuad.bottomLeft.y * heightPx)
                        )
                        val nearest = corners.indices.minByOrNull { idx ->
                            hypot((corners[idx].x - start.x).toDouble(), (corners[idx].y - start.y).toDouble())
                        } ?: -1
                        val dist = if (nearest >= 0) {
                            hypot((corners[nearest].x - start.x).toDouble(), (corners[nearest].y - start.y).toDouble())
                        } else Double.MAX_VALUE
                        activeCorner = if (dist < 110.0) nearest else -1
                    },
                    onDragEnd = {
                        if (activeCorner >= 0) {
                            onDragCommitted(dragStartQuad)
                        }
                        activeCorner = -1
                    },
                    onDragCancel = { activeCorner = -1 },
                    onDrag = { change, dragAmount ->
                        if (activeCorner < 0) return@detectDragGestures
                        change.consume()
                        val dx = dragAmount.x / widthPx
                        val dy = dragAmount.y / heightPx
                        val q = currentQuad
                        val updated = when (activeCorner) {
                            0 -> q.copy(
                                topLeft = PointF(
                                    (q.topLeft.x + dx).coerceIn(0f, min(q.topRight.x - 0.1f, 0.9f)),
                                    (q.topLeft.y + dy).coerceIn(0f, min(q.bottomLeft.y - 0.1f, 0.9f))
                                )
                            )
                            1 -> q.copy(
                                topRight = PointF(
                                    (q.topRight.x + dx).coerceIn(q.topLeft.x + 0.1f, 1f),
                                    (q.topRight.y + dy).coerceIn(0f, min(q.bottomRight.y - 0.1f, 0.9f))
                                )
                            )
                            2 -> q.copy(
                                bottomRight = PointF(
                                    (q.bottomRight.x + dx).coerceIn(q.bottomLeft.x + 0.1f, 1f),
                                    (q.bottomRight.y + dy).coerceIn(q.topRight.y + 0.1f, 1f)
                                )
                            )
                            3 -> q.copy(
                                bottomLeft = PointF(
                                    (q.bottomLeft.x + dx).coerceIn(0f, min(q.bottomRight.x - 0.1f, 0.9f)),
                                    (q.bottomLeft.y + dy).coerceIn(q.topLeft.y + 0.1f, 1f)
                                )
                            )
                            else -> q
                        }
                        currentQuad = updated
                        onQuadChanged(updated)
                    }
                )
            }
    ) {
        val p1 = Offset(currentQuad.topLeft.x * size.width, currentQuad.topLeft.y * size.height)
        val p2 = Offset(currentQuad.topRight.x * size.width, currentQuad.topRight.y * size.height)
        val p3 = Offset(currentQuad.bottomRight.x * size.width, currentQuad.bottomRight.y * size.height)
        val p4 = Offset(currentQuad.bottomLeft.x * size.width, currentQuad.bottomLeft.y * size.height)

        val path = Path().apply {
            moveTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p3.x, p3.y)
            lineTo(p4.x, p4.y)
            close()
        }
        drawPath(path, color = selectedColor.copy(alpha = 0.14f))
        drawPath(path, color = accentColor, style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round))

        listOf(p1, p2, p3, p4).forEachIndexed { idx, pt ->
            val isDragging = idx == activeCorner
            val outerR = if (isDragging) 16.dp.toPx() else 12.dp.toPx()
            drawCircle(color = accentColor, radius = outerR, center = pt)
            drawCircle(color = Color.White, radius = outerR * 0.55f, center = pt)
        }
    }
}

@Composable
private fun EditorPillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val ext = LocalMScanColors.current
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(MScanRadii.SmallShape)
            .background(ext.glassSurface)
            .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
            .pressScale(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun EditorSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onValueChange: (Float) -> Unit
) {
    val ext = LocalMScanColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(72.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = ext.actionAccent,
                activeTrackColor = ext.actionAccent
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = displayValue,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp)
        )
    }
}

@Composable
private fun ExportScanDialog(
    pageCount: Int,
    overlayCount: Int = 0,
    availableTags: List<String>,
    isIdCardComposite: Boolean = false,
    onSuggestSmartName: (suspend () -> SmartNamingSuggestion?)? = null,
    exportProgress: ScanExportProgress?,
    onDismiss: () -> Unit,
    onExport: (title: String, format: DocumentFileType, pageSize: PdfPageSize, runAutoOcr: Boolean, tags: List<String>) -> Unit,
    onCancelExport: () -> Unit
) {
    val ext = LocalMScanColors.current
    val isKhmer = LocalAppLanguage.current == AppLanguage.KHMER
    val defaultTitle = remember(pageCount, isIdCardComposite) {
        if (isIdCardComposite) {
            "ID_Card_${SmartDocumentNamer.todayDateStamp()}"
        } else {
            val prefix = if (pageCount > 1) "MScan_Batch" else "MScan"
            "${prefix}_${java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())}"
        }
    }
    var docTitle by remember { mutableStateOf(defaultTitle) }
    var format by remember { mutableStateOf(DocumentFileType.PDF) }
    var pageSize by remember { mutableStateOf(PdfPageSize.A4) }
    var runAutoOcr by remember { mutableStateOf(true) }
    var selectedTags by remember {
        mutableStateOf<List<String>>(if (isIdCardComposite) listOf("ID", "Personal") else emptyList())
    }
    var smartSuggestion by remember {
        mutableStateOf<SmartNamingSuggestion?>(
            if (isIdCardComposite) {
                SmartDocumentNamer.suggestFromText("", pageCount = pageCount, isIdCardMode = true)
            } else null
        )
    }
    var isDetectingSmartName by remember {
        mutableStateOf(!isIdCardComposite && onSuggestSmartName != null && exportProgress == null)
    }
    var smartSuggestionApplied by remember { mutableStateOf(isIdCardComposite) }
    val latestSuggestCallback by rememberUpdatedState(onSuggestSmartName)

    // Run once when the Export dialog opens (never restart on exportProgress recompositions)
    LaunchedEffect(Unit) {
        val callback = latestSuggestCallback
        if (!isIdCardComposite && callback != null && exportProgress == null) {
            isDetectingSmartName = true
            val result = runCatching { callback.invoke() }.getOrNull()
            smartSuggestion = result
            isDetectingSmartName = false
        } else {
            isDetectingSmartName = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MScanRadii.CardShape,
        title = {
            Text(
                text = when {
                    exportProgress != null -> tr("Exporting scan...", "កំពុងរក្សាទុក...")
                    isIdCardComposite -> tr("Save ID Card A4 Sheet", "រក្សាទុកអត្តសញ្ញាណប័ណ្ណ A4")
                    pageCount > 1 -> tr("Export $pageCount-page batch", "រក្សាទុក $pageCount ទំព័រ")
                    else -> tr("Export scanned document", "រក្សាទុកឯកសារស្កេន")
                },
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            if (exportProgress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = exportProgress.stageLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LinearProgressIndicator(
                        progress = { exportProgress.fraction.coerceIn(0f, 1f) },
                        color = ext.actionAccent,
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(MScanRadii.PillShape)
                    )
                    Text(
                        text = "${(exportProgress.fraction * 100).toInt()}% complete",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (pageCount > 1 || overlayCount > 0 || isIdCardComposite) {
                        val summaryParts = buildList {
                            if (isIdCardComposite) {
                                add(tr("Front & Back combined on 1 print-ready A4 page", "មុខ-ក្រោយ ផ្គុំរួចលើ ១ ទំព័រ A4"))
                            }
                            if (pageCount > 1 && format == DocumentFileType.PDF) {
                                add("Combining $pageCount pages into 1 multi-page PDF")
                            }
                            if (overlayCount > 0 && format == DocumentFileType.PDF) {
                                add("$overlayCount signature/stamp overlay${if (overlayCount == 1) "" else "s"} attached")
                            }
                        }
                        if (summaryParts.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MScanRadii.SmallShape)
                                    .background(ext.selectedTint)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = summaryParts.joinToString(" • "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ext.onSelectedTint
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = docTitle,
                        onValueChange = {
                            docTitle = it
                            smartSuggestionApplied = false
                        },
                        label = { Text(tr("Document name", "ឈ្មោះឯកសារ")) },
                        singleLine = true,
                        shape = MScanRadii.SmallShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("export_doc_name_input")
                    )

                    // Auto Smart Naming & Tag Suggestions Banner
                    if (isDetectingSmartName) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MScanRadii.SmallShape)
                                .background(ext.glassSurface)
                                .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag("export_smart_name_loading"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ext.actionAccent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = tr("Detecting smart name & tags…", "កំពុងណែនាំឈ្មោះ និង Tag ស្វ័យប្រវត្តិ…"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (smartSuggestion != null && smartSuggestion!!.isConfidentMatch) {
                        val suggestion = smartSuggestion!!
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MScanRadii.SmallShape)
                                .background(ext.actionAccent.copy(alpha = 0.10f))
                                .border(1.dp, ext.actionAccent.copy(alpha = 0.32f), MScanRadii.SmallShape)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("export_smart_name_card"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = MScanIcons.Sparkle,
                                contentDescription = "Smart suggestion",
                                tint = ext.actionAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "Smart Name · ${suggestion.categoryEn}",
                                        "ឈ្មោះស្វ័យប្រវត្តិ · ${suggestion.categoryKm}"
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = ext.actionAccent
                                )
                                Text(
                                    text = suggestion.title,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (suggestion.suggestedTags.isNotEmpty()) {
                                    Text(
                                        text = tr("Tags: ", "Tag: ") + suggestion.suggestedTags.joinToString(", "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (smartSuggestionApplied) Color(0xFF10B981) else ext.actionAccent)
                                    .clickable {
                                        docTitle = suggestion.title
                                        if (suggestion.suggestedTags.isNotEmpty()) {
                                            selectedTags = (selectedTags + suggestion.suggestedTags).distinct()
                                        }
                                        smartSuggestionApplied = true
                                    }
                                    .padding(horizontal = 12.dp)
                                    .testTag("export_apply_smart_name_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (smartSuggestionApplied) {
                                        if (isKhmer) "បានប្រើ ✓" else "Applied ✓"
                                    } else {
                                        if (isKhmer) "ប្រើឈ្មោះនេះ" else "Apply"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Text("Export format", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(DocumentFileType.PDF, DocumentFileType.JPG, DocumentFileType.PNG).forEach { fmt ->
                            val selected = format == fmt
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                    .clickable { format = fmt },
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

                    if (format == DocumentFileType.PDF) {
                        Text("PDF page size", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PdfPageSize.entries.forEach { sz ->
                                val selected = pageSize == sz
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .background(if (selected) ext.selectedTint else ext.glassSurface)
                                        .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                        .clickable { pageSize = sz }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = sz.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    TagSelectorSection(
                        selectedTags = selectedTags,
                        availableTags = availableTags,
                        onTagsChanged = { selectedTags = it }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Extract OCR text", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "Index text for search and Ask AI",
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
            }
        },
        confirmButton = {
            if (exportProgress == null) {
                Button(
                    onClick = {
                        onExport(
                            docTitle.ifBlank { defaultTitle },
                            format,
                            pageSize,
                            runAutoOcr,
                            selectedTags
                        )
                    },
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Save $pageCount ${if (pageCount == 1) "page" else "pages"}")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = if (exportProgress != null) onCancelExport else onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text(if (exportProgress != null) "Cancel export" else "Cancel")
            }
        }
    )
}
