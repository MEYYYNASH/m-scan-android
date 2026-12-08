package com.example.core.scanner.enhancer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.processor.OpenCvRuntime
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.max

/**
 * Modular Image Enhancement Engine supporting:
 * - OriginalFilter
 * - ColorFilter (vivid document color clarity)
 * - MagicColorFilter (illumination-normalized vibrant document scan)
 * - GrayscaleFilter (clean high-contrast monochrome)
 * - BlackWhiteFilter (OpenCV adaptive Gaussian thresholding for crisp print-ready B&W)
 * Plus Shadow Correction, Brightness, Contrast, and Unsharp-Mask Sharpness.
 */
object ImageEnhancer {

    fun enhance(source: Bitmap, config: ScanEditConfig): Bitmap {
        var current = source.copy(Bitmap.Config.ARGB_8888, true)

        // 1. Optional shadow correction (morphological illumination division)
        if (config.removeShadows) {
            val shadowClean = applyShadowCorrection(current)
            if (shadowClean !== current) current.recycle()
            current = shadowClean
        }

        // 2. Filter stage
        val filtered = when (config.filter) {
            ScanFilter.ORIGINAL -> OriginalFilter.apply(current)
            ScanFilter.COLOR -> ColorFilter.apply(current)
            ScanFilter.ENHANCED, ScanFilter.MAGIC_COLOR -> MagicColorFilter.apply(current)
            ScanFilter.GRAYSCALE -> GrayscaleFilter.apply(current)
            ScanFilter.BLACK_AND_WHITE -> BlackWhiteFilter.apply(current)
        }
        if (filtered !== current) current.recycle()
        current = filtered

        // 3. Brightness & Contrast fine-tuning
        if (config.brightness != 0f || config.contrast != 1.0f) {
            val adjusted = applyBrightnessContrast(current, config.brightness, config.contrast)
            if (adjusted !== current) current.recycle()
            current = adjusted
        }

        // 4. Sharpness (unsharp masking via OpenCV)
        if (config.sharpness > 0.02f) {
            val sharpened = applySharpness(current, config.sharpness)
            if (sharpened !== current) current.recycle()
            current = sharpened
        }

        return current
    }

    object OriginalFilter {
        fun apply(source: Bitmap): Bitmap = source.copy(Bitmap.Config.ARGB_8888, true)
    }

    object ColorFilter {
        fun apply(source: Bitmap): Bitmap {
            val cm = ColorMatrix().apply {
                setSaturation(1.18f)
                val c = 1.14f
                val t = (-0.5f * c + 0.5f) * 255f + 6f
                postConcat(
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
            return applyColorMatrix(source, cm)
        }
    }

    object MagicColorFilter {
        fun apply(source: Bitmap): Bitmap {
            if (OpenCvRuntime.ensureInitialized()) {
                val rgba = Mat()
                val rgb = Mat()
                val lab = Mat()
                val channels = ArrayList<Mat>()
                val merged = Mat()
                val resultRgba = Mat()
                val clahe = Imgproc.createCLAHE(2.2, Size(8.0, 8.0))
                try {
                    Utils.bitmapToMat(source, rgba)
                    Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                    Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
                    Core.split(lab, channels)
                    if (channels.isNotEmpty()) {
                        val lNorm = Mat()
                        clahe.apply(channels[0], lNorm)
                        // Whiten bright paper slightly while keeping dark text deep
                        lNorm.convertTo(channels[0], CvType.CV_8U, 1.12, 8.0)
                        lNorm.release()
                    }
                    Core.merge(channels, merged)
                    Imgproc.cvtColor(merged, rgb, Imgproc.COLOR_Lab2RGB)
                    Imgproc.cvtColor(rgb, resultRgba, Imgproc.COLOR_RGB2RGBA)
                    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    Utils.matToBitmap(resultRgba, out)
                    return out
                } catch (_: Throwable) {
                    // Fall through to ColorMatrix enhancement
                } finally {
                    rgba.release()
                    rgb.release()
                    lab.release()
                    channels.forEach { it.release() }
                    merged.release()
                    resultRgba.release()
                }
            }

            val c = 1.28f
            val t = (-0.5f * c + 0.5f) * 255f + 14f
            val cm = ColorMatrix().apply {
                setSaturation(1.12f)
                postConcat(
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
            return applyColorMatrix(source, cm)
        }
    }

    object GrayscaleFilter {
        fun apply(source: Bitmap): Bitmap {
            val cm = ColorMatrix().apply {
                setSaturation(0f)
                val c = 1.18f
                val t = (-0.5f * c + 0.5f) * 255f + 8f
                postConcat(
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
            return applyColorMatrix(source, cm)
        }
    }

    object BlackWhiteFilter {
        fun apply(source: Bitmap): Bitmap {
            if (OpenCvRuntime.ensureInitialized()) {
                val rgba = Mat()
                val gray = Mat()
                val blurred = Mat()
                val bw = Mat()
                val outRgba = Mat()
                try {
                    Utils.bitmapToMat(source, rgba)
                    Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
                    Imgproc.GaussianBlur(gray, blurred, Size(3.0, 3.0), 0.0)
                    val blockSize = ((minOf(source.width, source.height) / 36) * 2 + 1).coerceIn(15, 41)
                    Imgproc.adaptiveThreshold(
                        blurred,
                        bw,
                        255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                        Imgproc.THRESH_BINARY,
                        blockSize,
                        11.0
                    )
                    Imgproc.cvtColor(bw, outRgba, Imgproc.COLOR_GRAY2RGBA)
                    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                    Utils.matToBitmap(outRgba, out)
                    return out
                } catch (_: Throwable) {
                    // Fall through to high-contrast ColorMatrix B&W
                } finally {
                    rgba.release()
                    gray.release()
                    blurred.release()
                    bw.release()
                    outRgba.release()
                }
            }

            val cm = ColorMatrix().apply {
                setSaturation(0f)
                val c = 2.65f
                val t = (-0.5f * c + 0.5f) * 255f + 22f
                postConcat(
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
            return applyColorMatrix(source, cm)
        }
    }

    fun applyShadowCorrection(source: Bitmap): Bitmap {
        if (OpenCvRuntime.ensureInitialized()) {
            val rgba = Mat()
            val rgb = Mat()
            val channels = ArrayList<Mat>()
            val resultChannels = ArrayList<Mat>()
            val merged = Mat()
            val outRgba = Mat()
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(15.0, 15.0))
            try {
                Utils.bitmapToMat(source, rgba)
                Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
                Core.split(rgb, channels)
                for (ch in channels) {
                    val dilated = Mat()
                    val bg = Mat()
                    val divided = Mat()
                    try {
                        Imgproc.dilate(ch, dilated, kernel)
                        Imgproc.medianBlur(dilated, bg, 21)
                        Core.max(bg, Scalar(32.0), bg)
                        Core.divide(ch, bg, divided, 250.0)
                        resultChannels.add(divided)
                    } finally {
                        dilated.release()
                        bg.release()
                    }
                }
                Core.merge(resultChannels, merged)
                Imgproc.cvtColor(merged, outRgba, Imgproc.COLOR_RGB2RGBA)
                val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
                Utils.matToBitmap(outRgba, out)
                return out
            } catch (_: Throwable) {
                // Fall back to pure-Kotlin illumination normalization
            } finally {
                rgba.release()
                rgb.release()
                channels.forEach { it.release() }
                resultChannels.forEach { it.release() }
                merged.release()
                outRgba.release()
                kernel.release()
            }
        }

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
            val r = ((Color.red(sp) * 245) / max(40, Color.red(bp))).coerceIn(0, 255)
            val g = ((Color.green(sp) * 245) / max(40, Color.green(bp))).coerceIn(0, 255)
            val b = ((Color.blue(sp) * 245) / max(40, Color.blue(bp))).coerceIn(0, 255)
            outPx[i] = Color.rgb(r, g, b)
        }
        return Bitmap.createBitmap(outPx, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applySharpness(source: Bitmap, amount: Float): Bitmap {
        val strength = amount.coerceIn(0f, 1.5f)
        if (strength < 0.02f || !OpenCvRuntime.ensureInitialized()) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        }
        val rgba = Mat()
        val blurred = Mat()
        val sharp = Mat()
        try {
            Utils.bitmapToMat(source, rgba)
            Imgproc.GaussianBlur(rgba, blurred, Size(0.0, 0.0), 2.0)
            Core.addWeighted(rgba, 1.0 + strength, blurred, -strength.toDouble(), 0.0, sharp)
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(sharp, out)
            return out
        } catch (_: Throwable) {
            return source.copy(Bitmap.Config.ARGB_8888, true)
        } finally {
            rgba.release()
            blurred.release()
            sharp.release()
        }
    }

    private fun applyBrightnessContrast(source: Bitmap, brightness: Float, contrast: Float): Bitmap {
        val t = (-0.5f * contrast + 0.5f) * 255f + brightness
        val cm = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, t,
                0f, contrast, 0f, 0f, t,
                0f, 0f, contrast, 0f, t,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return applyColorMatrix(source, cm)
    }

    private fun applyColorMatrix(source: Bitmap, cm: ColorMatrix): Bitmap {
        val output = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return output
    }
}
