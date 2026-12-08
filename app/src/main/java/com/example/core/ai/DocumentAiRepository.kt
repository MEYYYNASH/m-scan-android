package com.example.core.ai

import kotlinx.coroutines.delay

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
 * When Firebase AI Logic is enabled, swap [LocalPlaceholderAiRepository] with a
 * FirebaseAiLogicRepository implementation without touching any UI or ViewModel code.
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
 * Honest on-device preview / placeholder implementation used when Firebase AI Logic is disabled.
 * Never fabricates claims as cloud LLM output; clearly labels sample/local heuristic insights.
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
        delay(220)
        val cleanText = extractedText.trim()
        if (cleanText.isEmpty()) {
            return DocumentAiSummary(
                documentType = inferTypeFromName(documentName),
                clientOrParty = "Run OCR first to inspect document text",
                keywords = listOf("OCR Needed", "Local Preview"),
                mainObjective = "No extracted text found yet for $documentName. Run OCR Text Recognition to analyze actual document content.",
                importantDates = emptyList(),
                namesAndOrganizations = emptyList(),
                notes = "Sample preview response. Enable Firebase AI Logic for live Gemini multimodal summarization.",
                summaryParagraph = "M-Scan is running in offline Preview Mode because Firebase setup was skipped. Run OCR on \"$documentName\" to inspect extracted dates, terms, and notes locally, or enable Firebase AI Logic for full Gemini analysis.",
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
            clientOrParty = orgs.firstOrNull() ?: "Not detected in text",
            keywords = topKeywords.ifEmpty { listOf("Document", "Text") },
            mainObjective = firstSentence,
            importantDates = dates,
            namesAndOrganizations = orgs,
            notes = "Local text scan found ${cleanText.split(Regex("\\s+")).size} words, ${dates.size} date match(es), and ${orgs.size} organization match(es). Connect Firebase AI Logic for deep Gemini reasoning.",
            summaryParagraph = "[Preview Summary] $firstSentence",
            isPlaceholderMode = true
        )
    }

    override suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String {
        delay(200)
        val cleanText = extractedText.trim()
        if (cleanText.isEmpty()) {
            return "[Preview Mode — Firebase Required] \"$documentName\" has no extracted OCR text yet. Run OCR on this file first, or enable Firebase AI Logic for live Gemini document Q&A."
        }
        val lowerQ = question.lowercase()
        return when {
            "date" in lowerQ || "deadline" in lowerQ || "when" in lowerQ -> {
                val dates = dateRegex.findAll(cleanText).map { it.value }.distinct().toList()
                if (dates.isNotEmpty()) {
                    "[Preview Mode] Dates detected in extracted text:\n• " + dates.joinToString("\n• ")
                } else {
                    "[Preview Mode] No explicit dates matched in \"$documentName\". Enable Firebase AI Logic for contextual Gemini date extraction."
                }
            }
            "summary" in lowerQ || "about" in lowerQ || "requirement" in lowerQ -> {
                val lines = cleanText.lines().filter { it.isNotBlank() }.take(4).joinToString("\n")
                "[Preview Mode] Opening excerpt from \"$documentName\":\n\n$lines\n\n(Enable Firebase AI Logic to unlock full Gemini summarization.)"
            }
            else -> {
                val terms = lowerQ.split(Regex("\\W+")).filter { it.length > 3 && it !in STOP_WORDS }
                val matchedLines = cleanText.lines().filter { line ->
                    terms.any { t -> line.contains(t, ignoreCase = true) }
                }.take(3)
                if (matchedLines.isNotEmpty()) {
                    "[Preview Mode] Relevant passages found in \"$documentName\":\n• " +
                        matchedLines.joinToString("\n• ")
                } else {
                    "[Preview Mode] No direct keyword match found for \"$question\". Live Gemini Q&A requires enabling Firebase AI Logic."
                }
            }
        }
    }

    private fun inferTypeFromName(name: String): String {
        val n = name.lowercase()
        return when {
            "invoice" in n || "receipt" in n -> "Invoice / Receipt"
            "contract" in n || "agreement" in n -> "Contract"
            "proposal" in n -> "Project Proposal"
            "resume" in n || "cv" in n -> "Resume / CV"
            "id" in n || "passport" in n -> "Identity Document"
            else -> "Scanned Document"
        }
    }

    private fun inferTypeFromContent(name: String, text: String): String {
        val t = text.lowercase()
        return when {
            "invoice" in t || "subtotal" in t || "total due" in t -> "Invoice / Billing"
            "proposal" in t || "deliverables" in t || "scope" in t -> "Project Proposal"
            "agreement" in t || "whereas" in t || "signature" in t -> "Legal Agreement"
            "receipt" in t || "paid" in t -> "Payment Receipt"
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
