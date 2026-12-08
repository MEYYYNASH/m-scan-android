package com.example.ui.ocr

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
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentFileType
import com.example.core.scanner.OcrAvailabilityStatus
import com.example.core.scanner.OcrLanguageCatalog
import com.example.ui.MScanAppViewModel
import com.example.ui.theme.LocalMScanColors

@Composable
fun OcrScreen(
    viewModel: MScanAppViewModel,
    initialDocumentId: Long?,
    onBack: () -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val ocrEligibleDocs = remember(activeDocs) {
        activeDocs.filter { it.typeEnum in setOf(DocumentFileType.PDF, DocumentFileType.JPG, DocumentFileType.PNG) }
    }
    val ocrState by viewModel.ocrState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val ext = LocalMScanColors.current

    var selectedDocId by remember(initialDocumentId, ocrEligibleDocs) {
        mutableStateOf(initialDocumentId ?: ocrEligibleDocs.firstOrNull()?.id)
    }
    val selectedDoc = ocrEligibleDocs.firstOrNull { it.id == selectedDocId }

    var selectedLang by remember { mutableStateOf("en") }
    var editableText by remember(ocrState.extractedText, selectedDoc?.ocrText) {
        mutableStateOf(
            if (ocrState.documentId == selectedDoc?.id && ocrState.extractedText.isNotEmpty()) {
                ocrState.extractedText
            } else {
                selectedDoc?.ocrText.orEmpty()
            }
        )
    }
    var isEditing by remember { mutableStateOf(false) }

    LaunchedEffect(selectedDoc?.id) {
        editableText = selectedDoc?.ocrText.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("OCR Text Recognition", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold))
                Text(
                    "On-device Google ML Kit extraction",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Document Picker
            item {
                Text("1. Choose Scanned Document or Image", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                if (ocrEligibleDocs.isEmpty()) {
                    Text(
                        "No PDF or image documents available yet. Scan or import one first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ocrEligibleDocs, key = { it.id }) { doc ->
                            FilterChip(
                                selected = doc.id == selectedDocId,
                                onClick = { selectedDocId = doc.id },
                                label = { Text(doc.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }

            // Honest Language Availability Panel (English/Latin Ready vs Khmer ML Kit limitation)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Translate, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("2. Language Engine Availability", style = MaterialTheme.typography.titleSmall)
                        }
                        OcrLanguageCatalog.languages.forEach { lang ->
                            val isSelected = selectedLang == lang.code
                            val ready = lang.status == OcrAvailabilityStatus.READY
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else ext.cardSubtleSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedLang = lang.code }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "${lang.displayName} (${lang.nativeName})",
                                            style = MaterialTheme.typography.labelLarge,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = if (ready) ext.verifiedGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = lang.status.badgeLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (ready) ext.verifiedGreen else MaterialTheme.colorScheme.error,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = lang.engineNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Run OCR Button
            item {
                val canRun = selectedDoc != null && !ocrState.isRunning && selectedLang != "km"
                Button(
                    onClick = { selectedDoc?.let { viewModel.runOcrForDocument(it, selectedLang) } },
                    enabled = canRun,
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("ocr_extract_button")
                ) {
                    if (ocrState.isRunning) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(10.dp))
                        Text("Extracting Text…")
                    } else {
                        Icon(Icons.Filled.DocumentScanner, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (selectedLang == "km") "Khmer OCR Not Bundled Yet" else "Extract Text with ML Kit")
                    }
                }
            }

            ocrState.error?.let { err ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            err,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Extracted Text Display / Editor
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted Text", style = MaterialTheme.typography.titleMedium)
                            Row {
                                IconButton(
                                    enabled = editableText.isNotBlank(),
                                    onClick = {
                                        clipboard.setText(AnnotatedString(editableText))
                                        viewModel.postStatusMessage("Copied extracted text")
                                    }
                                ) { Icon(Icons.Filled.ContentCopy, "Copy All") }
                                FilterChip(
                                    selected = isEditing,
                                    onClick = { isEditing = !isEditing },
                                    label = { Text(if (isEditing) "Done Edit" else "Edit") }
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        if (isEditing) {
                            OutlinedTextField(
                                value = editableText,
                                onValueChange = { editableText = it },
                                minLines = 7,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (editableText.isBlank()) {
                            Text(
                                "No text extracted yet. Tap \"Extract Text with ML Kit\" above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            SelectionContainer {
                                Text(
                                    text = editableText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val doc = selectedDoc ?: return@OutlinedButton
                                    viewModel.updateOcrDraftText(doc.id, editableText, selectedLang)
                                },
                                enabled = selectedDoc != null && editableText.isNotBlank(),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.Save, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save Index")
                            }
                            Button(
                                onClick = {
                                    val doc = selectedDoc ?: return@Button
                                    viewModel.exportOcrAsTxt(doc.name, editableText)
                                },
                                enabled = selectedDoc != null && editableText.isNotBlank(),
                                shape = CircleShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Export TXT")
                            }
                        }
                    }
                }
            }
        }
    }
}
