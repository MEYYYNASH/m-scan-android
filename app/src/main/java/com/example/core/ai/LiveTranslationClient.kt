package com.example.core.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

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
    val micAmplitude: Float = 0f,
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
 * Uses continuous hands-free VAD (Voice Activity Detection) streaming via Firebase AI Logic + TTS
 * for reliable zero-key live captions, and optionally upgrades to direct BidiGenerateContent
 * WebSocket when a valid API key is present (with automatic silent fallback to VAD on handshake errors).
 */
class LiveTranslationClient(
    context: Context,
    private val firebaseAiRepo: FirebaseAiLogicRepository
) {
    private val appContext = context.applicationContext
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    @Volatile
    private var ttsSpeaking = false

    private var webSocket: WebSocket? = null
    private var wsSetupComplete = false
    private var micJob: Job? = null
    private var vadWorkerJob: Job? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    @Volatile
    private var streamingActive = false

    private val _state = MutableStateFlow(LiveTranslationUiState())
    val state: StateFlow<LiveTranslationUiState> = _state.asStateFlow()

    init {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        ttsSpeaking = true
                    }

                    override fun onDone(utteranceId: String?) {
                        ttsSpeaking = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        ttsSpeaking = false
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
            ttsSpeaking = false
            runCatching { tts?.stop() }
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

        if (!apiKey.isNullOrBlank()) {
            startDirectWebSocketSession(scope, apiKey.trim())
        } else {
            startContinuousVadSession(scope)
        }
    }

    private fun startDirectWebSocketSession(scope: CoroutineScope, apiKey: String) {
        stopSession()
        val cur = _state.value
        val src = cur.sourceLanguage
        val dst = cur.targetLanguage
        val sessionMode = cur.sessionMode

        wsSetupComplete = false
        _state.value = cur.copy(
            mode = LiveTranslationMode.LIVE_WEBSOCKET,
            status = LiveConnectionStatus.CONNECTING,
            activeInputDraft = "Connecting Gemini Live...",
            activeOutputDraft = "",
            error = null
        )

        val systemText = when (sessionMode) {
            LiveSessionMode.TRANSLATE ->
                "You are a simultaneous live voice translator. Listen to spoken ${src.label} (${src.nativeLabel}) " +
                    "and translate it accurately and naturally into ${dst.label} (${dst.nativeLabel}). Speak only the translation concisely."
            LiveSessionMode.AI_REPLY ->
                "You are M-Scan's helpful live voice AI assistant. Listen to the user (Khmer or English) " +
                    "and reply concisely and naturally in ${dst.label} (${dst.nativeLabel}) or the language the user asked in."
        }

        val request = Request.Builder()
            .url(LIVE_WS_URL)
            .header("x-goog-api-key", apiKey)
            .build()

        streamingActive = true
        webSocket = okHttp.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(ws: WebSocket, response: Response) {
                    val setupPayload = JSONObject().put(
                        "setup",
                        JSONObject().apply {
                            put("model", LIVE_API_MODEL)
                            put(
                                "generationConfig",
                                JSONObject().put(
                                    "responseModalities",
                                    JSONArray().put("AUDIO")
                                )
                            )
                            put(
                                "systemInstruction",
                                JSONObject().put(
                                    "parts",
                                    JSONArray().put(JSONObject().put("text", systemText))
                                )
                            )
                            put("inputAudioTranscription", JSONObject())
                            put("outputAudioTranscription", JSONObject())
                        }
                    ).toString()
                    ws.send(setupPayload)
                }

                override fun onMessage(ws: WebSocket, text: String) {
                    handleServerJson(scope, text)
                }

                override fun onMessage(ws: WebSocket, bytes: ByteString) {
                    handleServerJson(scope, bytes.utf8())
                }

                override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                    Log.w(TAG, "Live WebSocket unavailable (${response?.code}); switching to continuous VAD captions", t)
                    if (streamingActive && !wsSetupComplete) {
                        fallbackToContinuousVad(scope)
                    } else if (streamingActive) {
                        stopSessionInternal(
                            nextStatus = LiveConnectionStatus.ERROR,
                            errorMessage = t.localizedMessage ?: "Live connection lost. Tap mic to resume."
                        )
                    }
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (streamingActive && !wsSetupComplete) {
                        Log.w(TAG, "Live WebSocket closed during setup ($code $reason); switching to continuous VAD captions")
                        fallbackToContinuousVad(scope)
                    } else if (streamingActive) {
                        stopSessionInternal(
                            nextStatus = if (code == 1000) LiveConnectionStatus.IDLE else LiveConnectionStatus.ERROR,
                            errorMessage = if (code == 1000) null else reason.ifBlank { "Live session closed ($code)." }
                        )
                    }
                }
            }
        )
    }

    private fun fallbackToContinuousVad(scope: CoroutineScope) {
        streamingActive = false
        runCatching { webSocket?.cancel() }
        webSocket = null
        releaseAudioTrack()
        scope.launch(Dispatchers.Main) {
            startContinuousVadSession(scope)
        }
    }

    private fun handleServerJson(scope: CoroutineScope, rawJson: String) {
        runCatching {
            val root = JSONObject(rawJson)
            if (root.has("setupComplete")) {
                wsSetupComplete = true
                _state.value = _state.value.copy(
                    status = LiveConnectionStatus.LIVE_LISTENING,
                    activeInputDraft = "Listening live...",
                    error = null
                )
                initAudioTrack24k()
                startWsMicStreaming(scope)
                return
            }

            val serverContent = root.optJSONObject("serverContent") ?: return

            serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { delta ->
                if (delta.isNotEmpty()) {
                    val prev = _state.value.activeInputDraft.takeUnless { it.startsWith("Listening") } ?: ""
                    _state.value = _state.value.copy(
                        activeInputDraft = (prev + delta).trimStart()
                    )
                }
            }

            serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { delta ->
                if (delta.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        activeOutputDraft = (_state.value.activeOutputDraft + delta).trimStart()
                    )
                }
            }

            val parts = serverContent.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null) {
                for (i in 0 until parts.length()) {
                    val inlineData = parts.optJSONObject(i)?.optJSONObject("inlineData") ?: continue
                    val mime = inlineData.optString("mimeType")
                    val b64 = inlineData.optString("data")
                    if (mime.startsWith("audio/pcm") && b64.isNotEmpty() && !_state.value.isMuted) {
                        val pcmBytes = Base64.decode(b64, Base64.DEFAULT)
                        audioTrack?.write(pcmBytes, 0, pcmBytes.size)
                    }
                }
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                val cur = _state.value
                val srcText = cur.activeInputDraft.takeUnless { it.startsWith("Listening") }?.trim().orEmpty()
                val dstText = cur.activeOutputDraft.trim()
                if (srcText.isNotEmpty() || dstText.isNotEmpty()) {
                    val turn = LiveTranslationTurn(
                        mode = cur.sessionMode,
                        sourceLanguage = cur.sourceLanguage,
                        targetLanguage = cur.targetLanguage,
                        sourceText = srcText.ifEmpty { "Spoken audio" },
                        translatedText = dstText.ifEmpty { srcText }
                    )
                    _state.value = cur.copy(
                        turns = listOf(turn) + cur.turns,
                        activeInputDraft = "Listening live...",
                        activeOutputDraft = ""
                    )
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "Ignored malformed live message", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startWsMicStreaming(scope: CoroutineScope) {
        micJob?.cancel()
        micJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(3200)

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    INPUT_SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf * 2
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Microphone could not start for live session.")
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
                recorder.startRecording()

                val pcmChunk = ByteArray(3200)
                while (streamingActive && currentCoroutineContext().isActive) {
                    val read = recorder.read(pcmChunk, 0, pcmChunk.size)
                    if (read > 0) {
                        _state.value = _state.value.copy(
                            micAmplitude = AudioRecorderHelper.computeNormalizedRms(pcmChunk, read)
                        )
                        val b64 = Base64.encodeToString(pcmChunk, 0, read, Base64.NO_WRAP)
                        val payload = JSONObject().put(
                            "realtimeInput",
                            JSONObject().put(
                                "audio",
                                JSONObject()
                                    .put("mimeType", "audio/pcm;rate=16000")
                                    .put("data", b64)
                            )
                        ).toString()
                        webSocket?.send(payload)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Mic streaming error", e)
                stopSessionInternal(
                    nextStatus = LiveConnectionStatus.ERROR,
                    errorMessage = e.localizedMessage ?: "Microphone capture interrupted."
                )
            } finally {
                runCatching { echoCanceler?.release() }
                echoCanceler = null
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                _state.value = _state.value.copy(micAmplitude = 0f)
            }
        }
    }

    /**
     * Hands-free continuous Voice Activity Detection (VAD) caption loop:
     * Streams speech phrases continuously into `FirebaseAiLogicRepository.processLiveAudioSegment`
     * without requiring the user to tap Stop on every sentence.
     */
    @SuppressLint("MissingPermission")
    private fun startContinuousVadSession(scope: CoroutineScope) {
        stopSession()
        val initial = _state.value
        streamingActive = true
        _state.value = initial.copy(
            mode = LiveTranslationMode.CONTINUOUS_VAD_FIREBASE,
            status = LiveConnectionStatus.LIVE_LISTENING,
            isProcessingSegment = false,
            activeInputDraft = if (initial.sessionMode == LiveSessionMode.TRANSLATE) {
                "Listening · speak in ${initial.sourceLanguage.label} for live captions"
            } else {
                "Listening · ask or speak for live AI reply"
            },
            activeOutputDraft = "",
            error = null
        )

        val segmentQueue = Channel<ByteArray>(Channel.UNLIMITED)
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
                        "Translating caption to ${dst.label}..."
                    } else {
                        "Generating AI reply..."
                    }
                )
                try {
                    val historyPairs = _state.value.turns.take(4).map { it.sourceText to it.translatedText }
                    val res = firebaseAiRepo.processLiveAudioSegment(
                        wavBytes = wavBytes,
                        sourceLanguageName = "${src.label} (${src.nativeLabel})",
                        targetLanguageName = "${dst.label} (${dst.nativeLabel})",
                        mode = sMode,
                        recentTurns = historyPairs
                    )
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

                    // Suppress VAD trigger while TTS is reading aloud unless echo canceler isolates mic
                    if (ttsSpeaking) {
                        _state.value = _state.value.copy(micAmplitude = 0f)
                        continue
                    }

                    val copy = chunk.copyOf(read)
                    val rms = AudioRecorderHelper.computeNormalizedRms(copy, read)
                    _state.value = _state.value.copy(micAmplitude = rms)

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
                                activeInputDraft = "Capturing speech...",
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
                if (inSpeech && speechMs >= 320 && segmentBuf.size() >= MIN_SEGMENT_BYTES) {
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
                _state.value = _state.value.copy(micAmplitude = 0f)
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
            tts?.language = Locale.forLanguageTag(langTag)
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mscan_live_$turnId")
        }
    }

    private fun containsKhmerScript(text: String): Boolean =
        text.any { it.code in 0x1780..0x17FF }

    private fun initAudioTrack24k() {
        releaseAudioTrack()
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        audioTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack?.play()
    }

    private fun releaseAudioTrack() {
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.release() }
        audioTrack = null
    }

    fun stopSession() {
        stopSessionInternal(nextStatus = LiveConnectionStatus.IDLE, errorMessage = null)
    }

    private fun stopSessionInternal(
        nextStatus: LiveConnectionStatus,
        errorMessage: String?
    ) {
        streamingActive = false
        wsSetupComplete = false
        micJob?.cancel()
        micJob = null
        vadWorkerJob?.cancel()
        vadWorkerJob = null
        runCatching { webSocket?.close(1000, "User stopped") }
        webSocket = null
        releaseAudioTrack()
        ttsSpeaking = false
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(
            status = nextStatus,
            micAmplitude = 0f,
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
        private const val OUTPUT_SAMPLE_RATE = 24_000
        private const val VAD_RMS_THRESHOLD = 0.052f
        private const val PRE_ROLL_CHUNKS = 5
        private const val MIN_SPEECH_MS = 450
        private const val SILENCE_END_MS = 900
        private const val MAX_VAD_SEGMENT_BYTES = INPUT_SAMPLE_RATE * 2 * 7
        private const val MIN_SEGMENT_BYTES = INPUT_SAMPLE_RATE * 2 / 2
        private const val LIVE_API_MODEL = "models/gemini-2.5-flash-native-audio-preview-09-2025"
        private const val LIVE_WS_URL =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
