package com.example.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import com.example.core.ai.LiveConnectionStatus
import com.example.core.ai.LiveSessionMode
import com.example.core.ai.TranslationLanguage
import com.example.core.ai.TranslationLanguageCatalog
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii

@Composable
fun LiveTranslateTab(
    viewModel: MScanAppViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.liveTranslationState.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalMScanColors.current

    var pickingSource by remember { mutableStateOf<Boolean?>(null) }
    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            viewModel.toggleLiveTranslationSession()
        } else {
            permissionDeniedMsg = "Microphone permission is required for Live Voice Captions."
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopLiveTranslationSession()
        }
    }

    fun requestMicAndToggle() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedMsg = null
            viewModel.toggleLiveTranslationSession()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val isActive = state.status == LiveConnectionStatus.LIVE_LISTENING ||
        state.status == LiveConnectionStatus.CONNECTING ||
        state.status == LiveConnectionStatus.PROCESSING_CAPTION

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Translate vs AI Reply mode toggle + status
        item(key = "live_mode_selector") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = false,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiveSessionMode.entries.forEach { mode ->
                            val selected = state.sessionMode == mode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(MScanRadii.PillShape)
                                    .background(if (selected) ext.actionAccent else ext.glassEdge)
                                    .border(
                                        1.dp,
                                        if (selected) Color.Transparent else ext.glassBorder,
                                        MScanRadii.PillShape
                                    )
                                    .pressScale { viewModel.setLiveSessionMode(mode) }
                                    .testTag("live_mode_${mode.name.lowercase()}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = if (mode == LiveSessionMode.TRANSLATE) {
                                            MScanIcons.Translate
                                        } else {
                                            MScanIcons.Sparkle
                                        },
                                        contentDescription = mode.label,
                                        tint = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) ext.onActionAccent else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when {
                                state.sessionMode == LiveSessionMode.AI_REPLY ->
                                    "Continuous live captions + instant AI voice & text reply"
                                hasApiKey ->
                                    "Fast streaming live captions & translation"
                                else ->
                                    "Hands-free live captions — speak naturally"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        if (!hasApiKey) {
                            TextButton(
                                onClick = onOpenSettings,
                                modifier = Modifier.height(40.dp)
                            ) {
                                Text("Settings", color = ext.actionAccent)
                            }
                        }
                    }
                }
            }
        }

        // Language pair selector: Khmer <-> English default
        item(key = "live_lang_bar") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = true,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguagePillButton(
                        caption = if (state.sessionMode == LiveSessionMode.TRANSLATE) "Speak" else "You",
                        lang = state.sourceLanguage,
                        onClick = { pickingSource = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("live_source_lang_btn")
                    )
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(ext.selectedTint)
                            .pressScale { viewModel.swapLiveTranslationLanguages() }
                            .testTag("live_swap_lang_btn"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = MScanIcons.Convert,
                            contentDescription = "Swap languages",
                            tint = ext.onSelectedTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    LanguagePillButton(
                        caption = if (state.sessionMode == LiveSessionMode.TRANSLATE) "Translate" else "AI Reply",
                        lang = state.targetLanguage,
                        onClick = { pickingSource = false },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("live_target_lang_btn")
                    )
                }
            }
        }

        // Central mic orb + live waveform + live captions box
        item(key = "live_mic_console") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = false,
                borderColor = if (isActive) ext.actionAccent.copy(alpha = 0.65f) else ext.glassBorder,
                borderWidth = if (isActive) 1.4.dp else 1.dp,
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LiveWaveformBars(
                        amplitudeFlow = viewModel.liveMicAmplitude,
                        active = state.status == LiveConnectionStatus.LIVE_LISTENING
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        // Mute / unmute spoken output
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(ext.glassSurface)
                                .border(1.dp, ext.glassBorder, CircleShape)
                                .pressScale { viewModel.toggleLiveTranslationMute() }
                                .testTag("live_mute_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isMuted) MScanIcons.VolumeOff else MScanIcons.VolumeOn,
                                contentDescription = if (state.isMuted) "Unmute spoken output" else "Mute spoken output",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Primary orange mic / stop orb
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .shadow(
                                    elevation = if (isActive) 16.dp else 10.dp,
                                    shape = CircleShape,
                                    ambientColor = ext.actionAccent.copy(alpha = 0.45f),
                                    spotColor = ext.actionAccent.copy(alpha = 0.45f)
                                )
                                .clip(CircleShape)
                                .background(
                                    if (!isOnline) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
                                    else if (isActive) MaterialTheme.colorScheme.error
                                    else ext.actionAccent
                                )
                                .pressScale(enabled = isOnline) {
                                    requestMicAndToggle()
                                }
                                .testTag("live_mic_orb_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            when (state.status) {
                                LiveConnectionStatus.CONNECTING -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.6.dp,
                                        color = ext.onActionAccent
                                    )
                                }
                                LiveConnectionStatus.LIVE_LISTENING,
                                LiveConnectionStatus.PROCESSING_CAPTION -> {
                                    Icon(
                                        imageVector = MScanIcons.StopSquare,
                                        contentDescription = "Stop live session",
                                        tint = MaterialTheme.colorScheme.onError,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = MScanIcons.Mic,
                                        contentDescription = "Start live voice captions",
                                        tint = ext.onActionAccent,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }

                        // Clear history button
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(ext.glassSurface)
                                .border(1.dp, ext.glassBorder, CircleShape)
                                .pressScale(enabled = state.turns.isNotEmpty()) {
                                    viewModel.clearLiveTranslationHistory()
                                }
                                .testTag("live_clear_history_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = MScanIcons.Trash,
                                contentDescription = "Clear history",
                                tint = if (state.turns.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.isProcessingSegment) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = ext.actionAccent
                            )
                        }
                        Text(
                            text = when (state.status) {
                                LiveConnectionStatus.CONNECTING -> "Connecting Gemini Live..."
                                LiveConnectionStatus.LIVE_LISTENING -> {
                                    if (state.isProcessingSegment) {
                                        if (state.sessionMode == LiveSessionMode.TRANSLATE) {
                                            "Captioning & translating..."
                                        } else {
                                            "Captioning & thinking of AI reply..."
                                        }
                                    } else {
                                        "Live mic active — speak naturally, pause for instant caption"
                                    }
                                }
                                LiveConnectionStatus.PROCESSING_CAPTION -> "Finalizing live caption..."
                                LiveConnectionStatus.ERROR -> "Tap microphone to retry"
                                LiveConnectionStatus.IDLE -> {
                                    if (state.sessionMode == LiveSessionMode.TRANSLATE) {
                                        "Tap mic for live ${state.sourceLanguage.label} → ${state.targetLanguage.label} captions"
                                    } else {
                                        "Tap mic to speak & receive live AI replies in ${state.targetLanguage.label}"
                                    }
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (state.activeInputDraft.isNotBlank() || state.activeOutputDraft.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(ext.glassEdge)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (state.activeInputDraft.isNotBlank()) {
                                Text(
                                    text = "LIVE CAPTION",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.actionAccent
                                )
                                Text(
                                    text = state.activeInputDraft,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.activeOutputDraft.isNotBlank()) {
                                Text(
                                    text = if (state.sessionMode == LiveSessionMode.TRANSLATE) {
                                        state.targetLanguage.label.uppercase()
                                    } else {
                                        "AI REPLY"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.onSelectedTint
                                )
                                Text(
                                    text = state.activeOutputDraft,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }

        val err = permissionDeniedMsg ?: state.error
        if (err != null) {
            item(key = "live_error") {
                val needsSettings = err.contains("App Check", ignoreCase = true) ||
                    err.contains("API key", ignoreCase = true)
                GlassErrorCard(
                    title = "Live Voice notice",
                    message = err,
                    fixLabel = "Retry",
                    onFix = {
                        viewModel.clearLiveTranslationError()
                        requestMicAndToggle()
                    },
                    secondaryLabel = if (needsSettings) "Open Settings" else null,
                    onSecondary = if (needsSettings) onOpenSettings else null
                )
            }
        }

        if (state.turns.isNotEmpty()) {
            item(key = "live_export_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val combined = state.turns.reversed().joinToString("\n\n") { turn ->
                                val outTag = if (turn.mode == LiveSessionMode.TRANSLATE) {
                                    turn.targetLanguage.label
                                } else {
                                    "AI Reply"
                                }
                                "[${turn.sourceLanguage.label}] ${turn.sourceText}\n[$outTag] ${turn.translatedText}"
                            }
                            clipboard.setText(AnnotatedString(combined))
                            viewModel.postStatusMessage("Copied live transcript")
                        },
                        shape = MScanRadii.PillShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Icon(MScanIcons.Duplicate, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy all")
                    }
                    OutlinedButton(
                        onClick = {
                            val combined = state.turns.reversed().joinToString("\n\n") { turn ->
                                val outTag = if (turn.mode == LiveSessionMode.TRANSLATE) {
                                    turn.targetLanguage.label
                                } else {
                                    "AI Reply"
                                }
                                "[${turn.sourceLanguage.label}] ${turn.sourceText}\n[$outTag] ${turn.translatedText}"
                            }
                            viewModel.saveAiTextToLibrary(
                                "Live_${state.sessionMode.name.lowercase()}_${state.sourceLanguage.code}_${state.targetLanguage.code}",
                                combined
                            )
                        },
                        shape = MScanRadii.PillShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("live_save_transcript_btn")
                    ) {
                        Icon(MScanIcons.Save, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Save to library")
                    }
                }
            }

            items(state.turns, key = { it.id }) { turn ->
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = MScanRadii.PillShape,
                                color = ext.selectedTint.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = if (turn.mode == LiveSessionMode.TRANSLATE) {
                                        "${turn.sourceLanguage.label} → ${turn.targetLanguage.label}"
                                    } else {
                                        "Caption · AI Reply"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.onSelectedTint,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(ext.glassEdge)
                                    .pressScale {
                                        clipboard.setText(
                                            AnnotatedString("${turn.sourceText}\n${turn.translatedText}")
                                        )
                                        viewModel.postStatusMessage("Copied turn")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(MScanIcons.Duplicate, "Copy turn", modifier = Modifier.size(15.dp))
                            }
                        }
                        Text(
                            text = turn.sourceText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = turn.translatedText,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else {
            item(key = "live_empty_state") {
                GlassEmptyState(
                    icon = MScanIcons.Translate,
                    title = if (state.sessionMode == LiveSessionMode.TRANSLATE) {
                        "Live Khmer & English Captions"
                    } else {
                        "Hands-free AI Voice Reply"
                    },
                    subtitle = if (state.sessionMode == LiveSessionMode.TRANSLATE) {
                        "Tap the orange mic once and speak naturally. Real-time captions and translations appear after every phrase."
                    } else {
                        "Tap the orange mic and ask any question in Khmer or English to receive live captions and spoken AI replies."
                    }
                )
            }
        }
    }

    pickingSource?.let { isSource ->
        AlertDialog(
            onDismissRequest = { pickingSource = null },
            shape = MScanRadii.CardShape,
            title = {
                Text(
                    if (isSource) "Choose source language" else "Choose output / reply language",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TranslationLanguageCatalog.supported.forEach { lang ->
                        TextButton(
                            onClick = {
                                if (isSource) {
                                    viewModel.setLiveTranslationLanguages(lang, state.targetLanguage)
                                } else {
                                    viewModel.setLiveTranslationLanguages(state.sourceLanguage, lang)
                                }
                                pickingSource = null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = "${lang.label} (${lang.nativeLabel})",
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Start
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { pickingSource = null },
                    modifier = Modifier.height(48.dp)
                ) { Text("Close") }
            }
        )
    }
}

@Composable
private fun LanguagePillButton(
    caption: String,
    lang: TranslationLanguage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ext.glassEdge)
            .pressScale(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$caption · ${lang.label}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = lang.nativeLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun LiveWaveformBars(
    amplitudeFlow: StateFlow<Float>,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val amplitude by amplitudeFlow.collectAsStateWithLifecycle()
    val weights = remember { listOf(0.45f, 0.78f, 1.0f, 0.82f, 0.52f) }
    Row(
        modifier = modifier.height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        weights.forEachIndexed { idx, w ->
            val targetH = if (active) {
                (8f + (amplitude.coerceIn(0.08f, 1f) * 26f * w)).dp
            } else {
                8.dp
            }
            val animatedH by animateDpAsState(
                targetValue = targetH,
                animationSpec = tween(durationMillis = 75),
                label = "wave_bar_$idx"
            )
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(animatedH)
                    .clip(MScanRadii.PillShape)
                    .background(
                        if (active) ext.actionAccent
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                    )
            )
        }
    }
}
