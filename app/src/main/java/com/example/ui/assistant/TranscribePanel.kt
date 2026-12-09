package com.example.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.ui.MScanAppViewModel
import com.example.ui.components.MScanIcons
import com.example.ui.components.pressScale
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sin

private val TRANSCRIBE_AUDIO_MIME_TYPES = arrayOf(
    "audio/*",
    "audio/mpeg",
    "audio/mp4",
    "audio/wav",
    "audio/ogg",
    "audio/aac"
)

/**
 * Transcribe panel matching `.rec`, `.mic2`, `.tm`, `.wv`, `.hint`, `#tx` in mscan-ai-chat-v2.html,
 * wired to M-Scan's real live microphone recorder & audio upload Gemini transcription.
 */
@Composable
fun TranscribePanel(
    viewModel: MScanAppViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val state by viewModel.audioTranscriptionState.collectAsStateWithLifecycle()
    val micAmplitude by viewModel.transcriptionMicAmplitude.collectAsStateWithLifecycle()

    var permissionNotice by remember { mutableStateOf<String?>(null) }
    var copiedTranscript by remember { mutableStateOf(false) }
    var savedTranscript by remember { mutableStateOf(false) }

    LaunchedEffect(copiedTranscript) {
        if (copiedTranscript) {
            delay(1600L)
            copiedTranscript = false
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionNotice = null
            viewModel.startAudioTranscriptionRecording()
        } else {
            permissionNotice = "Microphone permission is required to record audio for transcription."
        }
    }

    val audioFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            savedTranscript = false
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
            permissionNotice = null
            savedTranscript = false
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

    val micBg by animateColorAsState(
        targetValue = if (state.isRecording) AiComposerListening else colors.teal,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "transcribe_mic_bg"
    )

    // 2 staggered ripple rings (1.8s ease-out infinite, 0.9s offset)
    val rippleTransition = rememberInfiniteTransition(label = "transcribe_ripples")
    val ring1 by rippleTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring1"
    )
    val ring2 = (ring1 + 0.5f) % 1f

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // 104dp circular mic button with pulsing ripple rings
        item(key = "transcribe_mic_button") {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(136.dp)
                    .drawBehind {
                        if (state.isRecording && !reducedMotion) {
                            val baseRadius = 52.dp.toPx()
                            val strokeW = 2.dp.toPx()
                            listOf(ring1, ring2).forEach { t ->
                                val scale = 1f + t * 0.9f
                                val alpha = (1f - t) * 0.7f
                                drawCircle(
                                    color = AiComposerListening.copy(alpha = alpha),
                                    radius = baseRadius * scale,
                                    center = center,
                                    style = Stroke(width = strokeW)
                                )
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(104.dp)
                        .clip(CircleShape)
                        .background(micBg)
                        .pressScale(onClick = ::toggleRecording)
                        .semantics {
                            contentDescription = if (state.isRecording) "Stop recording" else "Start recording"
                        }
                        .testTag("transcribe_mic_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AiHubIcons.Mic,
                        contentDescription = null,
                        tint = if (state.isRecording) Color.White else colors.onAccent,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }
        }

        // Tabular-nums timer (34sp)
        item(key = "transcribe_timer") {
            Text(
                text = formattedTimer,
                style = AiHubType.timer,
                color = colors.ink,
                modifier = Modifier.testTag("transcribe_timer_text")
            )
        }

        // 26-bar animated teal waveform
        item(key = "transcribe_waveform") {
            TranscribeWaveformBars(
                isRecording = state.isRecording,
                amplitude = micAmplitude,
                barColor = colors.teal
            )
        }

        // Status hint + upload audio shortcut
        item(key = "transcribe_hint_and_upload") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.isTranscribing || state.isLiveCaptioningChunk) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = colors.teal
                        )
                    }
                    Text(
                        text = when {
                            state.isRecording -> "Recording… tap to stop"
                            state.isTranscribing -> state.transcribingStage.ifBlank { "Transcribing audio…" }
                            state.transcriptText.isNotBlank() -> "Tap to record again"
                            else -> "Tap to start recording"
                        },
                        style = AiHubType.fileChip.copy(fontSize = 14.sp),
                        color = colors.sub
                    )
                }

                // Upload audio file chip (preserves existing MP3/M4A/WAV/OGG upload)
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clickable(role = Role.Button) {
                            audioFilePicker.launch(TRANSCRIBE_AUDIO_MIME_TYPES)
                        }
                        .testTag("transcribe_upload_audio_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(CircleShape)
                            .background(colors.card)
                            .border(1.dp, colors.line, CircleShape)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = MScanIcons.UploadFile,
                            contentDescription = "Upload audio file",
                            tint = colors.tealD,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Upload audio file",
                            style = AiHubType.fileChip,
                            color = colors.ink
                        )
                    }
                }
            }
        }

        // Notice / error card (with 1-tap Open Settings when App Check / Firebase / API key fails)
        val activeError = permissionNotice ?: state.error
        if (activeError != null) {
            item(key = "transcribe_error_card") {
                val shape = RoundedCornerShape(24.dp)
                val needsSettings = activeError.contains("App Check", ignoreCase = true) ||
                    activeError.contains("API key", ignoreCase = true) ||
                    activeError.contains("Firebase AI is not initialized", ignoreCase = true)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.card)
                        .border(1.dp, AiComposerListening.copy(alpha = 0.45f), shape)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = activeError,
                        style = AiHubType.message,
                        color = colors.ink
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (needsSettings) {
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clickable(role = Role.Button, onClick = onOpenSettings)
                                    .testTag("transcribe_open_settings_btn"),
                                contentAlignment = Alignment.Center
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
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) {
                                    permissionNotice = null
                                    viewModel.clearAudioTranscriptionError()
                                }
                                .testTag("transcribe_dismiss_error_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, colors.line, CircleShape)
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Dismiss",
                                    style = AiHubType.fileChip,
                                    color = colors.ink
                                )
                            }
                        }
                    }
                }
            }
        }

        // Transcript card (#tx) sliding up and typing/streaming in
        item(key = "transcribe_output_card") {
            AnimatedVisibility(
                visible = state.transcriptText.isNotBlank(),
                enter = fadeIn(tween(if (reducedMotion) 0 else 400)) +
                    slideInVertically(tween(if (reducedMotion) 0 else 400)) { it / 4 }
            ) {
                val shape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(colors.card)
                        .border(1.dp, colors.line, shape)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = state.transcriptText,
                        style = AiHubType.message.copy(fontSize = 16.sp, lineHeight = 23.sp),
                        color = colors.ink
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) {
                                    clipboard.setText(AnnotatedString(state.transcriptText))
                                    copiedTranscript = true
                                }
                                .testTag("transcribe_copy_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, colors.line, CircleShape)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (copiedTranscript) AiHubIcons.Check else AiHubIcons.Copy,
                                    contentDescription = "Copy transcript",
                                    tint = colors.ink,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (copiedTranscript) "Copied" else "Copy",
                                    style = AiHubType.fileChip,
                                    color = colors.ink
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(role = Role.Button) {
                                    viewModel.saveAiTextToLibrary(
                                        baseTitle = "Transcript_${System.currentTimeMillis() / 1000}",
                                        bodyText = state.transcriptText
                                    )
                                    savedTranscript = true
                                }
                                .testTag("transcribe_save_btn"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, colors.line, CircleShape)
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (savedTranscript) AiHubIcons.Check else AiHubIcons.Bookmark,
                                    contentDescription = "Save transcript note",
                                    tint = colors.ink,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = if (savedTranscript) "Saved" else "Save note",
                                    style = AiHubType.fileChip,
                                    color = colors.ink
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TranscribeWaveformBars(
    isRecording: Boolean,
    amplitude: Float,
    barColor: Color
) {
    val reducedMotion = LocalReducedMotion.current
    val infinite = rememberInfiniteTransition(label = "waveform_bars")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveform_phase"
    )

    val ampFactor = (0.45f + amplitude.coerceIn(0f, 1f) * 0.85f)

    Row(
        modifier = Modifier.height(48.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(26) { i ->
            val maxBarHeight = (10f + abs(sin(i * 1.7)) * 36f).toFloat()
            val heightDp = if (!isRecording) {
                6.dp
            } else if (reducedMotion) {
                (maxBarHeight * 0.55f).dp
            } else {
                val wave = 0.5f + 0.5f * sin(phase + i * 0.62f)
                (6f + (maxBarHeight - 6f) * wave * ampFactor).coerceIn(6f, 46f).dp
            }
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(heightDp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}
