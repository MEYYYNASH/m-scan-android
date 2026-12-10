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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiModelHealthTracker
import com.example.core.ai.AiModelOption
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassOfflineBanner
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * AI Hub screen with warm peach glass blur aesthetics:
 * - Warm peach backdrop (#F9E2D3 -> #FBF1E9) with 3 softly blurred orange blobs (and matching dark mode)
 * - Level 1: AI Hub (clean Docs list / Translate / Transcribe)
 * - Level 2: Dedicated Focused Single-File Chat where messages scroll underneath a floating frosted-glass
 *   pill top bar (Haze 22dp blur, scroll shrink/grow, popping badge, busy shimmer) and floating frosted-glass
 *   bottom suggestion chips + composer (Deep 16-spark burst, floating glass model popover, Stop cancel).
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
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val activeDocs by viewModel.activeDocuments.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val chatState by viewModel.fileChatState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val configuredProviders by viewModel.configuredProviders.collectAsStateWithLifecycle()
    val savedApiKeys by viewModel.savedApiKeys.collectAsStateWithLifecycle()
    val keyCountByProvider = remember(savedApiKeys) {
        savedApiKeys.groupingBy { it.provider }.eachCount()
    }
    val uriHandler = LocalUriHandler.current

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

    // Hydrate Room history whenever an opened file becomes active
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
    val activeMessages = chatState.messagesFor(activeFileId)
    val replyCountBadge = remember(activeMessages) {
        activeMessages.count { !it.isUser && !it.isError }
    }
    val hasBackgroundActivityElsewhere = remember(chatState.answeringFileIds, chatState.unreadFileIds, activeFileId) {
        val othersAnswering = chatState.answeringFileIds.any { it != activeFileId }
        val othersUnread = chatState.unreadFileIds.any { it != activeFileId }
        othersAnswering || othersUnread
    }

    val selectedModel = remember(prefs.aiModelId, configuredProviders) {
        AiModelOption.resolveForProviders(prefs.aiModelId, configuredProviders)
    }
    val deepThinking = prefs.aiDeepThinking

    // Shared cycling busy status text for BOTH FloatingGlassTopBar and ChatComposer
    val busyPhases = remember(deepThinking) {
        if (deepThinking) {
            listOf("Thinking deeply…", "Searching document…", "Checking details…", "Preparing answer…")
        } else {
            listOf("Thinking…", "Searching document…", "Preparing answer…")
        }
    }
    var busyPhaseIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(isActiveFileBusy, deepThinking) {
        busyPhaseIndex = 0
        if (!isActiveFileBusy) return@LaunchedEffect
        while (true) {
            delay(1750L)
            busyPhaseIndex = (busyPhaseIndex + 1) % busyPhases.size
        }
    }
    val liveSwitchStatus = chatState.statusFor(activeFileId)
    val currentBusyStatus = liveSwitchStatus?.takeIf { it.isNotBlank() }
        ?: busyPhases[busyPhaseIndex.coerceIn(0, busyPhases.lastIndex)]
    val cooldownMap by AiModelHealthTracker.cooldownSnapshot.collectAsStateWithLifecycle()
    val coolingDownIds = remember(cooldownMap) { cooldownMap.keys }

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

    val hazeState = rememberHazeState()
    val slideDistancePx = with(density) { 36.dp.roundToPx() }
    val scrollShrinkThresholdPx = with(density) { 40.dp.roundToPx() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Shared warm peach gradient + 3 blurred orange ambient blobs as base Haze source
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState, zIndex = 0f)
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.bg1,
                        0.65f to colors.bg2,
                        1.0f to colors.bg2
                    )
                )
        ) {
            AiHubAmbientBackdrop(
                primaryOrb = colors.blobPrimary,
                secondaryOrb = colors.blobSecondary,
                tertiaryOrb = colors.blobTertiary,
                blobAlpha = colors.blobAlpha
            )
        }

        AnimatedContent(
            targetState = isInsideFileChat,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else if (targetState) {
                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                        slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { slideDistancePx })
                        .togetherWith(
                            fadeOut(tween(160, easing = FastOutSlowInEasing)) +
                                slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -slideDistancePx / 2 }
                        )
                } else {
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
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                    ) {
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
                                        .background(colors.glassButtonBg)
                                        .border(1.dp, colors.glassBorder, CircleShape)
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

                        if (!hasApiKey) {
                            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                                AiHubApiKeySetupCard(
                                    onGetFreeKey = {
                                        runCatching {
                                            uriHandler.openUri("https://aistudio.google.com/apikey")
                                        }
                                    },
                                    onOpenSettings = onOpenSettings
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
                }
            } else {
                // LEVEL 2: Dedicated Focused Single-File Chat with scrolling-under-glass architecture
                val openId = activeFileId
                val chatListState = rememberLazyListState()
                val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                // Track scroll direction & offset (>40dp down shrinks pill; scroll up / top grows back)
                val hasContentBeneath by remember(chatListState) {
                    derivedStateOf {
                        chatListState.firstVisibleItemIndex > 0 || chatListState.firstVisibleItemScrollOffset > 8
                    }
                }
                var isScrolledDown by remember(openId) { mutableStateOf(false) }
                LaunchedEffect(chatListState, openId) {
                    var prevIndex = chatListState.firstVisibleItemIndex
                    var prevOffset = chatListState.firstVisibleItemScrollOffset
                    snapshotFlow {
                        chatListState.firstVisibleItemIndex to chatListState.firstVisibleItemScrollOffset
                    }.collect { (idx, off) ->
                        val pastThreshold = idx > 0 || off > scrollShrinkThresholdPx
                        val movingDown = idx > prevIndex || (idx == prevIndex && off > prevOffset + 4)
                        val movingUp = idx < prevIndex || (idx == prevIndex && off < prevOffset - 4)
                        when {
                            !pastThreshold -> isScrolledDown = false
                            movingDown -> isScrolledDown = true
                            movingUp -> isScrolledDown = false
                        }
                        prevIndex = idx
                        prevOffset = off
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    // Full-bleed scrolling chat thread marked as Haze source so bubbles blur behind glass bars
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 600.dp)
                            .hazeSource(state = hazeState, zIndex = 1f)
                    ) {
                        if (openId != null) {
                            FocusedFileChatThread(
                                fileId = openId,
                                doc = selectedDoc,
                                uploadedPayload = selectedUploaded,
                                messages = activeMessages,
                                streamingAnswer = chatState.streamingFor(openId),
                                isAnswering = isActiveFileBusy,
                                liveStatusText = liveSwitchStatus,
                                isAnalyzingUpload = chatState.analyzingUploadedFileId == openId,
                                uploadError = chatState.uploadedErrors[openId],
                                deepThinking = deepThinking,
                                onSaveNote = { targetName, text ->
                                    val baseName = targetName.substringBeforeLast('.')
                                    viewModel.saveAiTextToLibrary("${baseName}_AI_Note", text)
                                },
                                onOpenOcr = onOpenOcr,
                                onOpenSettings = onOpenSettings,
                                onRetryPrompt = { retryText ->
                                    if (!isActiveFileBusy) {
                                        if (ChatFileKey.isUploadedKey(openId)) {
                                            viewModel.askAboutUploadedFile(retryText, uploadedFileId = openId)
                                        } else {
                                            viewModel.askAiAboutDocument(selectedDoc, retryText)
                                        }
                                    }
                                },
                                listState = chatListState,
                                contentPadding = PaddingValues(
                                    start = 18.dp,
                                    end = 18.dp,
                                    top = statusBarTop + 88.dp,
                                    bottom = navBarBottom + 216.dp
                                ),
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // Floating Frosted-Glass Pill Top Bar (overlays scrolling messages!)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                    ) {
                        FloatingGlassTopBar(
                            title = activeFileName ?: "Document",
                            subtitle = activeFileSubtitle,
                            busyStatusText = currentBusyStatus,
                            isBusy = isActiveFileBusy,
                            isScrolledDown = isScrolledDown,
                            hasContentBeneath = hasContentBeneath,
                            badgeCount = replyCountBadge,
                            hasMessages = activeMessages.isNotEmpty(),
                            showRunOcrAction = selectedDoc != null && selectedDoc.ocrText.isBlank(),
                            hasBackgroundActivityElsewhere = hasBackgroundActivityElsewhere,
                            hazeState = hazeState,
                            onBack = ::exitFocusedFileChat,
                            onRunOcr = { selectedDoc?.let { onOpenOcr(it.id) } },
                            onClearChatConfirmed = {
                                if (openId != null) viewModel.clearChatForFile(openId)
                            }
                        )

                        if (!isOnline) {
                            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                GlassOfflineBanner(
                                    message = "Offline. Connect to the internet to run Gemini AI."
                                )
                            }
                        }
                    }

                    // Floating Frosted-Glass Bottom Suggestion Chips + Input Composer (overlays scrolling messages!)
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
                    ) {
                        SuggestionChips(
                            visible = !isActiveFileBusy && !modelMenuOpen && openId != null,
                            suggestions = fileSuggestions,
                            onSelectSuggestion = { suggestion ->
                                viewModel.updateChatDraft(openId, suggestion)
                            },
                            hazeState = hazeState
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
                            busyStatusText = currentBusyStatus,
                            isListening = isVoiceListening,
                            onSend = ::sendCurrentPrompt,
                            onStop = { viewModel.cancelActiveFileQuestion(openId) },
                            onVoiceClick = ::toggleVoiceInput,
                            placeholders = filePlaceholders,
                            hazeState = hazeState
                        )
                    }

                    // Scrim + Floating Glass Model Popover anchored above Model pill (never a shop-order sheet)
                    if (modelMenuOpen) {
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
                            .widthIn(max = 600.dp)
                            .navigationBarsPadding(),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        ModelMenu(
                            expanded = modelMenuOpen,
                            selectedModel = selectedModel,
                            configuredProviders = configuredProviders,
                            keyCountByProvider = keyCountByProvider,
                            coolingDownIds = coolingDownIds,
                            onSelectModel = { picked ->
                                viewModel.setAiModel(picked)
                                scope.launch {
                                    delay(if (reducedMotion) 0L else 180L)
                                    modelMenuOpen = false
                                }
                            },
                            hazeState = hazeState,
                            modifier = Modifier
                                .padding(start = 20.dp, bottom = 92.dp)
                        )
                    }
                }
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

/**
 * 3 soft blurred orange ambient blobs behind the frosted glass surfaces.
 */
@Composable
private fun AiHubAmbientBackdrop(
    primaryOrb: Color,
    secondaryOrb: Color,
    tertiaryOrb: Color,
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
        val orbRadius = 220.dp.toPx()
        val dx = 48.dp.toPx() * drift
        val dy = 40.dp.toPx() * drift

        // Blob 1 — Top-left warm apricot glow
        val firstCenter = Offset(x = -16.dp.toPx() + dx, y = 44.dp.toPx() + dy)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryOrb.copy(alpha = blobAlpha * 0.72f),
                    Color.Transparent
                ),
                center = firstCenter,
                radius = orbRadius * (1f + 0.12f * drift)
            ),
            radius = orbRadius * (1f + 0.12f * drift),
            center = firstCenter
        )

        // Blob 2 — Mid-right terracotta orange glow
        val secondCenter = Offset(
            x = size.width + 18.dp.toPx() - dx,
            y = size.height * 0.44f - dy * 0.8f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    secondaryOrb.copy(alpha = blobAlpha * 0.50f),
                    Color.Transparent
                ),
                center = secondCenter,
                radius = orbRadius * (1.08f - 0.10f * drift)
            ),
            radius = orbRadius * (1.08f - 0.10f * drift),
            center = secondCenter
        )

        // Blob 3 — Bottom-left peach-rose glow behind floating composer
        val thirdCenter = Offset(
            x = size.width * 0.24f + dx * 0.6f,
            y = size.height - 96.dp.toPx() - dy * 0.5f
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    tertiaryOrb.copy(alpha = blobAlpha * 0.78f),
                    Color.Transparent
                ),
                center = thirdCenter,
                radius = orbRadius * (0.95f + 0.10f * drift)
            ),
            radius = orbRadius * (0.95f + 0.10f * drift),
            center = thirdCenter
        )
    }
}

@Composable
private fun AiHubApiKeySetupCard(
    onGetFreeKey: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.glassSurfaceFallback)
            .border(1.dp, colors.teal.copy(alpha = 0.30f), shape)
            .padding(14.dp)
            .testTag("ai_hub_api_key_setup_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.tealT),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = MScanIcons.Key,
                    contentDescription = null,
                    tint = colors.teal,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Connect Your AI API Key",
                    style = AiHubType.title.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = colors.ink
                )
                Text(
                    text = "Free Gemini (unlimited backup keys) · ChatGPT · Claude — paste in Settings",
                    style = AiHubType.subtitle.copy(fontSize = 11.5.sp),
                    color = colors.sub
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onGetFreeKey,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("ai_hub_get_free_api_key_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.teal,
                    contentColor = colors.onAccent
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = MScanIcons.Sparkle,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Get Free API Key",
                    style = AiHubType.subtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onAccent
                )
            }
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("ai_hub_open_settings_key_btn"),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.teal.copy(alpha = 0.45f)),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Icon(
                    imageVector = MScanIcons.Key,
                    contentDescription = null,
                    tint = colors.teal,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Settings",
                    style = AiHubType.subtitle.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.teal
                )
            }
        }
    }
}
