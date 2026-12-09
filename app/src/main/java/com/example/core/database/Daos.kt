package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FolderDao {
    @Query(
        """
        SELECT f.id, f.name, f.colorHex, f.createdAt, f.updatedAt,
               COUNT(CASE WHEN d.isDeleted = 0 THEN d.id END) AS documentCount,
               COALESCE(SUM(CASE WHEN d.isDeleted = 0 THEN d.fileSizeBytes ELSE 0 END), 0) AS totalSizeBytes
        FROM folders f
        LEFT JOIN documents d ON d.folderId = f.id
        GROUP BY f.id
        ORDER BY f.updatedAt DESC
        """
    )
    fun observeFoldersWithStats(): Flow<List<FolderWithStats>>

    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun observeAllFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders WHERE id = :id LIMIT 1")
    suspend fun getFolderById(id: Long): FolderEntity?

    @Query("SELECT COUNT(*) FROM folders")
    suspend fun countFolders(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: FolderEntity): Long

    @Update
    suspend fun updateFolder(folder: FolderEntity)

    @Query("UPDATE folders SET name = :newName, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameFolder(id: Long, newName: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM folders WHERE id = :id")
    suspend fun deleteFolder(id: Long)
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeActiveDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 0 AND isScanned = 1 ORDER BY updatedAt DESC")
    fun observeScannedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 0 AND LENGTH(TRIM(ocrText)) > 0 ORDER BY updatedAt DESC")
    fun observeDocumentsWithOcr(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 0 AND isFavorite = 1 ORDER BY updatedAt DESC")
    fun observeFavoriteDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 1 ORDER BY deletedAt DESC")
    fun observeDeletedDocuments(): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE isDeleted = 0 AND folderId = :folderId ORDER BY updatedAt DESC")
    fun observeDocumentsInFolder(folderId: Long): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    fun observeDocumentById(id: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :id LIMIT 1")
    suspend fun getDocumentById(id: Long): DocumentEntity?

    @Query(
        """
        SELECT DISTINCT d.* FROM documents d
        LEFT JOIN folders f ON d.folderId = f.id
        LEFT JOIN document_tags t ON t.documentId = d.id
        WHERE d.isDeleted = 0
          AND (
            d.name LIKE '%' || :query || '%'
            OR d.ocrText LIKE '%' || :query || '%'
            OR d.tags LIKE '%' || :query || '%'
            OR COALESCE(t.displayTag, '') LIKE '%' || :query || '%'
            OR COALESCE(f.name, '') LIKE '%' || :query || '%'
          )
        ORDER BY d.updatedAt DESC
        """
    )
    fun searchDocuments(query: String): Flow<List<DocumentEntity>>

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM documents WHERE isDeleted = 0")
    fun observeTotalActiveStorageBytes(): Flow<Long>

    @Query("SELECT COALESCE(SUM(pageCount), 0) FROM documents WHERE isDeleted = 0")
    fun observeTotalPages(): Flow<Int>

    @Query("SELECT COUNT(*) FROM documents WHERE isDeleted = 0")
    fun observeTotalDocumentCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDocument(document: DocumentEntity): Long

    @Update
    suspend fun updateDocument(document: DocumentEntity)

    @Query("UPDATE documents SET name = :newName, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameDocument(id: Long, newName: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isFavorite = :favorite, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET folderId = :folderId, updatedAt = :updatedAt WHERE id = :id")
    suspend fun moveToFolder(id: Long, folderId: Long?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET ocrText = :ocrText, ocrLanguage = :language, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateOcrText(
        id: Long,
        ocrText: String,
        language: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE documents SET fileSizeBytes = :fileSizeBytes, ocrText = :ocrText, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateFileSizeAndOcrText(
        id: Long,
        fileSizeBytes: Long,
        ocrText: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE documents SET tags = :tagsCsv, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateTags(id: Long, tagsCsv: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isDeleted = 1, deletedAt = :deletedAt WHERE id = :id")
    suspend fun softDelete(id: Long, deletedAt: Long = System.currentTimeMillis())

    @Query("UPDATE documents SET isDeleted = 0, deletedAt = NULL, updatedAt = :updatedAt WHERE id = :id")
    suspend fun restoreFromTrash(id: Long, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM documents WHERE id = :id")
    suspend fun permanentlyDelete(id: Long)
}

@Dao
interface DocumentTagDao {
    @Query(
        """
        SELECT DISTINCT dt.displayTag
        FROM document_tags dt
        INNER JOIN documents d ON d.id = dt.documentId
        WHERE d.isDeleted = 0
        ORDER BY dt.displayTag COLLATE NOCASE ASC
        """
    )
    fun observeActiveDistinctTags(): Flow<List<String>>

    @Query("SELECT * FROM document_tags WHERE documentId = :documentId ORDER BY createdAt ASC")
    suspend fun getTagsForDocument(documentId: Long): List<DocumentTagEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<DocumentTagEntity>)

    @Query("DELETE FROM document_tags WHERE documentId = :documentId")
    suspend fun deleteTagsForDocument(documentId: Long)

    @Transaction
    suspend fun replaceTagsForDocument(documentId: Long, tags: List<DocumentTagEntity>) {
        deleteTagsForDocument(documentId)
        if (tags.isNotEmpty()) {
            insertTags(tags)
        }
    }
}

@Dao
interface OcrHistoryDao {
    @Query("SELECT * FROM ocr_history WHERE documentId = :documentId ORDER BY createdAt DESC")
    fun observeHistoryForDocument(documentId: Long): Flow<List<OcrHistoryEntity>>

    @Query(
        """
        SELECT h.id, h.documentId, h.extractedText, h.languageCode, h.engineName,
               h.pageCount, h.characterCount, h.createdAt,
               d.name AS documentName, d.filePath AS filePath, d.thumbnailPath AS thumbnailPath,
               d.fileType AS fileType, d.mimeType AS mimeType, d.isScanned AS isScanned,
               d.isDeleted AS isDeleted
        FROM ocr_history h
        INNER JOIN documents d ON d.id = h.documentId
        WHERE d.isDeleted = 0
        ORDER BY h.createdAt DESC
        LIMIT :limit
        """
    )
    fun observeRecentOcrHistory(limit: Int = 50): Flow<List<OcrHistoryWithDocument>>

    @Query("SELECT * FROM ocr_history WHERE id = :id LIMIT 1")
    suspend fun getHistoryById(id: Long): OcrHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: OcrHistoryEntity): Long

    @Query("DELETE FROM ocr_history WHERE id = :id")
    suspend fun deleteHistoryEntry(id: Long)

    @Query("DELETE FROM ocr_history WHERE documentId = :documentId")
    suspend fun clearHistoryForDocument(documentId: Long)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
    fun observeRecentSearches(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearch(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearch(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearAll()
}

data class ChatFileSummary(
    val fileId: String,
    val messageCount: Int,
    val lastMessageText: String,
    val lastMessageAt: Long
)

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE fileId = :fileId ORDER BY createdAt ASC, id ASC")
    fun observeMessagesForFile(fileId: String): Flow<List<ChatMessageEntity>>

    @Query(
        """
        SELECT m.fileId AS fileId,
               counts.cnt AS messageCount,
               m.text AS lastMessageText,
               m.createdAt AS lastMessageAt
        FROM chat_messages m
        INNER JOIN (
            SELECT fileId, COUNT(*) AS cnt, MAX(id) AS maxId
            FROM chat_messages
            GROUP BY fileId
        ) counts ON m.fileId = counts.fileId AND m.id = counts.maxId
        ORDER BY m.createdAt DESC
        """
    )
    fun observeChatSummaries(): Flow<List<ChatFileSummary>>

    @Query("SELECT * FROM chat_messages WHERE fileId = :fileId ORDER BY createdAt ASC, id ASC")
    suspend fun getMessagesForFile(fileId: String): List<ChatMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ChatMessageEntity): Long

    @Query("DELETE FROM chat_messages WHERE fileId = :fileId")
    suspend fun deleteMessagesForFile(fileId: String)

    @Query("DELETE FROM chat_messages WHERE fileId IN (:fileIds)")
    suspend fun deleteMessagesForFiles(fileIds: List<String>)
}
