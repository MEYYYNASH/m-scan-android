package com.example.core.scanner.processor

import android.graphics.Bitmap
import android.graphics.Color
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import kotlin.math.max

enum class QualityIssueKind(val title: String, val suggestion: String) {
    BLURRY("Image looks blurry", "Hold steady or tap to focus, then rescan."),
    LOW_LIGHT("Low lighting detected", "Turn on flash or move to brighter light."),
    GLARE("Strong glare detected", "Tilt the phone slightly to reduce reflections."),
    MISSING_CORNERS("Corners near frame edge", "Pull back slightly so all 4 corners fit inside."),
    SKEWED_PERSPECTIVE("Steep camera angle", "Hold the camera flatter above the document."),
    LOW_RESOLUTION("Low resolution photo", "Text may look soft; you can still continue or choose a sharper photo.")
}

data class ScanQualityReport(
    val blurVariance: Double = 140.0,
    val meanBrightness: Double = 135.0,
    val glareRatio: Double = 0.0,
    val widthPx: Int = 0,
    val heightPx: Int = 0,
    val warnings: List<QualityIssueKind> = emptyList()
) {
    val hasBlockingAutoCaptureIssue: Boolean
        get() = QualityIssueKind.BLURRY in warnings ||
            QualityIssueKind.LOW_LIGHT in warnings ||
            QualityIssueKind.GLARE in warnings ||
            QualityIssueKind.MISSING_CORNERS in warnings

    val primaryWarning: QualityIssueKind?
        get() = warnings.firstOrNull()
}

/**
 * Scan Quality Assistant powered by OpenCV (Laplacian variance blur, brightness histogram,
 * blown-out glare pixel ratio, corner clipping, perspective skew, and resolution validation).
 * Produces actionable warnings while always allowing manual user override.
 */
object QualityAnalyzer {

    private const val MIN_RECOMMENDED_SHORT_EDGE = 720
    private const val BLUR_VARIANCE_THRESHOLD = 42.0
    private const val LOW_LIGHT_BRIGHTNESS_THRESHOLD = 52.0
    private const val GLARE_PIXEL_RATIO_THRESHOLD = 0.14
    private const val SKEW_ANGLE_WARNING_DEG = 26f

    /**
     * Fast live-frame analysis directly on a grayscale OpenCV Mat (used by CameraX AutoCapture).
     */
    fun analyzeGrayMat(
        grayMat: Mat,
        scoredQuad: CornerDetector.ScoredQuad?,
        sourceWidthPx: Int,
        sourceHeightPx: Int
    ): ScanQualityReport {
        val warnings = mutableListOf<QualityIssueKind>()

        // 1. Focus sharpness via Laplacian variance
        val lap = Mat()
        val lapMean = MatOfDouble()
        val lapStd = MatOfDouble()
        val blurVar = try {
            Imgproc.Laplacian(grayMat, lap, CvType.CV_64F)
            Core.meanStdDev(lap, lapMean, lapStd)
            val std = if (lapStd.rows() > 0) lapStd.get(0, 0)[0] else 12.0
            std * std
        } finally {
            lap.release()
            lapMean.release()
            lapStd.release()
        }
        if (blurVar < BLUR_VARIANCE_THRESHOLD) {
            warnings.add(QualityIssueKind.BLURRY)
        }

        // 2. Mean luminance for poor lighting
        val lumMean = Core.mean(grayMat).`val`[0]
        if (lumMean < LOW_LIGHT_BRIGHTNESS_THRESHOLD) {
            warnings.add(QualityIssueKind.LOW_LIGHT)
        }

        // 3. Specular glare ratio (pixels >= 250)
        val glareMask = Mat()
        val glareRatio = try {
            Core.inRange(grayMat, Scalar(250.0), Scalar(255.0), glareMask)
            val totalPx = (grayMat.rows() * grayMat.cols()).coerceAtLeast(1).toDouble()
            Core.countNonZero(glareMask).toDouble() / totalPx
        } finally {
            glareMask.release()
        }
        if (glareRatio > GLARE_PIXEL_RATIO_THRESHOLD && lumMean < 235.0) {
            warnings.add(QualityIssueKind.GLARE)
        }

        // 4. Corner clipping & perspective skew
        if (scoredQuad != null) {
            if (scoredQuad.hasClippedCorner) {
                warnings.add(QualityIssueKind.MISSING_CORNERS)
            }
            if (scoredQuad.maxAngleDeviationDeg > SKEW_ANGLE_WARNING_DEG) {
                warnings.add(QualityIssueKind.SKEWED_PERSPECTIVE)
            }
        }

        // 5. Resolution check
        val shortEdge = minOf(sourceWidthPx, sourceHeightPx)
        if (shortEdge in 1 until MIN_RECOMMENDED_SHORT_EDGE) {
            warnings.add(QualityIssueKind.LOW_RESOLUTION)
        }

        return ScanQualityReport(
            blurVariance = blurVar,
            meanBrightness = lumMean,
            glareRatio = glareRatio,
            widthPx = sourceWidthPx,
            heightPx = sourceHeightPx,
            warnings = warnings
        )
    }

    /**
     * Full analysis for a captured or imported Bitmap (used in PhotoImporter & ScanEditor).
     */
    fun analyzeBitmap(
        bitmap: Bitmap,
        scoredQuad: CornerDetector.ScoredQuad? = null,
        originalWidthPx: Int = bitmap.width,
        originalHeightPx: Int = bitmap.height
    ): ScanQualityReport {
        if (OpenCvRuntime.ensureInitialized()) {
            val rgba = Mat()
            var edgeOut: EdgeDetector.EdgeDetectionOutput? = null
            try {
                Utils.bitmapToMat(bitmap, rgba)
                edgeOut = EdgeDetector.detectEdges(rgba, targetMaxDim = 480)
                return analyzeGrayMat(
                    grayMat = edgeOut.grayMat,
                    scoredQuad = scoredQuad,
                    sourceWidthPx = originalWidthPx,
                    sourceHeightPx = originalHeightPx
                )
            } catch (_: Throwable) {
                // Fall back to pure-Kotlin analyzer
            } finally {
                edgeOut?.release()
                rgba.release()
            }
        }

        // Pure-Kotlin fallback for JVM unit tests
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        val step = max(1, max(w, h) / 96)
        var sum = 0.0
        var glareCount = 0
        var samples = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val luma = (Color.red(p) * 0.299 + Color.green(p) * 0.587 + Color.blue(p) * 0.114)
                sum += luma
                if (luma >= 250.0) glareCount++
                samples++
                x += step
            }
            y += step
        }
        val meanLum = if (samples > 0) sum / samples else 128.0
        val glareRatio = if (samples > 0) glareCount.toDouble() / samples else 0.0
        val warnings = buildList {
            if (meanLum < LOW_LIGHT_BRIGHTNESS_THRESHOLD) add(QualityIssueKind.LOW_LIGHT)
            if (glareRatio > GLARE_PIXEL_RATIO_THRESHOLD && meanLum < 235.0) add(QualityIssueKind.GLARE)
            if (scoredQuad?.hasClippedCorner == true) add(QualityIssueKind.MISSING_CORNERS)
            if ((scoredQuad?.maxAngleDeviationDeg ?: 0f) > SKEW_ANGLE_WARNING_DEG) add(QualityIssueKind.SKEWED_PERSPECTIVE)
            val shortEdge = minOf(originalWidthPx, originalHeightPx)
            if (shortEdge in 1 until MIN_RECOMMENDED_SHORT_EDGE) add(QualityIssueKind.LOW_RESOLUTION)
        }
        return ScanQualityReport(
            blurVariance = 120.0,
            meanBrightness = meanLum,
            glareRatio = glareRatio,
            widthPx = originalWidthPx,
            heightPx = originalHeightPx,
            warnings = warnings
        )
    }
}
