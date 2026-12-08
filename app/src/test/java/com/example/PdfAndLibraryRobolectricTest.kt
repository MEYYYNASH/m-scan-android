package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderEntity
import com.example.core.database.MScanDatabase
import com.example.core.pdf.PdfEngine
import com.example.core.pdf.PdfPageSize
import com.example.core.storage.DocumentRepository
import com.example.core.storage.DocumentStorageManager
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

@Implements(PdfDocument::class)
class ShadowTestPdfDocument {
    private var closed = false
    private var activePage: PdfDocument.Page? = null
    private val finishedPages = mutableListOf<PdfDocument.PageInfo>()

    @Implementation
    fun __constructor__() {
        closed = false
    }

    @Implementation
    fun startPage(pageInfo: PdfDocument.PageInfo): PdfDocument.Page {
        check(!closed) { "document is closed!" }
        check(activePage == null) { "current page not finished" }
        val bmp = Bitmap.createBitmap(
            pageInfo.pageWidth.coerceAtLeast(1),
            pageInfo.pageHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(bmp)
        val page = ReflectionHelpers.callConstructor(
            PdfDocument.Page::class.java,
            ClassParameter.from(Canvas::class.java, canvas),
            ClassParameter.from(PdfDocument.PageInfo::class.java, pageInfo)
        )
        activePage = page
        return page
    }

    @Implementation
    fun finishPage(page: PdfDocument.Page) {
        check(!closed) { "document is closed!" }
        check(activePage === page) { "invalid page" }
        finishedPages.add(page.info)
        activePage = null
    }

    @Implementation
    fun writeTo(out: OutputStream) {
        check(!closed) { "document is closed!" }
        check(activePage == null) { "finishPage must be called before writeTo" }
        val header = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
            append("2 0 obj << /Type /Pages /Count ${finishedPages.size} >> endobj\n")
            append("%%EOF\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    @Implementation
    fun close() {
        closed = true
        activePage = null
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], shadows = [ShadowTestPdfDocument::class])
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
    fun `app name string resource matches m-scan`() {
        assertEquals("m-scan", context.getString(R.string.app_name))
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

    @Test
    fun `OcrHistoryDao tracks revisions, restores prior text, and cascades on delete`() = runTest {
        val storage = DocumentStorageManager(context)
        val repo = DocumentRepository(
            documentDao = db.documentDao(),
            folderDao = db.folderDao(),
            searchHistoryDao = db.searchHistoryDao(),
            storageManager = storage,
            ocrHistoryDao = db.ocrHistoryDao(),
            documentTagDao = db.documentTagDao()
        )
        val scanFile = File(context.cacheDir, "receipt_scan.jpg").apply {
            val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            FileOutputStream(this).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
        }
        val docId = repo.registerSavedFile(
            name = "Receipt_Scan",
            file = scanFile,
            fileType = DocumentFileType.JPG,
            pageCount = 1,
            ocrText = "Total: $42.50",
            ocrLanguage = "en",
            isScanned = true,
            ocrEngineName = "ML Kit On-Device",
            tags = listOf("Receipt", "Work")
        )

        // Add a second Khmer + English OCR extraction
        repo.updateOcrText(
            id = docId,
            ocrText = "សរុប: $42.50 (Khmer AI)",
            language = "km",
            engineName = "Khmer AI Vision",
            pageCountProcessed = 1
        )

        val scanned = repo.scannedDocuments.first()
        assertEquals(1, scanned.size)
        assertEquals("សរុប: $42.50 (Khmer AI)", scanned.first().ocrText)
        assertEquals(listOf("Receipt", "Work"), scanned.first().tagList)

        val tagMatches = repo.searchDocuments("Receipt").first()
        assertEquals(1, tagMatches.size)
        repo.updateDocumentTags(docId, listOf("Personal", "Tax 2026"))
        assertTrue(repo.searchDocuments("Tax 2026").first().isNotEmpty())
        assertTrue(repo.activeDistinctTags.first().containsAll(listOf("Personal", "Tax 2026")))

        val history = db.ocrHistoryDao().observeHistoryForDocument(docId).first()
        assertEquals(2, history.size)
        val older = history.last()
        assertEquals("Total: $42.50", older.extractedText)

        // Restore first extraction
        repo.restoreOcrHistoryEntry(docId, older.id)
        assertEquals("Total: $42.50", db.documentDao().getDocumentById(docId)?.ocrText)

        // Recent OCR history join returns document metadata
        val recent = db.ocrHistoryDao().observeRecentOcrHistory(20).first()
        assertEquals(2, recent.size)
        assertTrue(recent.all { it.documentName == "Receipt_Scan.jpg" && it.isScanned })

        // Deleting parent document cascades to ocr_history and document_tags
        repo.permanentlyDelete(docId)
        assertTrue(db.ocrHistoryDao().observeHistoryForDocument(docId).first().isEmpty())
        assertTrue(db.documentTagDao().getTagsForDocument(docId).isEmpty())
    }

    @Test
    fun `createPdfFromScanAndOcr combines scanned image and recognized Khmer-English text into valid PDF`() = runTest {
        val imgFile = File(context.cacheDir, "scan_page_1.jpg")
        val bmp = Bitmap.createBitmap(300, 420, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.WHITE)
        FileOutputStream(imgFile).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bmp.recycle()

        val outPdf = File(context.cacheDir, "combined_scan_ocr.pdf")
        val (writtenFile, totalPages) = PdfEngine.createPdfFromScanAndOcr(
            imageFiles = listOf(imgFile),
            title = "Invoice_2026",
            ocrText = "វិក្កយបត្រលេខ 2026-089 — Total amount due: $180.00 by December 20, 2026.",
            outputFile = outPdf,
            pageSize = PdfPageSize.A4,
            ocrLanguage = "km",
            includeOcrTranscriptPages = true,
            embedSearchableLayer = true
        )

        assertTrue(writtenFile.exists())
        assertTrue(totalPages >= 2)
        val header = writtenFile.inputStream().use {
            val buf = ByteArray(5)
            it.read(buf)
            String(buf, Charsets.US_ASCII)
        }
        assertEquals("%PDF-", header)

        imgFile.delete()
        outPdf.delete()
    }

    @Test
    fun `MScanAppViewModel marks isLibraryLoaded ready on cold start without activeDocuments UI collector`() {
        val app = context.applicationContext as android.app.Application
        val vm = com.example.ui.MScanAppViewModel(app)
        val deadline = System.currentTimeMillis() + 5000L
        while (!vm.isLibraryLoaded.value && System.currentTimeMillis() < deadline) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(25)
        }
        assertTrue(vm.isLibraryLoaded.value)
    }

    @Test
    fun `AppCheckInitializer selects reCAPTCHA on physical device even with stale SDK secret and keeps Debug for harness extra`() {
        val pKey = "test_persistence_key"
        val debugPrefs = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.$pKey",
            Context.MODE_PRIVATE
        )
        val statePrefs = context.getSharedPreferences(
            "com.meyastra.mscan.appcheck_state",
            Context.MODE_PRIVATE
        )
        debugPrefs.edit().clear().commit()
        statePrefs.edit().clear().commit()

        // Simulate stale random UUID written by Firebase SDK on first run on a physical device
        debugPrefs.edit()
            .putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", "unregistered-random-uuid")
            .commit()

        val physicalChoice = com.example.core.ai.resolveAndPrepareAppCheckProvider(
            context = context,
            persistenceKey = pKey,
            intent = null,
            isDebugBuild = true,
            isEmulator = false,
            siteKey = "6LcLGEIuAAAAAGicjZ_71qNOlhZYJutufWyNRybS"
        )
        assertEquals(com.example.core.ai.AppCheckProviderChoice.RECAPTCHA, physicalChoice)
        assertFalse(debugPrefs.contains("com.google.firebase.appcheck.debug.DEBUG_SECRET"))

        // Harness launches with Intent extra should persist synchronously and use Debug
        val harnessIntent = android.content.Intent().putExtra(
            "FIREBASE_APPCHECK_DEBUG_TOKEN",
            "11111111-2222-3333-4444-555555555555"
        )
        val harnessChoice = com.example.core.ai.resolveAndPrepareAppCheckProvider(
            context = context,
            persistenceKey = pKey,
            intent = harnessIntent,
            isDebugBuild = true,
            isEmulator = false,
            siteKey = "6LcLGEIuAAAAAGicjZ_71qNOlhZYJutufWyNRybS"
        )
        assertEquals(com.example.core.ai.AppCheckProviderChoice.DEBUG, harnessChoice)
        assertEquals(
            "11111111-2222-3333-4444-555555555555",
            debugPrefs.getString("com.google.firebase.appcheck.debug.DEBUG_SECRET", null)
        )
    }
}
