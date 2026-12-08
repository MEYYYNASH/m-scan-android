package com.example.core.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PointF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.example.core.scanner.processor.CornerDetector
import com.example.core.scanner.processor.CropEngine
import com.example.core.scanner.processor.EdgeDetector
import com.example.core.scanner.processor.OpenCvRuntime
import com.example.core.scanner.processor.PerspectiveCorrector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    COLOR("Color"),
    MAGIC_COLOR("Magic Color"),
    ENHANCED("Enhanced"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B&W");

    companion object {
        /** Curated editor filter list without duplicate Enhanced/Magic Color pills. */
        val editorFilters: List<ScanFilter> = listOf(
            ORIGINAL, COLOR, MAGIC_COLOR, GRAYSCALE, BLACK_AND_WHITE
        )
    }
}

enum class FrameDetectionState {
    HIDDEN,
    UNSTABLE_YELLOW,
    STABLE_GREEN
}

data class NormalizedQuad(
    val topLeft: PointF = PointF(0.06f, 0.06f),
    val topRight: PointF = PointF(0.94f, 0.06f),
    val bottomRight: PointF = PointF(0.94f, 0.94f),
    val bottomLeft: PointF = PointF(0.06f, 0.94f)
) {
    fun isFullFrame(): Boolean =
        topLeft.x <= 0.01f && topLeft.y <= 0.01f &&
            topRight.x >= 0.99f && topRight.y <= 0.01f &&
            bottomRight.x >= 0.99f && bottomRight.y >= 0.99f &&
            bottomLeft.x <= 0.01f && bottomLeft.y >= 0.99f

    fun areaFraction(): Float {
        val x1 = topLeft.x; val y1 = topLeft.y
        val x2 = topRight.x; val y2 = topRight.y
        val x3 = bottomRight.x; val y3 = bottomRight.y
        val x4 = bottomLeft.x; val y4 = bottomLeft.y
        val shoelace = (x1 * y2 - y1 * x2) + (x2 * y3 - y2 * x3) +
            (x3 * y4 - y3 * x4) + (x4 * y1 - y4 * x1)
        return abs(shoelace) * 0.5f
    }

    fun maxCornerDelta(other: NormalizedQuad): Float {
        val d1 = hypot((topLeft.x - other.topLeft.x).toDouble(), (topLeft.y - other.topLeft.y).toDouble())
        val d2 = hypot((topRight.x - other.topRight.x).toDouble(), (topRight.y - other.topRight.y).toDouble())
        val d3 = hypot((bottomRight.x - other.bottomRight.x).toDouble(), (bottomRight.y - other.bottomRight.y).toDouble())
        val d4 = hypot((bottomLeft.x - other.bottomLeft.x).toDouble(), (bottomLeft.y - other.bottomLeft.y).toDouble())
        return max(max(d1, d2), max(d3, d4)).toFloat()
    }

    fun lerpTo(target: NormalizedQuad, alpha: Float): NormalizedQuad {
        val a = alpha.coerceIn(0f, 1f)
        fun lerpPt(p1: PointF, p2: PointF) = PointF(
            p1.x + (p2.x - p1.x) * a,
            p1.y + (p2.y - p1.y) * a
        )
        return NormalizedQuad(
            topLeft = lerpPt(topLeft, target.topLeft),
            topRight = lerpPt(topRight, target.topRight),
            bottomRight = lerpPt(bottomRight, target.bottomRight),
            bottomLeft = lerpPt(bottomLeft, target.bottomLeft)
        )
    }

    fun rotatedClockwise90(): NormalizedQuad = NormalizedQuad(
        topLeft = PointF(1f - bottomLeft.y, bottomLeft.x),
        topRight = PointF(1f - topLeft.y, topLeft.x),
        bottomRight = PointF(1f - topRight.y, topRight.x),
        bottomLeft = PointF(1f - bottomRight.y, bottomRight.x)
    )
}

data class ScanEditConfig(
    val filter: ScanFilter = ScanFilter.MAGIC_COLOR,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0f,       // -60f .. +60f
    val contrast: Float = 1.0f,       // 0.6f .. 1.8f
    val sharpness: Float = 0f,        // 0f .. 1.2f
    val removeShadows: Boolean = false,
    val cropQuad: NormalizedQuad = NormalizedQuad(
        PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)
    )
)

/**
 * Facade for EXIF-safe image I/O and compatibility entry point into the shared OpenCV
 * DocumentProcessor & ImageEnhancer pipeline.
 */
object ImageProcessor {

    fun readImageDimensions(file: File): Pair<Int, Int> {
        if (!file.exists()) return 0 to 0
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val rotation = readExifRotationDegrees(file)
        return if (rotation == 90 || rotation == 270) {
            bounds.outHeight to bounds.outWidth
        } else {
            bounds.outWidth to bounds.outHeight
        }
    }

    fun readExifRotationDegrees(file: File): Int = runCatching {
        when (ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    suspend fun loadBitmapWithExif(file: File, maxDim: Int = 2400): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return@withContext null

        val rotation = readExifRotationDegrees(file).toFloat()
        if (rotation != 0f) {
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }
    }

    suspend fun copyUriToFile(context: Context, uri: Uri, destFile: File, maxDim: Int = 2400): File =
        withContext(Dispatchers.IO) {
            val rawTemp = File(destFile.parentFile, "raw_${System.nanoTime()}.tmp")
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(rawTemp).use { out -> input.copyTo(out) }
                } ?: throw IllegalStateException("Cannot read selected image")

                val bitmap = loadBitmapWithExif(rawTemp, maxDim)
                    ?: throw IllegalStateException("Invalid or unsupported image format")
                try {
                    FileOutputStream(destFile).use { out ->
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
                    }
                } finally {
                    bitmap.recycle()
                }
                destFile
            } finally {
                if (rawTemp.exists()) rawTemp.delete()
            }
        }

    fun detectDocumentBounds(bitmap: Bitmap): NormalizedQuad? {
        if (OpenCvRuntime.ensureInitialized()) {
            val rgba = Mat()
            var edgeOut: EdgeDetector.EdgeDetectionOutput? = null
            try {
                Utils.bitmapToMat(bitmap, rgba)
                edgeOut = EdgeDetector.detectEdges(rgba, targetMaxDim = 540)
                return CornerDetector.detectBestDocumentQuad(edgeOut)?.quad
            } catch (_: Throwable) {
                // Fall back below
            } finally {
                edgeOut?.release()
                rgba.release()
            }
        }
        return detectDocumentBoundsFallback(bitmap)
    }

    internal fun detectDocumentBoundsFallback(bitmap: Bitmap): NormalizedQuad? {
        val gridW = 96
        val gridH = (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1) * gridW)
            .roundToInt().coerceIn(48, 144)
        val scaled = Bitmap.createScaledBitmap(bitmap, gridW, gridH, true)
        val pixels = IntArray(gridW * gridH)
        scaled.getPixels(pixels, 0, gridW, 0, 0, gridW, gridH)
        if (scaled !== bitmap) scaled.recycle()

        val luma = IntArray(pixels.size)
        var sum = 0L
        for (i in pixels.indices) {
            val p = pixels[i]
            val y = ((Color.red(p) * 77 + Color.green(p) * 150 + Color.blue(p) * 29) shr 8)
            luma[i] = y
            sum += y
        }
        val mean = (sum / pixels.size.coerceAtLeast(1)).toInt()
        val threshold = (mean + 22).coerceIn(115, 215)

        var minX = gridW; var maxX = 0
        var minY = gridH; var maxY = 0
        var brightCount = 0

        for (y in 2 until gridH - 2) {
            for (x in 2 until gridW - 2) {
                if (luma[y * gridW + x] >= threshold) {
                    brightCount++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        val coverage = brightCount.toFloat() / (gridW * gridH).toFloat()
        if (coverage < 0.14f || coverage > 0.94f || maxX - minX < gridW / 4 || maxY - minY < gridH / 4) {
            return null
        }

        val left = (minX.toFloat() / gridW).coerceIn(0.03f, 0.45f)
        val right = (maxX.toFloat() / gridW).coerceIn(0.55f, 0.97f)
        val top = (minY.toFloat() / gridH).coerceIn(0.03f, 0.45f)
        val bottom = (maxY.toFloat() / gridH).coerceIn(0.55f, 0.97f)

        return NormalizedQuad(
            topLeft = PointF(left, top),
            topRight = PointF(right, top),
            bottomRight = PointF(right, bottom),
            bottomLeft = PointF(left, bottom)
        )
    }

    suspend fun processBitmap(source: Bitmap, config: ScanEditConfig): Bitmap =
        CropEngine.processDocument(source, config)

    fun applyPerspectiveWarp(source: Bitmap, quad: NormalizedQuad): Bitmap =
        PerspectiveCorrector.warpToFlatDocument(source, quad)

    suspend fun saveBitmapToFile(
        bitmap: Bitmap,
        destFile: File,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        quality: Int = 92
    ): File = withContext(Dispatchers.IO) {
        FileOutputStream(destFile).use { out ->
            bitmap.compress(format, quality, out)
        }
        destFile
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val longest = max(width, height)
        while (longest / sample > maxDim) {
            sample *= 2
        }
        return sample
    }
}
