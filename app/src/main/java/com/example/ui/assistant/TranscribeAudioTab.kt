package com.example.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ai.AiProgressMath
import com.example.ui.MScanAppViewModel
import com.example.ui.components.GlassAiProgressCard
import com.example.ui.components.GlassEmptyState
import com.example.ui.components.GlassErrorCard
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanRadii
import java.util.Locale

private val AUDIO_MIME_TYPES = arrayOf(
    "audio/*",
    "audio/mpeg",
    "audio/mp4",
    "audio/wav",
    "audio/ogg",
    "audio/aac"
)

private val TRANSCRIPTION_LANGUAGE_PRESETS = listOf(
    "Khmer (ភាសាខ្មែរ) and English",
    "Khmer (ភាសាខ្មែរ) only",
    "English only",
    "Auto-detect spoken language"
)

private val TRANSCRIPT_AI_ACTIONS = listOf(
    "Reply to this" to "Write a helpful, clear AI response directly answering or replying to what was spoken.",
    "Summarize" to "Summarize the key points clearly in 3 to 5 bullet points.",
    "Translate to Khmer" to "Translate the entire transcript accurately into natural Khmer (ភាសាខ្មែរ).",
    "Translate to English" to "Translate the entire transcript accurately into clear English.",
    "Action items" to "Extract all tasks, decisions, and next steps from the transcript."
)

@Composable
fun TranscribeAudioTab(
    viewModel: MScanAppViewModel,
    onAskAiWithSavedDocument: (Long) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.audioTranscriptionState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalMScanColors.current

    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }
    var customReplyPrompt by rememberSaveable { mutableStateOf("") }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            viewModel.startAudioTranscriptionRecording()
        } else {
            permissionDeniedMsg = "Microphone permission is required to record voice memos for live captions."
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.transcribeUploadedAudioFile(uri)
        }
    }

    fun toggleRecording() {
        if (state.isRecording) {
            viewModel.stopAndTranscribeAudioRecording()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            permissionDeniedMsg = null
            viewModel.startAudioTranscriptionRecording()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val formattedTimer = remember(state.elapsedSeconds) {
        val m = state.elapsedSeconds / 60
        val s = state.elapsedSeconds % 60
        String.format(Locale.US, "%02d:%02d", m, s)
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Language hint selector (Khmer + English default)
        item(key = "transcribe_lang_presets") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Spoken language preset",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(TRANSCRIPTION_LANGUAGE_PRESETS) { preset ->
                        val selected = state.languageHint == preset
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
                                .pressScale { viewModel.setTranscriptionLanguageHint(preset) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (selected) ext.onSelectedTint else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Record Live + Upload Audio controls
        item(key = "transcribe_controls") {
            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = true,
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    LiveWaveformBars(
                        amplitudeFlow = viewModel.transcriptionMicAmplitude,
                        active = state.isRecording
                    )

                    if (state.isRecording) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = formattedTimer,
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ext.actionAccent
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (state.isLiveCaptioningChunk) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp,
                                        color = ext.actionAccent
                                    )
                                }
                                Text(
                                    text = if (state.isLiveCaptioningChunk) {
                                        "Updating live captions..."
                                    } else {
                                        "Live captions active — speak and pause briefly"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (state.isTranscribing) {
                        val pct = AiProgressMath.toPercent(state.transcribingProgress)
                        Text(
                            text = "Processing ${state.sourceLabel.ifBlank { "audio" }} — $pct%",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = ext.actionAccent,
                            modifier = Modifier.testTag("transcribe_progress_percent")
                        )
                    } else {
                        Text(
                            text = "Live real-time captions from mic or upload an audio file (MP3, M4A, WAV, OGG)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { toggleRecording() },
                            enabled = isOnline && !state.isTranscribing,
                            shape = MScanRadii.PillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.isRecording) MaterialTheme.colorScheme.error else ext.actionAccent,
                                contentColor = if (state.isRecording) MaterialTheme.colorScheme.onError else ext.onActionAccent
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("transcribe_record_btn")
                        ) {
                            Icon(
                                imageVector = if (state.isRecording) MScanIcons.StopSquare else MScanIcons.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.isRecording) "Finish live" else "Live captions")
                        }

                        OutlinedButton(
                            onClick = { audioFilePicker.launch(AUDIO_MIME_TYPES) },
                            enabled = isOnline && !state.isRecording && !state.isTranscribing,
                            shape = MScanRadii.PillShape,
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("transcribe_upload_btn")
                        ) {
                            Icon(MScanIcons.UploadFile, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Upload audio")
                        }
                    }
                }
            }
        }

        if (state.isTranscribing) {
            item(key = "transcribe_progress_card") {
                GlassAiProgressCard(
                    title = state.sourceLabel.ifBlank { "Audio transcription" },
                    progressFraction = state.transcribingProgress,
                    stageLabel = state.transcribingStage.ifBlank { "Transcribing speech with Gemini AI..." },
                    icon = MScanIcons.AudioWave,
                    testTagPrefix = "ai_transcribe_progress"
                )
            }
        }

        val err = permissionDeniedMsg ?: state.error
        if (err != null) {
            item(key = "transcribe_error") {
                val needsSettings = err.contains("App Check", ignoreCase = true) ||
                    err.contains("API key", ignoreCase = true)
                GlassErrorCard(
                    title = "Transcription notice",
                    message = err,
                    fixLabel = "Dismiss",
                    onFix = {
                        permissionDeniedMsg = null
                        viewModel.clearAudioTranscriptionError()
                    },
                    secondaryLabel = if (needsSettings) "Open Settings" else null,
                    onSecondary = if (needsSettings) onOpenSettings else null
                )
            }
        }

        // Real-time Live Captions / Editable Transcript card
        if (state.isRecording || state.isTranscribing || state.transcriptText.isNotBlank()) {
            item(key = "transcribe_result_card") {
                GlassSurface(
                    shape = MScanRadii.CardShape,
                    strong = true,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("Live transcript", style = MaterialTheme.typography.titleMedium)
                                    if (state.isRecording) {
                                        Surface(
                                            shape = MScanRadii.PillShape,
                                            color = ext.actionAccent.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = "LIVE",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ext.actionAccent,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                if (state.sourceLabel.isNotBlank()) {
                                    Text(
                                        text = state.sourceLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(ext.glassEdge)
                                    .pressScale(enabled = state.transcriptText.isNotBlank()) {
                                        clipboard.setText(AnnotatedString(state.transcriptText))
                                        viewModel.postStatusMessage("Copied transcript")
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = MScanIcons.Duplicate,
                                    contentDescription = "Copy transcript",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = state.transcriptText,
                            onValueChange = { viewModel.updateTranscriptionDraft(it) },
                            placeholder = {
                                Text(
                                    if (state.isRecording) {
                                        "Live captions will appear here as you speak..."
                                    } else {
                                        "Transcript appears here..."
                                    }
                                )
                            },
                            minLines = 5,
                            maxLines = 14,
                            shape = MScanRadii.SmallShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transcribe_output_field")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val title = state.sourceLabel
                                        .substringBeforeLast('.')
                                        .ifBlank { "Voice_Transcript" } + "_Transcript"
                                    viewModel.saveAiTextToLibrary(title, state.transcriptText)
                                },
                                enabled = !state.isTranscribing && state.transcriptText.isNotBlank(),
                                shape = MScanRadii.PillShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("transcribe_save_txt_btn")
                            ) {
                                Icon(MScanIcons.Save, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save TXT")
                            }

                            Button(
                                onClick = {
                                    val title = state.sourceLabel
                                        .substringBeforeLast('.')
                                        .ifBlank { "Voice_Transcript" } + "_Transcript"
                                    viewModel.saveAiTextToLibrary(title, state.transcriptText) { savedDocId ->
                                        onAskAiWithSavedDocument(savedDocId)
                                    }
                                },
                                enabled = !state.isTranscribing && state.transcriptText.isNotBlank(),
                                shape = MScanRadii.PillShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ext.selectedTint,
                                    contentColor = ext.onSelectedTint
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("transcribe_ask_ai_btn")
                            ) {
                                Icon(MScanIcons.Document, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open in Docs")
                            }
                        }
                    }
                }
            }

            // Inline AI Reply card directly inside Transcribe tab
            if (state.transcriptText.isNotBlank()) {
                item(key = "transcribe_ai_reply_card") {
                    GlassSurface(
                        shape = MScanRadii.CardShape,
                        strong = false,
                        borderColor = ext.actionAccent.copy(alpha = 0.42f),
                        borderWidth = 1.1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(MScanIcons.Sparkle, null, tint = ext.actionAccent, modifier = Modifier.size(18.dp))
                                Text("AI Reply from transcript", style = MaterialTheme.typography.titleMedium)
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(TRANSCRIPT_AI_ACTIONS) { (label, prompt) ->
                                    Box(
                                        modifier = Modifier
                                            .height(42.dp)
                                            .clip(MScanRadii.PillShape)
                                            .background(ext.selectedTint.copy(alpha = 0.72f))
                                            .pressScale(enabled = isOnline && !state.isReplyingWithAi) {
                                                viewModel.askAiReplyForTranscript(prompt)
                                            }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ext.onSelectedTint
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customReplyPrompt,
                                    onValueChange = { customReplyPrompt = it },
                                    enabled = isOnline && !state.isReplyingWithAi,
                                    singleLine = true,
                                    placeholder = { Text("Ask AI or draft a reply...") },
                                    shape = MScanRadii.PillShape,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("transcribe_ai_reply_input")
                                )
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isOnline && customReplyPrompt.isNotBlank() && !state.isReplyingWithAi) {
                                                ext.actionAccent
                                            } else {
                                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                                            }
                                        )
                                        .pressScale(enabled = isOnline && customReplyPrompt.isNotBlank() && !state.isReplyingWithAi) {
                                            val q = customReplyPrompt.trim()
                                            customReplyPrompt = ""
                                            viewModel.askAiReplyForTranscript(q)
                                        }
                                        .testTag("transcribe_ai_reply_send_btn"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (state.isReplyingWithAi) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = ext.onActionAccent
                                        )
                                    } else {
                                        Icon(
                                            imageVector = MScanIcons.Send,
                                            contentDescription = "Generate AI reply",
                                            tint = ext.onActionAccent,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }

                            state.aiReplyError?.let { replyErr ->
                                Text(
                                    text = replyErr,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            if (state.isReplyingWithAi) {
                                val replyPct = AiProgressMath.toPercent(state.aiReplyProgress)
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (state.aiReplyText.isBlank()) "Generating AI reply..." else "Streaming AI reply...",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "$replyPct%",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum"
                                            ),
                                            color = ext.actionAccent
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { AiProgressMath.clampFraction(state.aiReplyProgress) },
                                        color = ext.actionAccent,
                                        trackColor = ext.glassEdge,
                                        strokeCap = StrokeCap.Round,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(MScanRadii.PillShape)
                                    )
                                }
                            }

                            if (state.aiReplyText.isNotBlank()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(ext.glassEdge)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "AI REPLY",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ext.actionAccent
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(ext.glassSurface)
                                                .pressScale {
                                                    clipboard.setText(AnnotatedString(state.aiReplyText))
                                                    viewModel.postStatusMessage("Copied AI reply")
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = MScanIcons.Duplicate,
                                                contentDescription = "Copy AI reply",
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                    }
                                    SelectionContainer {
                                        Text(
                                            text = state.aiReplyText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val body = "Transcript:\n${state.transcriptText}\n\nAI Reply:\n${state.aiReplyText}"
                                            viewModel.saveAiTextToLibrary("Transcript_AI_Reply", body)
                                        },
                                        shape = MScanRadii.PillShape,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(44.dp)
                                    ) {
                                        Icon(MScanIcons.Save, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Save transcript & AI reply")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item(key = "transcribe_empty") {
                GlassEmptyState(
                    icon = MScanIcons.AudioWave,
                    title = "Live Captions & AI Reply",
                    subtitle = "Tap Live captions to see real-time Khmer and English speech appear as you talk, then get an instant AI reply right below."
                )
            }
        }
    }
}
