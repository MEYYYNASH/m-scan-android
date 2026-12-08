package com.example.ui.assistant

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.DocumentFileType
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.GlassSkeletonCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.StaggeredReveal
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii

@Composable
fun AiAssistantScreen(
    viewModel: MScanAppViewModel,
    initialDocumentId: Long?,
    onBack: () -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val ext = LocalMScanColors.current

    var selectedDocId by remember(initialDocumentId, activeDocs) {
        mutableStateOf(initialDocumentId ?: activeDocs.firstOrNull()?.id)
    }
    val selectedDoc = activeDocs.firstOrNull { it.id == selectedDocId }
    var questionInput by remember { mutableStateOf("") }

    val canUseLiveAi = hasApiKey && isOnline
    val liveAiDisabledReason = when {
        !isOnline -> "Live AI is unavailable while offline. Reconnect to ask questions."
        !hasApiKey -> "Live AI requires your Gemini API key token. Add it in Settings to enable Ask AI."
        else -> null
    }

    LaunchedEffect(selectedDoc?.id, selectedDoc?.ocrText, hasApiKey, isOnline) {
        selectedDoc?.let { viewModel.analyzeDocumentWithAi(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(top = 10.dp)
    ) {
        // Header with back button and file icon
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
                Icon(
                    imageVector = MScanIcons.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(21.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(MScanRadii.SmallShape)
                    .background(ext.selectedTint),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (selectedDoc?.typeEnum) {
                        DocumentFileType.PDF -> MScanIcons.Pdf
                        DocumentFileType.JPG, DocumentFileType.PNG -> MScanIcons.Image
                        else -> MScanIcons.Document
                    },
                    contentDescription = "Document icon",
                    tint = ext.onSelectedTint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Ask AI",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = selectedDoc?.name ?: "No document selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Notice when offline or missing API key
            if (!isOnline) {
                item(key = "ai_offline_notice") {
                    GlassOfflineBanner(
                        message = "Running offline. Showing local on-device summary only."
                    )
                }
            } else if (!hasApiKey) {
                item(key = "ai_key_notice") {
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        borderColor = ext.actionAccent.copy(alpha = 0.55f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = MScanIcons.Key,
                                    contentDescription = "API key required",
                                    tint = ext.actionAccent,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Running offline summary mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Add your personal Gemini API key token in Settings to enable live AI summaries and chat.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = onOpenSettings,
                                shape = MScanRadii.PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ext.actionAccent,
                                    contentColor = ext.onActionAccent
                                ),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("ai_open_settings_key_btn")
                            ) {
                                Text("Add API key in settings", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // Document switcher
            if (activeDocs.isNotEmpty()) {
                item(key = "ai_doc_switcher") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(activeDocs, key = { it.id }) { doc ->
                            val selected = doc.id == selectedDocId
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(MScanRadii.SmallShape)
                                    .background(if (selected) ext.selectedTint else ext.glassSurface)
                                    .border(
                                        1.dp,
                                        if (selected) ext.selectedTint else ext.glassBorder,
                                        MScanRadii.SmallShape
                                    )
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

            if (aiState.error != null) {
                item(key = "ai_error") {
                    GlassErrorCard(
                        title = "AI request failed",
                        message = aiState.error ?: "Unable to reach Gemini.",
                        fixLabel = "Open settings",
                        onFix = onOpenSettings
                    )
                }
            }

            // Main AI summary card with Type, Keywords, Notes tiles + Export & Run OCR buttons
            item(key = "ai_summary_card") {
                StaggeredReveal(index = 0) {
                    if (selectedDoc == null) {
                        GlassEmptyState(
                            icon = MScanIcons.Sparkle,
                            title = "No documents to analyze",
                            subtitle = "Scan or import a file first to inspect its structured summary and ask questions."
                        )
                    } else if (aiState.isLoadingSummary) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            GlassSkeletonCard(height = 120.dp)
                            GlassSkeletonCard(height = 84.dp)
                        }
                    } else {
                        val summary = aiState.summary
                        GlassSurface(
                            shape = MScanRadii.CardShape,
                            strong = true,
                            shadowElevation = 10.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(20.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "AI summary",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = MScanRadii.SmallShape,
                                        color = ext.selectedTint
                                    ) {
                                        Text(
                                            text = if (canUseLiveAi) "Live" else "Local",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.onSelectedTint,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (summary != null) {
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SummaryTile(
                                            icon = MScanIcons.Document,
                                            title = "Type",
                                            value = summary.documentType,
                                            modifier = Modifier.weight(1f)
                                        )
                                        SummaryTile(
                                            icon = MScanIcons.Key,
                                            title = "Keywords",
                                            value = summary.keywords.joinToString(", "),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    Spacer(Modifier.height(10.dp))

                                    SummaryTile(
                                        icon = MScanIcons.Notes,
                                        title = "Notes",
                                        value = summary.notes,
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(Modifier.height(12.dp))
                                    Text(
                                        text = summary.summaryParagraph,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Spacer(Modifier.height(16.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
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
                                                viewModel.exportOcrAsTxt(
                                                    "${selectedDoc.name.substringBeforeLast('.')}_summary",
                                                    exportBody
                                                )
                                            },
                                            shape = MScanRadii.PillShape,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = ext.actionAccent,
                                                contentColor = ext.onActionAccent
                                            ),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp)
                                                .testTag("ai_export_summary_btn")
                                        ) {
                                            Text("Export", style = MaterialTheme.typography.labelLarge)
                                        }

                                        if (selectedDoc.typeEnum != DocumentFileType.TXT) {
                                            OutlinedButton(
                                                onClick = { onOpenOcr(selectedDoc.id) },
                                                shape = MScanRadii.PillShape,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("ai_run_ocr_btn")
                                            ) {
                                                Text("Run OCR", style = MaterialTheme.typography.labelLarge)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Swipeable question chips
            if (selectedDoc != null) {
                item(key = "ai_chips") {
                    Column {
                        Text(
                            text = "Suggested questions",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                listOf(
                                    "What is this document about?",
                                    "List key dates and totals",
                                    "Summarize the main points",
                                    "What action items appear here?"
                                )
                            ) { prompt ->
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clip(MScanRadii.SmallShape)
                                        .background(ext.glassSurface)
                                        .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
                                        .alpha(if (canUseLiveAi) 1f else 0.45f)
                                        .pressScale(enabled = canUseLiveAi && !aiState.isAnswering) {
                                            viewModel.askAiAboutDocument(selectedDoc, prompt)
                                        }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prompt,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }

                // Chat bubbles
                items(aiState.chatMessages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        GlassSurface(
                            shape = MScanRadii.CardShape,
                            strong = !msg.isUser,
                            fillColor = if (msg.isUser) ext.actionAccent else null,
                            borderColor = if (msg.isUser) ext.actionAccent else null,
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth(0.86f)
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (msg.isUser) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                // Typing indicator bubble while answering
                if (aiState.isAnswering) {
                    item(key = "ai_typing") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            GlassSurface(
                                shape = MScanRadii.CardShape,
                                strong = true,
                                shadowElevation = 4.dp
                            ) {
                                TypingIndicatorDots(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
                            }
                        }
                    }
                }
            }
        }

        // Glass input bar — disabled with clear explanation whenever live AI is unavailable
        if (selectedDoc != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (liveAiDisabledReason != null) {
                    GlassSurface(
                        shape = MScanRadii.SmallShape,
                        shadowElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (!isOnline) MScanIcons.WifiOff else MScanIcons.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = liveAiDisabledReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                GlassSurface(
                    shape = MScanRadii.PillShape,
                    strong = true,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (canUseLiveAi) 1f else 0.58f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (questionInput.isEmpty()) {
                                Text(
                                    text = if (canUseLiveAi) {
                                        "Ask about ${selectedDoc.name}"
                                    } else {
                                        "Chat disabled until live AI is connected"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = questionInput,
                                onValueChange = { if (canUseLiveAi) questionInput = it },
                                enabled = canUseLiveAi && !aiState.isAnswering,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(ext.actionAccent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_chat_input_field")
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        val canSend = canUseLiveAi && !aiState.isAnswering && questionInput.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MScanRadii.PillShape)
                                .background(
                                    if (canSend) ext.actionAccent
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                                )
                                .pressScale(enabled = canSend) {
                                    viewModel.askAiAboutDocument(selectedDoc, questionInput)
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
private fun SummaryTile(
    icon: ImageVector,
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        shape = MScanRadii.SmallShape,
        shadowElevation = 2.dp,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TypingIndicatorDots(modifier: Modifier = Modifier) {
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

    val transition = rememberInfiniteTransition(label = "typing_dots")
    val a1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "d1"
    )
    val a2 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520, delayMillis = 160), RepeatMode.Reverse),
        label = "d2"
    )
    val a3 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(520, delayMillis = 320), RepeatMode.Reverse),
        label = "d3"
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(a1, a2, a3).forEach { alpha ->
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(ext.actionAccent.copy(alpha = alpha))
            )
        }
    }
}
