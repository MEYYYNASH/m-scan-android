package com.example.core.scanner.processor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.example.core.scanner.ImageProcessor
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.ScanEditConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure JVM-safe rectangle used for A4 dual-card layout calculation and unit testing.
 */
data class LayoutRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

/**
 * Computed print-ready A4 layout placing Front and Back ID cards symmetrically
 * in the upper and lower halves of an A4 portrait sheet.
 */
data class A4DualCardLayout(
    val pageWidth: Int,
    val pageHeight: Int,
    val frontRect: LayoutRect,
    val backRect: LayoutRect,
    val dividerY: Float
)

/**
 * Composes Front and Back captures of an ID card, driver's license, or passport card
 * onto a single print-ready white A4 portrait sheet (ISO/IEC 7810 ID-1 1.586:1 ratio).
 */
object IdCardCompositeEngine {

    /** Standard A4 portrait canvas at 200 DPI (210mm x 297mm -> crisp print & compact file). */
    const val A4_WIDTH_PX = 1654
    const val A4_HEIGHT_PX = 2339

    /** ISO/IEC 7810 ID-1 aspect ratio (85.60mm / 53.98mm ≈ 1.586). */
    const val ID1_ASPECT_RATIO = 1.586f

    /** Card occupies 56% of A4 width (~118mm) for crisp legibility on photocopies & PDFs. */
    private const val CARD_WIDTH_FRACTION = 0.56f

    /**
     * Pure deterministic layout calculation for placing Front (top half) and Back (bottom half)
     * ID cards centered on an A4 portrait page.
     */
    fun computeA4DualCardLayout(
        pageWidth: Int = A4_WIDTH_PX,
        pageHeight: Int = A4_HEIGHT_PX
    ): A4DualCardLayout {
        val w = pageWidth.coerceAtLeast(200).toFloat()
        val h = pageHeight.coerceAtLeast(280).toFloat()
        val dividerY = h * 0.5f

        val maxCardWidth = w * CARD_WIDTH_FRACTION
        val maxCardHeight = (dividerY * 0.72f)
        val cardWidth = min(maxCardWidth, maxCardHeight * ID1_ASPECT_RATIO)
        val cardHeight = cardWidth / ID1_ASPECT_RATIO

        val left = (w - cardWidth) * 0.5f
        val right = left + cardWidth

        val frontTop = (dividerY - cardHeight) * 0.5f
        val backTop = dividerY + (dividerY - cardHeight) * 0.5f

        return A4DualCardLayout(
            pageWidth = pageWidth,
            pageHeight = pageHeight,
            frontRect = LayoutRect(left, frontTop, right, frontTop + cardHeight),
            backRect = LayoutRect(left, backTop, right, backTop + cardHeight),
            dividerY = dividerY
        )
    }

    /**
     * Default normalized crop quad matching the centered ISO ID-1 camera viewfinder guide
     * when a card is held inside the guide frame on a portrait camera image.
     */
    fun defaultGuideCropQuad(imageWidth: Int, imageHeight: Int): NormalizedQuad {
        if (imageWidth <= 0 || imageHeight <= 0) {
            return NormalizedQuad(
                topLeft = PointF(0.08f, 0.28f),
                topRight = PointF(0.92f, 0.28f),
                bottomRight = PointF(0.92f, 0.72f),
                bottomLeft = PointF(0.08f, 0.72f)
            )
        }
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()
        val guideWidthFrac = 0.84f
        val guideWidthPx = w * guideWidthFrac
        val guideHeightPx = (guideWidthPx / ID1_ASPECT_RATIO).coerceAtMost(h * 0.62f)
        val finalWidthPx = guideHeightPx * ID1_ASPECT_RATIO

        val halfW = (finalWidthPx / w) * 0.5f
        val halfH = (guideHeightPx / h) * 0.5f
        val cx = 0.5f
        val cy = 0.47f
        val left = (cx - halfW).coerceIn(0.03f, 0.45f)
        val right = (cx + halfW).coerceIn(0.55f, 0.97f)
        val top = (cy - halfH).coerceIn(0.08f, 0.45f)
        val bottom = (cy + halfH).coerceIn(0.55f, 0.92f)

        return NormalizedQuad(
            topLeft = PointF(left, top),
            topRight = PointF(right, top),
            bottomRight = PointF(right, bottom),
            bottomLeft = PointF(left, bottom)
        )
    }

    /**
     * Full-bleed normalized quad so the finished A4 sheet is displayed and exported edge-to-edge
     * without double-cropping off the white A4 margins.
     */
    fun fullBleedQuad(): NormalizedQuad = NormalizedQuad(
        topLeft = PointF(0f, 0f),
        topRight = PointF(1f, 0f),
        bottomRight = PointF(1f, 1f),
        bottomLeft = PointF(0f, 1f)
    )

    /**
     * Processes both Front and Back ID card photos through [CropEngine.processDocument],
     * ensures landscape card orientation, composites them neatly onto a white A4 canvas
     * with crisp rounded borders and a subtle fold/cut divider, and writes JPEG to [outputFile].
     */
    suspend fun composeDualSideA4Sheet(
        frontFile: File,
        frontConfig: ScanEditConfig,
        backFile: File,
        backConfig: ScanEditConfig,
        outputFile: File
    ): File = withContext(Dispatchers.Default) {
        val frontRaw = withContext(Dispatchers.IO) {
            ImageProcessor.loadBitmapWithExif(frontFile, 2000)
        } ?: error("Could not read front ID photo")

        val backRaw = withContext(Dispatchers.IO) {
            ImageProcessor.loadBitmapWithExif(backFile, 2000)
        } ?: run {
            frontRaw.recycle()
            error("Could not read back ID photo")
        }

        var frontProcessed: Bitmap? = null
        var backProcessed: Bitmap? = null
        var frontOriented: Bitmap? = null
        var backOriented: Bitmap? = null
        var sheet: Bitmap? = null

        try {
            frontProcessed = CropEngine.processDocument(frontRaw, frontConfig)
            backProcessed = CropEngine.processDocument(backRaw, backConfig)

            frontOriented = ensureLandscapeCard(frontProcessed)
            backOriented = ensureLandscapeCard(backProcessed)

            val layout = computeA4DualCardLayout(A4_WIDTH_PX, A4_HEIGHT_PX)
            sheet = Bitmap.createBitmap(layout.pageWidth, layout.pageHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)

            drawCardIntoSlot(canvas, frontOriented, layout.frontRect)
            drawCardIntoSlot(canvas, backOriented, layout.backRect)

            // Subtle dashed center fold / cut guide line (print-friendly light neutral gray)
            val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(42, 60, 65, 72)
                style = Paint.Style.STROKE
                strokeWidth = 2f
                pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
            }
            val dividerMargin = layout.pageWidth * 0.14f
            canvas.drawLine(
                dividerMargin,
                layout.dividerY,
                layout.pageWidth - dividerMargin,
                layout.dividerY,
                dividerPaint
            )

            withContext(Dispatchers.IO) {
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { fos ->
                    sheet.compress(Bitmap.CompressFormat.JPEG, 93, fos)
                }
            }
            outputFile
        } finally {
            if (!frontRaw.isRecycled) frontRaw.recycle()
            if (!backRaw.isRecycled) backRaw.recycle()
            if (frontOriented != null && frontOriented !== frontProcessed && !frontOriented.isRecycled) {
                frontOriented.recycle()
            }
            if (backOriented != null && backOriented !== backProcessed && !backOriented.isRecycled) {
                backOriented.recycle()
            }
            if (frontProcessed != null && !frontProcessed.isRecycled) frontProcessed.recycle()
            if (backProcessed != null && !backProcessed.isRecycled) backProcessed.recycle()
            if (sheet != null && !sheet.isRecycled) sheet.recycle()
        }
    }

    private fun ensureLandscapeCard(bitmap: Bitmap): Bitmap {
        if (bitmap.height <= bitmap.width * 1.15f) return bitmap
        val matrix = Matrix().apply { postRotate(90f) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun drawCardIntoSlot(canvas: Canvas, card: Bitmap, slot: LayoutRect) {
        val dst = RectF(slot.left, slot.top, slot.right, slot.bottom)
        val cornerRadius = 26f

        // Compute center-crop source rect so card fills the ISO ID-1 slot cleanly without distortion
        val slotRatio = slot.width / slot.height
        val srcRatio = card.width.toFloat() / card.height.coerceAtLeast(1).toFloat()
        val srcRect = if (srcRatio > slotRatio) {
            val targetSrcW = (card.height * slotRatio).roundToInt().coerceIn(1, card.width)
            val offsetX = (card.width - targetSrcW) / 2
            Rect(offsetX, 0, offsetX + targetSrcW, card.height)
        } else {
            val targetSrcH = (card.width / slotRatio).roundToInt().coerceIn(1, card.height)
            val offsetY = (card.height - targetSrcH) / 2
            Rect(0, offsetY, card.width, offsetY + targetSrcH)
        }

        val saveCount = canvas.save()
        val clipPath = Path().apply {
            addRoundRect(dst, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(card, srcRect, dst, bitmapPaint)
        canvas.restoreToCount(saveCount)

        // Subtle hairline border so light-background cards remain sharply defined on white A4 paper
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 30, 35, 42)
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
        }
        canvas.drawRoundRect(dst, cornerRadius, cornerRadius, borderPaint)
    }
}
