package com.example.core.ai

import android.util.Base64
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
    suspend fun extractTextFromImage(
        jpegBytes: ByteArray,
        languageHint: String = "Khmer and English"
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

    @Volatile
    private var cachedModelName: String? = null

    @Volatile
    private var cachedKeyHash: Int = 0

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

    override suspend fun extractTextFromImage(
        jpegBytes: ByteArray,
        languageHint: String
    ): String {
        val apiKey = keyStore.getApiKey()
            ?: throw IllegalStateException("Add your Gemini API key token in Settings to use Khmer & AI Vision OCR.")

        val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val instruction = buildString {
            append("Transcribe ALL visible text in this scanned document image verbatim with high accuracy. ")
            append("Preserve original scripts exactly (especially $languageHint, Khmer Unicode ភាសាខ្មែរ, English, numbers, punctuation, bullets, and line breaks). ")
            append("Do not translate, do not summarize, do not add markdown fences or commentary. Return ONLY the extracted text.")
        }

        val payloadStr = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "parts",
                            JSONArray()
                                .put(JSONObject().put("text", instruction))
                                .put(
                                    JSONObject().put(
                                        "inlineData",
                                        JSONObject()
                                            .put("mimeType", "image/jpeg")
                                            .put("data", base64Image)
                                    )
                                )
                        )
                    }
                )
            )
        }.toString()

        return callGeminiPayload(apiKey, payloadStr)
    }

    private suspend fun callGemini(apiKey: String, promptText: String): String {
        val payloadStr = JSONObject().apply {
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
        }.toString()
        return callGeminiPayload(apiKey, payloadStr)
    }

    private suspend fun callGeminiPayload(apiKey: String, payloadStr: String): String =
        withContext(Dispatchers.IO) {
            val keyHash = apiKey.hashCode()
            if (cachedKeyHash != keyHash) {
                cachedModelName = null
                cachedKeyHash = keyHash
            }

            val attempted = LinkedHashSet<String>()
            val initialModel = cachedModelName ?: discoverAvailableModels(apiKey).firstOrNull()
                ?: FALLBACK_CANDIDATES.first()

            val firstAttempt = executeGenerateContent(apiKey, initialModel, payloadStr)
            attempted += initialModel
            when (firstAttempt) {
                is AttemptResult.Success -> {
                    cachedModelName = initialModel
                    return@withContext firstAttempt.text
                }
                is AttemptResult.FatalError -> throw IOException(firstAttempt.message)
                is AttemptResult.ModelUnavailable -> {
                    cachedModelName = null
                }
            }

            // Discover active generateContent models enabled for this exact API key, then fall back to curated list
            val candidates = LinkedHashSet<String>().apply {
                addAll(discoverAvailableModels(apiKey))
                addAll(FALLBACK_CANDIDATES)
                removeAll(attempted)
            }

            var lastError = (firstAttempt as AttemptResult.ModelUnavailable).message
            for (model in candidates) {
                when (val attempt = executeGenerateContent(apiKey, model, payloadStr)) {
                    is AttemptResult.Success -> {
                        cachedModelName = model
                        return@withContext attempt.text
                    }
                    is AttemptResult.FatalError -> throw IOException(attempt.message)
                    is AttemptResult.ModelUnavailable -> lastError = attempt.message
                }
            }

            throw IOException(lastError)
        }

    private sealed interface AttemptResult {
        data class Success(val text: String) : AttemptResult
        data class ModelUnavailable(val message: String) : AttemptResult
        data class FatalError(val message: String) : AttemptResult
    }

    private fun executeGenerateContent(
        apiKey: String,
        modelName: String,
        payloadJson: String
    ): AttemptResult {
        val cleanModel = modelName.removePrefix("models/")
        val url = "$GEMINI_BASE_URL/models/$cleanModel:generateContent"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val serverMsg = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty()
                val lower = serverMsg.lowercase()
                val isModelIssue = response.code == 404 ||
                    "no longer available" in lower ||
                    "not found" in lower ||
                    "deprecated" in lower ||
                    "not supported for generatecontent" in lower ||
                    "unsupported model" in lower
                if (isModelIssue) {
                    return@use AttemptResult.ModelUnavailable(
                        serverMsg.ifBlank { "Model $cleanModel is unavailable for this API key." }
                    )
                }
                val friendly = when (response.code) {
                    401, 403 -> "Invalid or unauthorized API key token. Check your key in Settings."
                    400 -> if ("api key" in lower) {
                        "Invalid API key token. Check your key in Settings."
                    } else {
                        serverMsg.ifBlank { "AI request was rejected (HTTP 400)." }
                    }
                    429 -> "API quota or rate limit reached. Wait a moment and try again."
                    else -> serverMsg.ifBlank { "AI service returned HTTP ${response.code}." }
                }
                return@use AttemptResult.FatalError(friendly)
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
                AttemptResult.FatalError("AI returned an empty response. Try rephrasing your question.")
            } else {
                AttemptResult.Success(text)
            }
        }
    }

    private fun discoverAvailableModels(apiKey: String): List<String> = runCatching {
        val request = Request.Builder()
            .url("$GEMINI_BASE_URL/models?pageSize=100")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return emptyList()
            val root = JSONObject(response.body?.string().orEmpty())
            val models = root.optJSONArray("models") ?: return emptyList()
            val usable = mutableListOf<String>()
            for (i in 0 until models.length()) {
                val obj = models.optJSONObject(i) ?: continue
                val rawName = obj.optString("name").removePrefix("models/")
                if (!rawName.startsWith("gemini-")) continue
                val lower = rawName.lowercase()
                if (
                    "embedding" in lower ||
                    "imagen" in lower ||
                    "veo" in lower ||
                    "tts" in lower ||
                    "audio" in lower ||
                    "robotics" in lower ||
                    "computer-use" in lower ||
                    "image" in lower ||
                    "aqa" in lower
                ) continue

                val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                var supportsGenerate = false
                for (m in 0 until methods.length()) {
                    if (methods.optString(m) == "generateContent") {
                        supportsGenerate = true
                        break
                    }
                }
                if (supportsGenerate) usable += rawName
            }

            usable.sortedWith(compareByDescending<String> { modelPriorityScore(it) })
        }
    }.getOrDefault(emptyList())

    private fun modelPriorityScore(modelName: String): Int {
        val lower = modelName.lowercase()
        var score = 0
        // Prefer latest flash models for snappy document Q&A
        if ("flash" in lower) score += 100
        if ("lite" in lower) score += 15
        if ("pro" in lower) score += 40
        // Prefer newer major/minor generations
        val versionMatch = Regex("""gemini-(\d+)(?:\.(\d+))?""").find(lower)
        val major = versionMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val minor = versionMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        score += major * 30 + minor * 5
        // Prefer stable over preview/exp when same generation
        if ("preview" in lower) score -= 6
        if ("exp" in lower) score -= 12
        if ("latest" in lower) score += 10
        return score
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
        private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private val FALLBACK_CANDIDATES = listOf(
            "gemini-2.5-flash-lite",
            "gemini-3-flash-preview",
            "gemini-2.0-flash",
            "gemini-flash-latest",
            "gemini-2.5-flash"
        )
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

    override suspend fun extractTextFromImage(
        jpegBytes: ByteArray,
        languageHint: String
    ): String {
        throw IllegalStateException("Khmer & AI Vision OCR requires a Gemini API key in Settings and an internet connection.")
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
