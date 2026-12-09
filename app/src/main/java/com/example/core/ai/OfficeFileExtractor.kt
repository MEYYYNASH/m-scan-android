package com.example.core.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.util.zip.ZipInputStream

/**
 * Validated user-selected document ready for Firebase AI Logic analysis.
 * Keeps PDFs and images as native inlineData payloads and extracts clean text/tables
 * from Office OpenXML archives (.docx, .xlsx, .pptx) so Gemini analyzes them reliably.
 */
data class UploadedDocumentPayload(
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val nativeInlineBytes: ByteArray? = null,
    val extractedOfficeText: String? = null,
    val sourceUri: String = ""
) {
    val fileExtension: String
        get() = fileName.substringAfterLast('.', "").lowercase()
}

object OfficeFileExtractor {
    const val MAX_FILE_BYTES: Long = 20L * 1024L * 1024L // 20 MB Firebase AI Logic limit
    private const val MAX_EXTRACTED_CHARS = 48_000

    suspend fun loadFromUri(
        context: Context,
        uri: Uri,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): UploadedDocumentPayload =
        withContext(Dispatchers.IO) {
            onProgress(0.08f, "Inspecting selected file...")
            var displayName = "Document"
            var reportedSize = -1L
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        reportedSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            if (reportedSize > MAX_FILE_BYTES) {
                throw IllegalArgumentException("File exceeds the 20 MB limit. Choose a smaller file.")
            }

            onProgress(0.18f, "Reading $displayName...")
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalArgumentException("Could not read the selected file.")

            if (bytes.isEmpty()) {
                throw IllegalArgumentException("The selected file is empty.")
            }
            if (bytes.size.toLong() > MAX_FILE_BYTES) {
                throw IllegalArgumentException("File exceeds the 20 MB limit (${bytes.size / (1024 * 1024)} MB).")
            }

            val resolvedMime = (context.contentResolver.getType(uri) ?: inferMimeFromName(displayName)).lowercase()
            val ext = displayName.substringAfterLast('.', "").lowercase()

            when {
                ext == "pdf" || resolvedMime == "application/pdf" -> {
                    onProgress(0.32f, "Preparing PDF document...")
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = "application/pdf",
                        sizeBytes = bytes.size.toLong(),
                        nativeInlineBytes = bytes,
                        sourceUri = uri.toString()
                    )
                }
                resolvedMime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp") -> {
                    onProgress(0.32f, "Preparing image for Gemini Vision...")
                    val safeMime = when (ext) {
                        "png" -> "image/png"
                        "webp" -> "image/webp"
                        else -> if (resolvedMime.startsWith("image/")) resolvedMime else "image/jpeg"
                    }
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = safeMime,
                        sizeBytes = bytes.size.toLong(),
                        nativeInlineBytes = bytes,
                        sourceUri = uri.toString()
                    )
                }
                ext == "docx" || resolvedMime.contains("wordprocessingml") -> {
                    onProgress(0.26f, "Extracting Word document text...")
                    val text = extractDocxText(bytes)
                    if (text.isBlank()) {
                        throw IllegalArgumentException("No readable text was found inside $displayName.")
                    }
                    onProgress(0.36f, "Word text extracted")
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = resolvedMime,
                        sizeBytes = bytes.size.toLong(),
                        extractedOfficeText = text.take(MAX_EXTRACTED_CHARS),
                        sourceUri = uri.toString()
                    )
                }
                ext == "xlsx" || resolvedMime.contains("spreadsheetml") -> {
                    onProgress(0.26f, "Extracting Excel workbook cells...")
                    val text = extractXlsxText(bytes)
                    if (text.isBlank()) {
                        throw IllegalArgumentException("No readable spreadsheet cells were found inside $displayName.")
                    }
                    onProgress(0.36f, "Spreadsheet extracted")
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = resolvedMime,
                        sizeBytes = bytes.size.toLong(),
                        extractedOfficeText = text.take(MAX_EXTRACTED_CHARS),
                        sourceUri = uri.toString()
                    )
                }
                ext == "pptx" || resolvedMime.contains("presentationml") -> {
                    onProgress(0.26f, "Extracting PowerPoint slides...")
                    val text = extractPptxText(bytes)
                    if (text.isBlank()) {
                        throw IllegalArgumentException("No readable slide text was found inside $displayName.")
                    }
                    onProgress(0.36f, "Slides extracted")
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = resolvedMime,
                        sizeBytes = bytes.size.toLong(),
                        extractedOfficeText = text.take(MAX_EXTRACTED_CHARS),
                        sourceUri = uri.toString()
                    )
                }
                ext in setOf("txt", "md", "csv", "json", "xml") || resolvedMime.startsWith("text/") -> {
                    onProgress(0.30f, "Reading text content...")
                    val text = bytes.toString(Charsets.UTF_8).trim()
                    if (text.isBlank()) {
                        throw IllegalArgumentException("The text file $displayName is empty.")
                    }
                    UploadedDocumentPayload(
                        fileName = displayName,
                        mimeType = resolvedMime.ifBlank { "text/plain" },
                        sizeBytes = bytes.size.toLong(),
                        extractedOfficeText = text.take(MAX_EXTRACTED_CHARS),
                        sourceUri = uri.toString()
                    )
                }
                else -> {
                    throw IllegalArgumentException(
                        "Unsupported file format \"$displayName\". Supported formats: PDF, DOCX, XLSX, PPTX, TXT, CSV, and images."
                    )
                }
            }
        }

    fun inferMimeFromName(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "txt" -> "text/plain"
        "csv" -> "text/csv"
        "md" -> "text/markdown"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "application/octet-stream"
    }

    internal fun extractDocxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) { name ->
            name == "word/document.xml" ||
                name.startsWith("word/header") ||
                name.startsWith("word/footer")
        }
        val sb = StringBuilder()
        val ordered = entries.entries.sortedBy { if (it.key == "word/document.xml") 0 else 1 }
        for ((_, xml) in ordered) {
            parseXmlText(xml, textTags = setOf("t"), lineBreakTags = setOf("p", "tr", "br"), out = sb)
        }
        return sb.toString().trim()
    }

    internal fun extractPptxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) { name ->
            name.startsWith("ppt/slides/slide") && name.endsWith(".xml")
        }
        val slideNumberRegex = Regex("""slide(\d+)\.xml$""")
        val ordered = entries.entries.sortedBy {
            slideNumberRegex.find(it.key)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE
        }
        val sb = StringBuilder()
        ordered.forEachIndexed { idx, (_, xml) ->
            sb.appendLine("--- Slide ${idx + 1} ---")
            parseXmlText(xml, textTags = setOf("t"), lineBreakTags = setOf("p", "br"), out = sb)
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    internal fun extractXlsxText(bytes: ByteArray): String {
        val entries = readZipEntries(bytes) { name ->
            name == "xl/sharedStrings.xml" ||
                (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
        }
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetRegex = Regex("""sheet(\d+)\.xml$""")
        val sheets = entries.entries
            .filter { it.key.startsWith("xl/worksheets/sheet") }
            .sortedBy { sheetRegex.find(it.key)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE }

        val sb = StringBuilder()
        sheets.forEachIndexed { idx, (_, xml) ->
            sb.appendLine("--- Sheet ${idx + 1} ---")
            parseWorksheetXml(xml, sharedStrings, sb)
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    private fun readZipEntries(bytes: ByteArray, filter: (String) -> Boolean): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && filter(entry.name)) {
                    result[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return result
    }

    private fun parseSharedStrings(xml: String): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        var inSi = false
        var current = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (tag == "si") {
                        inSi = true
                        current = StringBuilder()
                    } else if (inSi && tag == "t") {
                        current.append(parser.nextText())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "si") {
                        list += current.toString()
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetXml(xml: String, sharedStrings: List<String>, out: StringBuilder) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        var currentCellType: String? = null
        val rowValues = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (tag) {
                        "row" -> rowValues.clear()
                        "c" -> currentCellType = parser.getAttributeValue(null, "t")
                        "v" -> {
                            val raw = parser.nextText().trim()
                            val value = if (currentCellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else {
                                raw
                            }
                            if (value.isNotEmpty()) rowValues += value
                        }
                        "t" -> {
                            val inlineText = parser.nextText().trim()
                            if (inlineText.isNotEmpty()) rowValues += inlineText
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag == "row" && rowValues.isNotEmpty()) {
                        out.appendLine(rowValues.joinToString(" | "))
                    }
                }
            }
            event = parser.next()
        }
    }

    private fun parseXmlText(
        xml: String,
        textTags: Set<String>,
        lineBreakTags: Set<String>,
        out: StringBuilder
    ) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(xml))
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (tag in textTags) {
                        out.append(parser.nextText())
                    } else if (tag == "tab") {
                        out.append('\t')
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (tag in lineBreakTags && out.isNotEmpty() && !out.endsWith("\n")) {
                        out.append('\n')
                    }
                }
            }
            event = parser.next()
        }
    }
}
