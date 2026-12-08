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
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    TURN_BASED_FIREBASE
}

enum class LiveConnectionStatus {
    IDLE,
    CONNECTING,
    LIVE_LISTENING,
    TRANSLATING_TURN,
    ERROR
}

data class LiveTranslationTurn(
    val id: Long = System.nanoTime(),
    val sourceLanguage: TranslationLanguage,
    val targetLanguage: TranslationLanguage,
    val sourceText: String,
    val translatedText: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class LiveTranslationUiState(
    val sourceLanguage: TranslationLanguage = TranslationLanguageCatalog.KHMER,
    val targetLanguage: TranslationLanguage = TranslationLanguageCatalog.ENGLISH,
    val mode: LiveTranslationMode = LiveTranslationMode.TURN_BASED_FIREBASE,
    val status: LiveConnectionStatus = LiveConnectionStatus.IDLE,
    val isMuted: Boolean = false,
    val micAmplitude: Float = 0f,
    val activeInputDraft: String = "",
    val activeOutputDraft: String = "",
    val turns: List<LiveTranslationTurn> = emptyList(),
    val error: String? = null
)

/**
 * Dual-mode Live Voice Translation engine:
 * 1. Direct real-time speech-to-speech WebSocket to `gemini-4-live-translate` (v1beta)
 *    with 16 kHz PCM capture + 24 kHz PCM voice playback when a Gemini API key is configured.
 * 2. Zero-key Turn-Based Live Voice Translation via Firebase AI Logic + Android TextToSpeech
 *    when no direct API key is configured.
 */
class LiveTranslationClient(
    context: Context,
    private val firebaseAiRepo: FirebaseAiLogicRepository
) {
    private val appContext = context.applicationContext
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for persistent WebSocket
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val fallbackRecorder = AudioRecorderHelper()
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var webSocket: WebSocket? = null
    private var micJob: Job? = null
    private var ampBridgeJob: Job? = null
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
            }
        }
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
            current.status == LiveConnectionStatus.CONNECTING
        ) {
            if (current.mode == LiveTranslationMode.TURN_BASED_FIREBASE && fallbackRecorder.isRecording.value) {
                finishFallbackTurn(scope)
            } else {
                stopSession()
            }
            return
        }

        if (!apiKey.isNullOrBlank()) {
            startDirectWebSocketSession(scope, apiKey.trim())
        } else {
            startFallbackTurnRecording(scope)
        }
    }

    private fun startDirectWebSocketSession(scope: CoroutineScope, apiKey: String) {
        stopSession()
        val src = _state.value.sourceLanguage
        val dst = _state.value.targetLanguage
        _state.value = _state.value.copy(
            mode = LiveTranslationMode.LIVE_WEBSOCKET,
            status = LiveConnectionStatus.CONNECTING,
            activeInputDraft = "",
            activeOutputDraft = "",
            error = null
        )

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
                            put("model", "models/gemini-4-live-translate")
                            put(
                                "generationConfig",
                                JSONObject().put(
                                    "responseModalities",
                                    JSONArray().put("AUDIO")
                                )
                            )
                            put("inputAudioTranscription", JSONObject())
                            put("outputAudioTranscription", JSONObject())
                            put(
                                "translationConfig",
                                JSONObject()
                                    .put("sourceLanguageCode", src.bcp47)
                                    .put("targetLanguageCode", dst.bcp47)
                            )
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
                    Log.e(TAG, "Live translation WebSocket failed", t)
                    val code = response?.code
                    val friendly = when (code) {
                        401, 403 -> "Invalid or unauthorized API key for Live Translation. Check Settings or clear the key to use zero-key voice mode."
                        404 -> "Live Translation model is unavailable for this API key."
                        else -> t.localizedMessage ?: "Live Translation connection lost."
                    }
                    stopSessionInternal(
                        nextStatus = LiveConnectionStatus.ERROR,
                        errorMessage = friendly
                    )
                }

                override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                    if (streamingActive) {
                        stopSessionInternal(
                            nextStatus = if (code == 1000) LiveConnectionStatus.IDLE else LiveConnectionStatus.ERROR,
                            errorMessage = if (code == 1000) null else reason.ifBlank { "Live session closed ($code)." }
                        )
                    }
                }
            }
        )
    }

    private fun handleServerJson(scope: CoroutineScope, rawJson: String) {
        runCatching {
            val root = JSONObject(rawJson)
            if (root.has("setupComplete")) {
                _state.value = _state.value.copy(
                    status = LiveConnectionStatus.LIVE_LISTENING,
                    error = null
                )
                initAudioTrack24k()
                startMicStreaming(scope)
                return
            }

            val serverContent = root.optJSONObject("serverContent") ?: return

            serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { delta ->
                if (delta.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        activeInputDraft = (_state.value.activeInputDraft + delta).trimStart()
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
                val srcText = cur.activeInputDraft.trim()
                val dstText = cur.activeOutputDraft.trim()
                if (srcText.isNotEmpty() || dstText.isNotEmpty()) {
                    val turn = LiveTranslationTurn(
                        sourceLanguage = cur.sourceLanguage,
                        targetLanguage = cur.targetLanguage,
                        sourceText = srcText.ifEmpty { "Spoken audio" },
                        translatedText = dstText.ifEmpty { srcText }
                    )
                    _state.value = cur.copy(
                        turns = listOf(turn) + cur.turns,
                        activeInputDraft = "",
                        activeOutputDraft = ""
                    )
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "Ignored malformed live message", e)
        }
    }

    @SuppressLint("MissingPermission")
    private fun startMicStreaming(scope: CoroutineScope) {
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
                    throw IllegalStateException("Microphone could not start for live translation.")
                }
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(recorder.audioSessionId)?.apply {
                        enabled = true
                    }
                }
                recorder.startRecording()

                val pcmChunk = ByteArray(3200) // ~100 ms of 16 kHz mono 16-bit PCM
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

    private fun startFallbackTurnRecording(scope: CoroutineScope) {
        _state.value = _state.value.copy(
            mode = LiveTranslationMode.TURN_BASED_FIREBASE,
            status = LiveConnectionStatus.LIVE_LISTENING,
            activeInputDraft = "Listening... tap mic again to translate",
            activeOutputDraft = "",
            error = null
        )
        fallbackRecorder.startRecording(scope) { err ->
            _state.value = _state.value.copy(
                status = LiveConnectionStatus.ERROR,
                activeInputDraft = "",
                error = err
            )
        }
        ampBridgeJob?.cancel()
        ampBridgeJob = scope.launch {
            fallbackRecorder.amplitude.collect { amp ->
                _state.value = _state.value.copy(micAmplitude = amp)
            }
        }
    }

    private fun finishFallbackTurn(scope: CoroutineScope) {
        val src = _state.value.sourceLanguage
        val dst = _state.value.targetLanguage
        scope.launch {
            ampBridgeJob?.cancel()
            _state.value = _state.value.copy(
                status = LiveConnectionStatus.TRANSLATING_TURN,
                micAmplitude = 0f,
                activeInputDraft = "Translating ${src.label} to ${dst.label}..."
            )
            try {
                val wavBytes = fallbackRecorder.stopRecordingAndBuildWav()
                val (spoken, translated) = firebaseAiRepo.translateAudioTurn(
                    wavBytes = wavBytes,
                    sourceLanguageName = "${src.label} (${src.nativeLabel})",
                    targetLanguageName = "${dst.label} (${dst.nativeLabel})"
                )
                val turn = LiveTranslationTurn(
                    sourceLanguage = src,
                    targetLanguage = dst,
                    sourceText = spoken.ifBlank { "Spoken phrase" },
                    translatedText = translated
                )
                _state.value = _state.value.copy(
                    status = LiveConnectionStatus.IDLE,
                    activeInputDraft = "",
                    activeOutputDraft = "",
                    turns = listOf(turn) + _state.value.turns,
                    error = null
                )
                if (!_state.value.isMuted && ttsReady) {
                    runCatching {
                        tts?.language = Locale.forLanguageTag(dst.bcp47)
                        tts?.speak(translated, TextToSpeech.QUEUE_FLUSH, null, "mscan_live_${turn.id}")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Turn translation failed", e)
                _state.value = _state.value.copy(
                    status = LiveConnectionStatus.ERROR,
                    activeInputDraft = "",
                    activeOutputDraft = "",
                    error = e.localizedMessage ?: "Translation failed. Please try again."
                )
            }
        }
    }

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
        ampBridgeJob?.cancel()
        ampBridgeJob = null
        fallbackRecorder.cancelRecording()
        runCatching { webSocket?.close(1000, "User stopped") }
        webSocket = null
        releaseAudioTrack()
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(
            status = nextStatus,
            micAmplitude = 0f,
            activeInputDraft = "",
            activeOutputDraft = "",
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
        private const val LIVE_WS_URL =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
