package com.example

import com.example.core.pdf.PdfPageSize
import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.ScanEditConfig
import com.example.core.scanner.ScanFilter
import com.example.core.scanner.processor.CornerDetector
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
}
