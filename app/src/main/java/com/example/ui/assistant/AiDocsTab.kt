package com.example.ui.assistant

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiChatMessage
import com.example.core.database.DocumentFileType
import com.example.core.storage.DocumentStorageManager
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassAiProgressCard
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii

private val OFFICE_AND_PDF_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "text/csv",
    "image/*"
)

@Composable
fun AiDocsTab(
    viewModel: MScanAppViewModel,
    selectedDocId: Long?,
    onSelectDocId: (Long) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val uploadedState by viewModel.uploadedFileAiState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

    val selectedDoc = activeDocs.firstOrNull { it.id == selectedDocId }
    val isUsingUploadedFile = uploadedState.payload != null || uploadedState.isAnalyzing
    var questionInput by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.analyzeUploadedOfficeFile(uri)
        }
    }

    LaunchedEffect(selectedDoc?.id, selectedDoc?.ocrText, isOnline, isUsingUploadedFile) {
        if (!isUsingUploadedFile && selectedDoc != null) {
            viewModel.analyzeDocumentWithAi(selectedDoc)
        }
    }

    val activeMessages: List<AiChatMessage> = if (isUsingUploadedFile) {
        uploadedState.chatMessages
    } else {
        aiState.chatMessages
    }
    val activeStreaming = if (isUsingUploadedFile) uploadedState.streamingAnswer else aiState.streamingAnswer
    val activeAnswering = if (isUsingUploadedFile) uploadedState.isAnswering else aiState.isAnswering
    val activeTargetName = if (isUsingUploadedFile) {
        uploadedState.payload?.fileName ?: "uploaded file"
    } else {
        selectedDoc?.name ?: "document"
    }
    val canAsk = isOnline && !activeAnswering && (isUsingUploadedFile && uploadedState.payload != null || !isUsingUploadedFile && selectedDoc != null)

    fun submitQuestion(prompt: String) {
        if (!canAsk || prompt.isBlank()) return
        if (isUsingUploadedFile) {
            viewModel.askAboutUploadedFile(prompt)
        } else {
            selectedDoc?.let { viewModel.askAiAboutDocument(it, prompt) }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Upload Office / PDF file card
            item(key = "docs_upload_action") {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = false,
                    borderColor = ext.actionAccent.copy(alpha = 0.45f),
                    borderWidth = 1.1.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(ext.selectedTint),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.UploadFile,
                                contentDescription = "Upload Office or PDF file",
                                tint = ext.onSelectedTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Analyze PDF or Office file",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "PDF, DOCX, XLSX, PPTX, TXT up to 20 MB",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { filePicker.launch(OFFICE_AND_PDF_MIME_TYPES) },
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ext.actionAccent,
                                contentColor = ext.onActionAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("ai_upload_office_file_btn")
                        ) {
                            Text("Upload", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            // Library document switcher (and switch back from uploaded file)
            if (activeDocs.isNotEmpty()) {
                item(key = "docs_library_switcher") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (uploadedState.payload != null) {
                            item(key = "uploaded_chip") {
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(MScanRadii.PillShape)
                                        .background(ext.actionAccent)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Uploaded: ${uploadedState.payload?.fileName}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ext.onActionAccent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        items(activeDocs, key = { it.id }) { doc ->
                            val selected = !isUsingUploadedFile && doc.id == selectedDocId
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(
                                        1.dp,
                                        if (selected) Color.Transparent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale {
                                        viewModel.clearUploadedFileAnalysis()
                                        onSelectDocId(doc.id)
                                    }
                                    .padding(horizontal = 16.dp),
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

            // Active error card
            val errMsg = if (isUsingUploadedFile) uploadedState.error else aiState.error
            if (errMsg != null) {
                item(key = "docs_error") {
                    val needsSettings = errMsg.contains("App Check", ignoreCase = true) ||
                        errMsg.contains("API key", ignoreCase = true)
                    GlassErrorCard(
                        title = "AI analysis failed",
                        message = errMsg,
                        fixLabel = if (isUsingUploadedFile) "Dismiss" else "Retry",
                        onFix = {
                            if (isUsingUploadedFile) {
                                viewModel.clearUploadedFileAnalysis()
                            } else {
                                viewModel.clearAiDocsError()
                                selectedDoc?.let { viewModel.analyzeDocumentWithAi(it) }
                            }
                        },
                        secondaryLabel = if (needsSettings) "Open Settings" else null,
                        onSecondary = if (needsSettings) onOpenSettings else null
                    )
                }
            }

            // Main analysis card (either Uploaded Office/PDF File or Library Document)
            if (isUsingUploadedFile) {
                item(key = "uploaded_analysis_card") {
                    if (uploadedState.isAnalyzing) {
                        GlassAiProgressCard(
                            title = uploadedState.payload?.fileName?.let { "Analyzing $it" } ?: "Analyzing uploaded file",
                            progressFraction = uploadedState.progressFraction,
                            stageLabel = uploadedState.progressStage.ifBlank { "Processing document with Gemini AI..." },
                            icon = MScanIcons.Sparkle,
                            testTagPrefix = "ai_uploaded_progress"
                        )
                    } else {
                        val analysis = uploadedState.analysis
                        val payload = uploadedState.payload
                        if (analysis != null && payload != null) {
                            GlassSurface(
                                shape = MScanRadii.CardShape,
                                strong = true,
                                shadowElevation = 10.dp,
                                modifier = Modifier.fillMaxWidth()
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
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = analysis.fileName,
                                                style = MaterialTheme.typography.titleMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${analysis.documentType} · ${DocumentStorageManager.formatBytes(payload.sizeBytes)}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.clearUploadedFileAnalysis() },
                                            shape = MScanRadii.PillShape,
                                            modifier = Modifier.height(40.dp)
                                        ) { Text("Clear") }
                                    }

                                    AiSummaryTile(
                                        icon = MScanIcons.Sparkle,
                                        title = "Executive summary",
                                        value = analysis.summaryParagraph,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (analysis.keyPoints.isNotEmpty()) {
                                        AiSummaryTile(
                                            icon = MScanIcons.Notes,
                                            title = "Key takeaways",
                                            value = analysis.keyPoints.joinToString("\n") { "• $it" },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    if (analysis.structuredData.isNotEmpty()) {
                                        AiSummaryTile(
                                            icon = MScanIcons.Key,
                                            title = "Structured data & figures",
                                            value = analysis.structuredData.joinToString("\n") { "• $it" },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    if (analysis.importantDates.isNotEmpty()) {
                                        AiSummaryTile(
                                            icon = MScanIcons.History,
                                            title = "Important dates",
                                            value = analysis.importantDates.joinToString(", "),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            val exportText = buildString {
                                                appendLine("File: ${analysis.fileName}")
                                                appendLine("Type: ${analysis.documentType}")
                                                appendLine()
                                                appendLine("Summary:")
                                                appendLine(analysis.summaryParagraph)
                                                if (analysis.keyPoints.isNotEmpty()) {
                                                    appendLine()
                                                    appendLine("Key takeaways:")
                                                    analysis.keyPoints.forEach { appendLine("- $it") }
                                                }
                                                if (analysis.structuredData.isNotEmpty()) {
                                                    appendLine()
                                                    appendLine("Structured data:")
                                                    analysis.structuredData.forEach { appendLine("- $it") }
                                                }
                                                appendLine()
                                                appendLine("Notes: ${analysis.notes}")
                                            }
                                            viewModel.saveAiTextToLibrary(
                                                "${analysis.fileName.substringBeforeLast('.')}_AI_Analysis",
                                                exportText
                                            )
                                        },
                                        shape = MScanRadii.PillShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("ai_save_uploaded_analysis_btn")
                                    ) {
                                        Icon(MScanIcons.Save, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Save analysis to My Scans")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                item(key = "library_summary_card") {
                    if (selectedDoc == null) {
                        GlassEmptyState(
                            icon = MScanIcons.Sparkle,
                            title = "Upload a file or scan a document",
                            subtitle = "Tap Upload above to analyze any PDF, Word, Excel, or PowerPoint file with Gemini AI."
                        )
                    } else if (aiState.isLoadingSummary) {
                        GlassAiProgressCard(
                            title = "Analyzing ${selectedDoc.name}",
                            progressFraction = aiState.progressFraction,
                            stageLabel = aiState.progressStage.ifBlank { "Generating AI summary..." },
                            icon = MScanIcons.Sparkle,
                            testTagPrefix = "ai_doc_progress"
                        )
                    } else {
                        val summary = aiState.summary
                        GlassSurface(
                            shape = MScanRadii.CardShape,
                            strong = false,
                            shadowElevation = 10.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = selectedDoc.name,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (summary != null) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        AiSummaryTile(
                                            icon = MScanIcons.Profile,
                                            title = "Type",
                                            value = summary.documentType,
                                            modifier = Modifier.weight(1f)
                                        )
                                        AiSummaryTile(
                                            icon = MScanIcons.Key,
                                            title = "Keywords",
                                            value = summary.keywords.joinToString(", "),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    AiSummaryTile(
                                        icon = MScanIcons.Edit,
                                        title = "Summary & notes",
                                        value = summary.summaryParagraph.ifBlank { summary.notes },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Button(
                                        onClick = {
                                            val exportBody = buildString {
                                                appendLine("Document: ${selectedDoc.name}")
                                                appendLine("Type: ${summary.documentType}")
                                                appendLine("Keywords: ${summary.keywords.joinToString(", ")}")
                                                appendLine()
                                                appendLine(summary.summaryParagraph)
                                                appendLine()
                                                appendLine("Notes: ${summary.notes}")
                                            }
                                            viewModel.saveAiTextToLibrary(
                                                "${selectedDoc.name.substringBeforeLast('.')}_Summary",
                                                exportBody
                                            )
                                        },
                                        shape = MScanRadii.PillShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("ai_export_summary_btn")
                                    ) {
                                        Icon(MScanIcons.ImportFile, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Save summary notes")
                                    }
                                    if (selectedDoc.typeEnum != DocumentFileType.TXT) {
                                        OutlinedButton(
                                            onClick = { onOpenOcr(selectedDoc.id) },
                                            shape = MScanRadii.PillShape,
                                            border = BorderStroke(1.5.dp, ext.actionAccent),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ext.actionAccent),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("ai_run_ocr_btn")
                                        ) {
                                            Icon(MScanIcons.OcrText, null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Run OCR for better analysis")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Quick prompt chips
            if (isUsingUploadedFile || selectedDoc != null) {
                item(key = "docs_quick_prompts") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(
                            listOf(
                                "Summarize key points",
                                "Extract all dates and numbers",
                                "Translate summary to Khmer",
                                "List action items"
                            )
                        ) { prompt ->
                            Box(
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(ext.glassSurface)
                                    .border(1.dp, ext.glassBorder, MScanRadii.PillShape)
                                    .alpha(if (canAsk) 1f else 0.45f)
                                    .pressScale(enabled = canAsk) { submitQuestion(prompt) }
                                    .padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = prompt,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                items(activeMessages, key = { it.id }) { msg ->
                    ChatBubbleRow(isUser = msg.isUser, text = msg.text)
                }

                if (activeAnswering) {
                    item(key = "docs_streaming_bubble") {
                        if (activeStreaming.isNotBlank()) {
                            ChatBubbleRow(isUser = false, text = activeStreaming)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                GlassSurface(
                                    shape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 8.dp),
                                    strong = true
                                ) {
                                    AiTypingDots(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom floating glass input bar
        if (isUsingUploadedFile || selectedDoc != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp)
            ) {
                GlassSurface(
                    shape = MScanRadii.IslandShape,
                    strong = false,
                    borderColor = ext.actionAccent.copy(alpha = 0.50f),
                    borderWidth = 1.2.dp,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (canAsk || activeAnswering) 1f else 0.55f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (questionInput.isEmpty()) {
                                Text(
                                    text = if (isOnline) "Ask about $activeTargetName" else "Reconnect to ask Gemini AI",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = questionInput,
                                onValueChange = { questionInput = it },
                                enabled = canAsk,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(ext.actionAccent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (canAsk && questionInput.isNotBlank()) {
                                            submitQuestion(questionInput)
                                            questionInput = ""
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_chat_input_field")
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        val canSend = canAsk && questionInput.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .then(
                                    if (canSend) {
                                        Modifier.shadow(
                                            elevation = 10.dp,
                                            shape = CircleShape,
                                            ambientColor = ext.actionAccent.copy(alpha = 0.45f),
                                            spotColor = ext.actionAccent.copy(alpha = 0.45f)
                                        )
                                    } else Modifier
                                )
                                .clip(CircleShape)
                                .background(
                                    if (canSend) ext.actionAccent
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                                )
                                .pressScale(enabled = canSend) {
                                    submitQuestion(questionInput)
                                    questionInput = ""
                                }
                                .testTag("ai_send_question_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.Send,
                                contentDescription = "Send question",
                                tint = if (canSend) ext.onActionAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBubbleRow(isUser: Boolean, text: String) {
    val ext = LocalMScanColors.current
    val shape = if (isUser) {
        RoundedCornerShape(22.dp, 22.dp, 8.dp, 22.dp)
    } else {
        RoundedCornerShape(22.dp, 22.dp, 22.dp, 8.dp)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        GlassSurface(
            shape = shape,
            strong = !isUser,
            fillColor = if (isUser) ext.actionAccent else ext.glassSurfaceStrong,
            borderColor = if (isUser) Color.Transparent else ext.glassBorder,
            shadowElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(0.86f)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isUser) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }
}

@Composable
internal fun AiSummaryTile(
    icon: ImageVector,
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ext.glassEdge)
            .padding(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun AiTypingDots(modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    val ext = LocalMScanColors.current
    if (reducedMotion) {
        Text(
            text = "Thinking...",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
        )
        return
    }
    val transition = rememberInfiniteTransition(label = "ai_dots")
    val d1 by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(460), RepeatMode.Reverse), label = "d1")
    val d2 by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(460, delayMillis = 140), RepeatMode.Reverse), label = "d2")
    val d3 by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(460, delayMillis = 280), RepeatMode.Reverse), label = "d3")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(d1, d2, d3).forEach { t ->
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        translationY = -t * 9f
                        alpha = 1f - t * 0.45f
                    }
                    .clip(CircleShape)
                    .background(ext.navInactiveIcon)
            )
        }
    }
}
