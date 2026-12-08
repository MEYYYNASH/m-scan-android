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
 * in memory (capped safely under 20 MB) and emits real-time RMS amplitude & elapsed seconds.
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
    private var pcmBuffer = ByteArrayOutputStream()

    @Volatile
    private var recordingFlag = false

    @SuppressLint("MissingPermission")
    fun startRecording(scope: CoroutineScope, onError: (String) -> Unit) {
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
        recordingFlag = true
        _isRecording.value = true
        _elapsedSeconds.value = 0
        _amplitude.value = 0f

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
                val chunk = ByteArray(2048)
                while (recordingFlag && currentCoroutineContext().isActive) {
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read > 0) {
                        synchronized(pcmBuffer) {
                            if (pcmBuffer.size() + read <= MAX_PCM_BYTES) {
                                pcmBuffer.write(chunk, 0, read)
                            } else {
                                recordingFlag = false
                            }
                        }
                        _amplitude.value = computeNormalizedRms(chunk, read)
                    }
                }
            } catch (e: Exception) {
                recordingFlag = false
                _isRecording.value = false
                onError(e.localizedMessage ?: "Microphone capture failed.")
            } finally {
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
        timerJob?.cancel()
        recordJob = null
        timerJob = null
        _isRecording.value = false
        _amplitude.value = 0f
        val pcm = synchronized(pcmBuffer) { pcmBuffer.toByteArray() }
        if (pcm.isEmpty()) {
            throw IllegalStateException("No audio was recorded. Hold or speak for at least a second.")
        }
        return wrapPcmAsWav(pcm, SAMPLE_RATE, channels = 1, bitsPerSample = 16)
    }

    fun cancelRecording() {
        recordingFlag = false
        recordJob?.cancel()
        timerJob?.cancel()
        recordJob = null
        timerJob = null
        _isRecording.value = false
        _amplitude.value = 0f
        synchronized(pcmBuffer) { pcmBuffer.reset() }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val MAX_PCM_BYTES = 18 * 1024 * 1024 // ~9.5 minutes at 16kHz mono 16-bit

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
                    throw IllegalArgumentException("Selected audio file is empty.")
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
