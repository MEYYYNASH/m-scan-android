package com.example.ui.assistant

import com.example.core.ai.AiChatMessage
import com.example.core.ai.UploadedDocumentPayload
import com.example.core.database.ChatMessageEntity

/**
 * Stable per-file identifiers keyed by database ID or content URI — never by display name,
 * so two documents sharing the same filename still maintain completely separate chats.
 */
object ChatFileKey {
    private const val DOC_PREFIX = "doc:"
    private const val URI_PREFIX = "uri:"

    fun forDocument(docId: Long): String = "$DOC_PREFIX$docId"

    fun forUploadedUri(uriString: String): String = "$URI_PREFIX$uriString"

    fun parseDocumentId(fileId: String?): Long? {
        if (fileId == null || !fileId.startsWith(DOC_PREFIX)) return null
        return fileId.removePrefix(DOC_PREFIX).toLongOrNull()
    }

    fun isUploadedKey(fileId: String?): Boolean =
        fileId != null && fileId.startsWith(URI_PREFIX)
}

/**
 * Isolated per-file chat state in the AI Hub ViewModel:
 * - chatsByFile: Map<fileId, List<AiChatMessage>>
 * - draftsByFile: Map<fileId, String> unsent composer text preserved per file
 * - streamingByFile: Map<fileId, String> live streaming tokens isolated per file
 * - answeringFileIds: Set<fileId> files currently streaming in the background (pulsing chip dot)
 * - unreadFileIds: Set<fileId> files whose background reply completed while user viewed another file
 */
data class FileChatHubState(
    val selectedFileId: String? = null,
    val chatsByFile: Map<String, List<AiChatMessage>> = emptyMap(),
    val draftsByFile: Map<String, String> = emptyMap(),
    val streamingByFile: Map<String, String> = emptyMap(),
    val statusByFile: Map<String, String> = emptyMap(),
    val answeringFileIds: Set<String> = emptySet(),
    val unreadFileIds: Set<String> = emptySet(),
    val loadedFileIds: Set<String> = emptySet(),
    val uploadedPayloads: Map<String, UploadedDocumentPayload> = emptyMap(),
    val uploadedErrors: Map<String, String> = emptyMap(),
    val analyzingUploadedFileId: String? = null
) {
    fun messagesFor(fileId: String?): List<AiChatMessage> =
        if (fileId == null) emptyList() else chatsByFile[fileId].orEmpty()

    fun draftFor(fileId: String?): String =
        if (fileId == null) "" else draftsByFile[fileId].orEmpty()

    fun streamingFor(fileId: String?): String =
        if (fileId == null) "" else streamingByFile[fileId].orEmpty()

    fun statusFor(fileId: String?): String? =
        if (fileId == null) null else statusByFile[fileId]

    fun isAnswering(fileId: String?): Boolean =
        fileId != null && fileId in answeringFileIds

    fun hasUnread(fileId: String?): Boolean =
        fileId != null && fileId in unreadFileIds && fileId != selectedFileId
}

fun ChatMessageEntity.toAiChatMessage(fromHistory: Boolean = true): AiChatMessage =
    AiChatMessage(
        id = id,
        isUser = role.equals("user", ignoreCase = true),
        text = text,
        timestampMs = createdAt,
        isError = false,
        showSettingsAction = false,
        modelName = modelName,
        isFromHistory = fromHistory
    )

/**
 * Generates contextual suggestion chips scoped exclusively to the selected file.
 */
fun suggestionsForSelectedFile(fileName: String?): List<String> {
    if (fileName.isNullOrBlank()) {
        return DefaultAiSuggestionPrompts
    }
    val lower = fileName.lowercase()
    return when {
        "receipt" in lower || "invoice" in lower || "bill" in lower -> listOf(
            "What is the total amount due?",
            "List all items, quantities, and prices",
            "Extract dates, invoice number, and vendor"
        )
        "contract" in lower || "agreement" in lower || "policy" in lower -> listOf(
            "Summarize the key clauses",
            "Highlight deadlines and renewal dates",
            "List obligations and potential risks"
        )
        "resume" in lower || "cv" in lower -> listOf(
            "Summarize experience and skills",
            "List key achievements",
            "Extract education and contact info"
        )
        else -> listOf(
            "Summarize key points",
            "Extract all dates and numbers",
            "List action items"
        )
    }
}

/**
 * Generates rotating composer placeholder hints referencing the currently focused file.
 */
fun placeholdersForSelectedFile(fileName: String?): List<String> {
    if (fileName.isNullOrBlank()) {
        return listOf(
            "Ask anything about this document…",
            "What are the key takeaways?",
            "Extract important dates and numbers",
            "Summarize this in three bullets"
        )
    }
    val shortName = if (fileName.length > 26) fileName.take(23) + "…" else fileName
    val lower = fileName.lowercase()
    return if ("receipt" in lower || "invoice" in lower || "bill" in lower) {
        listOf(
            "Ask about $shortName…",
            "What is the total amount due?",
            "Who issued this document?",
            "Summarize items in three bullets"
        )
    } else {
        listOf(
            "Ask anything about $shortName…",
            "Summarize $shortName in 3 bullets",
            "Extract dates and key figures",
            "What action items are mentioned?"
        )
    }
}
