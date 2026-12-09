package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FolderEntity::class,
        DocumentEntity::class,
        DocumentTagEntity::class,
        OcrHistoryEntity::class,
        SearchHistoryEntity::class,
        ChatMessageEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MScanDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun documentTagDao(): DocumentTagDao
    abstract fun ocrHistoryDao(): OcrHistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun chatMessageDao(): ChatMessageDao

    companion object {
        @Volatile
        private var INSTANCE: MScanDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_documents_isScanned` ON `documents` (`isScanned`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ocr_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `documentId` INTEGER NOT NULL,
                        `extractedText` TEXT NOT NULL,
                        `languageCode` TEXT NOT NULL,
                        `engineName` TEXT NOT NULL,
                        `pageCount` INTEGER NOT NULL,
                        `characterCount` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ocr_history_documentId_createdAt` ON `ocr_history` (`documentId`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_ocr_history_createdAt` ON `ocr_history` (`createdAt`)")
                db.execSQL(
                    """
                    INSERT INTO `ocr_history` (`documentId`, `extractedText`, `languageCode`, `engineName`, `pageCount`, `characterCount`, `createdAt`)
                    SELECT `id`, `ocrText`, `ocrLanguage`,
                           CASE WHEN `ocrLanguage` = 'km' THEN 'Khmer AI Vision' ELSE 'ML Kit On-Device' END,
                           `pageCount`, LENGTH(`ocrText`), `updatedAt`
                    FROM `documents`
                    WHERE LENGTH(TRIM(`ocrText`)) > 0
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `documents` ADD COLUMN `tags` TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `document_tags` (
                        `documentId` INTEGER NOT NULL,
                        `normalizedTag` TEXT NOT NULL,
                        `displayTag` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`documentId`, `normalizedTag`),
                        FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_tags_normalizedTag` ON `document_tags` (`normalizedTag`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_document_tags_documentId` ON `document_tags` (`documentId`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_messages` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fileId` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `modelName` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chat_messages_fileId_createdAt` ON `chat_messages` (`fileId`, `createdAt`)")
            }
        }

        fun getInstance(context: Context): MScanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MScanDatabase::class.java,
                    "mscan_library.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
