package com.example.core.ai

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

data class LoadedAudioPayload(
    val fileName: String,
    val mimeType: String,
    val bytes: ByteArray
)

/**
 * Native 16 kHz mono PCM16 microphone recorder that encodes standard RIFF WAV bytes
 * in memory (capped safely under 20 MB), emits real-time RMS amplitude & elapsed seconds,
 * and optionally dispatches rolling VAD speech segments for live real-time captioning.
 */
class AudioRecorderHelper {
    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _elapsedSeconds = MutableStateFlow(0)
    val elapsedSeconds: StateFlow<Int> = _elapsedSeconds.asStateFlow()

    private var recordJob: Job? = null
    private var timerJob: Job? = null
    private var vadConsumerJob: Job? = null
    private var pcmBuffer = ByteArrayOutputStream()
    private val segmentBuffer = ByteArrayOutputStream()

    @Volatile
    private var recordingFlag = false

    @SuppressLint("MissingPermission")
    fun startRecording(
        scope: CoroutineScope,
        onSpeechSegmentWav: (suspend (ByteArray) -> Unit)? = null,
        onError: (String) -> Unit
    ) {
        if (recordingFlag) return
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf == AudioRecord.ERROR || minBuf == AudioRecord.ERROR_BAD_VALUE) {
            onError("Microphone hardware is unavailable on this device.")
            return
        }

        pcmBuffer = ByteArrayOutputStream()
        synchronized(segmentBuffer) { segmentBuffer.reset() }
        recordingFlag = true
        _isRecording.value = true
        _elapsedSeconds.value = 0
        _amplitude.value = 0f

        val segmentChannel: Channel<ByteArray>? = if (onSpeechSegmentWav != null) {
            Channel<ByteArray>(Channel.UNLIMITED).also { ch ->
                vadConsumerJob?.cancel()
                vadConsumerJob = scope.launch(Dispatchers.IO) {
                    for (wav in ch) {
                        runCatching { onSpeechSegmentWav(wav) }
                    }
                }
            }
        } else {
            vadConsumerJob?.cancel()
            vadConsumerJob = null
            null
        }

        timerJob?.cancel()
        timerJob = scope.launch {
            val startMs = System.currentTimeMillis()
            while (recordingFlag && currentCoroutineContext().isActive) {
                _elapsedSeconds.value = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                delay(250)
            }
        }

        recordJob?.cancel()
        recordJob = scope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            val preRoll = ArrayDeque<ByteArray>()
            var inSpeech = false
            var speechMs = 0
            var silentMs = 0

            try {
                val bufferBytes = (minBuf * 2).coerceAtLeast(4096)
                recorder = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    throw IllegalStateException("Could not initialize microphone recorder.")
                }
                recorder.startRecording()
                val chunk = ByteArray(2048) // ~64ms at 16kHz mono PCM16
                while (recordingFlag && currentCoroutineContext().isActive) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        val copy = chunk.copyOf(read)
                        synchronized(pcmBuffer) {
                            if (pcmBuffer.size() + read <= MAX_PCM_BYTES) {
                                pcmBuffer.write(copy, 0, read)
                            } else {
                                recordingFlag = false
                            }
                        }
                        val rms = computeNormalizedRms(copy, read)
                        _amplitude.value = rms

                        if (segmentChannel != null) {
                            val chunkMs = ((read.toLong() * 1000L) / (SAMPLE_RATE * 2L)).toInt().coerceAtLeast(32)
                            val voiceActive = rms >= VAD_RMS_THRESHOLD
                            if (!inSpeech) {
                                preRoll.addLast(copy)
                                while (preRoll.size > PRE_ROLL_CHUNKS) preRoll.removeFirst()
                                if (voiceActive) {
                                    inSpeech = true
                                    speechMs = chunkMs
                                    silentMs = 0
                                    synchronized(segmentBuffer) {
                                        preRoll.forEach { segmentBuffer.write(it) }
                                    }
                                    preRoll.clear()
                                }
                            } else {
                                synchronized(segmentBuffer) {
                                    segmentBuffer.write(copy)
                                }
                                if (voiceActive) {
                                    speechMs += chunkMs
                                    silentMs = 0
                                } else {
                                    silentMs += chunkMs
                                }

                                val segBytes = synchronized(segmentBuffer) { segmentBuffer.size() }
                                val shouldFlush = (silentMs >= SILENCE_END_MS && speechMs >= MIN_SPEECH_MS) ||
                                    segBytes >= MAX_VAD_SEGMENT_PCM_BYTES
                                if (shouldFlush) {
                                    val segPcm = synchronized(segmentBuffer) {
                                        segmentBuffer.toByteArray().also { segmentBuffer.reset() }
                                    }
                                    inSpeech = false
                                    speechMs = 0
                                    silentMs = 0
                                    if (segPcm.size >= MIN_EMIT_PCM_BYTES) {
                                        segmentChannel.trySend(wrapPcmAsWav(segPcm, SAMPLE_RATE, 1, 16))
                                    }
                                }
                            }
                        }
                    }
                }

                // Flush trailing spoken segment when recording stops
                if (segmentChannel != null && inSpeech && speechMs >= 220) {
                    val tail = synchronized(segmentBuffer) {
                        segmentBuffer.toByteArray().also { segmentBuffer.reset() }
                    }
                    if (tail.size >= MIN_EMIT_PCM_BYTES) {
                        segmentChannel.trySend(wrapPcmAsWav(tail, SAMPLE_RATE, 1, 16))
                    }
                }
            } catch (e: Exception) {
                recordingFlag = false
                _isRecording.value = false
                onError(e.localizedMessage ?: "Microphone capture failed.")
            } finally {
                segmentChannel?.close()
                runCatching { recorder?.stop() }
                runCatching { recorder?.release() }
                _amplitude.value = 0f
                _isRecording.value = false
            }
        }
    }

    suspend fun stopRecordingAndBuildWav(): ByteArray {
        recordingFlag = false
        recordJob?.join()
        vadConsumerJob?.join()
        timerJob?.cancel()
        recordJob = null
        vadConsumerJob = null
        timerJob = null
        _isRecording.value = false
        _amplitude.value = 0f
        val pcm = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        if (pcm.isEmpty()) {
            throw IllegalStateException("No audio was recorded. Speak for at least a second.")
        }
        return wrapPcmAsWav(pcm, SAMPLE_RATE, channels = 1, bitsPerSample = 16)
    }

    suspend fun awaitLiveSegmentsDrain() {
        recordingFlag = false
        recordJob?.join()
        vadConsumerJob?.join()
        timerJob?.cancel()
        recordJob = null
        vadConsumerJob = null
        timerJob = null
        _isRecording.value = false
        _amplitude.value = 0f
    }

    fun getFullRecordedWavOrNull(): ByteArray? {
        val pcm = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        if (pcm.isEmpty()) return null
        return wrapPcmAsWav(pcm, SAMPLE_RATE, channels = 1, bitsPerSample = 16)
    }

    fun cancelRecording() {
        recordingFlag = false
        recordJob?.cancel()
        vadConsumerJob?.cancel()
        timerJob?.cancel()
        recordJob = null
        vadConsumerJob = null
        timerJob = null
        _isRecording.value = false
        _amplitude.value = 0f
        synchronized(pcmBuffer) { pcmBuffer.reset() }
        synchronized(segmentBuffer) { segmentBuffer.reset() }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val MAX_PCM_BYTES = 18 * 1024 * 1024 // ~9.5 minutes at 16kHz mono 16-bit
        private const val VAD_RMS_THRESHOLD = 0.032f
        private const val PRE_ROLL_CHUNKS = 4 // ~256 ms pre-speech context
        private const val MIN_SPEECH_MS = 260
        private const val SILENCE_END_MS = 450
        private const val MAX_VAD_SEGMENT_PCM_BYTES = SAMPLE_RATE * 2 * 4 // 4 seconds max per live caption chunk
        private const val MIN_EMIT_PCM_BYTES = SAMPLE_RATE * 2 / 3 // ~0.33 seconds minimum

        fun computeNormalizedRms(pcm16Le: ByteArray, length: Int): Float {
            if (length < 2) return 0f
            var sumSq = 0.0
            val samples = length / 2
            var i = 0
            while (i + 1 < length) {
                val lo = pcm16Le[i].toInt() and 0xFF
                val hi = pcm16Le[i + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort().toDouble()
                sumSq += sample * sample
                i += 2
            }
            val rms = sqrt(sumSq / samples.coerceAtLeast(1))
            return (rms / 14_000.0).toFloat().coerceIn(0f, 1f)
        }

        fun wrapPcmAsWav(
            pcmData: ByteArray,
            sampleRate: Int,
            channels: Int,
            bitsPerSample: Int
        ): ByteArray {
            val byteRate = sampleRate * channels * (bitsPerSample / 8)
            val blockAlign = channels * (bitsPerSample / 8)
            val totalDataLen = pcmData.size + 36
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt(totalDataLen)
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16) // PCM fmt chunk size
                putShort(1) // PCM format
                putShort(channels.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmData.size)
            }.array()
            return header + pcmData
        }

        suspend fun loadAudioFromUri(context: Context, uri: Uri): LoadedAudioPayload =
            withContext(Dispatchers.IO) {
                var displayName = "Audio_Recording"
                var reportedSize = -1L
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }
                if (reportedSize > OfficeFileExtractor.MAX_FILE_BYTES) {
                    throw IllegalArgumentException("Audio file exceeds the 20 MB limit.")
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalArgumentException("Could not read selected audio file.")
                if (bytes.isEmpty()) {
                    throw IllegalStateException("Selected audio file is empty.")
                }
                if (bytes.size.toLong() > OfficeFileExtractor.MAX_FILE_BYTES) {
                    throw IllegalArgumentException("Audio file exceeds the 20 MB limit.")
                }
                val ext = displayName.substringAfterLast('.', "").lowercase()
                val resolvedMime = context.contentResolver.getType(uri)?.takeIf { it.startsWith("audio/") }
                    ?: when (ext) {
                        "mp3" -> "audio/mpeg"
                        "wav" -> "audio/wav"
                        "m4a", "mp4" -> "audio/mp4"
                        "ogg" -> "audio/ogg"
                        "aac" -> "audio/aac"
                        "flac" -> "audio/flac"
                        else -> "audio/mpeg"
                    }
                LoadedAudioPayload(displayName, resolvedMime, bytes)
            }
    }
}
