package com.example.core.scanner

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrAvailabilityStatus(val badgeLabel: String) {
    READY("Offline On-Device"),
    AI_VISION("AI Vision OCR"),
    PLANNED("Not Supported in ML Kit")
}

data class OcrLanguageOption(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val engineNote: String,
    val status: OcrAvailabilityStatus
)

data class OcrExtractionResult(
    val text: String,
    val blockCount: Int,
    val pageCountProcessed: Int,
    val languageCode: String
)

object OcrLanguageCatalog {
    val languages: List<OcrLanguageOption> = listOf(
        OcrLanguageOption(
            code = "en",
            displayName = "English & Latin Scripts",
            nativeName = "English / Français / Español / Deutsch",
            engineNote = "Google ML Kit Text Recognition v2 (100% offline on-device)",
            status = OcrAvailabilityStatus.READY
        ),
        OcrLanguageOption(
            code = "km",
            displayName = "Khmer & Bilingual",
            nativeName = "ភាសាខ្មែរ + English",
            engineNote = "Gemini AI Vision OCR — extracts Khmer Unicode, English, and mixed scripts using your Gemini API key in Settings (requires internet).",
            status = OcrAvailabilityStatus.AI_VISION
        )
    )
}

class OcrEngine {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    /**
     * Serializes on-device ML Kit text recognition requests so concurrent smart-naming
     * and export OCR jobs never collide or race on bitmap lifecycle.
     */
    private val mlKitMutex = Mutex()

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        languageCode: String = "en",
        visionExtractor: (suspend (ByteArray) -> String)? = null,
        recycleWhenDone: Boolean = false
    ): OcrExtractionResult {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return OcrExtractionResult(
                text = "",
                blockCount = 0,
                pageCountProcessed = 0,
                languageCode = languageCode
            )
        }

        if (languageCode == "km") {
            try {
                val extractor = visionExtractor
                    ?: throw IllegalStateException(
                        "Khmer & Bilingual OCR requires an internet connection."
                    )
                val jpegBytes = bitmapToJpegBytes(bitmap, quality = 88)
                val extracted = extractor(jpegBytes).trim()
                val blocks = extracted.split(Regex("\\n\\s*\\n")).count { it.isNotBlank() }
                return OcrExtractionResult(
                    text = extracted,
                    blockCount = blocks.coerceAtLeast(if (extracted.isNotBlank()) 1 else 0),
                    pageCountProcessed = 1,
                    languageCode = languageCode
                )
            } finally {
                if (recycleWhenDone && !bitmap.isRecycled) {
                    runCatching { bitmap.recycle() }
                }
            }
        }

        return mlKitMutex.withLock {
            if (bitmap.isRecycled) {
                return@withLock OcrExtractionResult("", 0, 0, languageCode)
            }
            val inputImage = InputImage.fromBitmap(bitmap, 0)
            suspendCancellableCoroutine { cont ->
                latinRecognizer.process(inputImage)
                    .addOnSuccessListener { visionText ->
                        val paragraphs = visionText.textBlocks.mapNotNull { block ->
                            val cleaned = block.lines.joinToString("\n") { it.text.trim() }.trim()
                            cleaned.ifBlank { null }
                        }
                        val formatted = paragraphs.joinToString("\n\n")
                        if (cont.isActive) {
                            cont.resume(
                                OcrExtractionResult(
                                    text = formatted,
                                    blockCount = paragraphs.size,
                                    pageCountProcessed = 1,
                                    languageCode = languageCode
                                )
                            )
                        }
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) {
                            cont.resumeWithException(error)
                        }
                    }
                    .addOnCompleteListener {
                        // Recycle ONLY inside addOnCompleteListener after ML Kit's native worker
                        // thread has completely finished reading the bitmap pixels (even on cancel).
                        if (recycleWhenDone && !bitmap.isRecycled) {
                            runCatching { bitmap.recycle() }
                        }
                    }
            }
        }
    }

    suspend fun recognizeFile(
        file: File,
        isPdf: Boolean,
        languageCode: String = "en",
        visionExtractor: (suspend (ByteArray) -> String)? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): OcrExtractionResult =
        withContext(Dispatchers.IO) {
            if (!file.exists()) throw IllegalStateException("File not found for OCR.")
            if (languageCode == "km" && visionExtractor == null) {
                throw IllegalStateException(
                    "Khmer & Bilingual OCR requires your Gemini API key in Settings and an internet connection."
                )
            }

            if (!isPdf) {
                onProgress(
                    0.18f,
                    if (languageCode == "km") "Preparing image for Khmer AI Vision..." else "Scanning image with ML Kit..."
                )
                val maxDim = if (languageCode == "km") 1800 else 2200
                val bitmap = ImageProcessor.loadBitmapWithExif(file, maxDim = maxDim)
                    ?: throw IllegalStateException("Unable to decode image for OCR.")
                onProgress(
                    0.38f,
                    if (languageCode == "km") "Recognizing Khmer & English text..." else "Extracting text blocks..."
                )
                val res = recognizeBitmap(
                    bitmap = bitmap,
                    languageCode = languageCode,
                    visionExtractor = visionExtractor,
                    recycleWhenDone = true
                )
                onProgress(0.96f, "Finalizing text...")
                return@withContext res
            }

            // PDF OCR: render each page (up to 10 for AI Vision, 20 for local ML Kit)
            val combined = StringBuilder()
            var totalBlocks = 0
            var pagesDone = 0
            val pageLimit = if (languageCode == "km") 10 else 20
            val maxRenderWidth = if (languageCode == "km") 1600 else 2200

            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val limit = renderer.pageCount.coerceAtMost(pageLimit)
                    onProgress(0.10f, "Preparing $limit PDF page(s)...")
                    for (idx in 0 until limit) {
                        val beforePct = com.example.core.ai.AiProgressMath.pageProgress(
                            pageIndexZeroBased = idx - 1,
                            totalPages = limit,
                            base = 0.12f,
                            maxCap = 0.90f
                        )
                        onProgress(
                            beforePct.coerceAtLeast(0.12f),
                            if (languageCode == "km") {
                                "Khmer AI Vision: page ${idx + 1} of $limit..."
                            } else {
                                "Extracting page ${idx + 1} of $limit..."
                            }
                        )
                        renderer.openPage(idx).use { page ->
                            val scale = 2.0f
                            val width = (page.width * scale).toInt().coerceIn(600, maxRenderWidth)
                            val height = (page.height * (width.toFloat() / page.width.coerceAtLeast(1)))
                                .toInt().coerceIn(600, 3000)
                            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val res = recognizeBitmap(
                                bitmap = bmp,
                                languageCode = languageCode,
                                visionExtractor = visionExtractor,
                                recycleWhenDone = true
                            )
                            if (res.text.isNotBlank()) {
                                if (combined.isNotEmpty()) combined.append("\n\n--- Page ${idx + 1} ---\n\n")
                                combined.append(res.text)
                                totalBlocks += res.blockCount
                            }
                            pagesDone++
                            val afterPct = com.example.core.ai.AiProgressMath.pageProgress(
                                pageIndexZeroBased = idx,
                                totalPages = limit,
                                base = 0.14f,
                                maxCap = 0.94f
                            )
                            onProgress(afterPct, "Completed page $pagesDone of $limit")
                        }
                    }
                }
            }

            onProgress(0.98f, "Saving OCR result...")
            OcrExtractionResult(
                text = combined.toString(),
                blockCount = totalBlocks,
                pageCountProcessed = pagesDone,
                languageCode = languageCode
            )
        }

    private fun bitmapToJpegBytes(bitmap: Bitmap, quality: Int): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 95), out)
        return out.toByteArray()
    }
}
