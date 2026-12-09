package com.example.ui.assistant

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiChatMessage
import com.example.core.ai.UploadedDocumentPayload
import com.example.core.database.DocumentEntity
import com.example.ui.MScanAppViewModel
import com.example.ui.components.MScanIcons
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion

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
 * Per-file Docs tab:
 * - File chip bar keyed by stable fileId (doc:<dbId> or uri:<uri>), showing a pulsing dot while
 *   a background answer is still streaming on that chip, an unread dot when a background reply
 *   finished on another chip, and an overflow menu with "Clear chat" on the active chip.
 * - AnimatedContent message list keyed by fileId (160ms fade/slide out -> 300ms fade/slide in),
 *   showing ONLY the selected file's conversation history.
 */
@Composable
fun AiDocsPanel(
    viewModel: MScanAppViewModel,
    activeFileId: String?,
    onSelectFileId: (String) -> Unit,
    deepThinking: Boolean,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val clipboard = LocalClipboardManager.current

    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val chatState by viewModel.fileChatState.collectAsStateWithLifecycle()

    var pendingClearFileId by remember { mutableStateOf<String?>(null) }
    var pendingClearFileName by remember { mutableStateOf("") }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.analyzeUploadedOfficeFile(uri)
        }
    }

    val docsByFileId = remember(activeDocs) {
        activeDocs.associateBy { ChatFileKey.forDocument(it.id) }
    }
    val uploadedEntries = remember(chatState.uploadedPayloads) {
        chatState.uploadedPayloads.entries.toList()
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Horizontal per-file chip strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            // Uploaded ad-hoc files (each keyed by its unique URI)
            items(uploadedEntries, key = { it.key }) { (fileId, payload) ->
                val isSelected = activeFileId == fileId
                FileChipPill(
                    label = payload.fileName,
                    selected = isSelected,
                    isAnsweringInBackground = chatState.isAnswering(fileId) && !isSelected,
                    hasUnreadReply = chatState.hasUnread(fileId),
                    hasMessages = chatState.messagesFor(fileId).isNotEmpty(),
                    onClick = { onSelectFileId(fileId) },
                    onRequestClearChat = {
                        pendingClearFileId = fileId
                        pendingClearFileName = payload.fileName
                    },
                    testTag = "ai_file_chip_uploaded_${fileId.hashCode()}"
                )
            }

            // Library documents (each keyed by its stable Room database id)
            items(activeDocs, key = { ChatFileKey.forDocument(it.id) }) { doc ->
                val fileId = ChatFileKey.forDocument(doc.id)
                val isSelected = activeFileId == fileId
                FileChipPill(
                    label = doc.name,
                    selected = isSelected,
                    isAnsweringInBackground = chatState.isAnswering(fileId) && !isSelected,
                    hasUnreadReply = chatState.hasUnread(fileId),
                    hasMessages = chatState.messagesFor(fileId).isNotEmpty(),
                    onClick = { onSelectFileId(fileId) },
                    onRequestClearChat = {
                        pendingClearFileId = fileId
                        pendingClearFileName = doc.name
                    },
                    testTag = "ai_file_chip_${doc.id}"
                )
            }

            // Upload PDF / Office file pill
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

        // AnimatedContent per-file message stage keyed strictly by stable fileId
        val slidePx = with(LocalDensity.current) { 14.dp.roundToPx() }
        AnimatedContent(
            targetState = activeFileId,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clipToBounds(),
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val enter = fadeIn(
                        animationSpec = tween(durationMillis = 300, delayMillis = 160, easing = FastOutSlowInEasing)
                    ) + slideInVertically(
                        animationSpec = tween(durationMillis = 300, delayMillis = 160, easing = FastOutSlowInEasing),
                        initialOffsetY = { slidePx }
                    )
                    val exit = fadeOut(
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing)
                    ) + slideOutVertically(
                        animationSpec = tween(durationMillis = 160, easing = FastOutSlowInEasing),
                        targetOffsetY = { -slidePx / 2 }
                    )
                    enter togetherWith exit
                }
            },
            label = "per_file_chat_stage"
        ) { targetFileId ->
            val doc: DocumentEntity? = if (targetFileId != null) docsByFileId[targetFileId] else null
            val uploaded: UploadedDocumentPayload? = if (targetFileId != null) chatState.uploadedPayloads[targetFileId] else null
            val messages: List<AiChatMessage> = chatState.messagesFor(targetFileId)
            val streaming: String = chatState.streamingFor(targetFileId)
            val isAnswering: Boolean = chatState.isAnswering(targetFileId)
            val isAnalyzingUpload: Boolean = targetFileId != null && chatState.analyzingUploadedFileId == targetFileId
            val uploadError: String? = if (targetFileId != null) chatState.uploadedErrors[targetFileId] else null

            PerFileMessageList(
                fileId = targetFileId,
                doc = doc,
                uploadedPayload = uploaded,
                messages = messages,
                streamingAnswer = streaming,
                isAnswering = isAnswering,
                isAnalyzingUpload = isAnalyzingUpload,
                uploadError = uploadError,
                deepThinking = deepThinking,
                onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
                onSaveNote = { targetName, text ->
                    val baseName = targetName.substringBeforeLast('.')
                    viewModel.saveAiTextToLibrary("${baseName}_AI_Note", text)
                },
                onOpenOcr = onOpenOcr,
                onOpenSettings = onOpenSettings
            )
        }
    }

    // Confirmation dialog for clearing ONLY the current file's chat
    val clearId = pendingClearFileId
    if (clearId != null) {
        AlertDialog(
            onDismissRequest = { pendingClearFileId = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = colors.composerMenuBg,
            titleContentColor = colors.ink,
            textContentColor = colors.sub,
            title = {
                Text(
                    text = "Clear chat?",
                    style = AiHubType.title,
                    color = colors.ink
                )
            },
            text = {
                Text(
                    text = "This removes all saved messages for \"$pendingClearFileName\" only. Chats for your other files will stay untouched.",
                    style = AiHubType.message,
                    color = colors.sub
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingClearFileId = null },
                    modifier = Modifier.testTag("ai_clear_chat_cancel_btn")
                ) {
                    Text("Cancel", color = colors.sub)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearChatForFile(clearId)
                        pendingClearFileId = null
                    },
                    modifier = Modifier.testTag("ai_clear_chat_confirm_btn")
                ) {
                    Text("Clear chat", color = AiComposerListening, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun PerFileMessageList(
    fileId: String?,
    doc: DocumentEntity?,
    uploadedPayload: UploadedDocumentPayload?,
    messages: List<AiChatMessage>,
    streamingAnswer: String,
    isAnswering: Boolean,
    isAnalyzingUpload: Boolean,
    uploadError: String?,
    deepThinking: Boolean,
    onCopy: (String) -> Unit,
    onSaveNote: (String, String) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val listState = rememberLazyListState()
    val targetName = uploadedPayload?.fileName ?: doc?.name ?: "this document"

    // Scroll to last message when opening a file's chat or receiving new messages/chunks
    LaunchedEffect(fileId, messages.size, streamingAnswer.length, isAnswering) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) {
            if (messages.isNotEmpty() && !isAnswering && streamingAnswer.isEmpty()) {
                listState.scrollToItem(total - 1)
            } else {
                listState.animateScrollToItem(total - 1)
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Show greeting ONLY when this file has no saved chat history yet
        if (messages.isEmpty() && !isAnswering) {
            item(key = "greeting_${fileId.orEmpty()}") {
                val greetingText = when {
                    isAnalyzingUpload ->
                        "Loading $targetName…"
                    uploadedPayload != null ->
                        "Ask me anything about ${uploadedPayload.fileName}. The file is loaded and ready."
                    doc != null && doc.ocrText.isBlank() ->
                        "Ask me anything about ${doc.name}. Run OCR first for the best answers."
                    doc != null ->
                        "Ask me anything about ${doc.name}. I have the extracted text ready."
                    else ->
                        "Select or upload a file above to start a focused chat for that document."
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MessageBubble(
                        text = greetingText,
                        isUser = false,
                        animateEntrance = false,
                        showActions = false
                    )
                    if (doc != null && doc.ocrText.isBlank()) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) { onOpenOcr(doc.id) }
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
                                    text = "Run OCR on ${doc.name}",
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
        }

        if (uploadError != null) {
            item(key = "upload_err_${fileId.orEmpty()}") {
                val needsSettings = uploadError.contains("App Check", ignoreCase = true) ||
                    uploadError.contains("API key", ignoreCase = true) ||
                    uploadError.contains("Firebase AI is not initialized", ignoreCase = true)
                MessageBubble(
                    text = uploadError,
                    isUser = false,
                    animateEntrance = true,
                    showActions = false,
                    showSettingsAction = needsSettings,
                    onOpenSettings = onOpenSettings
                )
            }
        }

        // This file's isolated messages ONLY
        items(messages, key = { "${fileId.orEmpty()}_${it.id}" }) { msg ->
            MessageBubble(
                text = msg.text,
                isUser = msg.isUser,
                animateEntrance = !msg.isFromHistory,
                showActions = !msg.isUser && !msg.isError,
                showSettingsAction = msg.showSettingsAction,
                onCopy = { onCopy(msg.text) },
                onSaveNote = { onSaveNote(targetName, msg.text) },
                onOpenSettings = onOpenSettings
            )
        }

        // Thinking shimmer or live streaming bubble for THIS file ONLY
        if (isAnswering) {
            item(key = "active_streaming_${fileId.orEmpty()}") {
                if (streamingAnswer.isBlank()) {
                    ThinkingStatusBubble(
                        fileName = targetName,
                        deepThinking = deepThinking
                    )
                } else {
                    MessageBubble(
                        text = streamingAnswer,
                        isUser = false,
                        isStreaming = true,
                        animateEntrance = true
                    )
                }
            }
        }

        item(key = "thread_bottom_spacer") {
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun FileChipPill(
    label: String,
    selected: Boolean,
    isAnsweringInBackground: Boolean,
    hasUnreadReply: Boolean,
    hasMessages: Boolean,
    onClick: () -> Unit,
    onRequestClearChat: () -> Unit,
    testTag: String
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    var menuExpanded by remember { mutableStateOf(false) }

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
        modifier = Modifier.height(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(bg)
                .border(1.dp, borderColor, RoundedCornerShape(19.dp))
                .semantics { this.selected = selected }
                .clickable(
                    role = Role.Tab,
                    onClick = {
                        if (!selected) {
                            onClick()
                        } else {
                            menuExpanded = true
                        }
                    }
                )
                .padding(start = 14.dp, end = if (selected) 8.dp else 14.dp)
                .testTag(testTag),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isAnsweringInBackground) {
                PulsingChipDot(color = colors.teal)
            } else if (hasUnreadReply) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(colors.teal)
                        .semantics { contentDescription = "Unread AI reply" }
                )
            }

            Text(
                text = label,
                style = AiHubType.fileChip.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 190.dp)
            )

            if (selected) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { menuExpanded = true }
                        .semantics { contentDescription = "Chat options for $label" }
                        .testTag("ai_active_chip_menu_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AiHubIcons.MoreVert,
                        contentDescription = null,
                        tint = colors.tealD,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            shape = RoundedCornerShape(18.dp),
            containerColor = colors.composerMenuBg
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (hasMessages) "Clear chat" else "Chat is empty",
                        style = AiHubType.fileChip.copy(fontWeight = FontWeight.Medium),
                        color = if (hasMessages) AiComposerListening else colors.sub
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = AiHubIcons.Trash,
                        contentDescription = null,
                        tint = if (hasMessages) AiComposerListening else colors.sub,
                        modifier = Modifier.size(18.dp)
                    )
                },
                enabled = hasMessages,
                onClick = {
                    menuExpanded = false
                    onRequestClearChat()
                },
                modifier = Modifier.testTag("ai_chip_clear_chat_item")
            )
        }
    }
}

@Composable
private fun PulsingChipDot(color: androidx.compose.ui.graphics.Color) {
    val reducedMotion = LocalReducedMotion.current
    val pulse = if (reducedMotion) {
        1f
    } else {
        val infinite = rememberInfiniteTransition(label = "chip_bg_answering_pulse")
        val value by infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "chip_dot_alpha"
        )
        value
    }
    Box(
        modifier = Modifier
            .size(7.dp)
            .graphicsLayer {
                alpha = pulse
                val s = 0.85f + 0.30f * pulse
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(color)
            .semantics { contentDescription = "AI is answering in background" }
    )
}
