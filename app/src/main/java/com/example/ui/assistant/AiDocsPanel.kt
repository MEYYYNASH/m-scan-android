package com.example.ui.assistant

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiChatMessage
import com.example.core.database.DocumentEntity
import com.example.ui.MScanAppViewModel
import com.example.ui.components.MScanIcons
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.launch

private val DOCS_UPLOAD_MIMES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "text/plain",
    "text/csv",
    "image/*"
)

/**
 * Docs tab content: horizontal file chip bar + animated file-switch message thread.
 */
@Composable
fun AiDocsPanel(
    viewModel: MScanAppViewModel,
    selectedDoc: DocumentEntity?,
    onSelectDoc: (Long) -> Unit,
    deepThinking: Boolean,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val uploadedState by viewModel.uploadedFileAiState.collectAsStateWithLifecycle()

    val isUsingUploaded = uploadedState.payload != null || uploadedState.isAnalyzing
    val activeMessages: List<AiChatMessage> = if (isUsingUploaded) uploadedState.chatMessages else aiState.chatMessages
    val activeStreaming = if (isUsingUploaded) uploadedState.streamingAnswer else aiState.streamingAnswer
    val activeAnswering = if (isUsingUploaded) uploadedState.isAnswering else aiState.isAnswering
    val activeTargetName = if (isUsingUploaded) {
        uploadedState.payload?.fileName ?: "uploaded file"
    } else {
        selectedDoc?.name ?: "this document"
    }

    val threadAlpha = remember { Animatable(1f) }
    val threadSlideY = remember { Animatable(0f) }
    val slidePx = with(LocalDensity.current) { 10.dp.toPx() }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.analyzeUploadedOfficeFile(uri)
        }
    }

    fun switchToDoc(docId: Long) {
        if (activeAnswering) return
        if (!isUsingUploaded && selectedDoc?.id == docId) return
        scope.launch {
            if (!reducedMotion) {
                threadAlpha.animateTo(0f, tween(160))
            }
            viewModel.clearUploadedFileAnalysis()
            onSelectDoc(docId)
            viewModel.selectAiDocumentForChat(docId)
            if (!reducedMotion) {
                threadSlideY.snapTo(slidePx)
                launch { threadAlpha.animateTo(1f, tween(300)) }
                launch { threadSlideY.animateTo(0f, tween(300)) }
            }
        }
    }

    LaunchedEffect(activeMessages.size, activeStreaming.length, activeAnswering) {
        val totalItems = listState.layoutInfo.totalItemsCount
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Horizontal file chips row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            if (uploadedState.payload != null) {
                item(key = "chip_uploaded_file") {
                    FileChipPill(
                        label = uploadedState.payload?.fileName ?: "Uploaded file",
                        selected = true,
                        onClick = {},
                        testTag = "ai_file_chip_uploaded"
                    )
                }
            }
            items(activeDocs, key = { it.id }) { doc ->
                val isSelected = !isUsingUploaded && selectedDoc?.id == doc.id
                FileChipPill(
                    label = doc.name,
                    selected = isSelected,
                    onClick = { switchToDoc(doc.id) },
                    testTag = "ai_file_chip_${doc.id}"
                )
            }
            item(key = "chip_upload_new") {
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clickable(role = Role.Button) {
                            filePicker.launch(DOCS_UPLOAD_MIMES)
                        }
                        .testTag("ai_upload_office_file_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(19.dp))
                            .background(colors.card)
                            .border(1.dp, colors.line, RoundedCornerShape(19.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.UploadFile,
                            contentDescription = "Upload PDF or Office file",
                            tint = colors.tealD,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Upload file",
                            style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.tealD,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Scrollable chat message thread
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .graphicsLayer {
                    alpha = threadAlpha.value
                    translationY = threadSlideY.value
                },
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Welcome / loaded document greeting bubble
            item(key = "greeting_${selectedDoc?.id}_${uploadedState.payload?.fileName}") {
                val greetingText = when {
                    uploadedState.isAnalyzing ->
                        "Analyzing ${uploadedState.payload?.fileName ?: "your file"}…"
                    uploadedState.analysis != null -> {
                        val analysis = uploadedState.analysis!!
                        buildString {
                            append("Loaded ${analysis.fileName}. ")
                            append(analysis.summaryParagraph)
                        }
                    }
                    selectedDoc != null && selectedDoc.ocrText.isBlank() ->
                        "Ask me anything about ${selectedDoc.name}. Run OCR first for the best answers."
                    selectedDoc != null ->
                        "Ask me anything about ${selectedDoc.name}. I have the extracted text ready."
                    else ->
                        "Upload a PDF or Office file above, or ask me any question below to get started."
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageBubble(
                        text = greetingText,
                        isUser = false,
                        showActions = false
                    )
                    if (!isUsingUploaded && selectedDoc != null && selectedDoc.ocrText.isBlank()) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) { onOpenOcr(selectedDoc.id) }
                                .testTag("ai_run_ocr_shortcut_btn"),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.tealT)
                                    .border(1.dp, colors.teal, CircleShape)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.OcrText,
                                    contentDescription = "Run OCR",
                                    tint = colors.tealD,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Run OCR on ${selectedDoc.name}",
                                    style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.tealD,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Uploaded file error if analysis itself failed
            val uploadErr = uploadedState.error
            if (isUsingUploaded && uploadErr != null) {
                item(key = "upload_err_bubble") {
                    val needsSettings = uploadErr.contains("App Check", ignoreCase = true) ||
                        uploadErr.contains("API key", ignoreCase = true) ||
                        uploadErr.contains("Firebase AI is not initialized", ignoreCase = true)
                    MessageBubble(
                        text = uploadErr,
                        isUser = false,
                        showActions = false,
                        showSettingsAction = needsSettings,
                        onOpenSettings = onOpenSettings
                    )
                }
            }

            // Conversation messages
            items(activeMessages, key = { it.id }) { msg ->
                MessageBubble(
                    text = msg.text,
                    isUser = msg.isUser,
                    showActions = !msg.isUser && !msg.isError,
                    showSettingsAction = msg.showSettingsAction,
                    onCopy = { clipboard.setText(AnnotatedString(msg.text)) },
                    onSaveNote = {
                        val baseName = activeTargetName.substringBeforeLast('.')
                        viewModel.saveAiTextToLibrary("${baseName}_AI_Note", msg.text)
                    },
                    onOpenSettings = onOpenSettings
                )
            }

            // Thinking shimmer or live streaming bubble
            if (activeAnswering) {
                item(key = "active_streaming_row") {
                    if (activeStreaming.isBlank()) {
                        ThinkingStatusBubble(
                            fileName = activeTargetName,
                            deepThinking = deepThinking
                        )
                    } else {
                        MessageBubble(
                            text = activeStreaming,
                            isUser = false,
                            isStreaming = true
                        )
                    }
                }
            }

            item(key = "thread_bottom_spacer") {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun FileChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val bg by animateColorAsState(
        targetValue = if (selected) colors.tealT else colors.card,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "file_chip_bg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) colors.tealD else colors.ink,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "file_chip_fg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) colors.teal else colors.line,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "file_chip_border"
    )

    Box(
        modifier = Modifier
            .height(48.dp)
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(bg)
                .border(1.dp, borderColor, RoundedCornerShape(19.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = AiHubType.fileChip.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
