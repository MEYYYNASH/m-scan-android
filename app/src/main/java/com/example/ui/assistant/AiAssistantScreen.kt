package com.example.ui.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiModelOption
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.pressScale
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * AI Hub screen with a clean 2-level Docs architecture:
 * 1. Hub View (Docs list / Translate / Transcribe): pick any document cleanly from a list.
 * 2. Focused File Chat: tapping a file opens a dedicated full-screen chat for ONLY that file —
 *    zero other file chips or distractions, with isolated Room history, drafts, and background replies.
 */
@Composable
fun AiAssistantScreen(
    viewModel: MScanAppViewModel,
    initialDocumentId: Long?,
    initialTabKey: String = "docs",
    onBack: () -> Unit,
    onOpenOcr: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val chatState by viewModel.fileChatState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()

    var activeTabName by rememberSaveable(initialTabKey) {
        mutableStateOf(AiHubTab.fromKey(initialTabKey).name)
    }
    val activeTab = remember(activeTabName) {
        runCatching { AiHubTab.valueOf(activeTabName) }.getOrDefault(AiHubTab.DOCS)
    }

    // Apply explicit navigation target document once when launched directly from a PDF/scan
    var appliedInitialDocId by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(initialDocumentId) {
        if (initialDocumentId != null && appliedInitialDocId != initialDocumentId) {
            appliedInitialDocId = initialDocumentId
            viewModel.selectChatFile(ChatFileKey.forDocument(initialDocumentId))
        }
    }

    // Validate the currently open file chat (returns null if no file is opened or if it was deleted)
    val activeFileId = remember(
        chatState.selectedFileId,
        chatState.uploadedPayloads,
        chatState.analyzingUploadedFileId,
        chatState.uploadedErrors,
        activeDocs
    ) {
        val current = chatState.selectedFileId ?: return@remember null
        val isValidUploaded = current in chatState.uploadedPayloads ||
            current == chatState.analyzingUploadedFileId ||
            current in chatState.uploadedErrors
        val isValidLibraryDoc = activeDocs.any { ChatFileKey.forDocument(it.id) == current }
        if (isValidUploaded || isValidLibraryDoc) current else null
    }

    // Hydrate Room history whenever an opened file becomes active (e.g., after rotation or deep-link)
    LaunchedEffect(activeFileId) {
        if (activeFileId != null) {
            viewModel.selectChatFile(activeFileId)
        }
    }

    val isInsideFileChat = activeTab == AiHubTab.DOCS && activeFileId != null

    val selectedDoc = remember(activeDocs, activeFileId) {
        val docId = ChatFileKey.parseDocumentId(activeFileId)
        if (docId != null) activeDocs.firstOrNull { it.id == docId } else null
    }
    val selectedUploaded = remember(chatState.uploadedPayloads, activeFileId) {
        if (activeFileId != null) chatState.uploadedPayloads[activeFileId] else null
    }
    val activeFileName = selectedUploaded?.fileName ?: selectedDoc?.name
    val activeFileSubtitle = remember(selectedUploaded, selectedDoc, chatState.analyzingUploadedFileId, activeFileId) {
        when {
            activeFileId != null && chatState.analyzingUploadedFileId == activeFileId -> "Loading document…"
            selectedUploaded != null -> "Gemini AI · Uploaded file chat"
            selectedDoc != null && selectedDoc.ocrText.isNotBlank() -> "Gemini AI · Extracted text ready"
            selectedDoc != null -> "Gemini AI · Run OCR for best answers"
            else -> "Gemini AI · Focused document chat"
        }
    }
    val promptText = chatState.draftFor(activeFileId)
    val isActiveFileBusy = chatState.isAnswering(activeFileId)
    val hasBackgroundActivityElsewhere = remember(chatState.answeringFileIds, chatState.unreadFileIds, activeFileId) {
        val othersAnswering = chatState.answeringFileIds.any { it != activeFileId }
        val othersUnread = chatState.unreadFileIds.any { it != activeFileId }
        othersAnswering || othersUnread
    }

    val selectedModel = remember(prefs.aiModelId) { AiModelOption.fromStored(prefs.aiModelId) }
    val deepThinking = prefs.aiDeepThinking

    var modelMenuOpen by remember { mutableStateOf(false) }
    var isVoiceListening by remember { mutableStateOf(false) }
    var introPlayed by rememberSaveable { mutableStateOf(false) }

    val fileSuggestions = remember(activeFileName) {
        suggestionsForSelectedFile(activeFileName)
    }
    val filePlaceholders = remember(activeFileName) {
        placeholdersForSelectedFile(activeFileName)
    }

    fun exitFocusedFileChat() {
        modelMenuOpen = false
        viewModel.selectChatFile(null)
    }

    // Back priority: 1) close model menu, 2) return from focused file chat to Docs list
    BackHandler(enabled = modelMenuOpen || isInsideFileChat) {
        if (modelMenuOpen) {
            modelMenuOpen = false
        } else {
            exitFocusedFileChat()
        }
    }

    // Inline speech dictation scoped to the active file's composer draft
    val recognizerHolder = remember { mutableStateOf<SpeechRecognizer?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recognizerHolder.value?.destroy() }
            recognizerHolder.value = null
        }
    }

    fun stopDictation() {
        runCatching { recognizerHolder.value?.stopListening() }
        runCatching { recognizerHolder.value?.destroy() }
        recognizerHolder.value = null
        isVoiceListening = false
    }

    fun beginDictation() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            isVoiceListening = false
            return
        }
        val dictationFileId = activeFileId
        stopDictation()
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizerHolder.value = sr
        isVoiceListening = true
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() {
                isVoiceListening = false
            }
            override fun onError(error: Int) {
                stopDictation()
            }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (spoken.isNotBlank()) viewModel.updateChatDraft(dictationFileId, spoken)
                stopDictation()
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (partial.isNotBlank()) viewModel.updateChatDraft(dictationFileId, partial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val voiceIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        runCatching { sr.startListening(voiceIntent) }.onFailure { stopDictation() }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) beginDictation() else isVoiceListening = false
    }

    fun toggleVoiceInput() {
        if (isVoiceListening) {
            stopDictation()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) beginDictation() else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun sendCurrentPrompt() {
        val text = promptText.trim()
        val targetId = activeFileId ?: return
        if (text.isEmpty() || isActiveFileBusy) return
        modelMenuOpen = false
        if (ChatFileKey.isUploadedKey(targetId)) {
            viewModel.askAboutUploadedFile(text, uploadedFileId = targetId)
        } else {
            viewModel.askAiAboutDocument(selectedDoc, text)
        }
    }

    // One-time staggered rise-in animation on first load only
    val shouldAnimateIntro = !introPlayed && !reducedMotion
    LaunchedEffect(Unit) {
        if (!introPlayed) {
            delay(1050L)
            introPlayed = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to colors.bg1,
                    0.70f to colors.bg2,
                    1.0f to colors.bg2
                )
            )
    ) {
        AiHubAmbientBackdrop(
            primaryOrb = colors.blobPrimary,
            secondaryOrb = colors.blobSecondary,
            blobAlpha = colors.blobAlpha
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            val slideDistancePx = with(LocalDensity.current) { 36.dp.roundToPx() }
            AnimatedContent(
                targetState = isInsideFileChat,
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else if (targetState) {
                        // Entering focused single-file chat (slide in from right)
                        (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { slideDistancePx })
                            .togetherWith(
                                fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -slideDistancePx / 2 }
                            )
                    } else {
                        // Returning to Docs file list (slide in from left)
                        (fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -slideDistancePx / 2 })
                            .togetherWith(
                                fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                                    slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { slideDistancePx }
                            )
                    }
                },
                label = "ai_hub_level_transition"
            ) { inFocusedChat ->
                if (!inFocusedChat) {
                    // LEVEL 1: AI Hub (Docs File List | Translate | Transcribe)
                    Column(modifier = Modifier.fillMaxSize()) {
                        StaggeredIntroSlot(index = 0, active = shouldAnimateIntro) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .background(colors.card)
                                        .border(1.dp, colors.line, CircleShape)
                                        .pressScale(onClick = onBack)
                                        .semantics { contentDescription = "Back" }
                                        .testTag("ai_hub_back_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = AiHubIcons.Back,
                                        contentDescription = null,
                                        tint = colors.ink,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "AI Hub",
                                        style = AiHubType.title,
                                        color = colors.ink
                                    )
                                    Text(
                                        text = "Gemini AI · PDF & Office analyzer",
                                        style = AiHubType.subtitle,
                                        color = colors.sub
                                    )
                                }
                            }
                        }

                        StaggeredIntroSlot(index = 1, active = shouldAnimateIntro) {
                            AiSegmentedTabs(
                                activeTab = activeTab,
                                onSelectTab = { next ->
                                    modelMenuOpen = false
                                    activeTabName = next.name
                                }
                            )
                        }

                        if (!isOnline) {
                            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                                GlassOfflineBanner(
                                    message = "Offline. Connect to the internet to run Gemini AI."
                                )
                            }
                        }

                        StaggeredIntroSlot(
                            index = 2,
                            active = shouldAnimateIntro,
                            modifier = Modifier.weight(1f)
                        ) {
                            AiTabStage(
                                activeTab = activeTab,
                                modifier = Modifier.fillMaxSize()
                            ) { tab ->
                                when (tab) {
                                    AiHubTab.DOCS -> AiDocsFilePickerList(
                                        viewModel = viewModel,
                                        onOpenFileChat = { fileId ->
                                            modelMenuOpen = false
                                            viewModel.selectChatFile(fileId)
                                        }
                                    )
                                    AiHubTab.TRANSLATE -> TranslatePanel(
                                        viewModel = viewModel,
                                        onOpenSettings = onOpenSettings
                                    )
                                    AiHubTab.TRANSCRIBE -> TranscribePanel(
                                        viewModel = viewModel,
                                        onOpenSettings = onOpenSettings
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // LEVEL 2: Dedicated Focused Single-File Chat (ONLY this file on screen)
                    val openId = activeFileId
                    Column(modifier = Modifier.fillMaxSize()) {
                        FocusedFileChatHeader(
                            fileName = activeFileName ?: "Document",
                            subtitle = activeFileSubtitle,
                            hasMessages = chatState.messagesFor(openId).isNotEmpty(),
                            showRunOcrAction = selectedDoc != null && selectedDoc.ocrText.isBlank(),
                            hasBackgroundActivityElsewhere = hasBackgroundActivityElsewhere,
                            onBackToList = ::exitFocusedFileChat,
                            onRunOcr = { selectedDoc?.let { onOpenOcr(it.id) } },
                            onClearChatConfirmed = {
                                if (openId != null) viewModel.clearChatForFile(openId)
                            }
                        )

                        if (!isOnline) {
                            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                                GlassOfflineBanner(
                                    message = "Offline. Connect to the internet to run Gemini AI."
                                )
                            }
                        }

                        if (openId != null) {
                            FocusedFileChatThread(
                                fileId = openId,
                                doc = selectedDoc,
                                uploadedPayload = selectedUploaded,
                                messages = chatState.messagesFor(openId),
                                streamingAnswer = chatState.streamingFor(openId),
                                isAnswering = isActiveFileBusy,
                                isAnalyzingUpload = chatState.analyzingUploadedFileId == openId,
                                uploadError = chatState.uploadedErrors[openId],
                                deepThinking = deepThinking,
                                onSaveNote = { targetName, text ->
                                    val baseName = targetName.substringBeforeLast('.')
                                    viewModel.saveAiTextToLibrary("${baseName}_AI_Note", text)
                                },
                                onOpenOcr = onOpenOcr,
                                onOpenSettings = onOpenSettings,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp)
                        ) {
                            SuggestionChips(
                                visible = !isActiveFileBusy && openId != null,
                                suggestions = fileSuggestions,
                                onSelectSuggestion = { suggestion ->
                                    viewModel.updateChatDraft(openId, suggestion)
                                }
                            )
                            ChatComposer(
                                value = promptText,
                                onValueChange = { updated ->
                                    viewModel.updateChatDraft(openId, updated)
                                },
                                selectedModel = selectedModel,
                                modelMenuExpanded = modelMenuOpen,
                                onToggleModelMenu = { modelMenuOpen = !modelMenuOpen },
                                deepThinking = deepThinking,
                                onToggleDeep = { viewModel.setAiDeepThinking(!deepThinking) },
                                isBusy = isActiveFileBusy,
                                isListening = isVoiceListening,
                                onSend = ::sendCurrentPrompt,
                                onVoiceClick = ::toggleVoiceInput,
                                placeholders = filePlaceholders
                            )
                        }
                    }
                }
            }

            // Dismiss scrim + upward-anchored model picker popover
            if (modelMenuOpen && isInsideFileChat) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { modelMenuOpen = false }
                        )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp),
                contentAlignment = Alignment.BottomStart
            ) {
                ModelMenu(
                    expanded = modelMenuOpen && isInsideFileChat,
                    selectedModel = selectedModel,
                    onSelectModel = { picked ->
                        viewModel.setAiModel(picked)
                        scope.launch {
                            delay(if (reducedMotion) 0L else 180L)
                            modelMenuOpen = false
                        }
                    },
                    modifier = Modifier
                        .padding(start = 24.dp, bottom = 96.dp)
                )
            }
        }
    }
}

@Composable
private fun StaggeredIntroSlot(
    index: Int,
    active: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val risePx = with(LocalDensity.current) { 26.dp.toPx() }
    val progress = remember { Animatable(if (active) 0f else 1f) }
    LaunchedEffect(active) {
        if (active) {
            delay(index * 90L)
            progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        } else {
            progress.snapTo(1f)
        }
    }
    Box(
        modifier = modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * risePx
        }
    ) {
        content()
    }
}

@Composable
private fun AiHubAmbientBackdrop(
    primaryOrb: Color,
    secondaryOrb: Color,
    blobAlpha: Float
) {
    val reducedMotion = LocalReducedMotion.current
    val drift = if (reducedMotion) {
        0f
    } else {
        val infinite = rememberInfiniteTransition(label = "ai_backdrop_drift")
        val value by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(16_000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "orb_drift"
        )
        value
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val orbRadius = 210.dp.toPx()
        val dx = 54.dp.toPx() * drift
        val dy = 44.dp.toPx() * drift

        val firstCenter = Offset(x = -30.dp.toPx() + dx, y = 20.dp.toPx() + dy)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryOrb.copy(alpha = blobAlpha * 0.65f),
                    Color.Transparent
                ),
                center = firstCenter,
                radius = orbRadius * (1f + 0.14f * drift)
            ),
            radius = orbRadius * (1f + 0.14f * drift),
            center = firstCenter
        )

        val secondCenter = Offset(
            x = size.width + 20.dp.toPx() - dx,
            y = size.height - 130.dp.toPx() - dy
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryOrb.copy(alpha = blobAlpha * 0.65f),
                    Color.Transparent
                ),
                center = secondCenter,
                radius = orbRadius * (1.14f - 0.14f * drift)
            ),
            radius = orbRadius * (1.14f - 0.14f * drift),
            center = secondCenter
        )
    }
}
