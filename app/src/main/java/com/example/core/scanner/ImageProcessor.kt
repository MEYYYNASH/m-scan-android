package com.example.core.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ScanFilter(val label: String) {
    ORIGINAL("Original"),
    ENHANCED("Enhanced"),
    GRAYSCALE("Grayscale"),
    BLACK_AND_WHITE("B&W Doc")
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
}

data class ScanEditConfig(
    val filter: ScanFilter = ScanFilter.ENHANCED,
    val rotationDegrees: Int = 0,
    val brightness: Float = 0f,       // -60f .. +60f
    val contrast: Float = 1.0f,       // 0.6f .. 1.8f
    val removeShadows: Boolean = false,
    val cropQuad: NormalizedQuad = NormalizedQuad(
        PointF(0f, 0f), PointF(1f, 0f), PointF(1f, 1f), PointF(0f, 1f)
    )
)

object ImageProcessor {

    suspend fun loadBitmapWithExif(file: File, maxDim: Int = 2200): Bitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return@withContext null

        val rotation = runCatching {
            when (ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)

        if (rotation != 0f) {
            val matrix = Matrix().apply { postRotate(rotation) }
            val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (rotated !== decoded) decoded.recycle()
            rotated
        } else {
            decoded
        }
    }

    suspend fun copyUriToFile(context: Context, uri: Uri, destFile: File, maxDim: Int = 2200): File =
        withContext(Dispatchers.IO) {
            val rawTemp = File(destFile.parentFile, "raw_${System.currentTimeMillis()}.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(rawTemp).use { out -> input.copyTo(out) }
            } ?: throw IllegalStateException("Cannot read selected image")

            val bitmap = loadBitmapWithExif(rawTemp, maxDim)
            rawTemp.delete()
            if (bitmap == null) throw IllegalStateException("Invalid image format")
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            bitmap.recycle()
            destFile
        }

    /**
     * Detects bright document sheet boundaries on a darker background using luminance thresholding
     * on a fast downsampled grid, returning normalized corner coordinates.
     */
    fun detectDocumentBounds(bitmap: Bitmap): NormalizedQuad? {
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

    /**
     * Detects document bounds directly from CameraX Y-plane luminance bytes for live framing
     * and auto-capture stability tracking.
     */
    fun detectDocumentBoundsFromYPlane(
        yBytes: ByteArray,
        width: Int,
        height: Int,
        rowStride: Int
    ): NormalizedQuad? {
        if (width <= 0 || height <= 0 || yBytes.isEmpty()) return null
        val stepX = max(1, width / 64)
        val stepY = max(1, height / 64)
        var sum = 0L
        var samples = 0
        var y = stepY
        while (y < height - stepY) {
            var x = stepX
            val rowOffset = y * rowStride
            while (x < width - stepX) {
                val idx = rowOffset + x
                if (idx in yBytes.indices) {
                    sum += (yBytes[idx].toInt() and 0xFF)
                    samples++
                }
                x += stepX
            }
            y += stepY
        }
        if (samples == 0) return null
        val threshold = ((sum / samples).toInt() + 24).coerceIn(115, 215)

        var minX = width; var maxX = 0
        var minY = height; var maxY = 0
        var bright = 0
        y = stepY * 2
        while (y < height - stepY * 2) {
            var x = stepX * 2
            val rowOffset = y * rowStride
            while (x < width - stepX * 2) {
                val idx = rowOffset + x
                if (idx in yBytes.indices && (yBytes[idx].toInt() and 0xFF) >= threshold) {
                    bright++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += stepX
            }
            y += stepY
        }

        val coverage = bright.toFloat() / samples.toFloat()
        if (coverage < 0.16f || coverage > 0.90f) return null
        val l = (minX.toFloat() / width).coerceIn(0.05f, 0.42f)
        val r = (maxX.toFloat() / width).coerceIn(0.58f, 0.95f)
        val t = (minY.toFloat() / height).coerceIn(0.05f, 0.42f)
        val b = (maxY.toFloat() / height).coerceIn(0.58f, 0.95f)
        if ((r - l) < 0.25f || (b - t) < 0.25f) return null

        return NormalizedQuad(
            topLeft = PointF(l, t),
            topRight = PointF(r, t),
            bottomRight = PointF(r, b),
            bottomLeft = PointF(l, b)
        )
    }

    suspend fun processBitmap(source: Bitmap, config: ScanEditConfig): Bitmap = withContext(Dispatchers.Default) {
        // 1. Perspective / quad crop
        var current = if (!config.cropQuad.isFullFrame()) {
            applyPerspectiveWarp(source, config.cropQuad)
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        // 2. Rotation
        val normRot = ((config.rotationDegrees % 360) + 360) % 360
        if (normRot != 0) {
            val matrix = Matrix().apply { postRotate(normRot.toFloat()) }
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
            if (rotated !== current) current.recycle()
            current = rotated
        }

        // 3. Shadow removal (local background normalization)
        if (config.removeShadows) {
            val shadowRemoved = applyShadowRemoval(current)
            if (shadowRemoved !== current) current.recycle()
            current = shadowRemoved
        }

        // 4. Filter + brightness + contrast
        val filtered = applyColorFilter(
            source = current,
            filter = config.filter,
            brightness = config.brightness,
            contrast = config.contrast
        )
        if (filtered !== current) current.recycle()
        filtered
    }

    fun applyPerspectiveWarp(source: Bitmap, quad: NormalizedQuad): Bitmap {
        val w = source.width.toFloat()
        val h = source.height.toFloat()
        val srcPts = floatArrayOf(
            quad.topLeft.x * w, quad.topLeft.y * h,
            quad.topRight.x * w, quad.topRight.y * h,
            quad.bottomRight.x * w, quad.bottomRight.y * h,
            quad.bottomLeft.x * w, quad.bottomLeft.y * h
        )
        val topW = hypot((srcPts[2] - srcPts[0]).toDouble(), (srcPts[3] - srcPts[1]).toDouble())
        val botW = hypot((srcPts[4] - srcPts[6]).toDouble(), (srcPts[5] - srcPts[7]).toDouble())
        val leftH = hypot((srcPts[6] - srcPts[0]).toDouble(), (srcPts[7] - srcPts[1]).toDouble())
        val rightH = hypot((srcPts[4] - srcPts[2]).toDouble(), (srcPts[5] - srcPts[3]).toDouble())

        val dstW = max(topW, botW).roundToInt().coerceIn(120, source.width)
        val dstH = max(leftH, rightH).roundToInt().coerceIn(120, source.height)
        val dstPts = floatArrayOf(
            0f, 0f,
            dstW.toFloat(), 0f,
            dstW.toFloat(), dstH.toFloat(),
            0f, dstH.toFloat()
        )

        val matrix = Matrix()
        matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)

        val output = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, matrix, paint)
        return output
    }

    private fun applyShadowRemoval(source: Bitmap): Bitmap {
        // Estimate low-frequency illumination field via aggressive downsample + upsample, then normalize.
        val w = source.width
        val h = source.height
        val bgSmall = Bitmap.createScaledBitmap(source, max(8, w / 28), max(8, h / 28), true)
        val bgFull = Bitmap.createScaledBitmap(bgSmall, w, h, true)
        bgSmall.recycle()

        val srcPx = IntArray(w * h)
        val bgPx = IntArray(w * h)
        source.getPixels(srcPx, 0, w, 0, 0, w, h)
        bgFull.getPixels(bgPx, 0, w, 0, 0, w, h)
        bgFull.recycle()

        val outPx = IntArray(w * h)
        for (i in srcPx.indices) {
            val sp = srcPx[i]
            val bp = bgPx[i]
            val r = (((Color.red(sp) * 245) / max(40, Color.red(bp)))).coerceIn(0, 255)
            val g = (((Color.green(sp) * 245) / max(40, Color.green(bp)))).coerceIn(0, 255)
            val b = (((Color.blue(sp) * 245) / max(40, Color.blue(bp)))).coerceIn(0, 255)
            outPx[i] = Color.rgb(r, g, b)
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun applyColorFilter(
        source: Bitmap,
        filter: ScanFilter,
        brightness: Float,
        contrast: Float
    ): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val cm = ColorMatrix()

        when (filter) {
            ScanFilter.ORIGINAL -> Unit
            ScanFilter.ENHANCED -> {
                // Boost contrast and lift whites slightly for crisp document clarity
                val c = 1.24f
                val t = (-0.5f * c + 0.5f) * 255f + 12f
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            ScanFilter.GRAYSCALE -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(sat)
            }
            ScanFilter.BLACK_AND_WHITE -> {
                val sat = ColorMatrix().apply { setSaturation(0f) }
                cm.postConcat(sat)
                val c = 2.6f
                val t = (-0.5f * c + 0.5f) * 255f + 24f
                cm.postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        }

        if (contrast != 1.0f || brightness != 0f) {
            val t = (-0.5f * contrast + 0.5f) * 255f + brightness
            cm.postConcat(
                ColorMatrix(
                    floatArrayOf(
                        contrast, 0f, 0f, 0f, t,
                        0f, contrast, 0f, 0f, t,
                        0f, 0f, contrast, 0f, t,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }

    suspend fun saveBitmapToFile(
        bitmap: Bitmap,
        destFile: File,
        format: Bitmap.CompressFormat = Bitmap.CompressFormat.JPEG,
        quality: Int = 88
    ): File = withContext(Dispatchers.IO) {
        FileOutputStream(destFile).use { out ->
            bitmap.compress(format, quality, out)
        }
        destFile
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        var longest = max(width, height)
        while (longest / sample > maxDim) {
            sample *= 2
        }
        return sample
    }
}
