package com.example.core.scanner.photo

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.processor.CropEngine
import com.example.core.scanner.processor.QualityIssueKind
import com.example.core.scanner.processor.ScanQualityReport
import com.example.core.storage.DocumentStorageManager
import com.example.ui.ScannedPageDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class ImageValidationResult(
    val isValid: Boolean,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val mimeType: String? = null,
    val errorReason: String? = null,
    val lowResolutionWarning: Boolean = false
)

data class BatchImportProgress(
    val processed: Int,
    val total: Int,
    val currentLabel: String
)

data class BatchImportResult(
    val importedPages: List<ScannedPageDraft>,
    val skippedCount: Int,
    val warningsSummary: List<String>
)

/**
 * Validates gallery image URIs via ContentResolver without requiring broad storage permissions
 * or modifying original gallery files.
 */
object ImageValidator {

    private const val MIN_DECODABLE_DIM = 64
    private const val RECOMMENDED_MIN_SHORT_EDGE = 720

    fun validate(context: Context, uri: Uri): ImageValidationResult {
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        if (mime != null && !mime.startsWith("image/")) {
            return ImageValidationResult(
                isValid = false,
                mimeType = mime,
                errorReason = "Unsupported file type ($mime). Please choose an image."
            )
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val decoded = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        if (decoded.isFailure || bounds.outWidth < MIN_DECODABLE_DIM || bounds.outHeight < MIN_DECODABLE_DIM) {
            return ImageValidationResult(
                isValid = false,
                mimeType = mime,
                errorReason = "Could not decode image or image is corrupted."
            )
        }

        val shortEdge = minOf(bounds.outWidth, bounds.outHeight)
        return ImageValidationResult(
            isValid = true,
            widthPx = bounds.outWidth,
            heightPx = bounds.outHeight,
            mimeType = mime,
            lowResolutionWarning = shortEdge < RECOMMENDED_MIN_SHORT_EDGE
        )
    }
}

/**
 * Photo-to-Document Batch Importer:
 * Copies selected Photo Picker URIs into app-private scansDir (preserving originals untouched),
 * applies EXIF orientation correction, and runs the shared OpenCV Document Processing Engine
 * (Edge Detection + Corner Detection + Quality Assistant) off the main thread.
 */
object BatchImporter {

    suspend fun importPhotosAsScannedPages(
        context: Context,
        uris: List<Uri>,
        storageManager: DocumentStorageManager,
        autoEnhanceEnabled: Boolean,
        maxDimensionPx: Int = 2400,
        onProgress: ((BatchImportProgress) -> Unit)? = null
    ): BatchImportResult = withContext(Dispatchers.IO) {
        val pages = mutableListOf<ScannedPageDraft>()
        val warnings = mutableListOf<String>()
        var skipped = 0

        uris.forEachIndexed { index, uri ->
            ensureActive()
            onProgress?.invoke(
                BatchImportProgress(
                    processed = index,
                    total = uris.size,
                    currentLabel = "Detecting edges for photo ${index + 1} of ${uris.size}..."
                )
            )

            val validation = ImageValidator.validate(context, uri)
            if (!validation.isValid) {
                skipped += 1
                validation.errorReason?.let { warnings.add("Photo ${index + 1}: $it") }
                return@forEachIndexed
            }

            runCatching {
                val dest: File = storageManager.createTargetFile(
                    "photo_scan_${index + 1}",
                    "jpg",
                    storageManager.scansDir
                )
                // Copy & EXIF-correct into private storage; NEVER mutates gallery original
                ImageProcessor.copyUriToFile(context, uri, dest, maxDim = maxDimensionPx)

                val analysisBmp = ImageProcessor.loadBitmapWithExif(dest, maxDim = 1000)
                val analysis = if (analysisBmp != null) {
                    try {
                        CropEngine.analyzeDocumentBitmap(
                            bitmap = analysisBmp,
                            originalWidthPx = validation.widthPx,
                            originalHeightPx = validation.heightPx
                        )
                    } finally {
                        analysisBmp.recycle()
                    }
                } else null

                val detectedQuad = analysis?.detectedQuad ?: CropEngine.defaultInsetQuad
                val baseReport = analysis?.qualityReport ?: ScanQualityReport(
                    widthPx = validation.widthPx,
                    heightPx = validation.heightPx
                )
                val mergedWarnings = buildList {
                    addAll(baseReport.warnings)
                    if (validation.lowResolutionWarning && QualityIssueKind.LOW_RESOLUTION !in this) {
                        add(QualityIssueKind.LOW_RESOLUTION)
                    }
                }
                val finalReport = baseReport.copy(warnings = mergedWarnings)
                val initialFilter = if (autoEnhanceEnabled) ScanFilter.MAGIC_COLOR else ScanFilter.ORIGINAL

                pages.add(
                    ScannedPageDraft(
                        rawFile = dest,
                        config = ScanEditConfig(
                            filter = initialFilter,
                            cropQuad = detectedQuad
                        ),
                        qualityReport = finalReport,
                        isFromGallery = true,
                        detectionConfidence = if (analysis?.detectedQuad != null) analysis.confidence else null
                    )
                )
            }.onFailure { err ->
                skipped += 1
                warnings.add("Photo ${index + 1}: ${err.localizedMessage ?: "Import failed"}")
            }
        }

        onProgress?.invoke(
            BatchImportProgress(
                processed = uris.size,
                total = uris.size,
                currentLabel = "Ready"
            )
        )

        BatchImportResult(
            importedPages = pages,
            skippedCount = skipped,
            warningsSummary = warnings
        )
    }
}
