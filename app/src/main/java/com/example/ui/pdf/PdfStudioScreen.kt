package com.example.ui.pdf

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.datastore.QualityPreset
import com.example.core.pdf.PdfAnnotationSpec
import com.example.core.pdf.PdfEditSpec
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.PdfOverlayPlacement
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.MScanIcons
import java.io.File

private enum class StudioTab(val key: String, val label: String) {
    SIGN_STAMP("sign", "Sign & Stamp"),
    CREATE("create", "Create PDF"),
    MERGE("merge", "Merge"),
    SPLIT("split", "Split"),
    EDIT("edit", "Edit Pages"),
    COMPRESS("compress", "Compress"),
    CONVERT("convert", "PDF to Img")
}

@Composable
fun PdfStudioScreen(
    viewModel: MScanAppViewModel,
    initialMode: String = "create",
    initialDocumentId: Long? = null,
    onBack: () -> Unit,
    onOpenDocument: (Long) -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val pdfDocs = remember(activeDocs) { activeDocs.filter { it.typeEnum == DocumentFileType.PDF } }
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()

    var selectedTab by remember(initialMode) {
        mutableStateOf(StudioTab.entries.firstOrNull { it.key == initialMode } ?: StudioTab.CREATE)
    }

    // Create PDF state
    var textPdfTitle by remember { mutableStateOf("") }
    var textPdfBody by remember { mutableStateOf("") }
    var imagesPdfTitle by remember { mutableStateOf("Photo_Pack") }
    var imagesPdfNotes by remember { mutableStateOf("") }
    val multiImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            viewModel.createPdfFromImageUris(
                uris = uris,
                title = imagesPdfTitle,
                recognizedText = imagesPdfNotes,
                onDone = onOpenDocument
            )
        }
    }

    // Merge state
    val mergeSelectedIds = remember { mutableStateListOf<Long>() }
    var mergeOutputTitle by remember { mutableStateOf("Merged_PDF") }

    // Single PDF selection shared across Split / Edit / Compress / Convert
    var targetDocId by remember(initialDocumentId, pdfDocs) {
        mutableStateOf(initialDocumentId ?: pdfDocs.firstOrNull()?.id)
    }
    val targetDoc: DocumentEntity? = pdfDocs.firstOrNull { it.id == targetDocId }

    // Split state
    var splitPageExpr by remember { mutableStateOf("1") }
    var splitTitle by remember { mutableStateOf("") }

    // Edit & Sign / Stamp state
    val pageOrder = remember { mutableStateListOf<Int>() }
    val pageRotations = remember { mutableStateMapOf<Int, Int>() }
    var watermarkText by remember { mutableStateOf("") }
    var annotationText by remember { mutableStateOf("") }
    var addPageNumbers by remember { mutableStateOf(true) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showStampDialog by remember { mutableStateOf(false) }
    val placedOverlays = remember { mutableStateListOf<PdfOverlayPlacement>() }
    var selectedOverlayId by remember { mutableStateOf<String?>(null) }
    var signPreviewPageIdx by remember { mutableIntStateOf(0) }
    var signPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var editOutputTitle by remember { mutableStateOf("") }
    var loadedDocPageCount by remember { mutableIntStateOf(0) }

    // Compress state
    var compressPreset by remember { mutableStateOf(QualityPreset.COMPACT) }

    // Convert state
    var exportAsPng by remember { mutableStateOf(false) }

    LaunchedEffect(targetDoc?.id) {
        val d = targetDoc ?: return@LaunchedEffect
        val count = PdfEngine.getPageCount(File(d.filePath)).coerceAtLeast(d.pageCount)
        loadedDocPageCount = count
        pageOrder.clear()
        pageOrder.addAll(0 until count)
        pageRotations.clear()
        placedOverlays.clear()
        selectedOverlayId = null
        signPreviewPageIdx = 0
        splitPageExpr = if (count > 1) "1-$count" else "1"
    }

    LaunchedEffect(targetDoc?.id, signPreviewPageIdx, loadedDocPageCount, selectedTab) {
        val d = targetDoc ?: run {
            signPreviewBitmap = null
            return@LaunchedEffect
        }
        if (selectedTab == StudioTab.SIGN_STAMP || selectedTab == StudioTab.EDIT) {
            val safeIdx = signPreviewPageIdx.coerceIn(0, (loadedDocPageCount - 1).coerceAtLeast(0))
            signPreviewBitmap = PdfEngine.renderPage(File(d.filePath), safeIdx, targetWidthPx = 900)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 10.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(com.example.ui.components.MScanIcons.ArrowBack, "Back", modifier = Modifier.size(21.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("PDF studio", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Create, merge, split, edit, sign, and compress PDFs",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        }

        // Tool Tabs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(StudioTab.entries) { tab ->
                FilterChip(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    label = { Text(tab.label) },
                    modifier = Modifier.testTag("pdf_tab_${tab.key}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selectedTab) {
                StudioTab.SIGN_STAMP -> {
                    item {
                        PdfTargetSelector(pdfDocs, targetDocId) { targetDocId = it }
                    }
                    if (targetDoc != null) {
                        item {
                            StudioSectionCard(title = "Digital Signature & Rubber Stamps") {
                                Text(
                                    text = "Draw, type, or reuse signatures and insert custom stamps. Drag directly on the page preview to position before exporting.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { showSignatureDialog = true },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("studio_add_signature_btn")
                                    ) {
                                        Icon(MScanIcons.Edit, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Signature")
                                    }
                                    OutlinedButton(
                                        onClick = { showStampDialog = true },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("studio_add_stamp_btn")
                                    ) {
                                        Icon(MScanIcons.CheckCircle, contentDescription = null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Stamp")
                                    }
                                }

                                if (loadedDocPageCount > 1) {
                                    Spacer(Modifier.height(12.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        OutlinedButton(
                                            enabled = signPreviewPageIdx > 0,
                                            onClick = { signPreviewPageIdx = (signPreviewPageIdx - 1).coerceAtLeast(0) },
                                            shape = CircleShape,
                                            modifier = Modifier.height(40.dp)
                                        ) { Text("Prev") }
                                        Text(
                                            text = "Page ${signPreviewPageIdx + 1} of $loadedDocPageCount",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        OutlinedButton(
                                            enabled = signPreviewPageIdx < loadedDocPageCount - 1,
                                            onClick = { signPreviewPageIdx = (signPreviewPageIdx + 1).coerceAtMost(loadedDocPageCount - 1) },
                                            shape = CircleShape,
                                            modifier = Modifier.height(40.dp)
                                        ) { Text("Next") }
                                    }
                                }

                                Spacer(Modifier.height(12.dp))

                                InteractiveOverlayPageCanvas(
                                    pageBitmap = signPreviewBitmap,
                                    pageIndex = signPreviewPageIdx,
                                    totalPages = loadedDocPageCount.coerceAtLeast(1),
                                    overlays = placedOverlays,
                                    selectedOverlayId = selectedOverlayId,
                                    onSelectOverlay = { selectedOverlayId = it },
                                    onUpdateOverlay = { updated ->
                                        val i = placedOverlays.indexOfFirst { it.id == updated.id }
                                        if (i >= 0) placedOverlays[i] = updated
                                    },
                                    onDeleteOverlay = { id ->
                                        placedOverlays.removeAll { it.id == id }
                                        if (selectedOverlayId == id) selectedOverlayId = null
                                    }
                                )

                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = editOutputTitle,
                                    onValueChange = { editOutputTitle = it },
                                    label = { Text("Exported PDF name (optional)") },
                                    placeholder = { Text("${targetDoc.name.substringBeforeLast('.')}_Signed") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        val title = editOutputTitle.ifBlank {
                                            "${targetDoc.name.substringBeforeLast('.')}_Signed"
                                        }
                                        viewModel.applyPdfEdits(
                                            doc = targetDoc,
                                            spec = PdfEditSpec(
                                                pageOrder = pageOrder.toList(),
                                                pageRotations = pageRotations.toMap(),
                                                overlays = placedOverlays.toList()
                                            ),
                                            outputTitle = title,
                                            onDone = onOpenDocument
                                        )
                                    },
                                    enabled = !isBusy && placedOverlays.isNotEmpty() && pageOrder.isNotEmpty(),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("studio_export_signed_pdf_btn")
                                ) {
                                    Text("Export Signed PDF (${placedOverlays.size} item${if (placedOverlays.size == 1) "" else "s"})")
                                }
                            }
                        }
                    }
                }

                StudioTab.CREATE -> {
                    item {
                        StudioSectionCard(title = "Images + OCR Text to PDF") {
                            OutlinedTextField(
                                value = imagesPdfTitle,
                                onValueChange = { imagesPdfTitle = it },
                                label = { Text("PDF File Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = imagesPdfNotes,
                                onValueChange = { imagesPdfNotes = it },
                                label = { Text("Recognized text / notes to embed (optional)") },
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    multiImagePicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                enabled = !isBusy,
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("studio_images_to_pdf_btn")
                            ) {
                                Icon(MScanIcons.Image, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Select Images & Build PDF")
                            }
                        }
                    }

                    item {
                        StudioSectionCard(title = "Text to PDF") {
                            OutlinedTextField(
                                value = textPdfTitle,
                                onValueChange = { textPdfTitle = it },
                                label = { Text("Document Title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = textPdfBody,
                                onValueChange = { textPdfBody = it },
                                label = { Text("Write or paste document text") },
                                minLines = 5,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    viewModel.createPdfFromText(
                                        title = textPdfTitle.ifBlank { "Notes_PDF" },
                                        text = textPdfBody,
                                        onDone = onOpenDocument
                                    )
                                },
                                enabled = !isBusy && textPdfBody.isNotBlank(),
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("studio_text_to_pdf_btn")
                            ) {
                                Icon(MScanIcons.Pdf, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Generate Validated PDF")
                            }
                        }
                    }
                }

                StudioTab.MERGE -> {
                    item {
                        StudioSectionCard(title = "Merge Multiple PDFs") {
                            if (pdfDocs.size < 2) {
                                Text(
                                    "You need at least 2 PDF files in your library to merge. Scan or import PDFs first.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                OutlinedTextField(
                                    value = mergeOutputTitle,
                                    onValueChange = { mergeOutputTitle = it },
                                    label = { Text("Merged Output Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                pdfDocs.forEach { doc ->
                                    val checked = doc.id in mergeSelectedIds
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (checked) mergeSelectedIds.remove(doc.id) else mergeSelectedIds.add(doc.id)
                                            }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(checked = checked, onCheckedChange = {
                                            if (it) mergeSelectedIds.add(doc.id) else mergeSelectedIds.remove(doc.id)
                                        })
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${doc.pageCount}p • ${DocumentStorageManager.formatBytes(doc.fileSizeBytes)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        val chosen = mergeSelectedIds.mapNotNull { id -> pdfDocs.firstOrNull { it.id == id } }
                                        viewModel.mergePdfDocuments(chosen, mergeOutputTitle, onDone = onOpenDocument)
                                    },
                                    enabled = !isBusy && mergeSelectedIds.size >= 2,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Text("Merge ${mergeSelectedIds.size} PDFs")
                                }
                            }
                        }
                    }
                }

                StudioTab.SPLIT -> {
                    item {
                        PdfTargetSelector(pdfDocs, targetDocId) { targetDocId = it }
                    }
                    if (targetDoc != null) {
                        item {
                            StudioSectionCard(title = "Split / Extract Pages (${loadedDocPageCount}p total)") {
                                OutlinedTextField(
                                    value = splitPageExpr,
                                    onValueChange = { splitPageExpr = it },
                                    label = { Text("Pages to extract (e.g. 1-2, 4)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = splitTitle,
                                    onValueChange = { splitTitle = it },
                                    label = { Text("New PDF Name (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = {
                                        viewModel.splitPdfDocument(targetDoc, splitPageExpr, splitTitle, onDone = onOpenDocument)
                                    },
                                    enabled = !isBusy && splitPageExpr.isNotBlank(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Text("Extract Selected Pages")
                                }
                            }
                        }
                    }
                }

                StudioTab.EDIT -> {
                    item {
                        PdfTargetSelector(pdfDocs, targetDocId) { targetDocId = it }
                    }
                    if (targetDoc != null) {
                        item {
                            StudioSectionCard(title = "Reorder, Rotate & Delete Pages") {
                                pageOrder.forEachIndexed { idx, srcPageIdx ->
                                    val rot = pageRotations[srcPageIdx] ?: 0
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Page ${srcPageIdx + 1} ${if (rot != 0) "(${rot}°)" else ""}",
                                            style = MaterialTheme.typography.titleSmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            enabled = idx > 0,
                                            onClick = {
                                                val moved = pageOrder.removeAt(idx)
                                                pageOrder.add(idx - 1, moved)
                                            }
                                        ) { Icon(MScanIcons.ArrowUp, "Move Up", modifier = Modifier.size(20.dp)) }
                                        IconButton(
                                            enabled = idx < pageOrder.lastIndex,
                                            onClick = {
                                                val moved = pageOrder.removeAt(idx)
                                                pageOrder.add(idx + 1, moved)
                                            }
                                        ) { Icon(MScanIcons.ArrowDown, "Move Down", modifier = Modifier.size(20.dp)) }
                                        IconButton(onClick = {
                                            pageRotations[srcPageIdx] = (rot + 90) % 360
                                        }) { Icon(MScanIcons.RotateRight, "Rotate 90°", modifier = Modifier.size(20.dp)) }
                                        IconButton(
                                            enabled = pageOrder.size > 1,
                                            onClick = { pageOrder.removeAt(idx) }
                                        ) {
                                            Icon(MScanIcons.Trash, "Remove Page", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            StudioSectionCard(title = "Sign, Annotate, Watermark & Page Numbers") {
                                OutlinedTextField(
                                    value = watermarkText,
                                    onValueChange = { watermarkText = it },
                                    label = { Text("Watermark text (optional, e.g. CONFIDENTIAL)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = annotationText,
                                    onValueChange = { annotationText = it },
                                    label = { Text("Header note / annotation on Page 1 (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Stamp Page Numbers (1 / N)", style = MaterialTheme.typography.bodyMedium)
                                    Switch(checked = addPageNumbers, onCheckedChange = { addPageNumbers = it })
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { showSignatureDialog = true },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Icon(MScanIcons.Edit, null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Signature")
                                    }
                                    OutlinedButton(
                                        onClick = { showStampDialog = true },
                                        shape = CircleShape,
                                        modifier = Modifier.weight(1f).height(48.dp)
                                    ) {
                                        Icon(MScanIcons.CheckCircle, null, modifier = Modifier.size(17.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Add Stamp")
                                    }
                                }
                                if (placedOverlays.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "${placedOverlays.size} signature/stamp overlay(s) attached — switch to Sign & Stamp tab to drag position.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = editOutputTitle,
                                    onValueChange = { editOutputTitle = it },
                                    label = { Text("Save As Name (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(14.dp))
                                Button(
                                    onClick = {
                                        val annotations = if (annotationText.isNotBlank() && pageOrder.isNotEmpty()) {
                                            listOf(PdfAnnotationSpec(pageIndex = pageOrder.first(), text = annotationText))
                                        } else emptyList()
                                        viewModel.applyPdfEdits(
                                            doc = targetDoc,
                                            spec = PdfEditSpec(
                                                pageOrder = pageOrder.toList(),
                                                pageRotations = pageRotations.toMap(),
                                                watermarkText = watermarkText,
                                                addPageNumbers = addPageNumbers,
                                                overlays = placedOverlays.toList(),
                                                annotations = annotations
                                            ),
                                            outputTitle = editOutputTitle,
                                            onDone = onOpenDocument
                                        )
                                    },
                                    enabled = !isBusy && pageOrder.isNotEmpty(),
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(52.dp)
                                ) {
                                    Text("Export Edited PDF")
                                }
                            }
                        }
                    }
                }

                StudioTab.COMPRESS -> {
                    item {
                        PdfTargetSelector(pdfDocs, targetDocId) { targetDocId = it }
                    }
                    if (targetDoc != null) {
                        item {
                            StudioSectionCard(title = "Compress PDF") {
                                Text(
                                    "Current size: ${DocumentStorageManager.formatBytes(targetDoc.fileSizeBytes)}",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Spacer(Modifier.height(10.dp))
                                QualityPreset.entries.forEach { preset ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { compressPreset = preset }
                                            .padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilterChip(
                                            selected = compressPreset == preset,
                                            onClick = { compressPreset = preset },
                                            label = { Text(preset.label) }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { viewModel.compressPdfDocument(targetDoc, compressPreset, onDone = onOpenDocument) },
                                    enabled = !isBusy,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Text("Compress & Save New PDF")
                                }
                            }
                        }
                    }
                }

                StudioTab.CONVERT -> {
                    item {
                        PdfTargetSelector(pdfDocs, targetDocId) { targetDocId = it }
                    }
                    if (targetDoc != null) {
                        item {
                            StudioSectionCard(title = "Convert PDF Pages to Images") {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilterChip(
                                        selected = !exportAsPng,
                                        onClick = { exportAsPng = false },
                                        label = { Text("JPG (Compact)") }
                                    )
                                    FilterChip(
                                        selected = exportAsPng,
                                        onClick = { exportAsPng = true },
                                        label = { Text("PNG (Lossless)") }
                                    )
                                }
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { viewModel.convertPdfToImages(targetDoc, exportAsPng) },
                                    enabled = !isBusy,
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth().height(50.dp)
                                ) {
                                    Text("Export ${targetDoc.pageCount} Page(s) as ${if (exportAsPng) "PNG" else "JPG"}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSignatureDialog) {
        DigitalSignatureDialog(
            onDismiss = { showSignatureDialog = false },
            onSignatureReady = { bmp, label ->
                val placement = PdfOverlayPlacement(
                    label = label,
                    bitmap = bmp,
                    pageIndex = signPreviewPageIdx,
                    normalizedX = 0.72f,
                    normalizedY = 0.84f,
                    widthFraction = 0.34f,
                    isStamp = false
                )
                placedOverlays.add(placement)
                selectedOverlayId = placement.id
                showSignatureDialog = false
                viewModel.postStatusMessage("Signature added — drag to position")
            }
        )
    }

    if (showStampDialog) {
        RubberStampDialog(
            onDismiss = { showStampDialog = false },
            onStampReady = { bmp, label ->
                val placement = PdfOverlayPlacement(
                    label = label,
                    bitmap = bmp,
                    pageIndex = signPreviewPageIdx,
                    normalizedX = 0.30f,
                    normalizedY = 0.24f,
                    widthFraction = 0.34f,
                    rotationDeg = -10f,
                    isStamp = true
                )
                placedOverlays.add(placement)
                selectedOverlayId = placement.id
                showStampDialog = false
                viewModel.postStatusMessage("Stamp '$label' added — drag to position")
            }
        )
    }
}

@Composable
private fun PdfTargetSelector(
    pdfDocs: List<DocumentEntity>,
    selectedId: Long?,
    onSelect: (Long) -> Unit
) {
    StudioSectionCard(title = "Select PDF Document") {
        if (pdfDocs.isEmpty()) {
            Text(
                "No PDFs found in your library yet. Scan a document or create a PDF first.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(pdfDocs, key = { it.id }) { doc ->
                    FilterChip(
                        selected = doc.id == selectedId,
                        onClick = { onSelect(doc.id) },
                        label = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    }
}

@Composable
private fun StudioSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    com.example.ui.components.GlassSurface(
        shape = com.example.ui.theme.MScanRadii.CardShape,
        strong = true,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
