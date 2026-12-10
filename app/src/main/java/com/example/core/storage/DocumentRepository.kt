package com.example.core.storage

import android.net.Uri
import com.example.core.database.ChatMessageDao
import com.example.core.database.ChatMessageEntity
import com.example.core.database.DocumentDao
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.DocumentTagDao
import com.example.core.database.DocumentTagEntity
import com.example.core.database.FolderDao
import com.example.core.database.FolderEntity
import com.example.core.database.FolderWithStats
import com.example.core.database.OcrHistoryDao
import com.example.core.database.OcrHistoryEntity
import com.example.core.database.OcrHistoryWithDocument
import com.example.core.database.SearchHistoryDao
import com.example.core.database.SearchHistoryEntity
import com.example.core.database.TagMetadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.io.File

class DocumentRepository(
    private val documentDao: DocumentDao,
    private val folderDao: FolderDao,
    private val searchHistoryDao: SearchHistoryDao,
    val storageManager: DocumentStorageManager,
    private val ocrHistoryDao: OcrHistoryDao? = null,
    private val documentTagDao: DocumentTagDao? = null,
    private val chatMessageDao: ChatMessageDao? = null
) {
    val activeDocuments: Flow<List<DocumentEntity>> = documentDao.observeActiveDocuments()
    val scannedDocuments: Flow<List<DocumentEntity>> = documentDao.observeScannedDocuments()
    val documentsWithOcr: Flow<List<DocumentEntity>> = documentDao.observeDocumentsWithOcr()
    val favoriteDocuments: Flow<List<DocumentEntity>> = documentDao.observeFavoriteDocuments()
    val deletedDocuments: Flow<List<DocumentEntity>> = documentDao.observeDeletedDocuments()
    val foldersWithStats: Flow<List<FolderWithStats>> = folderDao.observeFoldersWithStats()
    val allFolders: Flow<List<FolderEntity>> = folderDao.observeAllFolders()
    val totalStorageBytes: Flow<Long> = documentDao.observeTotalActiveStorageBytes()
    val totalPages: Flow<Int> = documentDao.observeTotalPages()
    val totalDocumentCount: Flow<Int> = documentDao.observeTotalDocumentCount()
    val recentSearches: Flow<List<SearchHistoryEntity>> = searchHistoryDao.observeRecentSearches()
    val recentOcrHistory: Flow<List<OcrHistoryWithDocument>> =
        ocrHistoryDao?.observeRecentOcrHistory(60) ?: flowOf(emptyList())
    val activeDistinctTags: Flow<List<String>> =
        documentTagDao?.observeActiveDistinctTags() ?: flowOf(emptyList())

    suspend fun ensureDefaultFolders() {
        if (folderDao.countFolders() == 0) {
            folderDao.insertFolder(FolderEntity(name = "My Scans", colorHex = "#FF821F"))
            folderDao.insertFolder(FolderEntity(name = "Project Files", colorHex = "#202020"))
        }
    }

    fun observeDocument(id: Long): Flow<DocumentEntity?> = documentDao.observeDocumentById(id)

    suspend fun getDocument(id: Long): DocumentEntity? = documentDao.getDocumentById(id)

    fun observeFolderDocuments(folderId: Long): Flow<List<DocumentEntity>> =
        documentDao.observeDocumentsInFolder(folderId)

    fun observeOcrHistory(documentId: Long): Flow<List<OcrHistoryEntity>> =
        ocrHistoryDao?.observeHistoryForDocument(documentId) ?: flowOf(emptyList())

    fun searchDocuments(query: String): Flow<List<DocumentEntity>> =
        documentDao.searchDocuments(query.trim())

    suspend fun createFolder(name: String, colorHex: String = "#FF821F"): Long {
        val trimmed = name.trim().ifBlank { "New Folder" }
        return folderDao.insertFolder(FolderEntity(name = trimmed, colorHex = colorHex))
    }

    suspend fun renameFolder(id: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isNotEmpty()) {
            folderDao.renameFolder(id, trimmed)
        }
    }

    suspend fun deleteFolder(id: Long) = folderDao.deleteFolder(id)

    suspend fun registerSavedFile(
        name: String,
        file: File,
        fileType: DocumentFileType,
        pageCount: Int,
        folderId: Long? = null,
        ocrText: String = "",
        ocrLanguage: String = "en",
        isScanned: Boolean = false,
        ocrEngineName: String? = null,
        tags: List<String> = emptyList()
    ): Long {
        val thumb = storageManager.generateThumbnail(file, fileType)
        val displayName = if (name.endsWith(".${fileType.extension}", ignoreCase = true)) {
            name
        } else {
            "$name.${fileType.extension}"
        }
        val normalizedPages = pageCount.coerceAtLeast(1)
        val cleanTags = TagMetadata.normalizeTagList(tags)
        val tagsCsv = TagMetadata.formatTags(cleanTags)
        val entity = DocumentEntity(
            name = displayName,
            filePath = file.absolutePath,
            thumbnailPath = thumb?.absolutePath,
            fileType = fileType.name,
            mimeType = fileType.mimeType,
            fileSizeBytes = file.length(),
            pageCount = normalizedPages,
            folderId = folderId,
            ocrText = ocrText,
            ocrLanguage = ocrLanguage,
            tags = tagsCsv,
            isScanned = isScanned
        )
        val docId = documentDao.insertDocument(entity)
        syncTagEntities(docId, cleanTags)
        if (ocrText.isNotBlank()) {
            ocrHistoryDao?.insertHistory(
                OcrHistoryEntity(
                    documentId = docId,
                    extractedText = ocrText,
                    languageCode = ocrLanguage,
                    engineName = ocrEngineName ?: defaultEngineLabel(ocrLanguage),
                    pageCount = normalizedPages,
                    characterCount = ocrText.length
                )
            )
        }
        return docId
    }

    suspend fun importDocument(
        uri: Uri,
        folderId: Long? = null,
        tags: List<String> = emptyList()
    ): DocumentEntity {
        val imported = storageManager.importUri(uri)
        val cleanTags = TagMetadata.normalizeTagList(tags)
        val tagsCsv = TagMetadata.formatTags(cleanTags)
        val id = documentDao.insertDocument(
            DocumentEntity(
                name = imported.displayName,
                filePath = imported.file.absolutePath,
                thumbnailPath = imported.thumbnailPath,
                fileType = imported.fileType.name,
                mimeType = imported.fileType.mimeType,
                fileSizeBytes = imported.sizeBytes,
                pageCount = imported.pageCount.coerceAtLeast(1),
                folderId = folderId,
                tags = tagsCsv,
                isScanned = false
            )
        )
        syncTagEntities(id, cleanTags)
        return documentDao.getDocumentById(id)!!
    }

    suspend fun renameDocument(id: Long, newName: String) {
        val doc = documentDao.getDocumentById(id) ?: return
        val cleaned = newName.trim()
        if (cleaned.isEmpty()) return
        val ext = doc.typeEnum.extension
        val finalName = if (cleaned.endsWith(".$ext", ignoreCase = true)) cleaned else "$cleaned.$ext"
        documentDao.renameDocument(id, finalName)
    }

    suspend fun updateDocumentTags(id: Long, tags: List<String>) {
        val cleanTags = TagMetadata.normalizeTagList(tags)
        val tagsCsv = TagMetadata.formatTags(cleanTags)
        documentDao.updateTags(id, tagsCsv)
        syncTagEntities(id, cleanTags)
    }

    private suspend fun syncTagEntities(documentId: Long, normalizedTags: List<String>) {
        val dao = documentTagDao ?: return
        val now = System.currentTimeMillis()
        val entities = normalizedTags.mapIndexed { idx, display ->
            DocumentTagEntity(
                documentId = documentId,
                normalizedTag = TagMetadata.normalizedKey(display),
                displayTag = display,
                createdAt = now + idx
            )
        }
        dao.replaceTagsForDocument(documentId, entities)
    }

    suspend fun toggleFavorite(id: Long, favorite: Boolean) {
        documentDao.setFavorite(id, favorite)
    }

    suspend fun moveDocument(id: Long, folderId: Long?) {
        documentDao.moveToFolder(id, folderId)
    }

    suspend fun duplicateDocument(id: Long): Long? {
        val doc = documentDao.getDocumentById(id) ?: return null
        val sourceFile = File(doc.filePath)
        if (!sourceFile.exists()) return null
        val base = doc.name.substringBeforeLast('.') + " Copy"
        val copiedFile = storageManager.copyDocumentFile(sourceFile, base, doc.typeEnum.extension)
        return registerSavedFile(
            name = base,
            file = copiedFile,
            fileType = doc.typeEnum,
            pageCount = doc.pageCount,
            folderId = doc.folderId,
            ocrText = doc.ocrText,
            ocrLanguage = doc.ocrLanguage,
            isScanned = doc.isScanned,
            tags = doc.tagList
        )
    }

    suspend fun updateOcrText(
        id: Long,
        ocrText: String,
        language: String,
        engineName: String? = null,
        pageCountProcessed: Int? = null,
        recordHistory: Boolean = true
    ) {
        val doc = documentDao.getDocumentById(id)
        documentDao.updateOcrText(id, ocrText, language)
        if (recordHistory && ocrText.isNotBlank()) {
            ocrHistoryDao?.insertHistory(
                OcrHistoryEntity(
                    documentId = id,
                    extractedText = ocrText,
                    languageCode = language,
                    engineName = engineName ?: defaultEngineLabel(language),
                    pageCount = (pageCountProcessed ?: doc?.pageCount ?: 1).coerceAtLeast(1),
                    characterCount = ocrText.length
                )
            )
        }
    }

    suspend fun restoreOcrHistoryEntry(documentId: Long, historyId: Long): OcrHistoryEntity? {
        val entry = ocrHistoryDao?.getHistoryById(historyId) ?: return null
        if (entry.documentId != documentId) return null
        documentDao.updateOcrText(documentId, entry.extractedText, entry.languageCode)
        return entry
    }

    suspend fun deleteOcrHistoryEntry(historyId: Long) {
        ocrHistoryDao?.deleteHistoryEntry(historyId)
    }

    /**
     * Saves user-typed document edits.
     * - For TXT files inside M-Scan's app-private storage, writes directly to disk after path confinement check.
     * - For non-TXT documents, updates the searchable text/notes layer in Room and records a revision.
     */
    suspend fun updateDocumentTextContent(id: Long, newText: String): Boolean {
        val doc = documentDao.getDocumentById(id) ?: return false
        val targetFile = File(doc.filePath)
        val baseDir = storageManager.documentsDir.parentFile?.canonicalPath ?: return false
        val targetCanonical = targetFile.canonicalPath
        if (!targetCanonical.startsWith(baseDir + File.separator)) {
            throw SecurityException("Write permission denied outside app document directory.")
        }
        if (doc.typeEnum == DocumentFileType.TXT) {
            if (!targetFile.exists() || !targetFile.canWrite()) {
                throw SecurityException("File is read-only. Grant write permission via the system file picker.")
            }
            targetFile.writeText(newText, Charsets.UTF_8)
            documentDao.updateFileSizeAndOcrText(
                id = id,
                fileSizeBytes = targetFile.length(),
                ocrText = newText
            )
            return true
        } else {
            updateOcrText(
                id = id,
                ocrText = newText,
                language = doc.ocrLanguage,
                engineName = "Manual Edit",
                pageCountProcessed = doc.pageCount,
                recordHistory = true
            )
            return true
        }
    }

    suspend fun refreshImageDocumentAfterCrop(id: Long): Boolean {
        val doc = documentDao.getDocumentById(id) ?: return false
        val targetFile = File(doc.filePath)
        if (!targetFile.exists()) return false
        val newThumb = storageManager.generateThumbnail(targetFile, doc.typeEnum)
        documentDao.updateDocument(
            doc.copy(
                fileSizeBytes = targetFile.length(),
                thumbnailPath = newThumb?.absolutePath ?: doc.thumbnailPath,
                updatedAt = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun moveToTrash(id: Long) {
        documentDao.softDelete(id)
    }

    suspend fun restoreFromTrash(id: Long) {
        documentDao.restoreFromTrash(id)
    }

    suspend fun permanentlyDelete(id: Long) {
        val doc = documentDao.getDocumentById(id)
        if (doc != null) {
            storageManager.deleteFileQuietly(doc.filePath)
            storageManager.deleteFileQuietly(doc.thumbnailPath)
        }
        chatMessageDao?.deleteMessagesForFile("doc:$id")
        documentDao.permanentlyDelete(id)
    }

    fun observeChatMessages(fileId: String): Flow<List<ChatMessageEntity>> =
        chatMessageDao?.observeMessagesForFile(fileId) ?: flowOf(emptyList())

    fun observeChatSummaries(): Flow<List<com.example.core.database.ChatFileSummary>> =
        chatMessageDao?.observeChatSummaries() ?: flowOf(emptyList())

    suspend fun getChatMessages(fileId: String): List<ChatMessageEntity> =
        chatMessageDao?.getMessagesForFile(fileId).orEmpty()

    suspend fun insertChatMessage(message: ChatMessageEntity): Long =
        chatMessageDao?.insertMessage(message) ?: 0L

    suspend fun clearChatMessagesForFile(fileId: String) {
        chatMessageDao?.deleteMessagesForFile(fileId)
    }

    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            searchHistoryDao.upsertSearch(SearchHistoryEntity(query = trimmed))
        }
    }

    suspend fun removeSearchHistory(query: String) = searchHistoryDao.deleteSearch(query)

    suspend fun clearSearchHistory() = searchHistoryDao.clearAll()

    private fun defaultEngineLabel(languageCode: String): String =
        if (languageCode.equals("km", ignoreCase = true)) "Khmer AI Vision" else "ML Kit On-Device"
}
