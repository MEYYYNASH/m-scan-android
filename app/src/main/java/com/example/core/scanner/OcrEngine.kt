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
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class OcrAvailabilityStatus(val badgeLabel: String) {
    READY("On-Device Ready"),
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
            displayName = "Khmer",
            nativeName = "ភាសាខ្មែរ",
            engineNote = "Not supported by Google ML Kit v2. Requires bundling Tesseract (khm.traineddata) in a future release.",
            status = OcrAvailabilityStatus.PLANNED
        )
    )
}

class OcrEngine {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeBitmap(bitmap: Bitmap, languageCode: String = "en"): OcrExtractionResult {
        if (languageCode == "km") {
            throw UnsupportedOperationException(
                "Khmer OCR is not supported by Google ML Kit v2. Switch to English & Latin Scripts for on-device OCR."
            )
        }
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        return suspendCancellableCoroutine { cont ->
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
        }
    }

    suspend fun recognizeFile(file: File, isPdf: Boolean, languageCode: String = "en"): OcrExtractionResult =
        withContext(Dispatchers.IO) {
            if (!file.exists()) throw IllegalStateException("File not found for OCR.")
            if (languageCode == "km") {
                throw UnsupportedOperationException(
                    "Khmer OCR is not supported by Google ML Kit v2. Use English & Latin Scripts for on-device extraction."
                )
            }

            if (!isPdf) {
                val bitmap = ImageProcessor.loadBitmapWithExif(file, maxDim = 2200)
                    ?: throw IllegalStateException("Unable to decode image for OCR.")
                try {
                    return@withContext recognizeBitmap(bitmap, languageCode)
                } finally {
                    bitmap.recycle()
                }
            }

            // PDF OCR: render each page up to 20 pages and recognize with ML Kit
            val combined = StringBuilder()
            var totalBlocks = 0
            var pagesDone = 0
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val limit = renderer.pageCount.coerceAtMost(20)
                    for (idx in 0 until limit) {
                        renderer.openPage(idx).use { page ->
                            val scale = 2.0f
                            val width = (page.width * scale).toInt().coerceIn(600, 2200)
                            val height = (page.height * (width.toFloat() / page.width.coerceAtLeast(1)))
                                .toInt().coerceIn(600, 3200)
                            val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            try {
                                val res = recognizeBitmap(bmp, languageCode)
                                if (res.text.isNotBlank()) {
                                    if (combined.isNotEmpty()) combined.append("\n\n--- Page ${idx + 1} ---\n\n")
                                    combined.append(res.text)
                                    totalBlocks += res.blockCount
                                }
                                pagesDone++
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }

            OcrExtractionResult(
                text = combined.toString(),
                blockCount = totalBlocks,
                pageCountProcessed = pagesDone,
                languageCode = languageCode
            )
        }
}
