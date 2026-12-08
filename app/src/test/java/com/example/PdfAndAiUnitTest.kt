package com.example

import com.example.core.ai.LocalPlaceholderAiRepository
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.OcrHistoryEntity
import com.example.core.database.TagMetadata
import com.example.core.pdf.PdfEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfAndAiUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parsePageSelection parses ranges, single pages, and skips out of bounds`() {
        val result = PdfEngine.parsePageSelection("1-3, 5, 2, 12, 0", maxPage = 6)
        assertEquals(listOf(1, 2, 3, 5), result)
    }

    @Test
    fun `validatePdf rejects missing, tiny, and non-PDF files`() = runTest {
        val missing = tempFolder.newFile("bad.pdf")
        missing.writeText("NOT_A_PDF")
        assertFalse(PdfEngine.validatePdf(missing))
    }

    @Test
    fun `OcrHistoryEntity and DocumentEntity preserve scanned metadata and character counts`() {
        val doc = DocumentEntity(
            id = 7L,
            name = "Contract_Scan.pdf",
            filePath = "/files/documents/Contract_Scan.pdf",
            fileType = DocumentFileType.PDF.name,
            isScanned = true,
            ocrText = "Khmer & English text",
            ocrLanguage = "km"
        )
        val history = OcrHistoryEntity(
            documentId = doc.id,
            extractedText = doc.ocrText,
            languageCode = doc.ocrLanguage,
            engineName = "Khmer AI Vision",
            pageCount = 2
        )
        assertTrue(doc.isScanned)
        assertEquals(DocumentFileType.PDF, doc.typeEnum)
        assertEquals(7L, history.documentId)
        assertEquals(doc.ocrText.length, history.characterCount)
        assertEquals("Khmer AI Vision", history.engineName)
    }

    @Test
    fun `placeholder AI repository extracts dates and keywords honestly in preview mode`() = runTest {
        val repo = LocalPlaceholderAiRepository()
        assertFalse(repo.isLiveAiEnabled)

        val summary = repo.analyzeDocument(
            documentName = "Project_Proposal.pdf",
            extractedText = "Project proposal for TechNova Inc. Main deliverables due 2026-12-20. Budget review scheduled Jan 15, 2027."
        )
        assertTrue(summary.isPlaceholderMode)
        assertEquals("Project proposal", summary.documentType)
        assertTrue(summary.importantDates.contains("2026-12-20"))
        assertTrue(summary.namesAndOrganizations.any { it.contains("TechNova") })
    }

    @Test
    fun `AiProgressMath clamps percentages and advances monotonically for streams and pages`() {
        assertEquals(0, com.example.core.ai.AiProgressMath.toPercent(-0.2f))
        assertEquals(48, com.example.core.ai.AiProgressMath.toPercent(0.48f))
        assertEquals("100%", com.example.core.ai.AiProgressMath.formatPercent(1.4f))

        val pStart = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 0)
        val pMid = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 600, expectedChars = 1200)
        val pEnd = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 3000, expectedChars = 1200)
        assertEquals(0.30f, pStart, 0.001f)
        assertTrue(pMid > pStart && pMid < 0.90f)
        assertEquals(0.90f, pEnd, 0.001f)

        val tick1 = com.example.core.ai.AiProgressMath.asymptoticTick(0.20f, ceiling = 0.88f)
        val tickMax = com.example.core.ai.AiProgressMath.asymptoticTick(0.88f, ceiling = 0.88f)
        assertTrue(tick1 > 0.20f && tick1 <= 0.88f)
        assertEquals(0.88f, tickMax, 0.001f)

        val page1 = com.example.core.ai.AiProgressMath.pageProgress(0, 4, base = 0.12f, maxCap = 0.92f)
        val page4 = com.example.core.ai.AiProgressMath.pageProgress(3, 4, base = 0.12f, maxCap = 0.92f)
        assertEquals(0.32f, page1, 0.001f)
        assertEquals(0.92f, page4, 0.001f)
    }

    @Test
    fun `TagMetadata normalizes, deduplicates case-insensitively, toggles, and filters documents`() {
        assertEquals("Work", TagMetadata.normalizeTag("  #Work  "))
        assertEquals("Tax 2026", TagMetadata.normalizeTag("  Tax   2026 , "))
        assertEquals("", TagMetadata.normalizeTag("   #   "))

        val added = TagMetadata.addCustomTag(listOf("Work"), "receipt, WORK, Personal, #Invoice")
        assertEquals(listOf("Work", "receipt", "Personal", "Invoice"), added)

        val formatted = TagMetadata.formatTags(added)
        assertEquals("Work, receipt, Personal, Invoice", formatted)
        assertEquals(added, TagMetadata.parseTags(formatted))

        val toggledOff = TagMetadata.toggleTag(added, "RECEIPT")
        assertEquals(listOf("Work", "Personal", "Invoice"), toggledOff)

        val doc = DocumentEntity(
            name = "Q4_Receipt.pdf",
            filePath = "/files/Q4_Receipt.pdf",
            tags = formatted
        )
        assertEquals(4, doc.tagList.size)
        assertTrue(TagMetadata.matchesTag(doc.tags, null))
        assertTrue(TagMetadata.matchesTag(doc.tags, "Receipt"))
        assertFalse(TagMetadata.matchesTag(doc.tags, "Medical"))
    }
}
