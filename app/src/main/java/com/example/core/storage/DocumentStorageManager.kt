package com.example.core.storage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.example.core.database.DocumentFileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID

data class ImportedFileResult(
    val file: File,
    val displayName: String,
    val fileType: DocumentFileType,
    val sizeBytes: Long,
    val pageCount: Int,
    val thumbnailPath: String?
)

data class DeviceStorageOverview(
    val appUsedBytes: Long,
    val deviceAvailableBytes: Long,
    val deviceTotalBytes: Long
) {
    val deviceUsedPercent: Int
        get() = if (deviceTotalBytes <= 0L) 0 else {
            (((deviceTotalBytes - deviceAvailableBytes).toDouble() / deviceTotalBytes) * 100.0)
                .toInt()
                .coerceIn(0, 100)
        }
}

class DocumentStorageManager(private val context: Context) {

    val documentsDir: File
        get() = File(context.filesDir, "documents").apply { if (!exists()) mkdirs() }

    val scansDir: File
        get() = File(context.filesDir, "scans").apply { if (!exists()) mkdirs() }

    val thumbnailsDir: File
        get() = File(context.filesDir, "thumbnails").apply { if (!exists()) mkdirs() }

    val exportsDir: File
        get() = File(context.filesDir, "exports").apply { if (!exists()) mkdirs() }

    val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { if (!exists()) mkdirs() }

    fun createTargetFile(baseName: String, extension: String, directory: File = documentsDir): File {
        val cleanBase = sanitizeFileName(baseName)
        val ext = extension.lowercase(Locale.US).trimStart('.')
        val suffix = UUID.randomUUID().toString().take(6)
        return File(directory, "${cleanBase}_${suffix}.$ext")
    }

    fun sanitizeFileName(name: String): String {
        val stripped = name.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").trim()
        return stripped.ifBlank { "MScan_Doc" }.take(64)
    }

    suspend fun importUri(uri: Uri, fallbackPrefix: String = "Imported"): ImportedFileResult =
        withContext(Dispatchers.IO) {
            val rawName = resolveDisplayName(uri) ?: "${fallbackPrefix}_${System.currentTimeMillis()}"
            val mimeType = context.contentResolver.getType(uri).orEmpty()
            val extFromName = rawName.substringAfterLast('.', "")
            val resolvedType = when {
                extFromName.isNotBlank() && DocumentFileType.fromExtension(extFromName) != DocumentFileType.OTHER ->
                    DocumentFileType.fromExtension(extFromName)
                mimeType.contains("pdf", ignoreCase = true) -> DocumentFileType.PDF
                mimeType.contains("png", ignoreCase = true) -> DocumentFileType.PNG
                mimeType.contains("jpeg", ignoreCase = true) || mimeType.contains("jpg", ignoreCase = true) -> DocumentFileType.JPG
                mimeType.contains("text", ignoreCase = true) -> DocumentFileType.TXT
                else -> DocumentFileType.OTHER
            }
            val baseName = rawName.substringBeforeLast('.')
            val destFile = createTargetFile(baseName, resolvedType.extension)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Unable to read selected file.")

            val pageCount = if (resolvedType == DocumentFileType.PDF) {
                readPdfPageCount(destFile)
            } else {
                1
            }
            val thumb = generateThumbnail(destFile, resolvedType)
            val cleanDisplay = if (rawName.contains('.')) rawName else "$baseName.${resolvedType.extension}"
            ImportedFileResult(
                file = destFile,
                displayName = cleanDisplay,
                fileType = resolvedType,
                sizeBytes = destFile.length(),
                pageCount = pageCount,
                thumbnailPath = thumb?.absolutePath
            )
        }

    suspend fun exportFileToUri(sourceFile: File, targetUri: Uri) = withContext(Dispatchers.IO) {
        if (!sourceFile.exists()) throw IllegalStateException("Source document does not exist.")
        context.contentResolver.openOutputStream(targetUri)?.use { output ->
            sourceFile.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Unable to write to chosen export destination.")
    }

    suspend fun copyDocumentFile(sourceFile: File, newBaseName: String, extension: String): File =
        withContext(Dispatchers.IO) {
            val target = createTargetFile(newBaseName, extension)
            sourceFile.copyTo(target, overwrite = true)
            target
        }

    suspend fun writeTextFile(baseName: String, content: String): File = withContext(Dispatchers.IO) {
        val file = createTargetFile(baseName, "txt")
        file.writeText(content, Charsets.UTF_8)
        file
    }

    suspend fun generateThumbnail(file: File, fileType: DocumentFileType): File? = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap: Bitmap? = when (fileType) {
                DocumentFileType.PDF -> renderPdfFirstPageThumb(file)
                DocumentFileType.JPG, DocumentFileType.PNG -> decodeSampledBitmap(file, 360, 480)
                else -> null
            }
            if (bitmap != null) {
                val thumbFile = File(thumbnailsDir, "thumb_${file.nameWithoutExtension}_${System.currentTimeMillis()}.jpg")
                FileOutputStream(thumbFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
                }
                bitmap.recycle()
                thumbFile
            } else {
                null
            }
        }.getOrNull()
    }

    fun readPdfPageCount(pdfFile: File): Int {
        if (!pdfFile.exists() || pdfFile.length() == 0L) return 0
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(0)
    }

    private fun renderPdfFirstPageThumb(pdfFile: File): Bitmap? {
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                if (renderer.pageCount <= 0) return null
                renderer.openPage(0).use { page ->
                    val targetWidth = 360
                    val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                    val targetHeight = (targetWidth * ratio).toInt().coerceIn(240, 560)
                    val bmp = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    return bmp
                }
            }
        }
    }

    private fun decodeSampledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var inSampleSize = 1
        if (opts.outHeight > reqHeight || opts.outWidth > reqWidth) {
            val halfH = opts.outHeight / 2
            val halfW = opts.outWidth / 2
            while (halfH / inSampleSize >= reqHeight && halfW / inSampleSize >= reqWidth) {
                inSampleSize *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply { this.inSampleSize = inSampleSize }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    fun deleteFileQuietly(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching { File(path).delete() }
    }

    fun createShareIntent(file: File, mimeType: String, title: String = "Share via M-Scan"): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, title)
    }

    fun getDeviceStorageOverview(appUsedBytes: Long): DeviceStorageOverview {
        return runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            DeviceStorageOverview(
                appUsedBytes = appUsedBytes,
                deviceAvailableBytes = avail,
                deviceTotalBytes = total
            )
        }.getOrDefault(DeviceStorageOverview(appUsedBytes, 0L, 0L))
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes < 1024L) return "$bytes B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
            val gb = mb / 1024.0
            return String.format(Locale.US, "%.2f GB", gb)
        }
    }
}
