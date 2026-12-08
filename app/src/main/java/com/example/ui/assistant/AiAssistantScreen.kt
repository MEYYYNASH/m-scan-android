package com.example.ui.assistant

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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

    val headerGradient = Brush.verticalGradient(
        colors = listOf(
            ext.selectedTint.copy(alpha = if (ext.isDark) 0.56f else 0.88f),
            Color.Transparent
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .navigationBarsPadding()
            .imePadding()
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // HTML .aihead lime-to-transparent header with circular glass back button & 84dp icon tile
            item(key = "ai_hero_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerGradient)
                        .statusBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassSurface(
                            shape = MScanRadii.PillShape,
                            strong = false,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .size(44.dp)
                                .pressScale(onClick = onBack)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "AI Document Assistant",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    GlassSurface(
                        shape = RoundedCornerShape(28.dp),
                        strong = true,
                        shadowElevation = 12.dp,
                        modifier = Modifier.size(84.dp)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (selectedDoc?.typeEnum) {
                                    DocumentFileType.PDF -> MScanIcons.Pdf
                                    DocumentFileType.JPG, DocumentFileType.PNG -> MScanIcons.Image
                                    DocumentFileType.TXT -> MScanIcons.Notes
                                    DocumentFileType.OTHER -> MScanIcons.Document
                                    null -> MScanIcons.Sparkle
                                },
                                contentDescription = "Document icon",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = selectedDoc?.name ?: "No document selected",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Notice banner when offline or missing API key (.notice)
            if (!isOnline) {
                item(key = "ai_offline_notice") {
                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                        GlassOfflineBanner(
                            message = "Running offline. Showing local on-device summary only."
                        )
                    }
                }
            } else if (!hasApiKey) {
                item(key = "ai_key_notice") {
                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(ext.actionAccent.copy(alpha = 0.12f))
                                .border(1.dp, ext.actionAccent.copy(alpha = 0.40f), RoundedCornerShape(22.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Info,
                                    contentDescription = "Info",
                                    tint = ext.actionAccent,
                                    modifier = Modifier.size(21.dp)
                                )
                                Text(
                                    text = "Preview mode: add your personal Gemini API key token in Settings for live answers. A local analysis is shown below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Button(
                                onClick = onOpenSettings,
                                shape = MScanRadii.PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ext.actionAccent,
                                    contentColor = ext.onActionAccent
                                ),
                                modifier = Modifier
                                    .height(44.dp)
                                    .testTag("ai_open_settings_key_btn")
                            ) {
                                Text("Add API key in settings", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            // Document switcher
            if (activeDocs.size > 1) {
                item(key = "ai_doc_switcher") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeDocs, key = { it.id }) { doc ->
                            val selected = doc.id == selectedDocId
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
                                    .pressScale { selectedDocId = doc.id }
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

            if (aiState.error != null) {
                item(key = "ai_error") {
                    Box(modifier = Modifier.padding(horizontal = 18.dp)) {
                        GlassErrorCard(
                            title = "AI request failed",
                            message = aiState.error ?: "Unable to reach Gemini.",
                            fixLabel = "Open settings",
                            onFix = onOpenSettings
                        )
                    }
                }
            }

            // Main AI summary glass card (.glass.card + .tiles + dark Export + orange-outlined Run OCR)
            item(key = "ai_summary_card") {
                Box(modifier = Modifier.padding(horizontal = 18.dp)) {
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
                            strong = false,
                            shadowElevation = 12.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(18.dp)) {
                                Text(
                                    text = "AI summary",
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                if (summary != null) {
                                    Spacer(Modifier.height(14.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        SummaryTile(
                                            icon = MScanIcons.Profile,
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
                                        icon = MScanIcons.Edit,
                                        title = "Notes",
                                        value = summary.summaryParagraph.ifBlank { summary.notes },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    Spacer(Modifier.height(14.dp))

                                    // Dark primary pill button matching HTML "Export summary notes"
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
                                            containerColor = MaterialTheme.colorScheme.onBackground,
                                            contentColor = MaterialTheme.colorScheme.background
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("ai_export_summary_btn")
                                    ) {
                                        Icon(MScanIcons.ImportFile, null, modifier = Modifier.size(19.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Export summary notes", style = MaterialTheme.typography.labelLarge)
                                    }

                                    if (selectedDoc.typeEnum != DocumentFileType.TXT) {
                                        Spacer(Modifier.height(10.dp))
                                        OutlinedButton(
                                            onClick = { onOpenOcr(selectedDoc.id) },
                                            shape = MScanRadii.PillShape,
                                            border = BorderStroke(1.5.dp, ext.actionAccent),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = ext.actionAccent
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .testTag("ai_run_ocr_btn")
                                        ) {
                                            Icon(MScanIcons.OcrText, null, modifier = Modifier.size(19.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text("Run OCR for better analysis", style = MaterialTheme.typography.labelLarge)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Swipeable question chips (.chips)
            if (selectedDoc != null) {
                item(key = "ai_chips") {
                    Column {
                        Text(
                            text = "Ask about this document",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 18.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(
                                listOf(
                                    "What is this document about?",
                                    "List the important dates.",
                                    "Summarize the key points.",
                                    "What action items appear here?"
                                )
                            ) { prompt ->
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(MScanRadii.PillShape)
                                        .background(ext.glassSurface)
                                        .border(1.dp, ext.glassBorder, MScanRadii.PillShape)
                                        .alpha(if (canUseLiveAi) 1f else 0.45f)
                                        .pressScale(enabled = canUseLiveAi && !aiState.isAnswering) {
                                            viewModel.askAiAboutDocument(selectedDoc, prompt)
                                        }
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
                }

                // Chat bubbles (.msg.me / .msg.bot)
                items(aiState.chatMessages, key = { it.id }) { msg ->
                    val bubbleShape = if (msg.isUser) {
                        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 8.dp)
                    } else {
                        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 8.dp, bottomEnd = 22.dp)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp),
                        horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                    ) {
                        GlassSurface(
                            shape = bubbleShape,
                            strong = !msg.isUser,
                            fillColor = if (msg.isUser) ext.actionAccent else ext.glassSurfaceStrong,
                            borderColor = if (msg.isUser) Color.Transparent else ext.glassBorder,
                            shadowElevation = 6.dp,
                            modifier = Modifier.fillMaxWidth(0.84f)
                        ) {
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (msg.isUser) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            )
                        }
                    }
                }

                // Typing indicator bubble while answering (.msg.bot.dots)
                if (aiState.isAnswering) {
                    item(key = "ai_typing") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp),
                            horizontalArrangement = Arrangement.Start
                        ) {
                            GlassSurface(
                                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 8.dp, bottomEnd = 22.dp),
                                strong = true,
                                shadowElevation = 6.dp
                            ) {
                                TypingIndicatorDots(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp))
                            }
                        }
                    }
                }
            }
        }

        // Orange-bordered floating glass input bar (.ask.glass)
        if (selectedDoc != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (liveAiDisabledReason != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MScanRadii.SmallShape)
                            .background(ext.glassSurface)
                            .border(1.dp, ext.glassBorder, MScanRadii.SmallShape)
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

                GlassSurface(
                    shape = MScanRadii.IslandShape,
                    strong = false,
                    borderColor = ext.actionAccent.copy(alpha = 0.50f),
                    borderWidth = 1.2.dp,
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (canUseLiveAi) 1f else 0.58f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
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
                                    text = if (canUseLiveAi) {
                                        "Ask a question about ${selectedDoc.name}"
                                    } else {
                                        "Add Gemini API key in Settings to chat"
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
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (canUseLiveAi && !aiState.isAnswering && questionInput.isNotBlank()) {
                                            viewModel.askAiAboutDocument(selectedDoc, questionInput)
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
                        val canSend = canUseLiveAi && !aiState.isAnswering && questionInput.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(46.dp)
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
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(ext.glassEdge)
            .padding(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
    val d1 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460), RepeatMode.Reverse),
        label = "d1"
    )
    val d2 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, delayMillis = 150), RepeatMode.Reverse),
        label = "d2"
    )
    val d3 by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, delayMillis = 300), RepeatMode.Reverse),
        label = "d3"
    )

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
                        translationY = -t * 10f
                        alpha = 1f - t * 0.5f
                    }
                    .clip(CircleShape)
                    .background(ext.navInactiveIcon)
            )
        }
    }
}
