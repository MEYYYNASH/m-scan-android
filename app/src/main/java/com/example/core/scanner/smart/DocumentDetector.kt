package com.example.core.scanner.smart

import android.graphics.PointF
import androidx.camera.core.ImageProxy
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.processor.CornerDetector
import com.example.core.scanner.processor.EdgeDetector
import com.example.core.scanner.processor.OpenCvRuntime
import com.example.core.scanner.processor.QualityAnalyzer
import com.example.core.scanner.processor.ScanQualityReport
import org.opencv.core.Core
import org.opencv.core.Mat
import kotlin.math.max

data class LiveFrameDetection(
    /** Normalized [0..1] quad in upright (rotation-compensated) sensor space. */
    val uprightQuad: NormalizedQuad?,
    val confidence: Float,
    val uprightWidth: Int,
    val uprightHeight: Int,
    val qualityReport: ScanQualityReport
)

/**
 * Real-time OpenCV Document Detector for CameraX ImageAnalysis frames.
 * Reads the Y-plane directly into an OpenCV CV_8UC1 Mat (zero RGB conversion overhead),
 * compensates for CameraX sensor rotation, runs EdgeDetector + CornerDetector + QualityAnalyzer,
 * and maps coordinates accurately to PreviewView.ScaleType.FILL_CENTER screen space.
 */
object DocumentDetector {

    fun analyzeCameraFrame(proxy: ImageProxy): LiveFrameDetection {
        val yPlane = proxy.planes.firstOrNull()
            ?: return LiveFrameDetection(null, 0f, proxy.width, proxy.height, ScanQualityReport())

        val buffer = yPlane.buffer
        val yBytes = ByteArray(buffer.remaining())
        buffer.get(yBytes)
        val rawW = proxy.width
        val rawH = proxy.height
        val rotation = proxy.imageInfo.rotationDegrees

        val uprightW = if (rotation == 90 || rotation == 270) rawH else rawW
        val uprightH = if (rotation == 90 || rotation == 270) rawW else rawH

        if (!OpenCvRuntime.ensureInitialized()) {
            return LiveFrameDetection(
                uprightQuad = null,
                confidence = 0f,
                uprightWidth = uprightW,
                uprightHeight = uprightH,
                qualityReport = ScanQualityReport(widthPx = uprightW, heightPx = uprightH)
            )
        }

        val rawGray = EdgeDetector.yPlaneToGrayMat(yBytes, rawW, rawH, yPlane.rowStride)
        val rotatedGray = Mat()
        var edgeOut: EdgeDetector.EdgeDetectionOutput? = null

        return try {
            when (rotation) {
                90 -> Core.rotate(rawGray, rotatedGray, Core.ROTATE_90_CLOCKWISE)
                180 -> Core.rotate(rawGray, rotatedGray, Core.ROTATE_180)
                270 -> Core.rotate(rawGray, rotatedGray, Core.ROTATE_90_COUNTERCLOCKWISE)
                else -> rawGray.copyTo(rotatedGray)
            }

            edgeOut = EdgeDetector.detectEdges(rotatedGray, targetMaxDim = 420)
            val scored = CornerDetector.detectBestDocumentQuad(edgeOut)
            val quality = QualityAnalyzer.analyzeGrayMat(
                grayMat = edgeOut.grayMat,
                scoredQuad = scored,
                sourceWidthPx = uprightW,
                sourceHeightPx = uprightH
            )
            LiveFrameDetection(
                uprightQuad = scored?.quad,
                confidence = scored?.confidence ?: 0f,
                uprightWidth = uprightW,
                uprightHeight = uprightH,
                qualityReport = quality
            )
        } catch (_: Throwable) {
            LiveFrameDetection(
                uprightQuad = null,
                confidence = 0f,
                uprightWidth = uprightW,
                uprightHeight = uprightH,
                qualityReport = ScanQualityReport(widthPx = uprightW, heightPx = uprightH)
            )
        } finally {
            edgeOut?.release()
            rotatedGray.release()
            rawGray.release()
        }
    }

    /**
     * Transforms a normalized [0..1] quad in upright camera frame space into normalized [0..1]
     * PreviewView screen coordinates, accounting for FILL_CENTER scaling, center cropping,
     * and optional front-camera horizontal mirroring.
     */
    fun mapUprightQuadToPreview(
        quad: NormalizedQuad,
        uprightWidth: Int,
        uprightHeight: Int,
        previewWidth: Int,
        previewHeight: Int,
        mirrorHorizontally: Boolean = false
    ): NormalizedQuad {
        if (uprightWidth <= 0 || uprightHeight <= 0 || previewWidth <= 0 || previewHeight <= 0) {
            return quad
        }
        val imgW = uprightWidth.toFloat()
        val imgH = uprightHeight.toFloat()
        val viewW = previewWidth.toFloat()
        val viewH = previewHeight.toFloat()

        // PreviewView.ScaleType.FILL_CENTER scales uniformly to fill both axes, cropping overflow symmetrically
        val scale = max(viewW / imgW, viewH / imgH)
        val scaledW = imgW * scale
        val scaledH = imgH * scale
        val cropX = (scaledW - viewW) * 0.5f
        val cropY = (scaledH - viewH) * 0.5f

        fun mapPoint(p: PointF): PointF {
            val sx = ((p.x * scaledW) - cropX) / viewW
            val sy = ((p.y * scaledH) - cropY) / viewH
            val finalX = if (mirrorHorizontally) 1f - sx else sx
            return PointF(finalX.coerceIn(0f, 1f), sy.coerceIn(0f, 1f))
        }

        val tl = mapPoint(quad.topLeft)
        val tr = mapPoint(quad.topRight)
        val br = mapPoint(quad.bottomRight)
        val bl = mapPoint(quad.bottomLeft)

        return if (mirrorHorizontally) {
            NormalizedQuad(topLeft = tr, topRight = tl, bottomRight = bl, bottomLeft = br)
        } else {
            NormalizedQuad(topLeft = tl, topRight = tr, bottomRight = br, bottomLeft = bl)
        }
    }
}
