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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.MScanAppViewModel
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

@Composable
fun TranscribeAudioTab(
    viewModel: MScanAppViewModel,
    onAskAiWithSavedDocument: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.audioTranscriptionState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ext = LocalMScanColors.current

    var permissionDeniedMsg by remember { mutableStateOf<String?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedMsg = null
            viewModel.startAudioTranscriptionRecording()
        } else {
            permissionDeniedMsg = "Microphone permission is required to record voice memos for transcription."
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
                        amplitude = state.amplitude,
                        active = state.isRecording
                    )

                    if (state.isRecording) {
                        Text(
                            text = formattedTimer,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ext.actionAccent
                        )
                    } else if (state.isTranscribing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.2.dp,
                                color = ext.actionAccent
                            )
                            Text(
                                text = "Transcribing ${state.sourceLabel.ifBlank { "audio" }}...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Text(
                            text = "Record live speech or upload an audio file (MP3, M4A, WAV, OGG)",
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
                            Text(if (state.isRecording) "Stop & transcribe" else "Record live")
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

        val err = permissionDeniedMsg ?: state.error
        if (err != null) {
            item(key = "transcribe_error") {
                GlassErrorCard(
                    title = "Transcription notice",
                    message = err,
                    fixLabel = "Dismiss",
                    onFix = { permissionDeniedMsg = null }
                )
            }
        }

        // Editable streaming transcript result card
        if (state.transcriptText.isNotBlank() || state.isTranscribing) {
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
                                Text("Transcript", style = MaterialTheme.typography.titleMedium)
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
                            minLines = 6,
                            maxLines = 14,
                            shape = MScanRadii.SmallShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("transcribe_output_field")
                        )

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
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("transcribe_ask_ai_btn")
                        ) {
                            Icon(MScanIcons.Sparkle, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save & Ask AI about transcript")
                        }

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
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("transcribe_save_txt_btn")
                        ) {
                            Icon(MScanIcons.Save, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save TXT to My Scans")
                        }
                    }
                }
            }
        } else {
            item(key = "transcribe_empty") {
                GlassEmptyState(
                    icon = MScanIcons.AudioWave,
                    title = "Voice & Audio Transcription",
                    subtitle = "Preserves Khmer (ភាសាខ្មែរ) and English speech accurately using Firebase AI Logic with no API key required."
                )
            }
        }
    }
}
