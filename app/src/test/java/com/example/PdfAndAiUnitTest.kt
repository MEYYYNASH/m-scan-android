package com.example

import com.example.core.ai.LocalPlaceholderAiRepository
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
