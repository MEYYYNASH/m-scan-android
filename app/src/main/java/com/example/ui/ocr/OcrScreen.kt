package com.example.ui.ocr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiProgressMath
import com.example.core.database.DocumentFileType
import com.example.core.scanner.OcrAvailabilityStatus
import com.example.core.scanner.OcrLanguageCatalog
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassAiProgressCard
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.flow.flowOf
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OcrScreen(
    viewModel: MScanAppViewModel,
    initialDocumentId: Long?,
    onBack: () -> Unit,
    onOpenAi: (Long) -> Unit = {}
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val ocrEligibleDocs = remember(activeDocs) {
        activeDocs.filter { it.typeEnum in setOf(DocumentFileType.PDF, DocumentFileType.JPG, DocumentFileType.PNG) }
    }
    val ocrState by viewModel.ocrState.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val ext = LocalMScanColors.current

    var selectedDocId by remember(initialDocumentId, ocrEligibleDocs) {
        mutableStateOf(initialDocumentId ?: ocrEligibleDocs.firstOrNull()?.id)
    }
    val selectedDoc = ocrEligibleDocs.firstOrNull { it.id == selectedDocId }

    val ocrHistory by remember(selectedDoc?.id) {
        val docId = selectedDoc?.id
        if (docId != null) viewModel.observeOcrHistoryForDocument(docId) else flowOf(emptyList())
    }.collectAsStateWithLifecycle(initialValue = emptyList())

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
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassSurface(
                shape = MScanRadii.PillShape,
                strong = false,
                modifier = Modifier
                    .padding(start = 4.dp, end = 10.dp)
                    .size(44.dp)
                    .pressScale(onClick = onBack)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(MScanIcons.ArrowBack, "Back", modifier = Modifier.size(21.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("OCR text extraction", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "On-device ML Kit & Khmer AI Vision",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Choose document", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                if (ocrEligibleDocs.isEmpty()) {
                    Text(
                        text = "No PDF or image documents available yet. Scan or import one first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ocrEligibleDocs, key = { it.id }) { doc ->
                            val selected = doc.id == selectedDocId
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (selected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                    .pressScale { selectedDocId = doc.id }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = doc.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Recognition engine & script", style = MaterialTheme.typography.titleSmall)
                        OcrLanguageCatalog.languages.forEach { lang ->
                            val isSelected = selectedLang == lang.code
                            val isAiVision = lang.status == OcrAvailabilityStatus.AI_VISION
                            val aiVisionReady = isOnline
                            val badgeText = when {
                                lang.status == OcrAvailabilityStatus.READY -> lang.status.badgeLabel
                                isAiVision && aiVisionReady -> "AI Vision Ready"
                                isAiVision -> "Needs Internet"
                                else -> lang.status.badgeLabel
                            }
                            val badgeColor = when {
                                lang.status == OcrAvailabilityStatus.READY -> ext.verifiedGreen
                                isAiVision && aiVisionReady -> ext.verifiedGreen
                                isAiVision -> ext.warningAmber
                                else -> MaterialTheme.colorScheme.error
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (isSelected) ext.selectedTint else ext.glassSurface)
                                    .border(1.dp, if (isSelected) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                    .pressScale { selectedLang = lang.code }
                                    .padding(12.dp)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${lang.displayName} (${lang.nativeName})",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isSelected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = MScanRadii.SmallShape,
                                            color = badgeColor.copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = badgeText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = badgeColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = lang.engineNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isSelected) ext.onSelectedTint.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                val aiUnavailable = selectedLang == "km" && !isOnline
                val canRun = selectedDoc != null && !ocrState.isRunning && !aiUnavailable
                Button(
                    onClick = { selectedDoc?.let { viewModel.runOcrForDocument(it, selectedLang) } },
                    enabled = canRun,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("ocr_extract_button")
                ) {
                    if (ocrState.isRunning) {
                        val ocrPct = AiProgressMath.toPercent(ocrState.progressFraction)
                        Icon(MScanIcons.OcrText, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Extracting text ($ocrPct%)...")
                    } else {
                        Icon(MScanIcons.OcrText, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            when {
                                selectedLang == "km" && !isOnline -> "Connect to run Khmer OCR"
                                selectedLang == "km" -> "Extract Khmer & English text"
                                else -> "Extract text"
                            }
                        )
                    }
                }
            }

            if (ocrState.isRunning) {
                item(key = "ocr_progress_card") {
                    GlassAiProgressCard(
                        title = if (ocrState.languageCode == "km") "Khmer AI Vision OCR" else "Extracting document text",
                        progressFraction = ocrState.progressFraction,
                        stageLabel = ocrState.progressStage.ifBlank { "Processing pages..." },
                        icon = MScanIcons.OcrText,
                        testTagPrefix = "ocr_progress"
                    )
                }
            }

            ocrState.error?.let { err ->
                item {
                    GlassErrorCard(
                        title = "OCR failed",
                        message = err,
                        fixLabel = "Try again",
                        onFix = { selectedDoc?.let { viewModel.runOcrForDocument(it, selectedLang) } }
                    )
                }
            }

            // Rounded extracted-text card with bounded inner scroll so rounded corners never clip into sharp edges
            item {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Extracted text", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    enabled = editableText.isNotBlank(),
                                    onClick = {
                                        clipboard.setText(AnnotatedString(editableText))
                                        viewModel.postStatusMessage("Copied extracted text")
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(MScanIcons.Duplicate, "Copy all", modifier = Modifier.size(19.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .background(if (isEditing) ext.selectedTint else ext.glassSurface)
                                        .border(1.dp, if (isEditing) ext.selectedTint else ext.glassBorder, MScanRadii.SmallShape)
                                        .pressScale { isEditing = !isEditing }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (isEditing) "Done" else "Edit",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isEditing) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        if (isEditing) {
                            OutlinedTextField(
                                value = editableText,
                                onValueChange = { editableText = it },
                                minLines = 7,
                                maxLines = 14,
                                shape = MScanRadii.SmallShape,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else if (editableText.isBlank()) {
                            Text(
                                text = "No text extracted yet. Tap Extract text above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 120.dp, max = 360.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                                    .border(1.dp, ext.glassEdge, MScanRadii.SmallShape)
                                    .verticalScroll(rememberScrollState())
                                    .padding(14.dp)
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = editableText,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        // Ask AI directly with the extracted OCR text
                        Button(
                            onClick = {
                                val doc = selectedDoc ?: return@Button
                                viewModel.updateOcrDraftText(doc.id, editableText, selectedLang)
                                onOpenAi(doc.id)
                            },
                            enabled = selectedDoc != null && editableText.isNotBlank(),
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.selectedTint,
                                contentColor = ext.onSelectedTint
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ocr_ask_ai_button")
                        ) {
                            Icon(MScanIcons.Sparkle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Ask AI with OCR text", style = MaterialTheme.typography.labelLarge)
                        }

                        Spacer(Modifier.height(10.dp))

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val doc = selectedDoc ?: return@OutlinedButton
                                    viewModel.updateOcrDraftText(doc.id, editableText, selectedLang)
                                },
                                enabled = selectedDoc != null && editableText.isNotBlank() && !isBusy,
                                shape = MScanRadii.PillShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(MScanIcons.Save, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save index")
                            }
                            Button(
                                onClick = {
                                    val doc = selectedDoc ?: return@Button
                                    viewModel.exportOcrAsTxt(doc.name, editableText)
                                },
                                enabled = selectedDoc != null && editableText.isNotBlank() && !isBusy,
                                shape = MScanRadii.PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ext.actionAccent,
                                    contentColor = ext.onActionAccent
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("ocr_export_txt_button")
                            ) {
                                Text("Export TXT")
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        Button(
                            onClick = {
                                val doc = selectedDoc ?: return@Button
                                viewModel.exportScanAndOcrToPdf(
                                    doc = doc,
                                    ocrText = editableText,
                                    ocrLanguage = selectedLang,
                                    includeOcrTranscriptPages = true,
                                    onPdfReady = { pdfFile, _ ->
                                        context.startActivity(
                                            viewModel.storageManager.createShareIntent(
                                                file = pdfFile,
                                                mimeType = "application/pdf",
                                                title = "Share searchable PDF"
                                            )
                                        )
                                    }
                                )
                            },
                            enabled = selectedDoc != null && editableText.isNotBlank() && !isBusy,
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.actionAccent,
                                contentColor = ext.onActionAccent
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("ocr_share_pdf_button")
                        ) {
                            Icon(MScanIcons.Share, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create & share PDF (Scan + OCR)", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            if (selectedDoc != null && ocrHistory.isNotEmpty()) {
                item(key = "ocr_history_card") {
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        strong = false,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = MScanIcons.History,
                                        contentDescription = null,
                                        tint = ext.actionAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "OCR text history (${ocrHistory.size})",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                }
                                Text(
                                    text = "Saved in Room",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            val formatter = remember {
                                SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                            }
                            ocrHistory.take(10).forEach { entry ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MScanRadii.SmallShape)
                                        .background(ext.glassSurface)
                                        .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                                        .padding(12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${entry.engineName} • ${entry.languageCode.uppercase(Locale.US)}",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                color = ext.actionAccent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "${entry.characterCount} chars • ${formatter.format(Date(entry.createdAt))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = entry.extractedText.replace("\n", " "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                onClick = {
                                                    editableText = entry.extractedText
                                                    selectedLang = entry.languageCode
                                                    viewModel.restoreOcrHistory(selectedDoc.id, entry.id)
                                                },
                                                shape = MScanRadii.PillShape,
                                                modifier = Modifier.height(40.dp)
                                            ) {
                                                Text("Restore", style = MaterialTheme.typography.labelMedium)
                                            }
                                            OutlinedButton(
                                                onClick = { viewModel.deleteOcrHistoryEntry(entry.id) },
                                                shape = MScanRadii.PillShape,
                                                modifier = Modifier.height(40.dp)
                                            ) {
                                                Text(
                                                    "Remove",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
