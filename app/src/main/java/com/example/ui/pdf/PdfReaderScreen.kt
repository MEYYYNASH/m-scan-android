package com.example.ui.pdf

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentFileType
import com.example.core.pdf.PdfEngine
import com.example.core.scanner.ImageProcessor
import com.example.ui.MScanAppViewModel
import java.io.File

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
    val context = LocalContext.current

    var pageCount by remember { mutableIntStateOf(1) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var txtContent by remember { mutableStateOf<String?>(null) }
    var isLoadingPage by remember { mutableStateOf(false) }
    var isFullScreen by remember { mutableStateOf(false) }
    var showInDocSearch by remember { mutableStateOf(false) }
    var inDocQuery by remember { mutableStateOf("") }

    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(doc?.mimeType ?: "application/pdf")
    ) { uri ->
        val d = doc
        if (uri != null && d != null) {
            viewModel.exportDocumentToUri(d, uri)
        }
    }

    LaunchedEffect(doc?.filePath, doc?.fileType) {
        val d = doc ?: return@LaunchedEffect
        val file = File(d.filePath)
        when (d.typeEnum) {
            DocumentFileType.PDF -> {
                pageCount = PdfEngine.getPageCount(file).coerceAtLeast(1)
                currentPage = 0
            }
            DocumentFileType.TXT -> {
                txtContent = runCatching { file.readText() }.getOrDefault("Unable to read text file.")
            }
            else -> {
                pageCount = 1
                currentPage = 0
            }
        }
    }

    LaunchedEffect(doc?.filePath, currentPage) {
        val d = doc ?: return@LaunchedEffect
        val file = File(d.filePath)
        if (d.typeEnum == DocumentFileType.TXT) return@LaunchedEffect
        isLoadingPage = true
        zoom = 1f
        offset = Offset.Zero
        pageBitmap = when (d.typeEnum) {
            DocumentFileType.PDF -> PdfEngine.renderPage(file, currentPage, targetWidthPx = 1400)
            DocumentFileType.JPG, DocumentFileType.PNG -> ImageProcessor.loadBitmapWithExif(file, maxDim = 1800)
            else -> null
        }
        isLoadingPage = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        if (!isFullScreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc?.name ?: "Document",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (doc?.typeEnum == DocumentFileType.PDF) {
                        Text(
                            text = "Page ${currentPage + 1} of $pageCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = { showInDocSearch = !showInDocSearch }) {
                    Icon(Icons.Filled.Search, "Search Text")
                }
                IconButton(onClick = { isFullScreen = true }) {
                    Icon(Icons.Filled.Fullscreen, "Full Screen")
                }
                IconButton(onClick = {
                    val d = doc ?: return@IconButton
                    val file = File(d.filePath)
                    if (file.exists()) {
                        context.startActivity(viewModel.storageManager.createShareIntent(file, d.mimeType))
                    }
                }) {
                    Icon(Icons.Filled.Share, "Share")
                }
            }
        }

        if (showInDocSearch && doc != null) {
            val ocr = doc!!.ocrText
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                OutlinedTextField(
                    value = inDocQuery,
                    onValueChange = { inDocQuery = it },
                    label = { Text("Search inside extracted text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (inDocQuery.isNotBlank()) {
                    val matches = Regex(Regex.escape(inDocQuery), RegexOption.IGNORE_CASE).findAll(ocr).count()
                    Text(
                        text = if (ocr.isBlank()) "Run OCR first to enable in-document text search."
                        else "$matches match(es) found in extracted text.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }

        // Main Document Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(if (isFullScreen) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val newZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                        zoom = newZoom
                        offset = if (newZoom > 1f) offset + pan else Offset.Zero
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            when {
                doc == null -> CircularProgressIndicator()
                doc!!.typeEnum == DocumentFileType.TXT -> {
                    Text(
                        text = txtContent.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    )
                }
                isLoadingPage -> CircularProgressIndicator()
                pageBitmap != null -> {
                    Image(
                        bitmap = pageBitmap!!.asImageBitmap(),
                        contentDescription = "Page ${currentPage + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                            .graphicsLayer(
                                scaleX = zoom,
                                scaleY = zoom,
                                translationX = offset.x,
                                translationY = offset.y
                            )
                    )
                }
                else -> Text("Unable to render this document file.")
            }

            if (isFullScreen) {
                IconButton(
                    onClick = { isFullScreen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(Icons.Filled.FullscreenExit, "Exit Full Screen", tint = Color.White)
                }
            }
        }

        if (!isFullScreen && doc != null) {
            // Page thumbnail/index selector for multi-page PDFs
            if (doc!!.typeEnum == DocumentFileType.PDF && pageCount > 1) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items((0 until pageCount).toList()) { idx ->
                        val active = idx == currentPage
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .size(width = 44.dp, height = 38.dp)
                                .border(
                                    1.dp,
                                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { currentPage = idx }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "${idx + 1}",
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Action Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    ReaderBottomAction(Icons.Filled.TextFields, "OCR", "reader_ocr_btn") {
                        onOpenOcr(doc!!.id)
                    }
                    ReaderBottomAction(Icons.Filled.AutoAwesome, "Ask AI", "reader_ai_btn") {
                        onOpenAi(doc!!.id)
                    }
                    if (doc!!.typeEnum == DocumentFileType.PDF) {
                        ReaderBottomAction(Icons.Filled.Edit, "Edit PDF", "reader_edit_btn") {
                            onOpenEditor(doc!!.id)
                        }
                    }
                    ReaderBottomAction(Icons.Filled.Download, "Export", "reader_export_btn") {
                        exportLauncher.launch(doc!!.name)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderBottomAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}
