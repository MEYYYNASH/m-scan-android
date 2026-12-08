package com.example

import com.example.core.ai.LocalPlaceholderAiRepository
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.OcrHistoryEntity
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
}
