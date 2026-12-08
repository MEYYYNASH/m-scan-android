package com.example.core.storage

import android.net.Uri
import com.example.core.database.DocumentDao
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.FolderDao
import com.example.core.database.FolderEntity
import com.example.core.database.FolderWithStats
import com.example.core.database.SearchHistoryDao
import com.example.core.database.SearchHistoryEntity
import kotlinx.coroutines.flow.Flow
import java.io.File

class DocumentRepository(
    private val documentDao: DocumentDao,
    private val folderDao: FolderDao,
    private val searchHistoryDao: SearchHistoryDao,
    val storageManager: DocumentStorageManager
) {
    val activeDocuments: Flow<List<DocumentEntity>> = documentDao.observeActiveDocuments()
    val favoriteDocuments: Flow<List<DocumentEntity>> = documentDao.observeFavoriteDocuments()
    val deletedDocuments: Flow<List<DocumentEntity>> = documentDao.observeDeletedDocuments()
    val foldersWithStats: Flow<List<FolderWithStats>> = folderDao.observeFoldersWithStats()
    val allFolders: Flow<List<FolderEntity>> = folderDao.observeAllFolders()
    val totalStorageBytes: Flow<Long> = documentDao.observeTotalActiveStorageBytes()
    val totalPages: Flow<Int> = documentDao.observeTotalPages()
    val totalDocumentCount: Flow<Int> = documentDao.observeTotalDocumentCount()
    val recentSearches: Flow<List<SearchHistoryEntity>> = searchHistoryDao.observeRecentSearches()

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
        isScanned: Boolean = false
    ): Long {
        val thumb = storageManager.generateThumbnail(file, fileType)
        val displayName = if (name.endsWith(".${fileType.extension}", ignoreCase = true)) {
            name
        } else {
            "$name.${fileType.extension}"
        }
        val entity = DocumentEntity(
            name = displayName,
            filePath = file.absolutePath,
            thumbnailPath = thumb?.absolutePath,
            fileType = fileType.name,
            mimeType = fileType.mimeType,
            fileSizeBytes = file.length(),
            pageCount = pageCount.coerceAtLeast(1),
            folderId = folderId,
            ocrText = ocrText,
            ocrLanguage = ocrLanguage,
            isScanned = isScanned
        )
        return documentDao.insertDocument(entity)
    }

    suspend fun importDocument(uri: Uri, folderId: Long? = null): DocumentEntity {
        val imported = storageManager.importUri(uri)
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
                isScanned = false
            )
        )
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
            isScanned = doc.isScanned
        )
    }

    suspend fun updateOcrText(id: Long, ocrText: String, language: String) {
        documentDao.updateOcrText(id, ocrText, language)
    }

    /**
     * Saves user-typed document edits.
     * - For TXT files inside M-Scan's app-private storage, writes directly to disk after path confinement check.
     * - For non-TXT documents, updates the searchable text/notes layer in Room.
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
            documentDao.updateOcrText(id, newText, doc.ocrLanguage)
            return true
        }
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
        documentDao.permanentlyDelete(id)
    }

    suspend fun recordSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            searchHistoryDao.upsertSearch(SearchHistoryEntity(query = trimmed))
        }
    }

    suspend fun removeSearchHistory(query: String) = searchHistoryDao.deleteSearch(query)

    suspend fun clearSearchHistory() = searchHistoryDao.clearAll()
}
