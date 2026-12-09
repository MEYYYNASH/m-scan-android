package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class DocumentFileType(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    JPG("jpg", "image/jpeg", "JPG"),
    PNG("png", "image/png", "PNG"),
    TXT("txt", "text/plain", "TXT"),
    OTHER("bin", "application/octet-stream", "FILE");

    companion object {
        fun fromExtension(ext: String): DocumentFileType = when (ext.lowercase().trimStart('.')) {
            "pdf" -> PDF
            "jpg", "jpeg" -> JPG
            "png" -> PNG
            "txt" -> TXT
            else -> OTHER
        }
    }
}

@Entity(tableName = "folders")
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String = "#FF821F",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "documents",
    foreignKeys = [
        ForeignKey(
            entity = FolderEntity::class,
            parentColumns = ["id"],
            childColumns = ["folderId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["folderId"]),
        Index(value = ["name"]),
        Index(value = ["fileType"]),
        Index(value = ["isDeleted"]),
        Index(value = ["isScanned"]),
        Index(value = ["updatedAt"])
    ]
)
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val filePath: String,
    val thumbnailPath: String? = null,
    val fileType: String = DocumentFileType.PDF.name,
    val mimeType: String = DocumentFileType.PDF.mimeType,
    val fileSizeBytes: Long = 0L,
    val pageCount: Int = 1,
    val folderId: Long? = null,
    val ocrText: String = "",
    val ocrLanguage: String = "en",
    val tags: String = "",
    val isFavorite: Boolean = false,
    val isScanned: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val typeEnum: DocumentFileType
        get() = runCatching { DocumentFileType.valueOf(fileType) }.getOrDefault(DocumentFileType.OTHER)

    val tagList: List<String>
        get() = TagMetadata.parseTags(tags)
}

@Entity(
    tableName = "document_tags",
    primaryKeys = ["documentId", "normalizedTag"],
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["normalizedTag"]),
        Index(value = ["documentId"])
    ]
)
data class DocumentTagEntity(
    val documentId: Long,
    val normalizedTag: String,
    val displayTag: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ocr_history",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["documentId", "createdAt"]),
        Index(value = ["createdAt"])
    ]
)
data class OcrHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val documentId: Long,
    val extractedText: String,
    val languageCode: String = "en",
    val engineName: String = "ML Kit On-Device",
    val pageCount: Int = 1,
    val characterCount: Int = extractedText.length,
    val createdAt: Long = System.currentTimeMillis()
)

data class OcrHistoryWithDocument(
    val id: Long,
    val documentId: Long,
    val extractedText: String,
    val languageCode: String,
    val engineName: String,
    val pageCount: Int,
    val characterCount: Int,
    val createdAt: Long,
    val documentName: String,
    val filePath: String,
    val thumbnailPath: String?,
    val fileType: String,
    val mimeType: String,
    val isScanned: Boolean,
    val isDeleted: Boolean
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)

data class FolderWithStats(
    val id: Long,
    val name: String,
    val colorHex: String,
    val createdAt: Long,
    val updatedAt: Long,
    val documentCount: Int,
    val totalSizeBytes: Long
)

@Entity(
    tableName = "chat_messages",
    indices = [
        Index(value = ["fileId", "createdAt"])
    ]
)
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileId: String,
    val role: String,
    val text: String,
    val createdAt: Long = System.currentTimeMillis(),
    val modelName: String = ""
)
