package com.example.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.example.core.ai.LiveConnectionStatus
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
            permissionDeniedMsg = "Microphone permission is required for Live Voice Translation."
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
        state.status == LiveConnectionStatus.CONNECTING

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mode status pill
        item(key = "live_mode_banner") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = false,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (hasApiKey) "Gemini 4 Live Speech-to-Speech" else "Zero-Key Voice Translation",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (hasApiKey) {
                                "Real-time bilingual audio streaming active"
                            } else {
                                "Tap mic to speak, tap again to translate and hear voice. Add API key in Settings for live streaming."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!hasApiKey) {
                        TextButton(
                            onClick = onOpenSettings,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Settings", color = ext.actionAccent)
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
                        lang = state.targetLanguage,
                        onClick = { pickingSource = false },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("live_target_lang_btn")
                    )
                }
            }
        }

        // Central mic orb + live waveform + mute toggle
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
                        .padding(vertical = 22.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LiveWaveformBars(
                        amplitude = state.micAmplitude,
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
                                contentDescription = if (state.isMuted) "Unmute translated voice" else "Mute translated voice",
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
                                .pressScale(enabled = isOnline && state.status != LiveConnectionStatus.TRANSLATING_TURN) {
                                    requestMicAndToggle()
                                }
                                .testTag("live_mic_orb_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            when (state.status) {
                                LiveConnectionStatus.CONNECTING,
                                LiveConnectionStatus.TRANSLATING_TURN -> {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(28.dp),
                                        strokeWidth = 2.6.dp,
                                        color = ext.onActionAccent
                                    )
                                }
                                LiveConnectionStatus.LIVE_LISTENING -> {
                                    Icon(
                                        imageVector = MScanIcons.StopSquare,
                                        contentDescription = "Stop translation",
                                        tint = MaterialTheme.colorScheme.onError,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                else -> {
                                    Icon(
                                        imageVector = MScanIcons.Mic,
                                        contentDescription = "Start live translation",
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
                                contentDescription = "Clear translation history",
                                tint = if (state.turns.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Text(
                        text = when (state.status) {
                            LiveConnectionStatus.CONNECTING -> "Connecting to Gemini Live..."
                            LiveConnectionStatus.LIVE_LISTENING -> {
                                if (hasApiKey) "Listening live — speak in ${state.sourceLanguage.label}"
                                else "Recording ${state.sourceLanguage.label} — tap stop to translate"
                            }
                            LiveConnectionStatus.TRANSLATING_TURN -> "Translating to ${state.targetLanguage.label}..."
                            LiveConnectionStatus.ERROR -> "Tap microphone to retry"
                            LiveConnectionStatus.IDLE -> "Tap microphone to translate ${state.sourceLanguage.label} to ${state.targetLanguage.label}"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (state.activeInputDraft.isNotBlank() || state.activeOutputDraft.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(ext.glassEdge)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (state.activeInputDraft.isNotBlank()) {
                                Text(
                                    text = state.activeInputDraft,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.activeOutputDraft.isNotBlank()) {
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
                GlassErrorCard(
                    title = "Live Translation notice",
                    message = err,
                    fixLabel = "Retry",
                    onFix = { requestMicAndToggle() }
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
                                "[${turn.sourceLanguage.label}] ${turn.sourceText}\n[${turn.targetLanguage.label}] ${turn.translatedText}"
                            }
                            clipboard.setText(AnnotatedString(combined))
                            viewModel.postStatusMessage("Copied bilingual transcript")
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
                                "[${turn.sourceLanguage.label}] ${turn.sourceText}\n[${turn.targetLanguage.label}] ${turn.translatedText}"
                            }
                            viewModel.saveAiTextToLibrary(
                                "Live_Translation_${state.sourceLanguage.code}_${state.targetLanguage.code}",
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
                        Surface(
                            shape = MScanRadii.PillShape,
                            color = ext.selectedTint.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = "${turn.sourceLanguage.label} → ${turn.targetLanguage.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.onSelectedTint,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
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
                    title = "Khmer & English ready",
                    subtitle = "Tap the orange microphone above to speak. Bilingual translations appear here and can be saved to your library."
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
                    if (isSource) "Choose source language" else "Choose target language",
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
            text = lang.label,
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
    amplitude: Float,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val weights = remember { listOf(0.45f, 0.78f, 1.0f, 0.82f, 0.52f) }
    Row(
        modifier = modifier.height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        weights.forEach { w ->
            val targetH = if (active) {
                (8f + (amplitude.coerceIn(0.08f, 1f) * 26f * w)).dp
            } else {
                8.dp
            }
            Box(
                modifier = Modifier
                    .width(6.dp)
                    .height(targetH)
                    .clip(MScanRadii.PillShape)
                    .background(
                        if (active) ext.actionAccent
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                    )
            )
        }
    }
}
