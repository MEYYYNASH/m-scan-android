package com.example.core.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.core.datastore.QualityPreset
import com.example.core.scanner.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    AUTO_FIT("Auto fit", 595, 842),
    A4("A4", 595, 842),
    LETTER("US Letter", 612, 792),
    LEGAL("Legal", 612, 1008)
}

enum class PdfStampPreset(val label: String, val defaultColorHex: String) {
    APPROVED("APPROVED", "#0F766E"),
    CONFIDENTIAL("CONFIDENTIAL", "#DC2626"),
    PAID("PAID", "#16A34A"),
    REVIEWED("REVIEWED", "#2563EB"),
    SIGNED("SIGNED", "#111827"),
    DRAFT("DRAFT", "#D97706"),
    COPY("COPY", "#475569"),
    URGENT("URGENT", "#EA580C")
}

/**
 * Positioned signature or rubber-stamp overlay rendered onto one or all PDF pages.
 * [pageIndex] == -1 applies the overlay to every page; >= 0 targets a 0-based output page.
 */
data class PdfOverlayPlacement(
    val id: String = java.util.UUID.randomUUID().toString(),
    val label: String,
    val bitmap: Bitmap,
    val pageIndex: Int = -1,
    val normalizedX: Float = 0.72f,
    val normalizedY: Float = 0.84f,
    val widthFraction: Float = 0.30f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1f,
    val isStamp: Boolean = false
)

data class PdfAnnotationSpec(
    val pageIndex: Int,
    val text: String,
    val normalizedX: Float = 0.08f,
    val normalizedY: Float = 0.14f,
    val colorInt: Int = Color.parseColor("#FF821F"),
    val textSizeSp: Float = 18f
)

data class PdfEditSpec(
    val pageOrder: List<Int>,
    val pageRotations: Map<Int, Int> = emptyMap(),
    val watermarkText: String = "",
    val addPageNumbers: Boolean = false,
    val signatureBitmap: Bitmap? = null,
    val signaturePageIndex: Int = 0,
    val overlays: List<PdfOverlayPlacement> = emptyList(),
    val annotations: List<PdfAnnotationSpec> = emptyList()
)

data class PdfCompressionResult(
    val outputFile: File,
    val originalBytes: Long,
    val compressedBytes: Long,
    val pageCount: Int
)

object PdfEngine {

    private const val A4_WIDTH_PT = 595
    private const val A4_HEIGHT_PT = 842

    suspend fun validatePdf(file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() < 64L) return@withContext false
        val header = runCatching {
            file.inputStream().use { stream ->
                val buf = ByteArray(5)
                val read = stream.read(buf)
                if (read == 5) String(buf, Charsets.US_ASCII) else ""
            }
        }.getOrDefault("")
        if (!header.startsWith("%PDF-")) return@withContext false

        // Also validate via PdfRenderer on real Android runtimes (fallback gracefully on pure JVM if needed)
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount > 0 }
            }
        }.getOrDefault(true)
    }

    suspend fun getPageCount(file: File): Int = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext 0
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
        }.getOrDefault(0)
    }

    suspend fun renderPage(file: File, pageIndex: Int, targetWidthPx: Int = 1200): Bitmap? =
        withContext(Dispatchers.IO) {
            if (!file.exists()) return@withContext null
            runCatching {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        if (pageIndex !in 0 until renderer.pageCount) return@withContext null
                        renderer.openPage(pageIndex).use { page ->
                            val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                            val width = targetWidthPx.coerceIn(200, 2400)
                            val height = (width * aspect).toInt().coerceIn(200, 3400)
                            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bitmap
                        }
                    }
                }
            }.getOrNull()
        }

    suspend fun createPdfFromImages(
        imageFiles: List<File>,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED,
        pageSize: PdfPageSize = PdfPageSize.A4,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        if (imageFiles.isEmpty()) throw IllegalArgumentException("Select at least one image to create a PDF.")
        val pdfDocument = PdfDocument()
        try {
            imageFiles.forEachIndexed { idx, imgFile ->
                ensureActive()
                val rawBitmap = ImageProcessor.loadBitmapWithExif(imgFile, quality.maxDimensionPx)
                    ?: throw IllegalStateException("Failed to decode image: ${imgFile.name}")
                val compressed = recompressBitmap(rawBitmap, quality.jpegQuality)
                if (compressed !== rawBitmap) rawBitmap.recycle()

                val isLandscape = compressed.width > compressed.height
                val (pageW, pageH) = if (pageSize == PdfPageSize.AUTO_FIT) {
                    val baseW = 595
                    val scaledH = (baseW * (compressed.height.toFloat() / compressed.width.coerceAtLeast(1)))
                        .toInt().coerceIn(320, 1200)
                    baseW to scaledH
                } else {
                    val w = if (isLandscape) pageSize.heightPt else pageSize.widthPt
                    val h = if (isLandscape) pageSize.widthPt else pageSize.heightPt
                    w to h
                }
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, idx + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val margin = if (pageSize == PdfPageSize.AUTO_FIT) 0f else 16f
                val availW = pageW - margin * 2
                val availH = pageH - margin * 2
                val scale = min(availW / compressed.width.toFloat(), availH / compressed.height.toFloat())
                val drawW = compressed.width * scale
                val drawH = compressed.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f
                val dstRect = RectF(left, top, left + drawW, top + drawH)
                canvas.drawBitmap(compressed, null, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                pdfDocument.finishPage(page)
                compressed.recycle()
                onProgress?.invoke(idx + 1, imageFiles.size)
            }
            ensureActive()
            FileOutputStream(outputFile).use { out -> pdfDocument.writeTo(out) }
        } finally {
            pdfDocument.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Exported PDF failed validation.")
        }
        outputFile
    }

    suspend fun createPdfFromScanAndOcr(
        imageFiles: List<File>,
        title: String,
        ocrText: String,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED,
        pageSize: PdfPageSize = PdfPageSize.A4,
        ocrLanguage: String = "en",
        includeOcrTranscriptPages: Boolean = true,
        embedSearchableLayer: Boolean = true,
        overlays: List<PdfOverlayPlacement> = emptyList(),
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        if (imageFiles.isEmpty()) throw IllegalArgumentException("Select at least one image to create a PDF.")
        val pdfDocument = PdfDocument()
        val trimmedOcr = ocrText.trim()
        val perPageOcrSlices = splitOcrTextByPageMarkers(trimmedOcr, imageFiles.size)
        var totalPagesWritten = 0
        try {
            imageFiles.forEachIndexed { idx, imgFile ->
                ensureActive()
                val rawBitmap = ImageProcessor.loadBitmapWithExif(imgFile, quality.maxDimensionPx)
                    ?: throw IllegalStateException("Failed to decode image: ${imgFile.name}")
                val compressed = recompressBitmap(rawBitmap, quality.jpegQuality)
                if (compressed !== rawBitmap) rawBitmap.recycle()

                val isLandscape = compressed.width > compressed.height
                val (pageW, pageH) = if (pageSize == PdfPageSize.AUTO_FIT) {
                    val baseW = 595
                    val scaledH = (baseW * (compressed.height.toFloat() / compressed.width.coerceAtLeast(1)))
                        .toInt().coerceIn(320, 1200)
                    baseW to scaledH
                } else {
                    val w = if (isLandscape) pageSize.heightPt else pageSize.widthPt
                    val h = if (isLandscape) pageSize.widthPt else pageSize.heightPt
                    w to h
                }
                totalPagesWritten++
                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, totalPagesWritten).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val margin = if (pageSize == PdfPageSize.AUTO_FIT) 0f else 16f
                val availW = pageW - margin * 2
                val availH = pageH - margin * 2
                val scale = min(availW / compressed.width.toFloat(), availH / compressed.height.toFloat())
                val drawW = compressed.width * scale
                val drawH = compressed.height * scale
                val left = (pageW - drawW) / 2f
                val top = (pageH - drawH) / 2f
                val dstRect = RectF(left, top, left + drawW, top + drawH)
                canvas.drawBitmap(compressed, null, dstRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                val pageSlice = perPageOcrSlices.getOrNull(idx).orEmpty()
                if (embedSearchableLayer && pageSlice.isNotBlank()) {
                    drawHiddenSearchableTextLayer(canvas, pageSlice, dstRect)
                }

                // Positioned digital signatures and stamps
                overlays.filter { it.pageIndex == -1 || it.pageIndex == idx }.forEach { overlay ->
                    drawOverlayPlacement(canvas, pageW, pageH, overlay)
                }

                pdfDocument.finishPage(page)
                compressed.recycle()
                onProgress?.invoke(idx + 1, imageFiles.size)
            }

            if (includeOcrTranscriptPages && trimmedOcr.isNotBlank()) {
                val safeTitle = title.ifBlank { "Scanned Document" }
                val langLabel = if (ocrLanguage.equals("km", ignoreCase = true)) "Khmer & English" else "English / Latin"
                totalPagesWritten = appendFormattedTextPages(
                    pdfDocument = pdfDocument,
                    startingPageNumber = totalPagesWritten + 1,
                    heading = "$safeTitle — Recognized Text",
                    subtitle = "OCR Transcript ($langLabel) • ${imageFiles.size} scanned page(s)",
                    bodyText = trimmedOcr
                )
            }

            ensureActive()
            FileOutputStream(outputFile).use { out -> pdfDocument.writeTo(out) }
        } finally {
            pdfDocument.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Exported combined scan & OCR PDF failed validation.")
        }
        outputFile to totalPagesWritten
    }

    suspend fun createPdfFromDocumentAndOcr(
        sourceFile: File,
        isSourcePdf: Boolean,
        title: String,
        ocrText: String,
        ocrLanguage: String,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED,
        pageSize: PdfPageSize = PdfPageSize.A4,
        includeOcrTranscriptPages: Boolean = true
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) throw IllegalStateException("Source document not found.")
        if (!isSourcePdf) {
            return@withContext createPdfFromScanAndOcr(
                imageFiles = listOf(sourceFile),
                title = title,
                ocrText = ocrText,
                outputFile = outputFile,
                quality = quality,
                pageSize = pageSize,
                ocrLanguage = ocrLanguage,
                includeOcrTranscriptPages = includeOcrTranscriptPages,
                embedSearchableLayer = true
            )
        }

        val tempDir = File(outputFile.parentFile ?: sourceFile.parentFile, "tmp_ocr_pdf_${System.nanoTime()}")
        try {
            val renderedImages = pdfToImages(sourceFile, tempDir, "page", asPng = false)
            if (renderedImages.isEmpty()) throw IllegalStateException("No readable PDF pages found.")
            createPdfFromScanAndOcr(
                imageFiles = renderedImages,
                title = title,
                ocrText = ocrText,
                outputFile = outputFile,
                quality = quality,
                pageSize = pageSize,
                ocrLanguage = ocrLanguage,
                includeOcrTranscriptPages = includeOcrTranscriptPages,
                embedSearchableLayer = true
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    suspend fun createPdfFromText(
        title: String,
        bodyText: String,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        if (bodyText.isBlank()) throw IllegalArgumentException("Document text cannot be empty.")
        val pdfDocument = PdfDocument()
        try {
            appendFormattedTextPages(
                pdfDocument = pdfDocument,
                startingPageNumber = 1,
                heading = title.trim(),
                subtitle = null,
                bodyText = bodyText
            )
            FileOutputStream(outputFile).use { out -> pdfDocument.writeTo(out) }
        } finally {
            pdfDocument.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Generated text PDF failed validation.")
        }
        outputFile
    }

    private fun appendFormattedTextPages(
        pdfDocument: PdfDocument,
        startingPageNumber: Int,
        heading: String,
        subtitle: String?,
        bodyText: String
    ): Int {
        val margin = 44f
        val usableWidth = (A4_WIDTH_PT - margin * 2).toInt().coerceAtLeast(120)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#202020")
            textSize = 18f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#666666")
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#2B2B2B")
            textSize = 11.5f
            typeface = Typeface.SANS_SERIF
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#777777")
            textSize = 9f
        }

        // StaticLayout handles Khmer Unicode, CJK, and long tokens without horizontal clipping.
        val titleLayout = if (heading.isNotBlank()) {
            StaticLayout.Builder.obtain(heading, 0, heading.length, titlePaint, usableWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(2f, 1.05f)
                .setIncludePad(false)
                .build()
        } else null

        val bodyLayout = StaticLayout.Builder.obtain(bodyText, 0, bodyText.length, bodyPaint, usableWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(3.5f, 1.15f)
            .setIncludePad(true)
            .build()

        var lineIdx = 0
        val totalLines = bodyLayout.lineCount
        var pageNumber = startingPageNumber - 1

        while (lineIdx < totalLines || pageNumber < startingPageNumber) {
            pageNumber++
            val pageInfo = PdfDocument.PageInfo.Builder(A4_WIDTH_PT, A4_HEIGHT_PT, pageNumber).create()
            val page = pdfDocument.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            var y = margin
            if (pageNumber == startingPageNumber && titleLayout != null) {
                canvas.save()
                canvas.translate(margin, y)
                titleLayout.draw(canvas)
                canvas.restore()
                y += titleLayout.height + 6f

                if (!subtitle.isNullOrBlank()) {
                    canvas.drawText(subtitle.take(88), margin, y + 10f, subtitlePaint)
                    y += 16f
                }

                val accentPaint = Paint().apply {
                    color = Color.parseColor("#FF821F")
                    strokeWidth = 2.5f
                }
                canvas.drawLine(margin, y + 4f, margin + 72f, y + 4f, accentPaint)
                y += 18f
            }

            val maxBodyBottom = A4_HEIGHT_PT - margin - 26f
            val firstLineTop = if (lineIdx < totalLines) bodyLayout.getLineTop(lineIdx) else 0
            var endLine = lineIdx
            while (endLine < totalLines) {
                val lineHeightAfter = bodyLayout.getLineBottom(endLine) - firstLineTop
                if (y + lineHeightAfter <= maxBodyBottom || endLine == lineIdx) {
                    endLine++
                } else {
                    break
                }
            }

            for (i in lineIdx until endLine) {
                val lineStart = bodyLayout.getLineStart(i)
                val lineEnd = bodyLayout.getLineEnd(i)
                val lineText = bodyText.substring(lineStart, lineEnd).trimEnd('\n', '\r')
                val baselineOffset = (bodyLayout.getLineBaseline(i) - firstLineTop).toFloat()
                if (lineText.isNotEmpty()) {
                    canvas.drawText(lineText, margin, y + baselineOffset, bodyPaint)
                }
            }
            lineIdx = endLine

            canvas.drawText("M-Scan by Mey Astra  •  Page $pageNumber", margin, A4_HEIGHT_PT - 22f, footerPaint)
            pdfDocument.finishPage(page)
            if (lineIdx >= totalLines) break
        }
        return pageNumber
    }

    private fun drawHiddenSearchableTextLayer(canvas: Canvas, text: String, bounds: RectF) {
        val clean = text.trim()
        if (clean.isEmpty() || bounds.width() < 20f || bounds.height() < 20f) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            // Very low non-zero alpha keeps Skia PDF text vectors intact for search/indexing without visible overlay.
            color = Color.argb(2, 0, 0, 0)
            textSize = 9f
            typeface = Typeface.SANS_SERIF
        }
        val layoutWidth = bounds.width().toInt().coerceAtLeast(40)
        val layout = StaticLayout.Builder.obtain(clean, 0, clean.length, paint, layoutWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false)
            .build()
        canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.left, bounds.top)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun splitOcrTextByPageMarkers(ocrText: String, pageCount: Int): List<String> {
        if (ocrText.isBlank() || pageCount <= 0) return emptyList()
        if (pageCount == 1) return listOf(ocrText)
        val markerRegex = Regex("\\n*--- Page \\d+ ---\\n*")
        val parts = ocrText.split(markerRegex).map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.size == pageCount) return parts
        // Fallback: attach full text on page 1 if page markers don't match 1:1
        return List(pageCount) { idx -> if (idx == 0) ocrText else "" }
    }

    suspend fun mergePdfs(
        inputFiles: List<File>,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        if (inputFiles.size < 2) throw IllegalArgumentException("Select at least two PDFs to merge.")
        val outputDoc = PdfDocument()
        var totalOutPages = 0
        try {
            inputFiles.forEach { file ->
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { srcPage ->
                                totalOutPages++
                                renderSourcePageIntoOutput(srcPage, outputDoc, totalOutPages, quality)
                            }
                        }
                    }
                }
            }
            if (totalOutPages == 0) throw IllegalStateException("No readable pages found in selected PDFs.")
            FileOutputStream(outputFile).use { out -> outputDoc.writeTo(out) }
        } finally {
            outputDoc.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Merged PDF failed validation.")
        }
        outputFile to totalOutPages
    }

    suspend fun splitOrExtractPdf(
        inputFile: File,
        selectedOneBasedPages: List<Int>,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        val outputDoc = PdfDocument()
        var outCount = 0
        try {
            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val validIndices = selectedOneBasedPages
                        .map { it - 1 }
                        .filter { it in 0 until renderer.pageCount }
                        .distinct()
                    if (validIndices.isEmpty()) {
                        throw IllegalArgumentException("No valid page numbers specified (1..${renderer.pageCount}).")
                    }
                    validIndices.forEach { idx ->
                        renderer.openPage(idx).use { srcPage ->
                            outCount++
                            renderSourcePageIntoOutput(srcPage, outputDoc, outCount, quality)
                        }
                    }
                }
            }
            FileOutputStream(outputFile).use { out -> outputDoc.writeTo(out) }
        } finally {
            outputDoc.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Split PDF failed validation.")
        }
        outputFile to outCount
    }

    suspend fun editPdf(
        inputFile: File,
        spec: PdfEditSpec,
        outputFile: File,
        quality: QualityPreset = QualityPreset.BALANCED
    ): Pair<File, Int> = withContext(Dispatchers.IO) {
        val outputDoc = PdfDocument()
        var outCount = 0
        try {
            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val order = spec.pageOrder.filter { it in 0 until renderer.pageCount }
                    if (order.isEmpty()) throw IllegalArgumentException("At least one page must remain in the PDF.")

                    order.forEachIndexed { outIdx, srcIndex ->
                        renderer.openPage(srcIndex).use { srcPage ->
                            val rotation = ((spec.pageRotations[srcIndex] ?: 0) % 360 + 360) % 360
                            val renderScale = when (quality) {
                                QualityPreset.COMPACT -> 1.3f
                                QualityPreset.BALANCED -> 1.8f
                                QualityPreset.HIGH -> 2.3f
                            }
                            val rw = (srcPage.width * renderScale).toInt().coerceIn(480, 2200)
                            val rh = (srcPage.height * renderScale).toInt().coerceIn(480, 3000)
                            var bmp = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(Color.WHITE)
                            srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            if (rotation != 0) {
                                val m = Matrix().apply { postRotate(rotation.toFloat()) }
                                val rot = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                                if (rot !== bmp) bmp.recycle()
                                bmp = rot
                            }

                            val pageW = if (rotation == 90 || rotation == 270) srcPage.height else srcPage.width
                            val pageH = if (rotation == 90 || rotation == 270) srcPage.width else srcPage.height
                            outCount++
                            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, outCount).create()
                            val outPage = outputDoc.startPage(pageInfo)
                            val canvas = outPage.canvas
                            canvas.drawColor(Color.WHITE)
                            canvas.drawBitmap(
                                bmp,
                                null,
                                Rect(0, 0, pageW, pageH),
                                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                            )
                            bmp.recycle()

                            // Watermark
                            if (spec.watermarkText.isNotBlank()) {
                                drawWatermark(canvas, pageW, pageH, spec.watermarkText)
                            }

                            // Text annotations for this source page
                            spec.annotations.filter { it.pageIndex == srcIndex }.forEach { ann ->
                                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = ann.colorInt
                                    textSize = ann.textSizeSp
                                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                                }
                                canvas.drawText(
                                    ann.text,
                                    (ann.normalizedX * pageW).coerceIn(20f, pageW - 40f),
                                    (ann.normalizedY * pageH).coerceIn(30f, pageH - 20f),
                                    paint
                                )
                            }

                            // Legacy E-Signature overlay (backwards compatibility)
                            val sig = spec.signatureBitmap
                            if (sig != null && outIdx == spec.signaturePageIndex.coerceIn(0, order.lastIndex)) {
                                val sigW = pageW * 0.34f
                                val sigH = sigW * (sig.height.toFloat() / sig.width.coerceAtLeast(1).toFloat())
                                val rect = RectF(
                                    pageW - sigW - 36f,
                                    pageH - sigH - 42f,
                                    pageW - 36f,
                                    pageH - 42f
                                )
                                canvas.drawBitmap(sig, null, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                            }

                            // Positioned digital signatures and rubber stamps
                            spec.overlays
                                .filter { it.pageIndex == -1 || it.pageIndex == outIdx }
                                .forEach { overlay ->
                                    drawOverlayPlacement(canvas, pageW, pageH, overlay)
                                }

                            // Page numbers
                            if (spec.addPageNumbers) {
                                val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = Color.parseColor("#555555")
                                    textSize = 10f
                                    textAlign = Paint.Align.CENTER
                                }
                                canvas.drawText(
                                    "${outIdx + 1} / ${order.size}",
                                    pageW / 2f,
                                    pageH - 18f,
                                    numPaint
                                )
                            }

                            outputDoc.finishPage(outPage)
                        }
                    }
                }
            }
            FileOutputStream(outputFile).use { out -> outputDoc.writeTo(out) }
        } finally {
            outputDoc.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Edited PDF failed validation.")
        }
        outputFile to outCount
    }

    suspend fun compressPdf(
        inputFile: File,
        quality: QualityPreset,
        outputFile: File
    ): PdfCompressionResult = withContext(Dispatchers.IO) {
        val originalSize = inputFile.length()
        val outputDoc = PdfDocument()
        var pages = 0
        try {
            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    pages = renderer.pageCount
                    for (i in 0 until renderer.pageCount) {
                        renderer.openPage(i).use { srcPage ->
                            renderSourcePageIntoOutput(srcPage, outputDoc, i + 1, quality)
                        }
                    }
                }
            }
            FileOutputStream(outputFile).use { out -> outputDoc.writeTo(out) }
        } finally {
            outputDoc.close()
        }
        if (!validatePdf(outputFile)) {
            outputFile.delete()
            throw IllegalStateException("Compressed PDF failed validation.")
        }
        PdfCompressionResult(
            outputFile = outputFile,
            originalBytes = originalSize,
            compressedBytes = outputFile.length(),
            pageCount = pages
        )
    }

    suspend fun pdfToImages(
        inputFile: File,
        outputDir: File,
        baseName: String,
        asPng: Boolean = false
    ): List<File> = withContext(Dispatchers.IO) {
        if (!outputDir.exists()) outputDir.mkdirs()
        val results = mutableListOf<File>()
        val ext = if (asPng) "png" else "jpg"
        val format = if (asPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        val w = (page.width * 2.0f).toInt().coerceIn(600, 2000)
                        val h = (page.height * (w.toFloat() / page.width.coerceAtLeast(1)))
                            .toInt().coerceIn(600, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val outFile = File(outputDir, "${baseName}_page_${i + 1}.$ext")
                        FileOutputStream(outFile).use { out -> bmp.compress(format, 90, out) }
                        bmp.recycle()
                        results.add(outFile)
                    }
                }
            }
        }
        results
    }

    fun parsePageSelection(expression: String, maxPage: Int): List<Int> {
        val result = linkedSetOf<Int>()
        expression.split(",", ";", " ").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token.contains("-")) {
                val parts = token.split("-")
                if (parts.size == 2) {
                    val start = parts[0].trim().toIntOrNull()
                    val end = parts[1].trim().toIntOrNull()
                    if (start != null && end != null && start <= end) {
                        for (p in start..end) {
                            if (p in 1..maxPage) result.add(p)
                        }
                    }
                }
            } else {
                token.toIntOrNull()?.let { p ->
                    if (p in 1..maxPage) result.add(p)
                }
            }
        }
        return result.toList()
    }

    private fun renderSourcePageIntoOutput(
        srcPage: PdfRenderer.Page,
        outputDoc: PdfDocument,
        outPageNum: Int,
        quality: QualityPreset
    ) {
        val scale = when (quality) {
            QualityPreset.COMPACT -> 1.0f
            QualityPreset.BALANCED -> 1.5f
            QualityPreset.HIGH -> 2.1f
        }
        val rw = (srcPage.width * scale).toInt().coerceIn(400, 2100)
        val rh = (srcPage.height * scale).toInt().coerceIn(400, 2800)
        val rendered = Bitmap.createBitmap(rw, rh, Bitmap.Config.ARGB_8888)
        rendered.eraseColor(Color.WHITE)
        srcPage.render(rendered, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

        val compressed = recompressBitmap(rendered, quality.jpegQuality)
        if (compressed !== rendered) rendered.recycle()

        val pageInfo = PdfDocument.PageInfo.Builder(srcPage.width, srcPage.height, outPageNum).create()
        val page = outputDoc.startPage(pageInfo)
        page.canvas.drawColor(Color.WHITE)
        page.canvas.drawBitmap(
            compressed,
            null,
            Rect(0, 0, srcPage.width, srcPage.height),
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        outputDoc.finishPage(page)
        compressed.recycle()
    }

    private fun recompressBitmap(bitmap: Bitmap, jpegQuality: Int): Bitmap {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(40, 96), baos)
        val bytes = baos.toByteArray()
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: bitmap
    }

    private fun drawWatermark(canvas: Canvas, pageW: Int, pageH: Int, watermark: String) {
        canvas.save()
        canvas.translate(pageW / 2f, pageH / 2f)
        canvas.rotate(-35f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, 255, 130, 31)
            textSize = (pageW * 0.085f).coerceIn(28f, 68f)
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(watermark.take(32), 0f, 0f, paint)
        canvas.restore()
    }

    fun drawOverlayPlacement(
        canvas: Canvas,
        pageW: Int,
        pageH: Int,
        overlay: PdfOverlayPlacement
    ) {
        val bmp = overlay.bitmap
        if (bmp.isRecycled || bmp.width <= 0 || bmp.height <= 0) return
        val wFrac = overlay.widthFraction.coerceIn(0.10f, 0.80f)
        val drawW = pageW * wFrac
        val drawH = drawW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat())
        val cx = (overlay.normalizedX.coerceIn(0.05f, 0.95f)) * pageW
        val cy = (overlay.normalizedY.coerceIn(0.05f, 0.95f)) * pageH
        val rect = RectF(cx - drawW / 2f, cy - drawH / 2f, cx + drawW / 2f, cy + drawH / 2f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = (overlay.opacity.coerceIn(0.15f, 1f) * 255).toInt()
        }
        canvas.save()
        if (overlay.rotationDeg != 0f) {
            canvas.rotate(overlay.rotationDeg, cx, cy)
        }
        canvas.drawBitmap(bmp, null, rect, paint)
        canvas.restore()
    }

    /**
     * Generates a crisp transparent double-bordered rubber stamp bitmap ready to overlay onto PDFs.
     */
    fun renderStampBitmap(
        label: String,
        colorInt: Int,
        includeDate: Boolean = true,
        subtext: String = ""
    ): Bitmap {
        val mainText = label.trim().uppercase().ifBlank { "APPROVED" }.take(22)
        val dateText = if (includeDate) {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        } else {
            ""
        }
        val bottomLine = listOf(subtext.trim(), dateText).filter { it.isNotBlank() }.joinToString(" • ")

        val width = 560
        val height = if (bottomLine.isNotBlank()) 220 else 176
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val outerRect = RectF(10f, 10f, width - 10f, height - 10f)
        val innerRect = RectF(22f, 22f, width - 22f, height - 22f)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, Color.red(colorInt), Color.green(colorInt), Color.blue(colorInt))
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(outerRect, 24f, 24f, fillPaint)

        val outerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = Paint.Style.STROKE
            strokeWidth = 9f
        }
        canvas.drawRoundRect(outerRect, 24f, 24f, outerStroke)

        val innerStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        canvas.drawRoundRect(innerRect, 16f, 16f, innerStroke)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.08f
            textSize = 60f
        }
        val maxTextW = width - 76f
        while (titlePaint.measureText(mainText) > maxTextW && titlePaint.textSize > 24f) {
            titlePaint.textSize -= 2f
        }

        val titleCenterY = if (bottomLine.isNotBlank()) height * 0.44f else height * 0.50f
        val titleBaseline = titleCenterY - (titlePaint.descent() + titlePaint.ascent()) / 2f
        canvas.drawText(mainText, width / 2f, titleBaseline, titlePaint)

        if (bottomLine.isNotBlank()) {
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorInt
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
                letterSpacing = 0.06f
                textSize = 24f
            }
            val subY = height * 0.77f
            canvas.drawText(bottomLine, width / 2f, subY, subPaint)
        }
        return bmp
    }

    /**
     * Generates a transparent handwritten-style typed signature bitmap.
     */
    fun renderTypedSignatureBitmap(
        name: String,
        colorInt: Int
    ): Bitmap {
        val clean = name.trim().ifBlank { "Signature" }.take(32)
        val width = 620
        val height = 210
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
            textAlign = Paint.Align.CENTER
            textSize = 86f
        }
        val maxW = width - 48f
        while (paint.measureText(clean) > maxW && paint.textSize > 28f) {
            paint.textSize -= 2f
        }
        val baseline = height * 0.56f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(clean, width / 2f, baseline, paint)

        // Subtle fountain-pen underline flourish
        val lineW = (paint.measureText(clean) * 0.85f).coerceIn(120f, width - 64f)
        val lineY = height * 0.80f
        val flourishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            strokeWidth = 4.5f
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine((width - lineW) / 2f, lineY, (width + lineW) / 2f, lineY - 5f, flourishPaint)
        return bmp
    }
}
