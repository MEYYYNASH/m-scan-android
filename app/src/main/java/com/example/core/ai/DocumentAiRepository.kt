package com.example.core.ai

import com.example.core.security.SecureApiKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class DocumentAiSummary(
    val documentType: String,
    val clientOrParty: String,
    val keywords: List<String>,
    val mainObjective: String,
    val importantDates: List<String>,
    val namesAndOrganizations: List<String>,
    val notes: String,
    val summaryParagraph: String,
    val isPlaceholderMode: Boolean = true
)

data class AiChatMessage(
    val id: Long = System.nanoTime(),
    val isUser: Boolean,
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Modular AI Document Assistant contract.
 */
interface DocumentAiRepository {
    val isLiveAiEnabled: Boolean
    suspend fun analyzeDocument(documentName: String, extractedText: String): DocumentAiSummary
    suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String
}

/**
 * Live Gemini REST client powered by the user's own API key token stored encrypted in Settings.
 * Falls back cleanly to local document heuristics for summary cards when no API key is configured.
 * Sends the API key strictly in the `x-goog-api-key` HTTPS header (never in URLs or logs).
 */
class GeminiUserKeyAiRepository(
    private val keyStore: SecureApiKeyStore,
    private val fallbackLocal: LocalPlaceholderAiRepository = LocalPlaceholderAiRepository()
) : DocumentAiRepository {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    override val isLiveAiEnabled: Boolean
        get() = keyStore.hasApiKey()

    override suspend fun analyzeDocument(
        documentName: String,
        extractedText: String
    ): DocumentAiSummary {
        val apiKey = keyStore.getApiKey()
        val cleanText = extractedText.trim()
        if (apiKey.isNullOrBlank() || cleanText.isEmpty()) {
            return fallbackLocal.analyzeDocument(documentName, extractedText)
        }

        val prompt = buildString {
            appendLine("You are M-Scan's document analyst. Analyze this document and reply with STRICT JSON only (no markdown fences).")
            appendLine("Required JSON keys:")
            appendLine("- documentType (short string, sentence case)")
            appendLine("- clientOrParty (string or 'Not specified')")
            appendLine("- keywords (array of 3 to 5 concise words)")
            appendLine("- notes (1-2 concise sentences)")
            appendLine("- summaryParagraph (2-3 clear sentences)")
            appendLine("- importantDates (array of date strings if any)")
            appendLine()
            appendLine("Document name: $documentName")
            appendLine("Extracted text:")
            appendLine(cleanText.take(12_000))
        }

        return runCatching {
            val raw = callGemini(apiKey, prompt)
            parseSummaryJson(raw, documentName, cleanText)
        }.getOrElse {
            fallbackLocal.analyzeDocument(documentName, extractedText)
        }
    }

    override suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String {
        val apiKey = keyStore.getApiKey()
            ?: throw IllegalStateException("Add your Gemini API key token in Settings to enable Ask AI.")

        val contextBlock = buildString {
            appendLine("You are M-Scan's helpful document assistant. Answer concisely in clear plain text (no emojis).")
            appendLine("Document name: $documentName")
            if (extractedText.isBlank()) {
                appendLine("Document text: [No OCR text extracted yet. Mention running OCR if specific text is needed.]")
            } else {
                appendLine("Document text:")
                appendLine(extractedText.take(14_000))
            }
            val recentTurns = history.takeLast(6)
            if (recentTurns.isNotEmpty()) {
                appendLine()
                appendLine("Recent conversation:")
                recentTurns.forEach { msg ->
                    val role = if (msg.isUser) "User" else "Assistant"
                    appendLine("$role: ${msg.text}")
                }
            }
            appendLine()
            appendLine("User question: $question")
        }

        return callGemini(apiKey, contextBlock)
    }

    private suspend fun callGemini(apiKey: String, promptText: String): String =
        withContext(Dispatchers.IO) {
            val payload = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().apply {
                            put(
                                "parts",
                                JSONArray().put(JSONObject().put("text", promptText))
                            )
                        }
                    )
                )
            }

            val request = Request.Builder()
                .url(GEMINI_ENDPOINT)
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    }.getOrNull()
                    val friendly = when (response.code) {
                        400, 401, 403 -> "Invalid or unauthorized API key token. Check your key in Settings."
                        429 -> "API quota or rate limit reached. Wait a moment and try again."
                        else -> serverMsg?.takeIf { it.isNotBlank() }
                            ?: "AI service returned HTTP ${response.code}."
                    }
                    throw IOException(friendly)
                }

                val root = JSONObject(body)
                val candidates = root.optJSONArray("candidates")
                val first = candidates?.optJSONObject(0)
                val parts = first?.optJSONObject("content")?.optJSONArray("parts")
                val text = buildString {
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            append(parts.optJSONObject(i)?.optString("text").orEmpty())
                        }
                    }
                }.trim()

                if (text.isEmpty()) {
                    throw IOException("AI returned an empty response. Try rephrasing your question.")
                }
                text
            }
        }

    private fun parseSummaryJson(raw: String, documentName: String, cleanText: String): DocumentAiSummary {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonStart = trimmed.indexOf('{')
        val jsonEnd = trimmed.lastIndexOf('}')
        val jsonBody = if (jsonStart >= 0 && jsonEnd > jsonStart) {
            trimmed.substring(jsonStart, jsonEnd + 1)
        } else {
            trimmed
        }
        val obj = JSONObject(jsonBody)
        val keywordsArr = obj.optJSONArray("keywords")
        val keywords = buildList {
            if (keywordsArr != null) {
                for (i in 0 until keywordsArr.length()) {
                    val v = keywordsArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
        val datesArr = obj.optJSONArray("importantDates")
        val dates = buildList {
            if (datesArr != null) {
                for (i in 0 until datesArr.length()) {
                    val v = datesArr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }
        return DocumentAiSummary(
            documentType = obj.optString("documentType").ifBlank { "Document" },
            clientOrParty = obj.optString("clientOrParty").ifBlank { "Not specified" },
            keywords = keywords.ifEmpty { listOf("Document", "Summary") },
            mainObjective = obj.optString("summaryParagraph").ifBlank { cleanText.take(160) },
            importantDates = dates,
            namesAndOrganizations = emptyList(),
            notes = obj.optString("notes").ifBlank { "Analyzed with live Gemini AI." },
            summaryParagraph = obj.optString("summaryParagraph").ifBlank { raw.take(360) },
            isPlaceholderMode = false
        )
    }

    companion object {
        private const val GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * Honest on-device preview implementation used when no live API key is configured or device is offline.
 */
class LocalPlaceholderAiRepository : DocumentAiRepository {
    override val isLiveAiEnabled: Boolean = false

    private val dateRegex = Regex(
        """\b(?:\d{4}-\d{2}-\d{2}|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val orgRegex = Regex("""\b[A-Z][a-zA-Z]+(?:\s+[A-Z][a-zA-Z]+){0,2}\s+(?:Inc\.|LLC|Ltd\.|Corp\.|Co\.|Studio|Group|Bank)(?!\w)""")

    override suspend fun analyzeDocument(
        documentName: String,
        extractedText: String
    ): DocumentAiSummary {
        delay(160)
        val cleanText = extractedText.trim()
        if (cleanText.isEmpty()) {
            return DocumentAiSummary(
                documentType = inferTypeFromName(documentName),
                clientOrParty = "Run OCR first",
                keywords = listOf("OCR needed", "Offline preview"),
                mainObjective = "No extracted text found yet for $documentName. Run OCR to inspect text locally.",
                importantDates = emptyList(),
                namesAndOrganizations = emptyList(),
                notes = "Add your API key token in Settings to unlock live Ask AI.",
                summaryParagraph = "No text has been extracted from \"$documentName\" yet. Run OCR first, then add an API key token in Settings for live Gemini summaries and Q&A.",
                isPlaceholderMode = true
            )
        }

        val dates = dateRegex.findAll(cleanText).map { it.value }.distinct().take(6).toList()
        val orgs = orgRegex.findAll(cleanText).map { it.value }.distinct().take(6).toList()
        val words = cleanText
            .replace(Regex("[^a-zA-Z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 5 && it.lowercase() !in STOP_WORDS }
        val topKeywords = words
            .groupingBy { it.lowercase() }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)
            .map { it.key.replaceFirstChar(Char::titlecase) }

        val firstSentence = cleanText.split(Regex("(?<=[.!?])\\s+|\n")).firstOrNull { it.length > 15 }
            ?.take(180) ?: cleanText.take(180)

        return DocumentAiSummary(
            documentType = inferTypeFromContent(documentName, cleanText),
            clientOrParty = orgs.firstOrNull() ?: "Not detected",
            keywords = topKeywords.ifEmpty { listOf("Document", "Text") },
            mainObjective = firstSentence,
            importantDates = dates,
            namesAndOrganizations = orgs,
            notes = "Local text scan found ${cleanText.split(Regex("\\s+")).size} words, ${dates.size} date match(es), and ${orgs.size} organization match(es).",
            summaryParagraph = firstSentence,
            isPlaceholderMode = true
        )
    }

    override suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String {
        delay(140)
        val cleanText = extractedText.trim()
        if (cleanText.isEmpty()) {
            return "No extracted OCR text yet for \"$documentName\". Run OCR first or add your API key token in Settings."
        }
        val lowerQ = question.lowercase()
        return when {
            "date" in lowerQ || "deadline" in lowerQ || "when" in lowerQ -> {
                val dates = dateRegex.findAll(cleanText).map { it.value }.distinct().toList()
                if (dates.isNotEmpty()) {
                    "Dates found in extracted text: " + dates.joinToString(", ")
                } else {
                    "No explicit dates matched in \"$documentName\"."
                }
            }
            "summary" in lowerQ || "about" in lowerQ || "requirement" in lowerQ -> {
                val lines = cleanText.lines().filter { it.isNotBlank() }.take(4).joinToString("\n")
                "Opening excerpt from \"$documentName\":\n\n$lines"
            }
            else -> {
                val terms = lowerQ.split(Regex("\\W+")).filter { it.length > 3 && it !in STOP_WORDS }
                val matchedLines = cleanText.lines().filter { line ->
                    terms.any { t -> line.contains(t, ignoreCase = true) }
                }.take(3)
                if (matchedLines.isNotEmpty()) {
                    "Relevant passages in \"$documentName\":\n" + matchedLines.joinToString("\n")
                } else {
                    "No direct keyword match found for \"$question\"."
                }
            }
        }
    }

    private fun inferTypeFromName(name: String): String {
        val n = name.lowercase()
        return when {
            "invoice" in n || "receipt" in n -> "Invoice or receipt"
            "contract" in n || "agreement" in n -> "Contract"
            "proposal" in n -> "Project proposal"
            "resume" in n || "cv" in n -> "Resume"
            "id" in n || "passport" in n -> "Identity document"
            else -> "Scanned document"
        }
    }

    private fun inferTypeFromContent(name: String, text: String): String {
        val t = text.lowercase()
        return when {
            "invoice" in t || "subtotal" in t || "total due" in t -> "Invoice"
            "proposal" in t || "deliverables" in t || "scope" in t -> "Project proposal"
            "agreement" in t || "whereas" in t || "signature" in t -> "Legal agreement"
            "receipt" in t || "paid" in t -> "Payment receipt"
            else -> inferTypeFromName(name)
        }
    }

    companion object {
        private val STOP_WORDS = setOf(
            "about", "after", "again", "against", "because", "before", "being", "between",
            "could", "document", "every", "first", "found", "great", "might", "other",
            "should", "since", "still", "their", "there", "these", "thing", "think",
            "those", "through", "under", "using", "where", "which", "while", "would"
        )
    }
}
