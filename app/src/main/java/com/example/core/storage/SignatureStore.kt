package com.example.core.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.FileOutputStream

data class SavedSignatureItem(
    val file: File,
    val label: String,
    val createdAt: Long
)

/**
 * Local app-private store for reusable transparent PNG digital signatures.
 */
class SignatureStore(context: Context) {
    private val dir: File = File(context.filesDir, "signatures").apply { mkdirs() }

    fun listSavedSignatures(): List<SavedSignatureItem> {
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
            ?: return emptyList()
        return files
            .sortedByDescending { it.lastModified() }
            .map { file ->
                SavedSignatureItem(
                    file = file,
                    label = file.nameWithoutExtension.replace('_', ' '),
                    createdAt = file.lastModified()
                )
            }
    }

    fun saveSignature(bitmap: Bitmap, label: String = "Signature"): SavedSignatureItem {
        val safeBase = label.trim()
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .take(24)
            .ifBlank { "Signature" }
        val file = File(dir, "${safeBase}_${System.currentTimeMillis() % 100000}.png")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return SavedSignatureItem(file = file, label = label.ifBlank { "Signature" }, createdAt = file.lastModified())
    }

    fun loadBitmap(file: File): Bitmap? = runCatching {
        if (!file.exists()) return null
        BitmapFactory.decodeFile(file.absolutePath)
    }.getOrNull()

    fun deleteSignature(file: File): Boolean = runCatching {
        if (file.exists()) file.delete() else false
    }.getOrDefault(false)
}
