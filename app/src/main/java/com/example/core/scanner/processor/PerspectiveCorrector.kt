package com.example.core.scanner.processor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import com.example.core.scanner.NormalizedQuad
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * High-resolution perspective rectification engine powered by OpenCV warpPerspective (INTER_CUBIC),
 * with an Android Matrix.setPolyToPoly fallback when native OpenCV is unavailable (e.g. JVM unit tests).
 */
object PerspectiveCorrector {

    fun warpToFlatDocument(source: Bitmap, quad: NormalizedQuad): Bitmap {
        if (quad.isFullFrame()) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }

        val w = source.width.toDouble()
        val h = source.height.toDouble()

        val tl = Point(quad.topLeft.x * w, quad.topLeft.y * h)
        val tr = Point(quad.topRight.x * w, quad.topRight.y * h)
        val br = Point(quad.bottomRight.x * w, quad.bottomRight.y * h)
        val bl = Point(quad.bottomLeft.x * w, quad.bottomLeft.y * h)

        val topW = hypot(tr.x - tl.x, tr.y - tl.y)
        val botW = hypot(br.x - bl.x, br.y - bl.y)
        val leftH = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightH = hypot(br.x - tr.x, br.y - tr.y)

        val dstW = max(topW, botW).roundToInt().coerceIn(160, source.width.coerceAtLeast(160))
        val dstH = max(leftH, rightH).roundToInt().coerceIn(160, source.height.coerceAtLeast(160))

        if (OpenCvRuntime.ensureInitialized()) {
            val srcMat = Mat()
            val dstMat = Mat()
            val srcPts = MatOfPoint2f(tl, tr, br, bl)
            val dstPts = MatOfPoint2f(
                Point(0.0, 0.0),
                Point((dstW - 1).toDouble(), 0.0),
                Point((dstW - 1).toDouble(), (dstH - 1).toDouble()),
                Point(0.0, (dstH - 1).toDouble())
            )
            var transform: Mat? = null
            try {
                Utils.bitmapToMat(source, srcMat)
                transform = Imgproc.getPerspectiveTransform(srcPts, dstPts)
                Imgproc.warpPerspective(
                    srcMat,
                    dstMat,
                    transform,
                    Size(dstW.toDouble(), dstH.toDouble()),
                    Imgproc.INTER_CUBIC,
                    org.opencv.core.Core.BORDER_CONSTANT,
                    Scalar(255.0, 255.0, 255.0, 255.0)
                )
                val outBitmap = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(dstMat, outBitmap)
                return outBitmap
            } catch (_: Throwable) {
                // Fall through to Android Matrix warp fallback
            } finally {
                srcMat.release()
                dstMat.release()
                srcPts.release()
                dstPts.release()
                transform?.release()
            }
        }

        // Clean fallback using Android Matrix projective transform
        val srcFloats = floatArrayOf(
            tl.x.toFloat(), tl.y.toFloat(),
            tr.x.toFloat(), tr.y.toFloat(),
            br.x.toFloat(), br.y.toFloat(),
            bl.x.toFloat(), bl.y.toFloat()
        )
        val dstFloats = floatArrayOf(
            0f, 0f,
            dstW.toFloat(), 0f,
            dstW.toFloat(), dstH.toFloat(),
            0f, dstH.toFloat()
        )
        val matrix = Matrix().apply { setPolyToPoly(srcFloats, 0, dstFloats, 0, 4) }
        val output = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(source, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return output
    }
}
