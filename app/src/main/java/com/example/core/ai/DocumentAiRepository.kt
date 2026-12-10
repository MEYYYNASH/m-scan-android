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
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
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
    val timestampMs: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val showSettingsAction: Boolean = false,
    val modelName: String = "",
    val isFromHistory: Boolean = false,
    val retryPrompt: String? = null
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
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(24, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val externalProviders = ExternalProvidersAiClient(client)

    @Volatile
    private var cachedModelName: String? = null

    @Volatile
    private var cachedKeyHash: Int = 0

    override val isLiveAiEnabled: Boolean
        get() = keyStore.hasAnyApiKey()

    override suspend fun analyzeDocument(
        documentName: String,
        extractedText: String
    ): DocumentAiSummary = analyzeDocument(documentName, extractedText) { _, _ -> }

    suspend fun analyzeDocument(
        documentName: String,
        extractedText: String,
        onProgress: (Float, String) -> Unit
    ): DocumentAiSummary {
        onProgress(0.14f, "Preparing document text...")
        val cleanText = extractedText.trim()
        if (!keyStore.hasAnyApiKey() || cleanText.isEmpty()) {
            onProgress(1f, "Ready")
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
            appendLine(cleanText.take(14_000))
        }

        onProgress(0.32f, "Sending document to AI...")
        val streamProgress: (String) -> Unit = { accumulated ->
            val pct = AiProgressMath.streamProgress(
                base = 0.44f,
                maxCap = 0.92f,
                charsReceived = accumulated.length,
                expectedChars = 900
            )
            onProgress(pct, "Generating summary & keywords...")
        }
        val raw = when {
            keyStore.hasKeyFor(AiProvider.GEMINI) -> callGeminiWithKeyRotation(
                payloadStr = buildTextPayload(prompt, maxOutputTokens = 2048),
                onChunk = streamProgress
            )
            keyStore.hasKeyFor(AiProvider.GROQ) -> externalProviders.streamGroq(
                keys = keyStore.getKeysFor(AiProvider.GROQ),
                modelOption = AiModelOption.GROQ_LLAMA_3_3_70B,
                systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                userPrompt = prompt,
                maxTokens = 2048,
                onChunk = streamProgress
            )
            keyStore.hasKeyFor(AiProvider.OPENROUTER) -> externalProviders.streamOpenRouter(
                keys = keyStore.getKeysFor(AiProvider.OPENROUTER),
                modelOption = AiModelOption.OPENROUTER_LLAMA_3_3_FREE,
                systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                userPrompt = prompt,
                maxTokens = 2048,
                onChunk = streamProgress
            )
            keyStore.hasKeyFor(AiProvider.OPENAI) -> externalProviders.streamOpenAi(
                keys = keyStore.getKeysFor(AiProvider.OPENAI),
                modelOption = AiModelOption.GPT_4_1_MINI,
                systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                userPrompt = prompt,
                maxTokens = 2048,
                onChunk = streamProgress
            )
            else -> externalProviders.streamClaude(
                keys = keyStore.getKeysFor(AiProvider.CLAUDE),
                modelOption = AiModelOption.CLAUDE_3_5_HAIKU,
                systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                userPrompt = prompt,
                maxTokens = 2048,
                onChunk = streamProgress
            )
        }
        onProgress(0.96f, "Structuring insights...")
        return parseSummaryJson(raw, documentName, cleanText)
    }

    override suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String = askQuestionStreaming(documentName, extractedText, history, question) {}

    suspend fun askQuestionStreaming(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String,
        modelOption: AiModelOption = AiModelOption.GEMINI_3_8_FLASH,
        deepThinking: Boolean = false,
        candidateModels: List<String> = modelOption.restCandidates,
        autoModelFailover: Boolean = true,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String {
        val systemInstruction = buildString {
            appendLine("You are M-Scan's helpful document assistant. Answer concisely in clear plain text (no emojis). Support Khmer and English naturally.")
            if (deepThinking) {
                appendLine("Deep mode is enabled: verify every detail, date, and figure carefully before answering.")
            }
        }
        val userContext = buildString {
            appendLine("Document name: $documentName")
            if (extractedText.isBlank()) {
                appendLine("Document text: [No OCR text extracted yet. Mention running OCR if specific text is needed.]")
            } else {
                appendLine("Document text:")
                appendLine(extractedText.take(16_000))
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

        val resolvedCandidates = if (autoModelFailover) {
            candidateModels.ifEmpty { modelOption.restCandidates }
        } else {
            listOf(candidateModels.firstOrNull() ?: modelOption.restCandidates.firstOrNull() ?: modelOption.id)
        }

        return when (modelOption.provider) {
            AiProvider.GROQ -> externalProviders.streamGroq(
                keys = keyStore.getKeysFor(AiProvider.GROQ),
                modelOption = modelOption,
                systemPrompt = systemInstruction,
                userPrompt = userContext,
                maxTokens = 2048,
                candidateModels = resolvedCandidates,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
            AiProvider.OPENROUTER -> externalProviders.streamOpenRouter(
                keys = keyStore.getKeysFor(AiProvider.OPENROUTER),
                modelOption = modelOption,
                systemPrompt = systemInstruction,
                userPrompt = userContext,
                maxTokens = 2048,
                candidateModels = resolvedCandidates,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
            AiProvider.OPENAI -> externalProviders.streamOpenAi(
                keys = keyStore.getKeysFor(AiProvider.OPENAI),
                modelOption = modelOption,
                systemPrompt = systemInstruction,
                userPrompt = userContext,
                maxTokens = 2048,
                candidateModels = resolvedCandidates,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
            AiProvider.CLAUDE -> externalProviders.streamClaude(
                keys = keyStore.getKeysFor(AiProvider.CLAUDE),
                modelOption = modelOption,
                systemPrompt = systemInstruction,
                userPrompt = userContext,
                maxTokens = 2048,
                candidateModels = resolvedCandidates,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
            AiProvider.GEMINI -> callGeminiWithKeyRotation(
                payloadStr = buildTextPayload("$systemInstruction\n$userContext", maxOutputTokens = 2048),
                preferredCandidates = resolvedCandidates,
                allowFallbackDiscovery = autoModelFailover,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
        }
    }

    suspend fun analyzeUploadedFile(
        payload: UploadedDocumentPayload,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): UploadedFileAnalysis {
        if (!keyStore.hasAnyApiKey()) {
            throw IllegalStateException("Add a free API key in Settings (Gemini, Groq, OpenRouter, ChatGPT, or Claude).")
        }
        onProgress(0.42f, "Sending ${payload.fileName} to AI...")

        val instruction = buildString {
            appendLine("Analyze the uploaded file \"${payload.fileName}\" thoroughly and reply with STRICT JSON only (no markdown fences).")
            appendLine("Required JSON keys:")
            appendLine("- documentType (string)")
            appendLine("- summaryParagraph (2-4 sentence executive summary)")
            appendLine("- keyPoints (array of 4-6 strings)")
            appendLine("- structuredData (array of 'Label: Value' strings)")
            appendLine("- importantDates (array of date strings)")
            appendLine("- notes (short follow-up note)")
            appendLine("Preserve Khmer or English terms accurately without emojis.")
        }

        val streamProgress: (String) -> Unit = { accumulated ->
            val pct = AiProgressMath.streamProgress(
                base = 0.50f,
                maxCap = 0.92f,
                charsReceived = accumulated.length,
                expectedChars = 1200
            )
            onProgress(pct, "Analyzing takeaways & key figures...")
        }
        val raw = when {
            keyStore.hasKeyFor(AiProvider.GEMINI) -> callGeminiWithKeyRotation(
                payloadStr = buildFilePayload(payload, instruction, maxOutputTokens = 3072),
                onChunk = streamProgress
            )
            !payload.extractedOfficeText.isNullOrBlank() && keyStore.hasKeyFor(AiProvider.GROQ) ->
                externalProviders.streamGroq(
                    keys = keyStore.getKeysFor(AiProvider.GROQ),
                    modelOption = AiModelOption.GROQ_LLAMA_3_3_70B,
                    systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                    userPrompt = "$instruction\n\nContent from ${payload.fileName}:\n${payload.extractedOfficeText}",
                    maxTokens = 3072,
                    onChunk = streamProgress
                )
            !payload.extractedOfficeText.isNullOrBlank() && keyStore.hasKeyFor(AiProvider.OPENROUTER) ->
                externalProviders.streamOpenRouter(
                    keys = keyStore.getKeysFor(AiProvider.OPENROUTER),
                    modelOption = AiModelOption.OPENROUTER_LLAMA_3_3_FREE,
                    systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                    userPrompt = "$instruction\n\nContent from ${payload.fileName}:\n${payload.extractedOfficeText}",
                    maxTokens = 3072,
                    onChunk = streamProgress
                )
            !payload.extractedOfficeText.isNullOrBlank() && keyStore.hasKeyFor(AiProvider.OPENAI) ->
                externalProviders.streamOpenAi(
                    keys = keyStore.getKeysFor(AiProvider.OPENAI),
                    modelOption = AiModelOption.GPT_4_1_MINI,
                    systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                    userPrompt = "$instruction\n\nContent from ${payload.fileName}:\n${payload.extractedOfficeText}",
                    maxTokens = 3072,
                    onChunk = streamProgress
                )
            !payload.extractedOfficeText.isNullOrBlank() && keyStore.hasKeyFor(AiProvider.CLAUDE) ->
                externalProviders.streamClaude(
                    keys = keyStore.getKeysFor(AiProvider.CLAUDE),
                    modelOption = AiModelOption.CLAUDE_3_5_HAIKU,
                    systemPrompt = "You are M-Scan's document analyst. Reply with strict valid JSON only.",
                    userPrompt = "$instruction\n\nContent from ${payload.fileName}:\n${payload.extractedOfficeText}",
                    maxTokens = 3072,
                    onChunk = streamProgress
                )
            else -> throw IllegalStateException("Direct PDF file analysis requires a free Gemini API key in Settings (or upload DOCX/TXT/CSV for Groq, OpenRouter, ChatGPT, or Claude).")
        }
        onProgress(0.96f, "Formatting structured report...")
        val obj = JSONObject(extractJsonBody(raw))
        return UploadedFileAnalysis(
            fileName = payload.fileName,
            documentType = obj.optString("documentType").ifBlank { payload.fileExtension.uppercase().ifBlank { "Document" } },
            summaryParagraph = obj.optString("summaryParagraph").ifBlank { "Analysis complete." },
            keyPoints = jsonArrayToList(obj.optJSONArray("keyPoints")),
            structuredData = jsonArrayToList(obj.optJSONArray("structuredData")),
            importantDates = jsonArrayToList(obj.optJSONArray("importantDates")),
            notes = obj.optString("notes").ifBlank { "Ask follow-up questions below to explore specific sections." }
        )
    }

    suspend fun askAboutUploadedFileStreaming(
        payload: UploadedDocumentPayload,
        history: List<AiChatMessage>,
        question: String,
        modelOption: AiModelOption = AiModelOption.GEMINI_3_8_FLASH,
        deepThinking: Boolean = false,
        candidateModels: List<String> = modelOption.restCandidates,
        autoModelFailover: Boolean = true,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String {
        val instruction = buildString {
            appendLine("You are M-Scan's document assistant answering a question about \"${payload.fileName}\".")
            appendLine("Answer clearly grounded in the file content (plain text, no emojis). Support Khmer and English.")
            if (deepThinking) {
                appendLine("Deep mode is enabled: check dates, totals, and subtle clauses carefully before answering.")
            }
            val recent = history.takeLast(6)
            if (recent.isNotEmpty()) {
                appendLine()
                appendLine("Recent conversation:")
                recent.forEach { msg ->
                    appendLine("${if (msg.isUser) "User" else "Assistant"}: ${msg.text}")
                }
            }
            appendLine()
            appendLine("User question: $question")
        }
        val resolvedCandidates = if (autoModelFailover) {
            candidateModels.ifEmpty { modelOption.restCandidates }
        } else {
            listOf(candidateModels.firstOrNull() ?: modelOption.restCandidates.firstOrNull() ?: modelOption.id)
        }
        return when (modelOption.provider) {
            AiProvider.GROQ -> {
                val textBody = payload.extractedOfficeText?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Uploaded binary PDF chat needs a Gemini model, or scan/extract OCR text to chat with Groq.")
                externalProviders.streamGroq(
                    keys = keyStore.getKeysFor(AiProvider.GROQ),
                    modelOption = modelOption,
                    systemPrompt = "You are M-Scan's document assistant. Answer concisely in plain text.",
                    userPrompt = "$instruction\n\nExtracted content from ${payload.fileName}:\n${textBody.take(18_000)}",
                    maxTokens = 2048,
                    candidateModels = resolvedCandidates,
                    timeoutSeconds = timeoutSeconds,
                    onStatusUpdate = onStatusUpdate,
                    onModelResolved = onModelResolved,
                    onChunk = onChunk
                )
            }
            AiProvider.OPENROUTER -> {
                val textBody = payload.extractedOfficeText?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Uploaded binary PDF chat needs a Gemini model, or scan/extract OCR text to chat with OpenRouter.")
                externalProviders.streamOpenRouter(
                    keys = keyStore.getKeysFor(AiProvider.OPENROUTER),
                    modelOption = modelOption,
                    systemPrompt = "You are M-Scan's document assistant. Answer concisely in plain text.",
                    userPrompt = "$instruction\n\nExtracted content from ${payload.fileName}:\n${textBody.take(18_000)}",
                    maxTokens = 2048,
                    candidateModels = resolvedCandidates,
                    timeoutSeconds = timeoutSeconds,
                    onStatusUpdate = onStatusUpdate,
                    onModelResolved = onModelResolved,
                    onChunk = onChunk
                )
            }
            AiProvider.OPENAI -> {
                val textBody = payload.extractedOfficeText?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Uploaded binary PDF chat needs a Gemini model, or scan/extract OCR text to chat with ChatGPT.")
                externalProviders.streamOpenAi(
                    keys = keyStore.getKeysFor(AiProvider.OPENAI),
                    modelOption = modelOption,
                    systemPrompt = "You are M-Scan's document assistant. Answer concisely in plain text.",
                    userPrompt = "$instruction\n\nExtracted content from ${payload.fileName}:\n${textBody.take(18_000)}",
                    maxTokens = 2048,
                    candidateModels = resolvedCandidates,
                    timeoutSeconds = timeoutSeconds,
                    onStatusUpdate = onStatusUpdate,
                    onModelResolved = onModelResolved,
                    onChunk = onChunk
                )
            }
            AiProvider.CLAUDE -> {
                val textBody = payload.extractedOfficeText?.takeIf { it.isNotBlank() }
                    ?: throw IllegalStateException("Uploaded binary PDF chat needs a Gemini model, or scan/extract OCR text to chat with Claude.")
                externalProviders.streamClaude(
                    keys = keyStore.getKeysFor(AiProvider.CLAUDE),
                    modelOption = modelOption,
                    systemPrompt = "You are M-Scan's document assistant. Answer concisely in plain text.",
                    userPrompt = "$instruction\n\nExtracted content from ${payload.fileName}:\n${textBody.take(18_000)}",
                    maxTokens = 2048,
                    candidateModels = resolvedCandidates,
                    timeoutSeconds = timeoutSeconds,
                    onStatusUpdate = onStatusUpdate,
                    onModelResolved = onModelResolved,
                    onChunk = onChunk
                )
            }
            AiProvider.GEMINI -> callGeminiWithKeyRotation(
                payloadStr = buildFilePayload(payload, instruction, maxOutputTokens = 2048),
                preferredCandidates = resolvedCandidates,
                allowFallbackDiscovery = autoModelFailover,
                timeoutSeconds = timeoutSeconds,
                onStatusUpdate = onStatusUpdate,
                onModelResolved = onModelResolved,
                onChunk = onChunk
            )
        }
    }

    suspend fun translateTextStreaming(
        text: String,
        sourceLanguageName: String,
        targetLanguageName: String,
        onChunk: (String) -> Unit
    ): String {
        if (!keyStore.hasAnyApiKey()) {
            throw IllegalStateException("Add a free API key in Settings (Gemini, Groq, OpenRouter, ChatGPT, or Claude) to translate text.")
        }
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val prompt = buildString {
            append("Translate the following text from $sourceLanguageName to $targetLanguageName. ")
            append("Preserve natural meaning, names, numbers, and script accurately (including Khmer Unicode). ")
            append("Return ONLY the translated text without quotes, labels, or explanations:\n\n")
            append(trimmed.take(6_000))
        }
        return when {
            keyStore.hasKeyFor(AiProvider.GEMINI) -> callGeminiWithKeyRotation(
                payloadStr = buildTextPayload(prompt, maxOutputTokens = 1024, disableThinking = true),
                onChunk = onChunk
            )
            keyStore.hasKeyFor(AiProvider.GROQ) -> externalProviders.streamGroq(
                keys = keyStore.getKeysFor(AiProvider.GROQ),
                modelOption = AiModelOption.GROQ_LLAMA_3_3_70B,
                systemPrompt = "You are an accurate translator. Output ONLY the translated text.",
                userPrompt = prompt,
                maxTokens = 1024,
                onChunk = onChunk
            )
            keyStore.hasKeyFor(AiProvider.OPENROUTER) -> externalProviders.streamOpenRouter(
                keys = keyStore.getKeysFor(AiProvider.OPENROUTER),
                modelOption = AiModelOption.OPENROUTER_GEMMA_3_FREE,
                systemPrompt = "You are an accurate translator. Output ONLY the translated text.",
                userPrompt = prompt,
                maxTokens = 1024,
                onChunk = onChunk
            )
            keyStore.hasKeyFor(AiProvider.OPENAI) -> externalProviders.streamOpenAi(
                keys = keyStore.getKeysFor(AiProvider.OPENAI),
                modelOption = AiModelOption.GPT_4_1_MINI,
                systemPrompt = "You are an accurate translator. Output ONLY the translated text.",
                userPrompt = prompt,
                maxTokens = 1024,
                onChunk = onChunk
            )
            else -> externalProviders.streamClaude(
                keys = keyStore.getKeysFor(AiProvider.CLAUDE),
                modelOption = AiModelOption.CLAUDE_3_5_HAIKU,
                systemPrompt = "You are an accurate translator. Output ONLY the translated text.",
                userPrompt = prompt,
                maxTokens = 1024,
                onChunk = onChunk
            )
        }
    }

    suspend fun transcribeAudioStreaming(
        audioBytes: ByteArray,
        mimeType: String,
        languageHint: String = "Khmer (ភាសាខ្មែរ) and English",
        onProgress: (Float, String) -> Unit = { _, _ -> },
        onChunk: (String) -> Unit
    ): String {
        if (!keyStore.hasKeyFor(AiProvider.GEMINI)) {
            throw IllegalStateException("Add a free Gemini API key in Settings to transcribe audio.")
        }
        if (audioBytes.isEmpty()) throw IllegalArgumentException("Audio recording is empty.")
        onProgress(0.32f, "Uploading audio to Gemini AI...")
        val instruction = buildString {
            append("Transcribe this audio verbatim with high accuracy. ")
            append("Primary language hint: $languageHint. ")
            append("Preserve exact Khmer Unicode script (ភាសាខ្មែរ) and English words without translating them. ")
            append("Return ONLY the transcript text with no markdown fences, emojis, or extra commentary.")
        }
        val payloadStr = buildInlinePayload(audioBytes, mimeType, instruction, maxOutputTokens = 4096)
        val transcript = callGeminiWithKeyRotation(
            payloadStr = payloadStr,
            onChunk = { partial ->
                onChunk(partial)
                val pct = AiProgressMath.streamProgress(
                    base = 0.40f,
                    maxCap = 0.94f,
                    charsReceived = partial.length,
                    expectedChars = 900
                )
                onProgress(pct, "Transcribing speech...")
            }
        )
        onProgress(0.98f, "Finalizing transcript...")
        return transcript
    }

    suspend fun transcribeLiveSegmentFast(
        wavBytes: ByteArray,
        languageHint: String
    ): String {
        val apiKey = keyStore.getApiKey() ?: return ""
        val instruction = "Listen to this live mic clip. Hint: $languageHint. " +
            "If only silence/noise with no speech, reply NONE. " +
            "Otherwise reply ONLY with the exact verbatim speech transcript (preserving Khmer Unicode ភាសាខ្មែរ and English)."
        val payloadStr = buildInlinePayload(wavBytes, "audio/wav", instruction, maxOutputTokens = 256, disableThinking = true)
        val text = callGeminiStreaming(apiKey, payloadStr) {}.trim()
        return if (text.equals("NONE", ignoreCase = true) || text.equals("\"NONE\"", ignoreCase = true)) "" else text
    }

    suspend fun processLiveAudioSegmentStreaming(
        wavBytes: ByteArray,
        sourceLanguageName: String,
        targetLanguageName: String,
        mode: LiveSessionMode,
        recentTurns: List<Pair<String, String>> = emptyList(),
        onPartial: (sourceDraft: String, outputDraft: String) -> Unit = { _, _ -> }
    ): LiveAudioSegmentResult {
        val apiKey = keyStore.getApiKey()
            ?: throw IllegalStateException("Add your Gemini API key in Settings.")
        val instruction = buildLiveSegmentPrompt(sourceLanguageName, targetLanguageName, mode, recentTurns)
        val payloadStr = buildInlinePayload(wavBytes, "audio/wav", instruction, maxOutputTokens = 320, disableThinking = true)
        val full = callGeminiStreaming(apiKey, payloadStr) { partial ->
            val parsed = parseLiveSegmentLines(partial)
            if (parsed.hasSpeech) {
                onPartial(parsed.sourceTranscript, parsed.outputText)
            }
        }
        return parseLiveSegmentLines(full)
    }

    suspend fun replyToTranscriptStreaming(
        transcriptText: String,
        instruction: String,
        languageHint: String,
        onChunk: (String) -> Unit
    ): String {
        val apiKey = keyStore.getApiKey()
            ?: throw IllegalStateException("Add your Gemini API key in Settings.")
        val prompt = buildString {
            appendLine("You are M-Scan's voice and transcript AI assistant. Respond clearly in plain text with no emojis.")
            appendLine("Language context: $languageHint. Preserve Khmer (ភាសាខ្មែរ) and English naturally.")
            appendLine()
            appendLine("Transcript:")
            appendLine(transcriptText.take(18_000))
            appendLine()
            appendLine("Request: $instruction")
        }
        return callGeminiStreaming(
            apiKey = apiKey,
            payloadStr = buildTextPayload(prompt, maxOutputTokens = 2048),
            onChunk = onChunk
        )
    }

    suspend fun runGroundedResearchWithKey(
        apiKey: String,
        query: String,
        onProgress: (phaseIndex: Int, phaseLabel: String, elapsedSeconds: Int, progressFraction: Float) -> Unit
    ): DeepResearchResult {
        val startMs = System.currentTimeMillis()
        fun elapsed() = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
        onProgress(1, "Searching web sources & verifying facts...", elapsed(), 0.24f)

        val prompt = buildString {
            appendLine("You are M-Scan's research analyst. Conduct thorough, balanced research on the user's question.")
            appendLine("Question: $query")
            appendLine()
            appendLine("Requirements:")
            appendLine("1. Start with a concise Executive Summary.")
            appendLine("2. Provide clearly titled sections covering key facts, figures, comparisons, dates, and practical implications.")
            appendLine("3. End with Key Takeaways and verified source references.")
            appendLine("4. Use clean plain text with clear headings and bullet points (no markdown tables, no emojis). Support Khmer or English naturally.")
        }

        val reportText = callGeminiStreaming(
            apiKey = apiKey,
            payloadStr = buildTextPayload(prompt, maxOutputTokens = 6144),
            onChunk = { accumulated ->
                val pct = AiProgressMath.streamProgress(
                    base = 0.28f,
                    maxCap = 0.93f,
                    charsReceived = accumulated.length,
                    expectedChars = 3000
                )
                val moved = accumulated.length > 180
                onProgress(
                    if (moved) 2 else 1,
                    if (moved) "Synthesizing comprehensive report..." else "Searching web sources & verifying facts...",
                    elapsed(),
                    pct
                )
            }
        )
        val citations = mutableListOf<ResearchCitation>()
        Regex("""https?://[^\s)\]>"]+""").findAll(reportText).forEach { m ->
            val url = m.value.trimEnd('.', ',', ')', ']', ';')
            if (citations.none { it.url == url }) {
                val dom = url.removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")
                citations += ResearchCitation(dom, url)
            }
        }
        onProgress(3, "Report ready", elapsed(), 1.0f)
        return DeepResearchResult(
            interactionId = "key-${System.currentTimeMillis()}",
            query = query,
            reportText = reportText,
            citations = citations.take(18),
            durationSeconds = elapsed().coerceAtLeast(1),
            engineLabel = "Gemini Direct Research"
        )
    }

    override suspend fun extractTextFromImage(
        jpegBytes: ByteArray,
        languageHint: String
    ): String {
        if (!keyStore.hasKeyFor(AiProvider.GEMINI)) {
            throw IllegalStateException("Add a free Gemini API key in Settings to use Khmer & AI Vision OCR.")
        }

        val instruction = buildString {
            append("Transcribe ALL visible text in this scanned document image verbatim with high accuracy. ")
            append("Preserve original scripts exactly (especially $languageHint, Khmer Unicode ភាសាខ្មែរ, English, numbers, punctuation, bullets, and line breaks). ")
            append("Do not translate, do not summarize, do not add markdown fences or commentary. Return ONLY the extracted text.")
        }
        return callGeminiWithKeyRotation(
            payloadStr = buildInlinePayload(jpegBytes, "image/jpeg", instruction, maxOutputTokens = 4096)
        ) {}
    }

    private fun buildTextPayload(promptText: String, maxOutputTokens: Int = 2048, disableThinking: Boolean = false): String =
        JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", promptText))
                    )
                )
            )
            put("generationConfig", buildGenerationConfig(maxOutputTokens, disableThinking))
        }.toString()

    private fun buildInlinePayload(
        bytes: ByteArray,
        mimeType: String,
        instruction: String,
        maxOutputTokens: Int = 2048,
        disableThinking: Boolean = false
    ): String {
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray()
                            .put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject()
                                        .put("mimeType", mimeType)
                                        .put("data", b64)
                                )
                            )
                            .put(JSONObject().put("text", instruction))
                    )
                )
            )
            put("generationConfig", buildGenerationConfig(maxOutputTokens, disableThinking))
        }.toString()
    }

    private fun buildFilePayload(
        payload: UploadedDocumentPayload,
        instruction: String,
        maxOutputTokens: Int
    ): String {
        val inline = payload.nativeInlineBytes
        return if (inline != null) {
            buildInlinePayload(inline, payload.mimeType, instruction, maxOutputTokens)
        } else {
            buildTextPayload(
                buildString {
                    appendLine(instruction)
                    appendLine()
                    appendLine("Extracted content from ${payload.fileName}:")
                    appendLine(payload.extractedOfficeText.orEmpty())
                },
                maxOutputTokens = maxOutputTokens
            )
        }
    }

    private fun buildGenerationConfig(maxOutputTokens: Int, disableThinking: Boolean): JSONObject =
        JSONObject().apply {
            put("maxOutputTokens", maxOutputTokens)
            if (disableThinking) {
                put("temperature", 0.1)
                put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

    /**
     * Automatically rotates across ALL saved Gemini API keys (unlimited backup keys) whenever
     * a key hits free-tier quota (HTTP 429), timeout, or rejection, prioritizing healthy keys first.
     */
    private suspend fun callGeminiWithKeyRotation(
        payloadStr: String,
        preferredCandidates: List<String> = emptyList(),
        allowFallbackDiscovery: Boolean = true,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String {
        val allGeminiKeys = keyStore.getKeysFor(AiProvider.GEMINI)
        if (allGeminiKeys.isEmpty()) {
            throw IllegalStateException("Add your Gemini API key in Settings to use Gemini models.")
        }
        val prioritizedKeys = AiModelHealthTracker.prioritizeHealthyKeys(allGeminiKeys, { it.id })
        var lastError: Throwable? = null

        for ((keyIndex, keyEntry) in prioritizedKeys.withIndex()) {
            if (keyIndex > 0) {
                onStatusUpdate("Key #${keyIndex} exhausted — rotating to ${keyEntry.label}…")
            }
            try {
                val answer = callGeminiStreaming(
                    apiKey = keyEntry.token,
                    payloadStr = payloadStr,
                    preferredCandidates = preferredCandidates,
                    allowFallbackDiscovery = allowFallbackDiscovery,
                    timeoutSeconds = timeoutSeconds,
                    onStatusUpdate = onStatusUpdate,
                    onModelResolved = { modelId ->
                        onModelResolved("$modelId · Gemini")
                    },
                    onChunk = onChunk
                )
                AiModelHealthTracker.recordKeySuccess(keyEntry.id)
                return answer
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                lastError = e
                val lower = e.message.orEmpty().lowercase()
                val isAuthErr = "invalid" in lower || "unauthorized" in lower || "401" in lower || "403" in lower
                AiModelHealthTracker.recordKeyFailure(
                    keyId = keyEntry.id,
                    kind = if (isAuthErr) AiModelHealthTracker.FailureKind.UNAVAILABLE
                    else AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED
                )
                if (keyIndex < prioritizedKeys.lastIndex) {
                    val nextLabel = prioritizedKeys[keyIndex + 1].label
                    val reason = if (isAuthErr) "Key rejected" else "Quota limit"
                    onStatusUpdate("$reason on ${keyEntry.label} — switching to $nextLabel…")
                    delay(180L)
                }
            }
        }
        throw lastError ?: IOException("All saved Gemini API keys reached their quota or timed out.")
    }

    private suspend fun callGeminiStreaming(
        apiKey: String,
        payloadStr: String,
        preferredCandidates: List<String> = emptyList(),
        allowFallbackDiscovery: Boolean = true,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val keyHash = apiKey.hashCode()
        if (cachedKeyHash != keyHash) {
            cachedModelName = null
            cachedKeyHash = keyHash
        }

        val attempted = LinkedHashSet<String>()
        val initialPool = AiModelHealthTracker.prioritizeHealthy(
            buildList {
                addAll(preferredCandidates)
                if (allowFallbackDiscovery) {
                    cachedModelName?.let { add(it) }
                    addAll(FALLBACK_CANDIDATES)
                }
            }
        )
        val initialModel = initialPool.firstOrNull() ?: FALLBACK_CANDIDATES.first()
        val requestedFirst = preferredCandidates.firstOrNull()
        if (requestedFirst != null && !requestedFirst.equals(initialModel, ignoreCase = true)) {
            onStatusUpdate("Auto-switched to ${AiModelHealthTracker.formatModelDisplayName(initialModel)}…")
        }

        val firstAttempt = executeStreamGenerateContent(apiKey, initialModel, payloadStr, timeoutSeconds, onChunk)
        attempted += initialModel
        var lastError: String = when (firstAttempt) {
            is AttemptResult.Success -> {
                AiModelHealthTracker.recordSuccess(initialModel)
                if (preferredCandidates.isEmpty()) cachedModelName = initialModel
                onModelResolved(initialModel)
                return@withContext firstAttempt.text
            }
            is AttemptResult.FatalError -> throw IOException(firstAttempt.message)
            is AttemptResult.ModelUnavailable -> {
                AiModelHealthTracker.recordFailure(initialModel, AiModelHealthTracker.FailureKind.UNAVAILABLE)
                if (initialModel == cachedModelName) cachedModelName = null
                firstAttempt.message
            }
            is AttemptResult.QuotaExhausted -> {
                AiModelHealthTracker.recordFailure(initialModel, AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED)
                if (initialModel == cachedModelName) cachedModelName = null
                delay(200L)
                firstAttempt.message
            }
            is AttemptResult.TimedOut -> {
                AiModelHealthTracker.recordFailure(initialModel, AiModelHealthTracker.FailureKind.TIMED_OUT)
                if (initialModel == cachedModelName) cachedModelName = null
                delay(200L)
                firstAttempt.message
            }
            is AttemptResult.TransientOverload -> {
                AiModelHealthTracker.recordFailure(initialModel, AiModelHealthTracker.FailureKind.TIMED_OUT)
                delay(250L)
                firstAttempt.message
            }
        }

        if (!allowFallbackDiscovery && preferredCandidates.size <= 1) {
            throw IOException(lastError)
        }

        val switchReasonPrefix = when (firstAttempt) {
            is AttemptResult.QuotaExhausted -> "Quota limit"
            is AttemptResult.TimedOut -> "Timed out"
            is AttemptResult.ModelUnavailable -> "Unavailable"
            else -> "Model busy"
        }

        val candidates = AiModelHealthTracker.prioritizeHealthy(
            buildList {
                addAll(preferredCandidates)
                if (allowFallbackDiscovery) {
                    cachedModelName?.let { add(it) }
                    addAll(discoverAvailableModels(apiKey))
                    addAll(FALLBACK_CANDIDATES)
                }
            }
        ).filterNot { it in attempted }

        for (model in candidates) {
            val friendlyNext = AiModelHealthTracker.formatModelDisplayName(model)
            onStatusUpdate("$switchReasonPrefix — switching to $friendlyNext…")
            when (val attempt = executeStreamGenerateContent(apiKey, model, payloadStr, timeoutSeconds, onChunk)) {
                is AttemptResult.Success -> {
                    AiModelHealthTracker.recordSuccess(model)
                    if (preferredCandidates.isEmpty()) cachedModelName = model
                    onModelResolved(model)
                    return@withContext attempt.text
                }
                is AttemptResult.FatalError -> throw IOException(attempt.message)
                is AttemptResult.ModelUnavailable -> {
                    AiModelHealthTracker.recordFailure(model, AiModelHealthTracker.FailureKind.UNAVAILABLE)
                    lastError = attempt.message
                }
                is AttemptResult.QuotaExhausted -> {
                    AiModelHealthTracker.recordFailure(model, AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED)
                    lastError = attempt.message
                    delay(200L)
                }
                is AttemptResult.TimedOut -> {
                    AiModelHealthTracker.recordFailure(model, AiModelHealthTracker.FailureKind.TIMED_OUT)
                    lastError = attempt.message
                    delay(200L)
                }
                is AttemptResult.TransientOverload -> {
                    AiModelHealthTracker.recordFailure(model, AiModelHealthTracker.FailureKind.TIMED_OUT)
                    lastError = attempt.message
                    delay(250L)
                }
            }
        }

        throw IOException(lastError)
    }

    private sealed interface AttemptResult {
        data class Success(val text: String) : AttemptResult
        data class ModelUnavailable(val message: String) : AttemptResult
        data class QuotaExhausted(val message: String) : AttemptResult
        data class TimedOut(val message: String) : AttemptResult
        data class TransientOverload(val message: String) : AttemptResult
        data class FatalError(val message: String) : AttemptResult
    }

    private fun executeStreamGenerateContent(
        apiKey: String,
        modelName: String,
        payloadJson: String,
        timeoutSeconds: Int = 20,
        onChunk: (String) -> Unit
    ): AttemptResult {
        val cleanModel = modelName.removePrefix("models/")
        val url = "$GEMINI_BASE_URL/models/$cleanModel:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val callClient = client.newBuilder()
            .readTimeout(timeoutSeconds.coerceIn(8, 60).toLong(), TimeUnit.SECONDS)
            .build()

        return try {
            callClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val body = response.body?.string().orEmpty()
                    val serverMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message")
                    }.getOrNull().orEmpty()
                    val lower = serverMsg.lowercase()
                    val isModelOrThinkingIssue = response.code == 404 ||
                        "no longer available" in lower ||
                        "not found" in lower ||
                        "deprecated" in lower ||
                        "not supported" in lower ||
                        "unsupported model" in lower ||
                        "thinking" in lower
                    if (isModelOrThinkingIssue) {
                        return@use AttemptResult.ModelUnavailable(
                            serverMsg.ifBlank { "Model $cleanModel is unavailable for this API key." }
                        )
                    }
                    val isQuotaOrTokenExhausted = response.code == 429 ||
                        "quota" in lower ||
                        "rate limit" in lower ||
                        "resource exhausted" in lower ||
                        "resource_exhausted" in lower ||
                        "too many requests" in lower ||
                        "token limit" in lower ||
                        "exceeds the maximum number of tokens" in lower ||
                        "context length" in lower
                    if (isQuotaOrTokenExhausted) {
                        return@use AttemptResult.QuotaExhausted(
                            serverMsg.ifBlank { "Model $cleanModel reached its token/quota limit." }
                        )
                    }
                    val isTimeoutOrOverload = response.code == 503 ||
                        response.code == 504 ||
                        "deadline exceeded" in lower ||
                        "timed out" in lower ||
                        "timeout" in lower ||
                        "high demand" in lower ||
                        "spikes in demand" in lower ||
                        "overloaded" in lower ||
                        "unavailable" in lower ||
                        "temporarily" in lower ||
                        "try again later" in lower
                    if (isTimeoutOrOverload) {
                        return@use AttemptResult.TransientOverload(
                            serverMsg.ifBlank { "AI model $cleanModel is busy right now. Please try again in a moment." }
                        )
                    }
                    val friendly = when (response.code) {
                        401, 403 -> "Invalid or unauthorized API key token. Check your key in Settings."
                        400 -> if ("api key" in lower) {
                            "Invalid API key token. Check your key in Settings."
                        } else {
                            serverMsg.ifBlank { "AI request was rejected (HTTP 400)." }
                        }
                        else -> serverMsg.ifBlank { "AI service returned HTTP ${response.code}." }
                    }
                    return@use AttemptResult.FatalError(friendly)
                }

                val source = response.body?.source()
                    ?: return@use AttemptResult.FatalError("Empty response stream from AI.")
                val accumulated = StringBuilder()
                val eventBuffer = StringBuilder()

                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (line.startsWith("data:")) {
                        eventBuffer.append(line.removePrefix("data:").trim())
                    } else if (line.isBlank() && eventBuffer.isNotEmpty()) {
                        val dataStr = eventBuffer.toString()
                        eventBuffer.clear()
                        appendSseDelta(dataStr, accumulated, onChunk)
                    }
                }
                if (eventBuffer.isNotEmpty()) {
                    appendSseDelta(eventBuffer.toString(), accumulated, onChunk)
                }

                val resultText = accumulated.toString().trim()
                if (resultText.isEmpty()) {
                    AttemptResult.TransientOverload("Model $cleanModel returned an empty response.")
                } else {
                    AttemptResult.Success(resultText)
                }
            }
        } catch (e: SocketTimeoutException) {
            AttemptResult.TimedOut("Model $cleanModel timed out while responding.")
        } catch (e: InterruptedIOException) {
            AttemptResult.TimedOut("Model $cleanModel timed out while streaming.")
        } catch (e: IOException) {
            AttemptResult.TimedOut(e.message?.ifBlank { null } ?: "Network error while reaching $cleanModel.")
        }
    }

    private fun appendSseDelta(
        dataJson: String,
        accumulated: StringBuilder,
        onChunk: (String) -> Unit
    ) {
        if (dataJson == "[DONE]") return
        runCatching {
            val root = JSONObject(dataJson)
            val parts = root.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: return
            var added = false
            for (i in 0 until parts.length()) {
                val delta = parts.optJSONObject(i)?.optString("text").orEmpty()
                if (delta.isNotEmpty()) {
                    accumulated.append(delta)
                    added = true
                }
            }
            if (added) {
                onChunk(accumulated.toString())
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
        if ("flash" in lower) score += 100
        if ("lite" in lower) score += 15
        if ("pro" in lower) score += 40
        val versionMatch = Regex("""gemini-(\d+)(?:\.(\d+))?""").find(lower)
        val major = versionMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
        val minor = versionMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
        score += major * 30 + minor * 5
        if ("preview" in lower) score -= 6
        if ("exp" in lower) score -= 12
        if ("latest" in lower) score += 10
        return score
    }

    private fun extractJsonBody(raw: String): String {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonStart = trimmed.indexOf('{')
        val jsonEnd = trimmed.lastIndexOf('}')
        return if (jsonStart >= 0 && jsonEnd > jsonStart) {
            trimmed.substring(jsonStart, jsonEnd + 1)
        } else {
            trimmed
        }
    }

    private fun jsonArrayToList(array: JSONArray?): List<String> = buildList {
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    private fun parseSummaryJson(raw: String, documentName: String, cleanText: String): DocumentAiSummary {
        val obj = JSONObject(extractJsonBody(raw))
        val keywords = jsonArrayToList(obj.optJSONArray("keywords"))
        val dates = jsonArrayToList(obj.optJSONArray("importantDates"))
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
            "gemini-2.5-flash",
            "gemini-flash-latest"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

internal fun buildLiveSegmentPrompt(
    sourceLanguageName: String,
    targetLanguageName: String,
    mode: LiveSessionMode,
    recentTurns: List<Pair<String, String>> = emptyList()
): String = when (mode) {
    LiveSessionMode.TRANSLATE -> buildString {
        appendLine("Listen to this short speech clip. Be ultra-concise and fast.")
        appendLine("If there is only silence, breathing, or background noise with no intelligible speech, output ONLY:")
        appendLine("NONE")
        appendLine("Otherwise output EXACTLY two plain-text lines (no markdown, no emojis):")
        appendLine("SRC: <exact verbatim speech in $sourceLanguageName preserving Khmer Unicode ភាសាខ្មែរ or English>")
        append("OUT: <natural, accurate translation into $targetLanguageName>")
    }
    LiveSessionMode.AI_REPLY -> buildString {
        appendLine("Listen to this short voice question/statement. Be helpful and concise.")
        appendLine("If there is only silence or noise with no intelligible speech, output ONLY:")
        appendLine("NONE")
        appendLine("Otherwise output EXACTLY two plain-text lines (no markdown, no emojis):")
        appendLine("SRC: <exact verbatim caption of what the user said>")
        appendLine("OUT: <direct, helpful 1-2 sentence reply in $targetLanguageName (or Khmer/English matching speaker)>")
        if (recentTurns.isNotEmpty()) {
            appendLine("Context:")
            recentTurns.take(3).reversed().forEach { (u, a) ->
                appendLine("U: $u | A: $a")
            }
        }
    }
}

internal fun parseLiveSegmentLines(raw: String): LiveAudioSegmentResult {
    val clean = raw.trim()
    if (clean.isEmpty() || clean.equals("NONE", ignoreCase = true) || clean.startsWith("NONE\n", ignoreCase = true)) {
        return LiveAudioSegmentResult(hasSpeech = false, sourceTranscript = "", outputText = "")
    }
    var src = ""
    var out = ""
    val extraOut = StringBuilder()
    var inOut = false
    for (line in clean.lines()) {
        val t = line.trim()
        when {
            t.startsWith("SRC:", ignoreCase = true) -> {
                src = t.substringAfter(':').trim()
                inOut = false
            }
            t.startsWith("OUT:", ignoreCase = true) -> {
                out = t.substringAfter(':').trim()
                inOut = true
            }
            inOut && t.isNotEmpty() -> {
                if (extraOut.isEmpty() && out.isNotEmpty()) extraOut.append(out).append(' ').append(t)
                else if (extraOut.isNotEmpty()) extraOut.append(' ').append(t)
                else out = t
            }
        }
    }
    val finalOut = if (extraOut.isNotEmpty()) extraOut.toString().trim() else out.trim()
    val hasSpeech = src.isNotBlank() || finalOut.isNotBlank()
    return LiveAudioSegmentResult(
        hasSpeech = hasSpeech,
        sourceTranscript = src,
        outputText = finalOut
    )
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
