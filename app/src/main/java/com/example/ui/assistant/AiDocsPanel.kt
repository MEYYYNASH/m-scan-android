package com.example.ui.assistant

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiChatMessage
import com.example.core.ai.UploadedDocumentPayload
import com.example.core.database.ChatFileSummary
import com.example.core.database.DocumentEntity
import com.example.ui.MScanAppViewModel
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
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

private data class DocsChatListItem(
    val fileId: String,
    val title: String,
    val badgeLabel: String,
    val previewLine: String,
    val messageCount: Int,
    val isAnswering: Boolean,
    val hasUnread: Boolean,
    val hasOcrText: Boolean,
    val sortTimestamp: Long,
    val testTag: String
)

/**
 * Clean Document Chats hub (Level 1 of Docs tab):
 * Shows a spacious, distraction-free list of your documents. Tapping any document opens
 * a dedicated single-file chat screen showing ONLY that file — never a cluttered chip strip.
 */
@Composable
fun AiDocsFilePickerList(
    viewModel: MScanAppViewModel,
    onOpenFileChat: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val chatState by viewModel.fileChatState.collectAsStateWithLifecycle()
    val chatSummaries by viewModel.chatSummaries.collectAsStateWithLifecycle()

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.analyzeUploadedOfficeFile(uri)
        }
    }

    val listItems = remember(activeDocs, chatState, chatSummaries) {
        val uploaded = chatState.uploadedPayloads.entries.map { (fileId, payload) ->
            val summary = chatSummaries[fileId]
            val inMemoryMessages = chatState.messagesFor(fileId)
            val msgCount = maxOf(summary?.messageCount ?: 0, inMemoryMessages.size)
            val lastText = inMemoryMessages.lastOrNull()?.text ?: summary?.lastMessageText
            val isAnswering = chatState.isAnswering(fileId)
            val hasUnread = fileId in chatState.unreadFileIds
            val ext = payload.fileName.substringAfterLast('.', "").uppercase().take(4).ifBlank { "FILE" }
            val preview = buildFilePreviewLine(
                isAnswering = isAnswering,
                hasUnread = hasUnread,
                lastMessageText = lastText,
                hasExtractedText = true,
                isUploaded = true
            )
            DocsChatListItem(
                fileId = fileId,
                title = payload.fileName,
                badgeLabel = ext,
                previewLine = preview,
                messageCount = msgCount,
                isAnswering = isAnswering,
                hasUnread = hasUnread,
                hasOcrText = true,
                sortTimestamp = summary?.lastMessageAt ?: Long.MAX_VALUE - 1L,
                testTag = "ai_file_row_uploaded_${fileId.hashCode()}"
            )
        }

        val library = activeDocs.map { doc ->
            val fileId = ChatFileKey.forDocument(doc.id)
            val summary = chatSummaries[fileId]
            val inMemoryMessages = chatState.messagesFor(fileId)
            val msgCount = maxOf(summary?.messageCount ?: 0, inMemoryMessages.size)
            val lastText = inMemoryMessages.lastOrNull()?.text ?: summary?.lastMessageText
            val isAnswering = chatState.isAnswering(fileId)
            val hasUnread = fileId in chatState.unreadFileIds
            val ext = doc.name.substringAfterLast('.', "").uppercase().take(4).ifBlank { doc.fileType.take(4) }
            val preview = buildFilePreviewLine(
                isAnswering = isAnswering,
                hasUnread = hasUnread,
                lastMessageText = lastText,
                hasExtractedText = doc.ocrText.isNotBlank(),
                isUploaded = false
            )
            DocsChatListItem(
                fileId = fileId,
                title = doc.name,
                badgeLabel = ext,
                previewLine = preview,
                messageCount = msgCount,
                isAnswering = isAnswering,
                hasUnread = hasUnread,
                hasOcrText = doc.ocrText.isNotBlank(),
                sortTimestamp = maxOf(summary?.lastMessageAt ?: 0L, doc.updatedAt),
                testTag = "ai_file_row_${doc.id}"
            )
        }

        (uploaded + library).sortedWith(
            compareByDescending<DocsChatListItem> { it.isAnswering || it.hasUnread }
                .thenByDescending { it.sortTimestamp }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Section header + Upload button
        item(key = "docs_hub_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Choose a document",
                        style = AiHubType.message.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
                        color = colors.ink
                    )
                    Text(
                        text = "Each file opens its own private AI chat",
                        style = AiHubType.subtitle.copy(fontSize = 12.5.sp),
                        color = colors.sub
                    )
                }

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
                            .background(colors.tealT)
                            .border(1.dp, colors.teal.copy(alpha = 0.45f), RoundedCornerShape(19.dp))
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
                            text = "Upload",
                            style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.tealD,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (listItems.isEmpty()) {
            item(key = "docs_hub_empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.line, RoundedCornerShape(24.dp))
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(colors.tealT),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AiHubIcons.Doc,
                            contentDescription = null,
                            tint = colors.tealD,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = "No documents yet",
                        style = AiHubType.title.copy(fontSize = 18.sp),
                        color = colors.ink
                    )
                    Text(
                        text = "Scan a document or upload a PDF, Word, Excel, or image file to start a dedicated AI chat for it.",
                        style = AiHubType.message.copy(fontSize = 14.sp),
                        color = colors.sub
                    )
                }
            }
        } else {
            items(listItems, key = { it.fileId }) { item ->
                DocumentChatRowCard(
                    item = item,
                    onClick = { onOpenFileChat(item.fileId) }
                )
            }
        }
    }
}

@Composable
private fun DocumentChatRowCard(
    item: DocsChatListItem,
    onClick: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val highlight = item.isAnswering || item.hasUnread

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(
                width = 1.dp,
                color = if (highlight) colors.teal.copy(alpha = 0.55f) else colors.line,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(item.testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // File type badge with live background/unread indicator
        Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.tealT),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = item.badgeLabel,
                    style = AiHubType.fileChip.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp
                    ),
                    color = colors.tealD,
                    maxLines = 1
                )
            }
            if (item.isAnswering) {
                Box(modifier = Modifier.align(Alignment.TopEnd)) {
                    PulsingStatusDot(color = colors.teal)
                }
            } else if (item.hasUnread) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(colors.teal)
                        .border(1.5.dp, colors.card, CircleShape)
                        .semantics { contentDescription = "Unread AI reply" }
                )
            }
        }

        // Document title + last message preview
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = item.title,
                style = AiHubType.message.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                ),
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.previewLine,
                style = AiHubType.subtitle.copy(
                    fontSize = 13.sp,
                    fontWeight = if (highlight) FontWeight.Medium else FontWeight.Normal
                ),
                color = if (highlight) colors.tealD else colors.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Message count pill (only when this file has chat history)
        if (item.messageCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.tealT)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = item.messageCount.toString(),
                    style = AiHubType.fileChip.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.tealD
                )
            }
        }

        Icon(
            imageVector = AiHubIcons.ChevronRight,
            contentDescription = "Open chat for ${item.title}",
            tint = colors.sub,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Focused Single-File Chat Header (Level 2 of Docs tab):
 * Shows ONLY the opened file's title, status, a Back button to return to the Docs list,
 * and a clean top-right menu for "Clear chat" (and "Run OCR" when helpful).
 * Zero other files are shown on screen.
 */
@Composable
fun FocusedFileChatHeader(
    fileName: String,
    subtitle: String,
    hasMessages: Boolean,
    showRunOcrAction: Boolean,
    hasBackgroundActivityElsewhere: Boolean,
    onBackToList: () -> Unit,
    onRunOcr: () -> Unit,
    onClearChatConfirmed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    var menuExpanded by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Back to document list (with subtle badge only if another file has unread/active reply)
        Box(modifier = Modifier.size(48.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line, CircleShape)
                    .pressScale(onClick = onBackToList)
                    .semantics { contentDescription = "Back to documents" }
                    .testTag("ai_focused_chat_back_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AiHubIcons.Back,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(22.dp)
                )
            }
            if (hasBackgroundActivityElsewhere) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(colors.teal)
                        .border(2.dp, colors.bg1, CircleShape)
                        .semantics { contentDescription = "Activity in another document chat" }
                )
            }
        }

        // Focused single-file identity
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = fileName,
                style = AiHubType.title.copy(fontSize = 18.sp),
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("ai_focused_file_title")
            )
            Text(
                text = subtitle,
                style = AiHubType.subtitle.copy(fontSize = 12.5.sp),
                color = colors.sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Top-right More menu (Clear chat / Run OCR)
        Box {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line, CircleShape)
                    .pressScale(onClick = { menuExpanded = true })
                    .semantics { contentDescription = "Chat options for $fileName" }
                    .testTag("ai_focused_chat_menu_btn"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AiHubIcons.MoreVert,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp)
                )
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = colors.composerMenuBg
            ) {
                if (showRunOcrAction) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Run OCR",
                                style = AiHubType.fileChip.copy(fontWeight = FontWeight.Medium),
                                color = colors.ink
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = MScanIcons.OcrText,
                                contentDescription = null,
                                tint = colors.tealD,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRunOcr()
                        },
                        modifier = Modifier.testTag("ai_header_run_ocr_item")
                    )
                }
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
                        showClearConfirm = true
                    },
                    modifier = Modifier.testTag("ai_chip_clear_chat_item")
                )
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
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
                    text = "This removes all saved messages for \"$fileName\" only. Chats for your other files stay untouched.",
                    style = AiHubType.message,
                    color = colors.sub
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.testTag("ai_clear_chat_cancel_btn")
                ) {
                    Text("Cancel", color = colors.sub)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearChatConfirmed()
                    },
                    modifier = Modifier.testTag("ai_clear_chat_confirm_btn")
                ) {
                    Text("Clear chat", color = AiComposerListening, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

/**
 * Clean, distraction-free message thread scoped EXCLUSIVELY to [fileId].
 * Zero other files or chips are rendered here.
 */
@Composable
fun FocusedFileChatThread(
    fileId: String,
    doc: DocumentEntity?,
    uploadedPayload: UploadedDocumentPayload?,
    messages: List<AiChatMessage>,
    streamingAnswer: String,
    isAnswering: Boolean,
    liveStatusText: String? = null,
    isAnalyzingUpload: Boolean,
    uploadError: String?,
    deepThinking: Boolean,
    onSaveNote: (String, String) -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onRetryPrompt: (String) -> Unit = {},
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val clipboard = LocalClipboardManager.current
    val targetName = uploadedPayload?.fileName ?: doc?.name ?: "this document"

    // Scroll to the last message when opening this file's chat or receiving new chunks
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
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Greeting ONLY when this file has no saved chat history yet
        if (messages.isEmpty() && !isAnswering) {
            item(key = "greeting_$fileId") {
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
                        "Ask me anything about this document."
                }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(colors.tealT)
                                    .border(1.dp, colors.teal.copy(alpha = 0.55f), CircleShape)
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
            item(key = "upload_err_$fileId") {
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

        // Only THIS file's messages
        items(messages, key = { "${fileId}_${it.id}" }) { msg ->
            val badgeLabel = remember(msg.modelName, msg.isUser) {
                if (msg.isUser || msg.modelName.isBlank()) {
                    null
                } else if (msg.modelName.contains("(auto)", ignoreCase = true) ||
                    msg.modelName.contains("Offline", ignoreCase = true)
                ) {
                    msg.modelName
                } else {
                    null
                }
            }
            MessageBubble(
                text = msg.text,
                isUser = msg.isUser,
                animateEntrance = !msg.isFromHistory,
                showActions = !msg.isUser && !msg.isError,
                showSettingsAction = msg.showSettingsAction,
                showRetryAction = !msg.isUser && !msg.retryPrompt.isNullOrBlank() && !isAnswering,
                modelBadge = badgeLabel,
                onCopy = { clipboard.setText(AnnotatedString(msg.text)) },
                onSaveNote = { onSaveNote(targetName, msg.text) },
                onOpenSettings = onOpenSettings,
                onRetry = { msg.retryPrompt?.let(onRetryPrompt) }
            )
        }

        // Active thinking / streaming bubble for THIS file ONLY
        if (isAnswering) {
            item(key = "active_streaming_$fileId") {
                if (streamingAnswer.isBlank()) {
                    ThinkingStatusBubble(
                        fileName = targetName,
                        deepThinking = deepThinking,
                        liveStatusText = liveStatusText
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

private fun buildFilePreviewLine(
    isAnswering: Boolean,
    hasUnread: Boolean,
    lastMessageText: String?,
    hasExtractedText: Boolean,
    isUploaded: Boolean
): String {
    val cleanSnippet = lastMessageText
        ?.replace('\n', ' ')
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
        .orEmpty()
    return when {
        isAnswering -> "Gemini is replying…"
        hasUnread && cleanSnippet.isNotEmpty() -> "New reply · $cleanSnippet"
        hasUnread -> "New AI reply ready"
        cleanSnippet.isNotEmpty() -> cleanSnippet
        isUploaded -> "Uploaded file · Tap to chat"
        hasExtractedText -> "OCR text ready · Tap to chat"
        else -> "Tap to start a focused chat"
    }
}

@Composable
private fun PulsingStatusDot(color: Color) {
    val reducedMotion = LocalReducedMotion.current
    val pulse = if (reducedMotion) {
        1f
    } else {
        val infinite = rememberInfiniteTransition(label = "row_bg_answering_pulse")
        val value by infinite.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(650, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "row_dot_alpha"
        )
        value
    }
    Box(
        modifier = Modifier
            .size(9.dp)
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
