package com.example.core.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.util.Locale

data class TranslationLanguage(
    val code: String,
    val label: String,
    val nativeLabel: String,
    val bcp47: String
)

object TranslationLanguageCatalog {
    val KHMER = TranslationLanguage("km", "Khmer", "ភាសាខ្មែរ", "km-KH")
    val ENGLISH = TranslationLanguage("en", "English", "English", "en-US")

    val supported = listOf(
        KHMER,
        ENGLISH,
        TranslationLanguage("th", "Thai", "ไทย", "th-TH"),
        TranslationLanguage("vi", "Vietnamese", "Tiếng Việt", "vi-VN"),
        TranslationLanguage("zh", "Chinese", "中文", "zh-CN"),
        TranslationLanguage("ja", "Japanese", "日本語", "ja-JP"),
        TranslationLanguage("ko", "Korean", "한국어", "ko-KR"),
        TranslationLanguage("fr", "French", "Français", "fr-FR"),
        TranslationLanguage("es", "Spanish", "Español", "es-ES")
    )
}

enum class LiveTranslationMode {
    LIVE_WEBSOCKET,
    CONTINUOUS_VAD_FIREBASE
}

enum class LiveConnectionStatus {
    IDLE,
    CONNECTING,
    LIVE_LISTENING,
    PROCESSING_CAPTION,
    ERROR
}

data class LiveTranslationTurn(
    val id: Long = System.nanoTime(),
    val mode: LiveSessionMode = LiveSessionMode.TRANSLATE,
    val sourceLanguage: TranslationLanguage,
    val targetLanguage: TranslationLanguage,
    val sourceText: String,
    val translatedText: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class LiveTranslationUiState(
    val sessionMode: LiveSessionMode = LiveSessionMode.TRANSLATE,
    val sourceLanguage: TranslationLanguage = TranslationLanguageCatalog.KHMER,
    val targetLanguage: TranslationLanguage = TranslationLanguageCatalog.ENGLISH,
    val mode: LiveTranslationMode = LiveTranslationMode.CONTINUOUS_VAD_FIREBASE,
    val status: LiveConnectionStatus = LiveConnectionStatus.IDLE,
    val isMuted: Boolean = false,
    val isProcessingSegment: Boolean = false,
    val activeInputDraft: String = "",
    val activeOutputDraft: String = "",
    val turns: List<LiveTranslationTurn> = emptyList(),
    val error: String? = null
)

/**
 * Dual-mode Live Voice Captions engine supporting BOTH:
 * - `LiveSessionMode.TRANSLATE` (real-time speech captions + live translation, Khmer <-> English default)
 * - `LiveSessionMode.AI_REPLY` (real-time speech captions + live spoken/text AI reply)
 *
 * Uses continuous hands-free VAD (Voice Activity Detection) with token-by-token streaming,
 * high-frequency waveform updates decoupled onto [micAmplitude] to avoid Compose recomposition lag,
 * and automatic routing through [userKeyAiRepo] when a personal Gemini API key is configured or
 * [firebaseAiRepo] otherwise.
 */
class LiveTranslationClient(
    context: Context,
    private val firebaseAiRepo: FirebaseAiLogicRepository,
    private val userKeyAiRepo: GeminiUserKeyAiRepository
) {
    private val appContext = context.applicationContext

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var ttsStartedAtMs: Long = 0L

    private var micJob: Job? = null
    private var vadWorkerJob: Job? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var streamingActive = false

    private val _state = MutableStateFlow(LiveTranslationUiState())
    val state: StateFlow<LiveTranslationUiState> = _state.asStateFlow()

    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        ttsStartedAtMs = System.currentTimeMillis()
                    }

                    override fun onDone(utteranceId: String?) {
                        ttsStartedAtMs = 0L
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        ttsStartedAtMs = 0L
                    }
                })
            }
        }
    }

    fun setSessionMode(sessionMode: LiveSessionMode) {
        if (_state.value.sessionMode == sessionMode) return
        if (streamingActive) stopSession()
        _state.value = _state.value.copy(
            sessionMode = sessionMode,
            error = null
        )
    }

    fun setLanguages(source: TranslationLanguage, target: TranslationLanguage) {
        if (streamingActive) stopSession()
        _state.value = _state.value.copy(
            sourceLanguage = source,
            targetLanguage = target,
            error = null
        )
    }

    fun swapLanguages() {
        val current = _state.value
        setLanguages(current.targetLanguage, current.sourceLanguage)
    }

    fun toggleMute() {
        val nextMuted = !_state.value.isMuted
        _state.value = _state.value.copy(isMuted = nextMuted)
        if (nextMuted) {
            ttsStartedAtMs = 0L
            runCatching { tts?.stop() }
        }
    }

    fun clearError() {
        if (_state.value.error != null) {
            _state.value = _state.value.copy(error = null)
        }
    }

    fun clearHistory() {
        _state.value = _state.value.copy(
            turns = emptyList(),
            activeInputDraft = "",
            activeOutputDraft = "",
            error = null
        )
    }

    fun startOrToggleSession(scope: CoroutineScope, apiKey: String?) {
        val current = _state.value
        if (current.status == LiveConnectionStatus.LIVE_LISTENING ||
            current.status == LiveConnectionStatus.CONNECTING ||
            current.status == LiveConnectionStatus.PROCESSING_CAPTION
        ) {
            stopSession()
            return
        }

        startContinuousVadSession(scope, apiKey?.trim()?.takeIf { it.isNotEmpty() })
    }

    /**
     * Hands-free continuous Voice Activity Detection (VAD) caption loop:
     * Streams speech phrases immediately with low-latency partial tokens and barge-in support.
     */
    @SuppressLint("MissingPermission")
    private fun startContinuousVadSession(scope: CoroutineScope, apiKey: String?) {
        stopSession()
        val initial = _state.value
        streamingActive = true
        _micAmplitude.value = 0f
        _state.value = initial.copy(
            mode = LiveTranslationMode.CONTINUOUS_VAD_FIREBASE,
            status = LiveConnectionStatus.LIVE_LISTENING,
            isProcessingSegment = false,
            activeInputDraft = if (initial.sessionMode == LiveSessionMode.TRANSLATE) {
                "Listening · speak in ${initial.sourceLanguage.label}"
            } else {
                "Listening · ask or speak for live AI reply"
            },
            activeOutputDraft = "",
            error = null
        )

        // Keep at most 3 recent spoken segments so live captions never accumulate stale backlog.
        val segmentQueue = Channel<ByteArray>(capacity = 3, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        vadWorkerJob?.cancel()
        vadWorkerJob = scope.launch(Dispatchers.IO) {
            for (wavBytes in segmentQueue) {
                if (!streamingActive) break
                val cur = _state.value
                val src = cur.sourceLanguage
                val dst = cur.targetLanguage
                val sMode = cur.sessionMode
                _state.value = _state.value.copy(
                    isProcessingSegment = true,
                    activeOutputDraft = if (sMode == LiveSessionMode.TRANSLATE) {
                        "Translating to ${dst.label}..."
                    } else {
                        "Thinking..."
                    }
                )
                try {
                    val historyPairs = _state.value.turns.take(4).map { it.sourceText to it.translatedText }
                    var lastPartialMs = 0L
                    val onPartial: (String, String) -> Unit = { srcDraft, outDraft ->
                        val now = System.currentTimeMillis()
                        if (now - lastPartialMs >= PARTIAL_EMIT_THROTTLE_MS || outDraft.isNotEmpty()) {
                            lastPartialMs = now
                            _state.value = _state.value.copy(
                                activeInputDraft = srcDraft.ifBlank { _state.value.activeInputDraft },
                                activeOutputDraft = outDraft.ifBlank { _state.value.activeOutputDraft }
                            )
                        }
                    }

                    val res = if (!apiKey.isNullOrBlank()) {
                        userKeyAiRepo.processLiveAudioSegmentStreaming(
                            wavBytes = wavBytes,
                            sourceLanguageName = "${src.label} (${src.nativeLabel})",
                            targetLanguageName = "${dst.label} (${dst.nativeLabel})",
                            mode = sMode,
                            recentTurns = historyPairs,
                            onPartial = onPartial
                        )
                    } else {
                        firebaseAiRepo.processLiveAudioSegment(
                            wavBytes = wavBytes,
                            sourceLanguageName = "${src.label} (${src.nativeLabel})",
                            targetLanguageName = "${dst.label} (${dst.nativeLabel})",
                            mode = sMode,
                            recentTurns = historyPairs,
                            onPartial = onPartial
                        )
                    }

                    if (res.hasSpeech && (res.sourceTranscript.isNotBlank() || res.outputText.isNotBlank())) {
                        val turn = LiveTranslationTurn(
                            mode = sMode,
                            sourceLanguage = src,
                            targetLanguage = dst,
                            sourceText = res.sourceTranscript.ifBlank { "Spoken phrase" },
                            translatedText = res.outputText.ifBlank { res.sourceTranscript }
                        )
                        _state.value = _state.value.copy(
                            isProcessingSegment = false,
                            activeInputDraft = turn.sourceText,
                            activeOutputDraft = turn.translatedText,
                            turns = listOf(turn) + _state.value.turns,
                            error = null
                        )
                        speakOutputIfUnmuted(turn.translatedText, dst, turn.id)
                    } else {
                        _state.value = _state.value.copy(
                            isProcessingSegment = false,
                            activeInputDraft = if (streamingActive) "Listening for speech..." else "",
                            activeOutputDraft = ""
                        )
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    Log.e(TAG, "Live VAD segment processing failed", e)
                    _state.value = _state.value.copy(
                        isProcessingSegment = false,
                        activeOutputDraft = "",
                        error = e.localizedMessage ?: "Live caption request failed."
                    )
                }
            }
        }

        micJob?.cancel()
        micJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            val segmentBuf = ByteArrayOutputStream()
            val preRoll = ArrayDeque<ByteArray>()
            var inSpeech = false
            var speechMs = 0
            var silentMs = 0

            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(4096)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Microphone hardware could not start.")
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
                recorder.startRecording()

                val chunk = ByteArray(2048) // ~64 ms
                while (streamingActive && currentCoroutineContext().isActive) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read <= 0) continue

                    val copy = chunk.copyOf(read)
                    val rms = AudioRecorderHelper.computeNormalizedRms(copy, read)

                    // Guard against stuck TTS flag via timeout, while allowing loud user barge-in.
                    val ttsStart = ttsStartedAtMs
                    val ttsActive = ttsStart != 0L && (System.currentTimeMillis() - ttsStart) < TTS_SUPPRESS_MAX_MS
                    if (ttsStart != 0L && !ttsActive) {
                        ttsStartedAtMs = 0L
                    }
                    if (ttsActive) {
                        if (rms >= BARGE_IN_RMS_THRESHOLD) {
                            ttsStartedAtMs = 0L
                            runCatching { tts?.stop() }
                        } else {
                            _micAmplitude.value = 0f
                            continue
                        }
                    }

                    _micAmplitude.value = rms

                    val chunkMs = ((read.toLong() * 1000L) / (INPUT_SAMPLE_RATE * 2L)).toInt().coerceAtLeast(32)
                    val voiceActive = rms >= VAD_RMS_THRESHOLD

                    if (!inSpeech) {
                        preRoll.addLast(copy)
                        while (preRoll.size > PRE_ROLL_CHUNKS) preRoll.removeFirst()
                        if (voiceActive) {
                            inSpeech = true
                            speechMs = chunkMs
                            silentMs = 0
                            segmentBuf.reset()
                            preRoll.forEach { segmentBuf.write(it) }
                            preRoll.clear()
                            _state.value = _state.value.copy(
                                activeInputDraft = "Listening...",
                                error = null
                            )
                        }
                    } else {
                        segmentBuf.write(copy)
                        if (voiceActive) {
                            speechMs += chunkMs
                            silentMs = 0
                        } else {
                            silentMs += chunkMs
                        }

                        val shouldFlush = (silentMs >= SILENCE_END_MS && speechMs >= MIN_SPEECH_MS) ||
                            segmentBuf.size() >= MAX_VAD_SEGMENT_BYTES

                        if (shouldFlush) {
                            val pcm = segmentBuf.toByteArray()
                            segmentBuf.reset()
                            inSpeech = false
                            speechMs = 0
                            silentMs = 0
                            if (pcm.size >= MIN_SEGMENT_BYTES) {
                                segmentQueue.trySend(
                                    AudioRecorderHelper.wrapPcmAsWav(pcm, INPUT_SAMPLE_RATE, 1, 16)
                                )
                            }
                        }
                    }
                }

                // Flush trailing spoken audio when user stops session
                if (inSpeech && speechMs >= 220 && segmentBuf.size() >= MIN_SEGMENT_BYTES) {
                    val tail = segmentBuf.toByteArray()
                    segmentQueue.trySend(
                        AudioRecorderHelper.wrapPcmAsWav(tail, INPUT_SAMPLE_RATE, 1, 16)
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e(TAG, "Continuous VAD capture failed", e)
                stopSessionInternal(
                    nextStatus = LiveConnectionStatus.ERROR,
                    errorMessage = e.localizedMessage ?: "Microphone capture failed."
                )
            } finally {
                segmentQueue.close()
                runCatching { echoCanceler?.release() }
                echoCanceler = null
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                _micAmplitude.value = 0f
            }
        }
    }

    private fun speakOutputIfUnmuted(text: String, targetLang: TranslationLanguage, turnId: Long) {
        if (_state.value.isMuted || !ttsReady || text.isBlank()) return
        runCatching {
            val langTag = if (_state.value.sessionMode == LiveSessionMode.AI_REPLY && containsKhmerScript(text)) {
                "km-KH"
            } else {
                targetLang.bcp47
            }
            ttsStartedAtMs = System.currentTimeMillis()
            tts?.language = Locale.forLanguageTag(langTag)
            val rc = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mscan_live_$turnId")
            if (rc != TextToSpeech.SUCCESS) {
                ttsStartedAtMs = 0L
            }
        }.onFailure {
            ttsStartedAtMs = 0L
        }
    }

    private fun containsKhmerScript(text: String): Boolean =
        text.any { it.code in 0x1780..0x17FF }

    fun stopSession() {
        stopSessionInternal(nextStatus = LiveConnectionStatus.IDLE, errorMessage = null)
    }

    private fun stopSessionInternal(
        nextStatus: LiveConnectionStatus,
        errorMessage: String?
    ) {
        streamingActive = false
        micJob?.cancel()
        micJob = null
        vadWorkerJob?.cancel()
        vadWorkerJob = null
        ttsStartedAtMs = 0L
        runCatching { tts?.stop() }
        _micAmplitude.value = 0f
        _state.value = _state.value.copy(
            status = nextStatus,
            isProcessingSegment = false,
            activeInputDraft = if (nextStatus == LiveConnectionStatus.IDLE) "" else _state.value.activeInputDraft,
            activeOutputDraft = if (nextStatus == LiveConnectionStatus.IDLE) "" else _state.value.activeOutputDraft,
            error = errorMessage
        )
    }

    fun release() {
        stopSession()
        runCatching { tts?.shutdown() }
        tts = null
    }

    companion object {
        private const val TAG = "LiveTranslationClient"
        private const val INPUT_SAMPLE_RATE = 16_000
        private const val VAD_RMS_THRESHOLD = 0.032f
        private const val BARGE_IN_RMS_THRESHOLD = 0.085f
        private const val PRE_ROLL_CHUNKS = 4
        private const val MIN_SPEECH_MS = 260
        private const val SILENCE_END_MS = 420
        private const val MAX_VAD_SEGMENT_BYTES = INPUT_SAMPLE_RATE * 2 * 4
        private const val MIN_SEGMENT_BYTES = INPUT_SAMPLE_RATE * 2 / 3
        private const val TTS_SUPPRESS_MAX_MS = 6_500L
        private const val PARTIAL_EMIT_THROTTLE_MS = 45L
    }
}
