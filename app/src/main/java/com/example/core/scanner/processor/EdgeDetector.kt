package com.example.core.scanner.processor

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc

/**
 * OpenCV Edge Detection stage:
 * Grayscale -> Morphological close (suppresses interior text lines so outer page edges dominate)
 * -> Gaussian noise reduction -> Adaptive Otsu-guided Canny edge detection -> Edge dilation.
 */
object EdgeDetector {

    data class EdgeDetectionOutput(
        val edgeMat: Mat,
        val grayMat: Mat,
        val scaleFactor: Double
    ) {
        fun release() {
            edgeMat.release()
            grayMat.release()
        }
    }

    /**
     * Produces a clean binary edge map from an RGBA/BGR/Gray OpenCV Mat,
     * downscaling to [targetMaxDim] for fast real-time & photo detection.
     */
    fun detectEdges(source: Mat, targetMaxDim: Int = 520): EdgeDetectionOutput {
        val maxSide = maxOf(source.cols(), source.rows()).coerceAtLeast(1)
        val scale = if (maxSide > targetMaxDim) targetMaxDim.toDouble() / maxSide.toDouble() else 1.0

        val resized = Mat()
        val gray = Mat()
        val closed = Mat()
        val blurred = Mat()
        val edges = Mat()
        val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0))
        val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))

        try {
            if (scale < 0.999) {
                Imgproc.resize(
                    source,
                    resized,
                    Size((source.cols() * scale).coerceAtLeast(32.0), (source.rows() * scale).coerceAtLeast(32.0)),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA
                )
            } else {
                source.copyTo(resized)
            }

            when (resized.channels()) {
                4 -> Imgproc.cvtColor(resized, gray, Imgproc.COLOR_RGBA2GRAY)
                3 -> Imgproc.cvtColor(resized, gray, Imgproc.COLOR_RGB2GRAY)
                else -> resized.copyTo(gray)
            }

            // Suppress internal document text while preserving outer sheet boundary
            Imgproc.morphologyEx(gray, closed, Imgproc.MORPH_CLOSE, closeKernel)
            Imgproc.GaussianBlur(closed, blurred, Size(5.0, 5.0), 0.0)

            // Adaptive Canny thresholds anchored around median/mean luminance contrast
            val meanMat = org.opencv.core.MatOfDouble()
            val stdMat = org.opencv.core.MatOfDouble()
            Core.meanStdDev(blurred, meanMat, stdMat)
            val stdVal = if (stdMat.rows() > 0) stdMat.get(0, 0)[0] else 40.0
            meanMat.release()
            stdMat.release()

            val highThresh = (stdVal * 1.45).coerceIn(55.0, 155.0)
            val lowThresh = (highThresh * 0.42).coerceIn(20.0, 75.0)

            Imgproc.Canny(blurred, edges, lowThresh, highThresh, 3, true)
            Imgproc.dilate(edges, edges, dilateKernel)

            return EdgeDetectionOutput(
                edgeMat = edges,
                grayMat = gray,
                scaleFactor = scale
            )
        } catch (t: Throwable) {
            edges.release()
            gray.release()
            throw t
        } finally {
            resized.release()
            closed.release()
            blurred.release()
            closeKernel.release()
            dilateKernel.release()
        }
    }

    /**
     * Also computes an Otsu-thresholded contour mask as a secondary pass for bright documents
     * on contrasting surfaces when Canny edges are weak.
     */
    fun detectThresholdEdges(grayMat: Mat): Mat {
        val blurred = Mat()
        val thresh = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try {
            Imgproc.GaussianBlur(grayMat, blurred, Size(7.0, 7.0), 0.0)
            Imgproc.threshold(blurred, thresh, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            Imgproc.morphologyEx(thresh, thresh, Imgproc.MORPH_CLOSE, kernel)
            return thresh
        } finally {
            blurred.release()
            kernel.release()
        }
    }

    /**
     * Inverted Otsu binary mask for dark documents, passports, or ID cards on light desks.
     */
    fun detectInvertedThresholdEdges(grayMat: Mat): Mat {
        val blurred = Mat()
        val thresh = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(5.0, 5.0))
        try {
            Imgproc.GaussianBlur(grayMat, blurred, Size(7.0, 7.0), 0.0)
            Imgproc.threshold(blurred, thresh, 0.0, 255.0, Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU)
            Imgproc.morphologyEx(thresh, thresh, Imgproc.MORPH_CLOSE, kernel)
            return thresh
        } finally {
            blurred.release()
            kernel.release()
        }
    }

    /**
     * Adaptive Gaussian threshold + morphological gradient pass for low-contrast paper
     * under uneven lighting or light-on-light surfaces.
     */
    fun detectAdaptiveGradientEdges(grayMat: Mat): Mat {
        val closed = Mat()
        val blurred = Mat()
        val adaptive = Mat()
        val closeKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0))
        val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        try {
            Imgproc.morphologyEx(grayMat, closed, Imgproc.MORPH_CLOSE, closeKernel)
            Imgproc.GaussianBlur(closed, blurred, Size(5.0, 5.0), 0.0)
            Imgproc.adaptiveThreshold(
                blurred,
                adaptive,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                21,
                4.0
            )
            Imgproc.dilate(adaptive, adaptive, dilateKernel)
            return adaptive
        } finally {
            closed.release()
            blurred.release()
            closeKernel.release()
            dilateKernel.release()
        }
    }

    /**
     * Builds a single-channel CV_8UC1 Mat directly from CameraX Y-plane bytes without RGB conversion.
     */
    fun yPlaneToGrayMat(yBytes: ByteArray, width: Int, height: Int, rowStride: Int): Mat {
        val mat = Mat(height, width, CvType.CV_8UC1)
        if (rowStride == width) {
            mat.put(0, 0, yBytes)
        } else {
            val packed = ByteArray(width * height)
            for (row in 0 until height) {
                val srcOffset = row * rowStride
                val copyLen = minOf(width, yBytes.size - srcOffset).coerceAtLeast(0)
                if (copyLen > 0) {
                    System.arraycopy(yBytes, srcOffset, packed, row * width, copyLen)
                }
            }
            mat.put(0, 0, packed)
        }
        return mat
    }
}
