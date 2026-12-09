package com.example.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.LiveConnectionStatus
import com.example.core.ai.TranslationLanguage
import com.example.core.ai.TranslationLanguageCatalog
import com.example.ui.MScanAppViewModel
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

/**
 * Translate panel matching `.pad`, `.lg`, `.lb`, `.swp`, `.box`, `.out2` in mscan-ai-chat-v2.html,
 * backed by real streaming Gemini text translation AND preserving M-Scan's live voice translate toggle.
 */
@Composable
fun TranslatePanel(
    viewModel: MScanAppViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val liveState by viewModel.liveTranslationState.collectAsStateWithLifecycle()
    val textState by viewModel.textTranslationState.collectAsStateWithLifecycle()

    var sourceLang by remember { mutableStateOf(TranslationLanguageCatalog.ENGLISH) }
    var targetLang by remember { mutableStateOf(TranslationLanguageCatalog.KHMER) }
    var pickingSource by remember { mutableStateOf<Boolean?>(null) }
    var inputText by remember { mutableStateOf(textState.sourceText) }

    var swapRotationTarget by remember { mutableFloatStateOf(0f) }
    var isSwapping by remember { mutableStateOf(false) }
    var copiedOutput by remember { mutableStateOf(false) }
    var micNotice by remember { mutableStateOf<String?>(null) }

    val swapRotation by animateFloatAsState(
        targetValue = swapRotationTarget,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.68f, stiffness = 360f),
        label = "translate_swap_rot"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (isSwapping) 0f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 180),
        label = "translate_lang_alpha"
    )
    val labelScale by animateFloatAsState(
        targetValue = if (isSwapping) 0.9f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "translate_lang_scale"
    )

    LaunchedEffect(isSwapping) {
        if (isSwapping) {
            delay(if (reducedMotion) 0L else 180L)
            val prevSource = sourceLang
            sourceLang = targetLang
            targetLang = prevSource
            viewModel.setLiveTranslationLanguages(sourceLang, targetLang)
            isSwapping = false
            if (inputText.isNotBlank()) {
                viewModel.translateInputText(inputText, sourceLang, targetLang, immediate = true)
            }
        }
    }

    LaunchedEffect(copiedOutput) {
        if (copiedOutput) {
            delay(1600L)
            copiedOutput = false
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            micNotice = null
            viewModel.setLiveTranslationLanguages(sourceLang, targetLang)
            viewModel.toggleLiveTranslationSession()
        } else {
            micNotice = "Microphone permission is required for live voice translation."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopLiveTranslationSession()
        }
    }

    val isLiveVoiceActive = liveState.status == LiveConnectionStatus.LIVE_LISTENING ||
        liveState.status == LiveConnectionStatus.CONNECTING ||
        liveState.status == LiveConnectionStatus.PROCESSING_CAPTION

    fun toggleVoiceTranslate() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            micNotice = null
            viewModel.setLiveTranslationLanguages(sourceLang, targetLang)
            viewModel.toggleLiveTranslationSession()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val cardShape = RoundedCornerShape(24.dp)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Language bar (.lg): source pill, 46dp teal swap circle, target pill
        item(key = "translate_lang_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.line, RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) { pickingSource = true }
                        .testTag("translate_source_lang_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (sourceLang.code == "km") sourceLang.nativeLabel else sourceLang.label,
                        style = AiHubType.message.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                        modifier = Modifier.graphicsLayer {
                            alpha = labelAlpha
                            scaleX = labelScale
                            scaleY = labelScale
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.teal)
                        .clickable(role = Role.Button) {
                            if (!isSwapping) {
                                swapRotationTarget += 180f
                                isSwapping = true
                            }
                        }
                        .semantics { contentDescription = "Swap languages" }
                        .testTag("translate_swap_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AiHubIcons.Swap,
                        contentDescription = null,
                        tint = colors.onAccent,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { rotationZ = swapRotation }
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(colors.card)
                        .border(1.dp, colors.line, RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button) { pickingSource = false }
                        .testTag("translate_target_lang_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (targetLang.code == "km") targetLang.nativeLabel else targetLang.label,
                        style = AiHubType.message.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.ink,
                        modifier = Modifier.graphicsLayer {
                            alpha = labelAlpha
                            scaleX = labelScale
                            scaleY = labelScale
                        }
                    )
                }
            }
        }

        // Input card (.box) + live voice mic button
        item(key = "translate_input_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 128.dp)
                    .clip(cardShape)
                    .background(colors.card)
                    .border(1.dp, colors.line, cardShape)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = "Type or paste text",
                            style = AiHubType.translateInput,
                            color = colors.sub
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = { updated ->
                            inputText = updated
                            viewModel.translateInputText(updated, sourceLang, targetLang)
                        },
                        textStyle = AiHubType.translateInput.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.teal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 84.dp)
                            .testTag("translate_input_field")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clickable(role = Role.Button, onClick = ::toggleVoiceTranslate)
                            .testTag("translate_live_voice_btn"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(CircleShape)
                                .background(if (isLiveVoiceActive) AiComposerListening else colors.tealT)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = AiHubIcons.Mic,
                                contentDescription = if (isLiveVoiceActive) "Stop live voice translate" else "Live voice translate",
                                tint = if (isLiveVoiceActive) Color.White else colors.tealD,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (isLiveVoiceActive) "Stop live voice" else "Live voice",
                                style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isLiveVoiceActive) Color.White else colors.tealD
                            )
                        }
                    }

                    if (inputText.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) {
                                    inputText = ""
                                    viewModel.translateInputText("", sourceLang, targetLang, immediate = true)
                                }
                                .padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Clear",
                                style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.sub
                            )
                        }
                    }
                }
            }
        }

        // Output card (.box.out2)
        item(key = "translate_output_card") {
            val activeError = micNotice ?: textState.error ?: liveState.error
            val outputBody = textState.translatedText.ifBlank { liveState.activeOutputDraft }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
                    .clip(cardShape)
                    .background(colors.card)
                    .border(1.dp, colors.line, cardShape)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    activeError != null -> {
                        Text(
                            text = activeError,
                            style = AiHubType.message,
                            color = colors.ink
                        )
                        if (textState.showSettingsAction ||
                            activeError.contains("App Check", ignoreCase = true) ||
                            activeError.contains("API key", ignoreCase = true) ||
                            activeError.contains("Firebase AI is not initialized", ignoreCase = true)
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clickable(role = Role.Button, onClick = onOpenSettings)
                                    .testTag("translate_open_settings_btn"),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Box(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(CircleShape)
                                        .background(colors.teal)
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Open Settings",
                                        style = AiHubType.fileChip.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onAccent
                                    )
                                }
                            }
                        }
                    }

                    textState.isTranslating && outputBody.isBlank() -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = colors.teal
                            )
                            Text(
                                text = "Translating to ${targetLang.label}…",
                                style = AiHubType.message,
                                color = colors.sub
                            )
                        }
                    }

                    outputBody.isNotBlank() -> {
                        Text(
                            text = outputBody,
                            style = AiHubType.translateOutput,
                            color = colors.tealD
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${sourceLang.label} to ${targetLang.label}",
                                style = AiHubType.subtitle,
                                color = colors.sub
                            )
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clickable(role = Role.Button) {
                                        clipboard.setText(AnnotatedString(outputBody))
                                        copiedOutput = true
                                    }
                                    .testTag("translate_copy_btn"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(CircleShape)
                                        .border(1.dp, colors.line, CircleShape)
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (copiedOutput) AiHubIcons.Check else AiHubIcons.Copy,
                                        contentDescription = "Copy translation",
                                        tint = colors.ink,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = if (copiedOutput) "Copied" else "Copy",
                                        style = AiHubType.fileChip,
                                        color = colors.ink
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Text(
                            text = "Translation appears here. Type above or tap Live voice to translate ${sourceLang.label} to ${targetLang.label}.",
                            style = AiHubType.subtitle.copy(fontSize = 14.sp),
                            color = colors.sub
                        )
                    }
                }
            }
        }

        // Recent live voice translation turns if any exist
        if (liveState.turns.isNotEmpty()) {
            items(liveState.turns.takeLast(6).reversed(), key = { it.id }) { turn ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(colors.card)
                        .border(1.dp, colors.line, cardShape)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = turn.sourceText,
                        style = AiHubType.subtitle,
                        color = colors.sub
                    )
                    Text(
                        text = turn.translatedText,
                        style = AiHubType.message.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.tealD
                    )
                }
            }
        }
    }

    // Language selector dialog
    val picking = pickingSource
    if (picking != null) {
        AlertDialog(
            onDismissRequest = { pickingSource = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = colors.composerMenuBg,
            titleContentColor = colors.ink,
            textContentColor = colors.ink,
            title = {
                Text(
                    text = if (picking) "Source language" else "Target language",
                    style = AiHubType.title,
                    color = colors.ink
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TranslationLanguageCatalog.supported.forEach { lang ->
                        val isCurrent = if (picking) lang.code == sourceLang.code else lang.code == targetLang.code
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isCurrent) colors.tealT else Color.Transparent)
                                .clickable {
                                    if (picking) {
                                        sourceLang = lang
                                    } else {
                                        targetLang = lang
                                    }
                                    pickingSource = null
                                    viewModel.setLiveTranslationLanguages(sourceLang, targetLang)
                                    if (inputText.isNotBlank()) {
                                        viewModel.translateInputText(inputText, sourceLang, targetLang, immediate = true)
                                    }
                                }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${lang.label} (${lang.nativeLabel})",
                                style = AiHubType.message,
                                color = if (isCurrent) colors.tealD else colors.ink
                            )
                            if (isCurrent) {
                                Icon(
                                    imageVector = AiHubIcons.Check,
                                    contentDescription = "Selected",
                                    tint = colors.tealD,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pickingSource = null }) {
                    Text("Close", color = colors.tealD)
                }
            }
        )
    }
}
