package com.example

import com.example.core.pdf.PdfPageSize
import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.SmartDocumentNamer
import com.example.core.scanner.processor.CornerDetector
import com.example.core.scanner.processor.IdCardCompositeEngine
import com.example.core.scanner.processor.QualityIssueKind
import com.example.core.scanner.processor.ScanQualityReport
import com.example.core.scanner.smart.AutoCaptureController
import com.example.core.scanner.smart.StabilityDetector
import com.example.core.scanner.smart.StabilityResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Point

class SmartScannerUnitTest {

    @Test
    fun `corner detector orders scrambled corners into canonical TL TR BR BL order`() {
        val scrambled = arrayOf(
            Point(800.0, 900.0), // BR
            Point(150.0, 100.0), // TL
            Point(150.0, 900.0), // BL
            Point(800.0, 100.0)  // TR
        )
        val ordered = CornerDetector.orderCorners(scrambled)
        assertEquals(150.0, ordered[0].x, 0.1)
        assertEquals(100.0, ordered[0].y, 0.1)
        assertEquals(800.0, ordered[1].x, 0.1)
        assertEquals(100.0, ordered[1].y, 0.1)
        assertEquals(800.0, ordered[2].x, 0.1)
        assertEquals(900.0, ordered[2].y, 0.1)
        assertEquals(150.0, ordered[3].x, 0.1)
        assertEquals(900.0, ordered[3].y, 0.1)
    }

    @Test
    fun `corner detector handles rotated perspective quadrilateral ordering`() {
        val tilted = arrayOf(
            Point(720.0, 860.0), // BR
            Point(240.0, 140.0), // TL
            Point(780.0, 210.0), // TR
            Point(190.0, 820.0)  // BL
        )
        val ordered = CornerDetector.orderCorners(tilted)
        assertEquals(240.0, ordered[0].x, 0.1)
        assertEquals(780.0, ordered[1].x, 0.1)
        assertEquals(720.0, ordered[2].x, 0.1)
        assertEquals(190.0, ordered[3].x, 0.1)
    }

    @Test
    fun `quality report classifies blocking auto-capture issues vs non-blocking advisories`() {
        val clean = ScanQualityReport(blurVariance = 160.0, meanBrightness = 145.0, glareRatio = 0.01)
        assertFalse(clean.hasBlockingAutoCaptureIssue)
        assertNull(clean.primaryWarning)

        val blurry = clean.copy(warnings = listOf(QualityIssueKind.BLURRY))
        assertTrue(blurry.hasBlockingAutoCaptureIssue)
        assertEquals(QualityIssueKind.BLURRY, blurry.primaryWarning)

        val lowResOnly = clean.copy(warnings = listOf(QualityIssueKind.LOW_RESOLUTION))
        assertFalse(lowResOnly.hasBlockingAutoCaptureIssue)
        assertEquals(QualityIssueKind.LOW_RESOLUTION, lowResOnly.primaryWarning)
    }

    @Test
    fun `stability detector starts hidden and rejects frame lock when no document is detected`() {
        val detector = StabilityDetector()
        val res = detector.update(null, 0f)
        assertEquals(FrameDetectionState.HIDDEN, res.state)
        assertNull(res.trackedQuad)
        assertFalse(detector.toggleFrameLock())
        assertFalse(detector.isFrameLocked)
    }

    @Test
    fun `auto capture controller respects manual mode, hidden frame, and post-capture cooldown`() {
        val controller = AutoCaptureController(holdDurationMs = 900L, cooldownDurationMs = 2000L)
        val hiddenStability = StabilityResult(null, FrameDetectionState.HIDDEN, 0, 0f)
        val cleanQuality = ScanQualityReport()

        // Hidden frame does not capture
        val hiddenDecision = controller.evaluate(
            autoCaptureEnabled = true,
            isCapturing = false,
            stability = hiddenStability,
            quality = cleanQuality,
            nowMs = 1000L
        )
        assertFalse(hiddenDecision.shouldCaptureNow)

        // Manual mode never auto-captures
        val manualDecision = controller.evaluate(
            autoCaptureEnabled = false,
            isCapturing = false,
            stability = hiddenStability,
            quality = cleanQuality,
            nowMs = 1200L
        )
        assertFalse(manualDecision.shouldCaptureNow)
        assertTrue(manualDecision.statusHint.contains("Manual", ignoreCase = true))

        // Post-capture cooldown suppresses rapid re-triggering
        controller.notifyCaptureTriggered(nowMs = 2000L)
        val cooldownDecision = controller.evaluate(
            autoCaptureEnabled = true,
            isCapturing = false,
            stability = hiddenStability,
            quality = cleanQuality,
            nowMs = 2800L
        )
        assertFalse(cooldownDecision.shouldCaptureNow)
        assertTrue(cooldownDecision.statusHint.contains("captured", ignoreCase = true))
    }

    @Test
    fun `pdf page sizes and scan filters expose expected options`() {
        assertEquals(listOf("Auto fit", "A4", "US Letter", "Legal"), PdfPageSize.entries.map { it.label })
        assertTrue(ScanFilter.ORIGINAL in ScanFilter.entries)
        assertTrue(ScanFilter.COLOR in ScanFilter.entries)
        assertTrue(ScanFilter.MAGIC_COLOR in ScanFilter.entries)
        assertTrue(ScanFilter.GRAYSCALE in ScanFilter.entries)
        assertTrue(ScanFilter.BLACK_AND_WHITE in ScanFilter.entries)

        assertEquals(
            listOf(
                ScanFilter.ORIGINAL,
                ScanFilter.COLOR,
                ScanFilter.MAGIC_COLOR,
                ScanFilter.GRAYSCALE,
                ScanFilter.BLACK_AND_WHITE
            ),
            ScanFilter.editorFilters
        )
    }

    @Test
    fun `id card composite engine computes balanced non-overlapping ISO ID-1 slots on A4`() {
        val layout = IdCardCompositeEngine.computeA4DualCardLayout()
        assertEquals(IdCardCompositeEngine.A4_WIDTH_PX, layout.pageWidth)
        assertEquals(IdCardCompositeEngine.A4_HEIGHT_PX, layout.pageHeight)

        // Front sits strictly inside top half, Back strictly inside bottom half
        assertTrue(layout.frontRect.left > 0f && layout.frontRect.right < layout.pageWidth)
        assertTrue(layout.frontRect.top > 0f && layout.frontRect.bottom < layout.dividerY)
        assertTrue(layout.backRect.top > layout.dividerY && layout.backRect.bottom < layout.pageHeight)
        assertEquals(layout.frontRect.width, layout.backRect.width, 0.5f)
        assertEquals(layout.frontRect.height, layout.backRect.height, 0.5f)

        // Exact ISO/IEC 7810 ID-1 aspect ratio (~1.586:1)
        val ratio = layout.frontRect.width / layout.frontRect.height
        assertEquals(IdCardCompositeEngine.ID1_ASPECT_RATIO, ratio, 0.01f)
    }

    @Test
    fun `smart document namer classifies English and Khmer receipts, ID cards, invoices, and contracts`() {
        val stamp = "2026-12-10"

        val idMode = SmartDocumentNamer.suggestFromText("", pageCount = 1, isIdCardMode = true, dateStamp = stamp)
        assertEquals("ID_Card_2026-12-10", idMode.title)
        assertTrue("ID" in idMode.suggestedTags)
        assertTrue(idMode.isConfidentMatch)

        val abaReceipt = SmartDocumentNamer.suggestFromText(
            "ABA Bank\nTransfer Successful\nTotal USD 24.50\nTrx ID 981274",
            dateStamp = stamp
        )
        assertEquals("ABA_Receipt_2026-12-10", abaReceipt.title)
        assertTrue("Receipt" in abaReceipt.suggestedTags)
        assertTrue("Finance" in abaReceipt.suggestedTags)

        val khmerReceipt = SmartDocumentNamer.suggestFromText(
            "វិក្កយបត្រ\nសរុប 45,000 KHR\nបង់ប្រាក់រួច",
            dateStamp = stamp
        )
        assertEquals("Receipt_2026-12-10", khmerReceipt.title)
        assertTrue("Receipt" in khmerReceipt.suggestedTags)

        val khmerContract = SmartDocumentNamer.suggestFromText(
            "កិច្ចសន្យាជួលផ្ទះ\nភាគី ក និង ភាគី ខ",
            dateStamp = stamp
        )
        assertEquals("Contract_2026-12-10", khmerContract.title)
        assertTrue("Contract" in khmerContract.suggestedTags)

        val invoice = SmartDocumentNamer.suggestFromText(
            "TAX INVOICE #INV-2026-08\nBill To: M-Scan Co.\nAmount Due: $120.00",
            dateStamp = stamp
        )
        assertEquals("Invoice_2026-12-10", invoice.title)
        assertTrue("Invoice" in invoice.suggestedTags)

        val passport = SmartDocumentNamer.suggestFromText(
            "KINGDOM OF CAMBODIA\nPASSPORT\nលិខិតឆ្លងដែន",
            dateStamp = stamp
        )
        assertEquals("Passport_2026-12-10", passport.title)
        assertTrue("ID" in passport.suggestedTags)
    }

    @Test
    fun `quad geometry accepts tilted perspective trapezoids and rejects concave or bow-tie quads`() {
        // Tilted keystone / perspective document trapezoid (valid)
        assertTrue(
            com.example.core.scanner.processor.QuadGeometry.isStrictlyConvexCoords(
                tlX = 0.18f, tlY = 0.12f,
                trX = 0.84f, trY = 0.16f,
                brX = 0.94f, brY = 0.88f,
                blX = 0.08f, blY = 0.85f
            )
        )

        // Bow-tie / self-intersecting quad (TL crossed past TR) -> rejected
        assertFalse(
            com.example.core.scanner.processor.QuadGeometry.isStrictlyConvexCoords(
                tlX = 0.90f, tlY = 0.10f,
                trX = 0.10f, trY = 0.10f,
                brX = 0.90f, brY = 0.90f,
                blX = 0.10f, blY = 0.90f
            )
        )

        // Concave dart (BR pulled inward past TL-TR-BL diagonal) -> rejected
        assertFalse(
            com.example.core.scanner.processor.QuadGeometry.isStrictlyConvexCoords(
                tlX = 0.10f, tlY = 0.10f,
                trX = 0.90f, trY = 0.10f,
                brX = 0.25f, brY = 0.25f,
                blX = 0.10f, blY = 0.90f
            )
        )
    }
}
