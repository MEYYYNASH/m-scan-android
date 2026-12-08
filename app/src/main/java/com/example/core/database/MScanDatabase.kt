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
        OcrHistoryEntity::class,
        SearchHistoryEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MScanDatabase : RoomDatabase() {
    abstract fun folderDao(): FolderDao
    abstract fun documentDao(): DocumentDao
    abstract fun ocrHistoryDao(): OcrHistoryDao
    abstract fun searchHistoryDao(): SearchHistoryDao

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

        fun getInstance(context: Context): MScanDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MScanDatabase::class.java,
                    "mscan_library.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
