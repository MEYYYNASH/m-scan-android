package com.example.core.scanner.processor

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.PointF
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.enhancer.ImageEnhancer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.io.File

data class DocumentAnalysisResult(
    val detectedQuad: NormalizedQuad?,
    val confidence: Float,
    val qualityReport: ScanQualityReport,
    val usedOpenCv: Boolean = false
)

/**
 * Unified Shared Document Processing Engine used by BOTH Live Camera Scanner and Photo-to-Document:
 * Input -> Validation -> EXIF Orientation -> Edge Detection -> Corner Detection ->
 * Quality Analysis -> Perspective Correction -> Crop -> Rotation -> Enhancement -> Preview / Export.
 */
object CropEngine {

    val defaultInsetQuad: NormalizedQuad
        get() = NormalizedQuad(
            topLeft = PointF(0.05f, 0.05f),
            topRight = PointF(0.95f, 0.05f),
            bottomRight = PointF(0.95f, 0.95f),
            bottomLeft = PointF(0.05f, 0.95f)
        )

    /**
     * Runs Edge Detection + Corner Detection + Quality Analysis on an already oriented Bitmap.
     * Uses multi-strategy OpenCV detection (Canny, Otsu, Inverted Otsu, Adaptive Gradient + Convex Hull)
     * when [highAccuracy] is enabled for still image previews.
     */
    suspend fun analyzeDocumentBitmap(
        bitmap: Bitmap,
        originalWidthPx: Int = bitmap.width,
        originalHeightPx: Int = bitmap.height,
        highAccuracy: Boolean = true
    ): DocumentAnalysisResult = withContext(Dispatchers.Default) {
        ensureActive()
        if (OpenCvRuntime.ensureInitialized()) {
            val rgba = Mat()
            var edgeOut: EdgeDetector.EdgeDetectionOutput? = null
            try {
                Utils.bitmapToMat(bitmap, rgba)
                edgeOut = EdgeDetector.detectEdges(rgba, targetMaxDim = if (highAccuracy) 640 else 560)
                val scored = CornerDetector.detectBestDocumentQuad(edgeOut, highAccuracy = highAccuracy)
                val quality = QualityAnalyzer.analyzeGrayMat(
                    grayMat = edgeOut.grayMat,
                    scoredQuad = scored,
                    sourceWidthPx = originalWidthPx,
                    sourceHeightPx = originalHeightPx
                )
                return@withContext DocumentAnalysisResult(
                    detectedQuad = scored?.quad,
                    confidence = scored?.confidence ?: 0f,
                    qualityReport = quality,
                    usedOpenCv = true
                )
            } catch (_: Throwable) {
                // Fall back below
            } finally {
                edgeOut?.release()
                rgba.release()
            }
        }

        val fallbackQuad = ImageProcessor.detectDocumentBoundsFallback(bitmap)
        val quality = QualityAnalyzer.analyzeBitmap(
            bitmap = bitmap,
            scoredQuad = null,
            originalWidthPx = originalWidthPx,
            originalHeightPx = originalHeightPx
        )
        DocumentAnalysisResult(
            detectedQuad = fallbackQuad,
            confidence = if (fallbackQuad != null) 0.65f else 0f,
            qualityReport = quality,
            usedOpenCv = false
        )
    }

    /**
     * Full processing pipeline from oriented source Bitmap + ScanEditConfig -> Enhanced output Bitmap.
     */
    suspend fun processDocument(
        source: Bitmap,
        config: ScanEditConfig
    ): Bitmap = withContext(Dispatchers.Default) {
        ensureActive()

        // 1. Perspective correction & crop
        var current = PerspectiveCorrector.warpToFlatDocument(source, config.cropQuad)

        // 2. Rotation (90° increments)
        ensureActive()
        val normRot = ((config.rotationDegrees % 360) + 360) % 360
        if (normRot != 0) {
            val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (rotated !== current) current.recycle()
            current = rotated
        }

        // 3. Enhancement (Filter + Shadow Correction + Brightness + Contrast + Sharpness)
        ensureActive()
        val enhanced = ImageEnhancer.enhance(current, config)
        if (enhanced !== current) current.recycle()
        enhanced
    }

    /**
     * Convenience entry point: loads EXIF-oriented file, runs full pipeline, and saves high-res output.
     */
    suspend fun processFileToOutput(
        rawFile: File,
        config: ScanEditConfig,
        outputFile: File,
        maxDimensionPx: Int,
        compressFormat: Bitmap.CompressFormat,
        jpegQuality: Int
    ): File = withContext(Dispatchers.IO) {
        ensureActive()
        val rawBmp = ImageProcessor.loadBitmapWithExif(rawFile, maxDimensionPx)
            ?: throw IllegalStateException("Cannot decode source page: ${rawFile.name}")
        var processed: Bitmap? = null
        try {
            processed = processDocument(rawBmp, config)
            ensureActive()
            ImageProcessor.saveBitmapToFile(processed, outputFile, compressFormat, jpegQuality)
        } finally {
            if (processed != null && processed !== rawBmp && !processed.isRecycled) {
                runCatching { processed.recycle() }
            }
            if (!rawBmp.isRecycled) {
                runCatching { rawBmp.recycle() }
            }
        }
    }
}
