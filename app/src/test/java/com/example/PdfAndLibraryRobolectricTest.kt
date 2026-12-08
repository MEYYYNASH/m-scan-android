package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderEntity
import com.example.core.database.MScanDatabase
import com.example.core.pdf.PdfEngine
import com.example.core.updater.ApkVerifier
import com.example.core.updater.VerificationStepStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfAndLibraryRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: MScanDatabase

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MScanDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun `app name string resource matches M-Scan`() {
        assertEquals("M-Scan", context.getString(R.string.app_name))
    }

    @Test
    fun `parsePageSelection handles ranges, duplicates, and out-of-bounds safely`() {
        val parsed = PdfEngine.parsePageSelection("1-3, 5, 2, 99, 0", maxPage = 6)
        assertEquals(listOf(1, 2, 3, 5), parsed)
    }

    @Test
    fun `validatePdf rejects missing or non-PDF files`() = runTest {
        val badFile = File(context.cacheDir, "invalid.pdf").apply {
            writeText("NOT A PDF HEADER AT ALL")
        }
        assertFalse(PdfEngine.validatePdf(badFile))
        badFile.delete()
    }

    @Test
    fun `Room indexes OCR text and supports global search plus trash restore`() = runTest {
        val folderId = db.folderDao().insertFolder(FolderEntity(name = "Contracts"))
        val docId = db.documentDao().insertDocument(
            DocumentEntity(
                name = "Brand_Proposal.pdf",
                filePath = "/tmp/Brand_Proposal.pdf",
                fileType = DocumentFileType.PDF.name,
                fileSizeBytes = 12_400L,
                pageCount = 3,
                folderId = folderId,
                ocrText = "Client TechNova Inc. Branding proposal due December 2026."
            )
        )

        // Search by OCR text
        val ocrMatches = db.documentDao().searchDocuments("TechNova").first()
        assertEquals(1, ocrMatches.size)
        assertEquals("Brand_Proposal.pdf", ocrMatches.first().name)

        // Search by folder name
        val folderMatches = db.documentDao().searchDocuments("Contracts").first()
        assertEquals(1, folderMatches.size)

        // Soft-delete hides from active & search, shows in Trash
        db.documentDao().softDelete(docId)
        assertTrue(db.documentDao().observeActiveDocuments().first().isEmpty())
        assertEquals(1, db.documentDao().observeDeletedDocuments().first().size)

        // Restore brings it back
        db.documentDao().restoreFromTrash(docId)
        assertEquals(1, db.documentDao().observeActiveDocuments().first().size)
    }

    @Test
    fun `ApkVerifier rejects tampered non-APK payload and marks failing checks`() {
        val fakeApk = File(context.cacheDir, "tampered.apk").apply {
            writeText("corrupted bytes")
        }
        val report = ApkVerifier.verifyDownloadedApk(
            context = context,
            apkFile = fakeApk,
            expectedSizeBytes = 99999L,
            expectedSha256 = "f".repeat(64),
            expectedVersionLabel = "1.0.1"
        )
        assertFalse(report.isAllVerified)
        assertEquals(VerificationStepStatus.FAILED, report.fileSizeCheck.status)
        assertEquals(VerificationStepStatus.FAILED, report.sha256Check.status)
        assertEquals(VerificationStepStatus.FAILED, report.packageCheck.status)
        assertEquals(VerificationStepStatus.FAILED, report.signatureCheck.status)
        fakeApk.delete()
    }
}
