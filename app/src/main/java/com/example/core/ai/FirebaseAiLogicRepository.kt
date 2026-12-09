package com.example.core.ai

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

enum class LiveSessionMode(val label: String) {
    TRANSLATE("Translate"),
    AI_REPLY("AI Reply")
}

data class LiveAudioSegmentResult(
    val hasSpeech: Boolean,
    val sourceTranscript: String,
    val outputText: String
)

data class UploadedFileAnalysis(
    val fileName: String,
    val documentType: String,
    val summaryParagraph: String,
    val keyPoints: List<String>,
    val structuredData: List<String>,
    val importantDates: List<String>,
    val notes: String
)

/**
 * Production Firebase AI Logic repository powering M-Scan's core AI capabilities with App Check
 * attestation (no user API key required):
 * - Structured document & Office file analysis (.pdf, .docx, .xlsx, .pptx, .txt, images)
 * - Streaming grounded document Q&A
 * - Multimodal audio transcription (Khmer & English default)
 * - Multimodal Khmer & bilingual Vision OCR
 * - Fast turn-based translation fallback
 *
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW, 25s timeout) with automatic transient failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL, 35s timeout).
 */
class FirebaseAiLogicRepository : DocumentAiRepository {

    override val isLiveAiEnabled: Boolean = true

    private val summarySchema by lazy {
        Schema.obj(
            properties = mapOf(
                "documentType" to Schema.string(description = "Short sentence-case document category"),
                "clientOrParty" to Schema.string(description = "Primary person, company, or 'Not specified'"),
                "keywords" to Schema.array(
                    items = Schema.string(),
                    description = "3 to 5 concise keywords"
                ),
                "importantDates" to Schema.array(
                    items = Schema.string(),
                    description = "Dates or deadlines mentioned in the document"
                ),
                "notes" to Schema.string(description = "1 to 2 concise analytical notes"),
                "summaryParagraph" to Schema.string(description = "2 to 3 clear summary sentences")
            ),
            optionalProperties = listOf("importantDates")
        )
    }

    private val fileAnalysisSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "documentType" to Schema.string(description = "Document or file category"),
                "summaryParagraph" to Schema.string(description = "Clear 2 to 4 sentence executive summary"),
                "keyPoints" to Schema.array(
                    items = Schema.string(),
                    description = "4 to 6 key takeaways or findings"
                ),
                "structuredData" to Schema.array(
                    items = Schema.string(),
                    description = "Key metrics, figures, tables, names, or amounts formatted as 'Label: Value'"
                ),
                "importantDates" to Schema.array(
                    items = Schema.string(),
                    description = "Dates, timelines, or deadlines if present"
                ),
                "notes" to Schema.string(description = "Actionable follow-up note or observation")
            ),
            optionalProperties = listOf("structuredData", "importantDates")
        )
    }

    private fun ensureFirebaseInitialized() {
        val ready = runCatching { FirebaseApp.getInstance() }.isSuccess
        if (!ready) {
            throw IllegalStateException(FIREBASE_NOT_INIT_MESSAGE)
        }
    }

    private fun createGeneralModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        ensureFirebaseInitialized()
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private fun createFastGeneralModel(
        modelName: String,
        level: ThinkingLevel,
        maxTokens: Int = 320
    ): GenerativeModel {
        ensureFirebaseInitialized()
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = maxTokens
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema
    ): GenerativeModel {
        ensureFirebaseInitialized()
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private val primaryModel by lazy {
        createGeneralModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createGeneralModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val primarySummaryModel by lazy {
        createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, summarySchema)
    }

    private val fallbackSummaryModel by lazy {
        createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, summarySchema)
    }

    private val primaryFileAnalysisModel by lazy {
        createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, fileAnalysisSchema)
    }

    private val fallbackFileAnalysisModel by lazy {
        createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, fileAnalysisSchema)
    }

    private data class NamedModel(
        val id: String,
        val model: GenerativeModel
    )

    private fun buildModelFailoverChain(
        modelOption: AiModelOption,
        deepThinking: Boolean
    ): List<NamedModel> {
        val rawChain = buildList {
            add(NamedModel(modelOption.id, createGeneralModel(modelOption.id, modelOption.thinkingLevelFor(deepThinking))))
            if (modelOption != AiModelOption.GEMINI_3_8_FLASH) {
                add(NamedModel(AiModelOption.GEMINI_3_8_FLASH.id, createGeneralModel(AiModelOption.GEMINI_3_8_FLASH.id, ThinkingLevel.LOW)))
            }
            if (modelOption != AiModelOption.GEMINI_3_5_FLASH_LITE) {
                add(NamedModel(AiModelOption.GEMINI_3_5_FLASH_LITE.id, fallbackModel))
            }
        }
        val orderedIds = AiModelHealthTracker.prioritizeHealthy(rawChain.map { it.id })
        return orderedIds.mapNotNull { id -> rawChain.firstOrNull { it.id.equals(id, ignoreCase = true) } }
    }

    private suspend fun <T> runWithNamedFallbackChain(
        models: List<NamedModel>,
        requestedModelId: String? = null,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        block: suspend (GenerativeModel) -> T
    ): T {
        val perAttemptTimeout = if (models.size >= 3) 20_000L else PRIMARY_TIMEOUT_MS
        var lastError: Exception? = null
        val firstModel = models.firstOrNull()
        if (requestedModelId != null && firstModel != null && !firstModel.id.equals(requestedModelId, ignoreCase = true)) {
            onStatusUpdate("Auto-switched to ${AiModelHealthTracker.formatModelDisplayName(firstModel.id)}…")
        }
        models.forEachIndexed { index, named ->
            val isLast = index == models.lastIndex
            val timeoutMs = if (isLast && models.size == 2) FALLBACK_TIMEOUT_MS else perAttemptTimeout
            try {
                val result = withTimeout(timeoutMs) { block(named.model) }
                AiModelHealthTracker.recordSuccess(named.id)
                onModelResolved(named.id)
                return result
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                AiModelHealthTracker.recordFailure(named.id, AiModelHealthTracker.FailureKind.TIMED_OUT)
                lastError = e
                if (isLast) throw e
                val nextName = AiModelHealthTracker.formatModelDisplayName(models[index + 1].id)
                onStatusUpdate("Timed out — switching to $nextName…")
                Log.w(TAG, "Model ${named.id} timed out after ${timeoutMs}ms; failing over to $nextName", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val kind = classifyFailureKind(e)
                if (kind != null) {
                    AiModelHealthTracker.recordFailure(named.id, kind)
                }
                if (isLast || !isTransientAiFailure(e)) {
                    throw e
                }
                lastError = e
                val nextName = AiModelHealthTracker.formatModelDisplayName(models[index + 1].id)
                val reason = kind?.userLabel ?: "Model busy"
                onStatusUpdate("$reason — switching to $nextName…")
                Log.w(TAG, "Model ${named.id} failed ($reason: ${e.message}); failing over to $nextName", e)
            }
        }
        throw lastError ?: IllegalStateException("All AI model attempts failed.")
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel = primaryModel,
        fallback: GenerativeModel = fallbackModel,
        block: suspend (GenerativeModel) -> T
    ): T = runWithNamedFallbackChain(
        models = listOf(
            NamedModel(AiModelOption.GEMINI_4_HYDROGEN.id, primary),
            NamedModel(AiModelOption.GEMINI_3_5_FLASH_LITE.id, fallback)
        ),
        block = block
    )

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
        if (cleanText.isEmpty()) {
            onProgress(1f, "Ready")
            return DocumentAiSummary(
                documentType = "Scanned document",
                clientOrParty = "Run OCR first",
                keywords = listOf("OCR needed", "Ready for AI"),
                mainObjective = "Run OCR or upload the document file to analyze its content with AI.",
                importantDates = emptyList(),
                namesAndOrganizations = emptyList(),
                notes = "No extracted text found yet for $documentName. Run OCR first for instant structured analysis.",
                summaryParagraph = "No extracted text is attached to \"$documentName\" yet. Tap Run OCR below or upload a PDF or Office file directly.",
                isPlaceholderMode = false
            )
        }

        val prompt = buildString {
            appendLine("You are M-Scan's document analyst. Analyze this document thoroughly in clear plain language (no emojis).")
            appendLine("Preserve Khmer or English names and dates accurately.")
            appendLine("Document name: $documentName")
            appendLine("Extracted text:")
            appendLine(cleanText.take(16_000))
        }

        onProgress(0.28f, "Sending document to Gemini AI...")
        val jsonString = runWithFallback(
            primary = primarySummaryModel,
            fallback = fallbackSummaryModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val pct = AiProgressMath.streamProgress(
                        base = 0.44f,
                        maxCap = 0.90f,
                        charsReceived = buffer.length,
                        expectedChars = 1100
                    )
                    onProgress(pct, "Generating summary & keywords...")
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty summary.")
        }

        onProgress(0.95f, "Structuring insights...")
        val obj = JSONObject(jsonString)
        val keywords = jsonArrayToList(obj.optJSONArray("keywords"))
        val dates = jsonArrayToList(obj.optJSONArray("importantDates"))
        val summaryParagraph = obj.optString("summaryParagraph").ifBlank { cleanText.take(220) }

        return DocumentAiSummary(
            documentType = obj.optString("documentType").ifBlank { "Document" },
            clientOrParty = obj.optString("clientOrParty").ifBlank { "Not specified" },
            keywords = keywords.ifEmpty { listOf("Document", "Summary") },
            mainObjective = summaryParagraph,
            importantDates = dates,
            namesAndOrganizations = emptyList(),
            notes = obj.optString("notes").ifBlank { "Analyzed with Gemini AI." },
            summaryParagraph = summaryParagraph,
            isPlaceholderMode = false
        )
    }

    override suspend fun askQuestion(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String
    ): String = askQuestionStreaming(
        documentName = documentName,
        extractedText = extractedText,
        history = history,
        question = question,
        onChunk = {}
    )

    suspend fun askQuestionStreaming(
        documentName: String,
        extractedText: String,
        history: List<AiChatMessage>,
        question: String,
        modelOption: AiModelOption = AiModelOption.GEMINI_3_8_FLASH,
        deepThinking: Boolean = false,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String {
        ensureFirebaseInitialized()
        val modelChain = buildModelFailoverChain(modelOption, deepThinking)
        val chatHistory = buildList<Content> {
            val systemContext = buildString {
                appendLine("You are M-Scan's document assistant. Answer concisely in clear plain text with no emojis.")
                appendLine("Support both Khmer (ភាសាខ្មែរ) and English naturally based on the user's question.")
                if (deepThinking) {
                    appendLine("Deep mode is enabled: check dates, numbers, and subtle details carefully before answering.")
                }
                appendLine("Document name: $documentName")
                if (extractedText.isBlank()) {
                    appendLine("Document text: [No OCR text extracted yet. Mention running OCR if exact wording is needed.]")
                } else {
                    appendLine("Document text:")
                    appendLine(extractedText.take(18_000))
                }
            }
            add(content("user") { text(systemContext) })
            add(content("model") { text("Understood. I have reviewed \"$documentName\" and am ready to answer your questions.") })
            history.takeLast(8).forEach { msg ->
                add(content(if (msg.isUser) "user" else "model") { text(msg.text) })
            }
        }

        val reply = runWithNamedFallbackChain(
            models = modelChain,
            requestedModelId = modelOption.id,
            onStatusUpdate = onStatusUpdate,
            onModelResolved = onModelResolved
        ) { model ->
            val chat = model.startChat(history = chatHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(question).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }

        if (reply.isBlank()) {
            throw IllegalStateException("AI returned an empty answer. Try rephrasing your question.")
        }
        return reply
    }

    /**
     * Analyzes an uploaded PDF, DOCX, XLSX, PPTX, TXT, CSV, or image using Firebase AI Logic.
     */
    suspend fun analyzeUploadedFile(
        payload: UploadedDocumentPayload,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): UploadedFileAnalysis {
        onProgress(0.42f, "Sending ${payload.fileName} to Gemini AI...")
        val requestContent = buildFilePromptContent(
            payload = payload,
            instruction = buildString {
                appendLine("Analyze the uploaded file \"${payload.fileName}\" thoroughly.")
                appendLine("Extract a clear summary, key takeaways, structured facts/numbers/table highlights, important dates, and actionable notes.")
                appendLine("Respond in clear plain language without emojis. Preserve Khmer or English terms accurately.")
            }
        )

        val jsonString = runWithFallback(
            primary = primaryFileAnalysisModel,
            fallback = fallbackFileAnalysisModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(requestContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val pct = AiProgressMath.streamProgress(
                        base = 0.52f,
                        maxCap = 0.90f,
                        charsReceived = buffer.length,
                        expectedChars = 1500
                    )
                    onProgress(pct, "Analyzing takeaways & key figures...")
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("AI returned an empty analysis for ${payload.fileName}.")
        }

        onProgress(0.95f, "Formatting structured report...")
        val obj = JSONObject(jsonString)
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
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String {
        ensureFirebaseInitialized()
        val modelChain = buildModelFailoverChain(modelOption, deepThinking)
        val promptContent = buildFilePromptContent(
            payload = payload,
            instruction = buildString {
                appendLine("You are M-Scan's document assistant answering a question about the uploaded file \"${payload.fileName}\".")
                appendLine("Answer clearly and accurately grounded in the file content (plain text, no emojis). Support Khmer and English.")
                if (deepThinking) {
                    appendLine("Deep mode is enabled: verify every detail, figure, and clause thoroughly before answering.")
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
        )

        val reply = runWithNamedFallbackChain(
            models = modelChain,
            requestedModelId = modelOption.id,
            onStatusUpdate = onStatusUpdate,
            onModelResolved = onModelResolved
        ) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(promptContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }

        if (reply.isBlank()) {
            throw IllegalStateException("AI returned an empty response. Try asking a more specific question.")
        }
        return reply
    }

    /**
     * Multimodal speech/audio transcription via Firebase AI Logic (Khmer & English default).
     */
    suspend fun transcribeAudioStreaming(
        audioBytes: ByteArray,
        mimeType: String,
        languageHint: String = "Khmer (ភាសាខ្មែរ) and English",
        onProgress: (Float, String) -> Unit = { _, _ -> },
        onChunk: (String) -> Unit
    ): String {
        if (audioBytes.isEmpty()) {
            throw IllegalArgumentException("Audio recording is empty.")
        }
        if (audioBytes.size.toLong() > OfficeFileExtractor.MAX_FILE_BYTES) {
            throw IllegalArgumentException("Audio file exceeds the 20 MB limit.")
        }

        onProgress(0.32f, "Uploading audio to Gemini AI...")
        val prompt = content {
            inlineData(audioBytes, mimeType)
            text(
                buildString {
                    append("Transcribe this audio verbatim with high accuracy. ")
                    append("Primary language hint: $languageHint. ")
                    append("Preserve exact Khmer Unicode script (ភាសាខ្មែរ) and English words without translating them. ")
                    append("Use clean paragraph breaks for speaker or topic pauses. ")
                    append("Return ONLY the transcript text with no markdown fences, emojis, or extra commentary.")
                }
            )
        }

        val transcript = runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    val partial = accumulated.toString()
                    onChunk(partial)
                    val pct = AiProgressMath.streamProgress(
                        base = 0.40f,
                        maxCap = 0.94f,
                        charsReceived = partial.length,
                        expectedChars = 900
                    )
                    onProgress(pct, "Transcribing speech...")
                }
            }
            accumulated.toString().trim()
        }

        if (transcript.isBlank()) {
            throw IllegalStateException("No speech was detected in the audio.")
        }
        onProgress(0.98f, "Finalizing transcript...")
        return transcript
    }

    /**
     * Zero-key Khmer & bilingual Vision OCR powered by Firebase AI Logic.
     */
    override suspend fun extractTextFromImage(
        jpegBytes: ByteArray,
        languageHint: String
    ): String {
        val prompt = content {
            inlineData(jpegBytes, "image/jpeg")
            text(
                buildString {
                    append("Transcribe ALL visible text in this scanned document image verbatim with high accuracy. ")
                    append("Preserve original scripts exactly (especially $languageHint, Khmer Unicode ភាសាខ្មែរ, English, numbers, punctuation, bullets, and line breaks). ")
                    append("Do not translate, do not summarize, do not add markdown fences or commentary. Return ONLY the extracted text.")
                }
            )
        }

        val extracted = runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                }
            }
            accumulated.toString().trim()
        }

        if (extracted.isBlank()) {
            throw IllegalStateException("No readable text was detected in this page.")
        }
        return extracted
    }

    private fun createSearchResearchModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                maxOutputTokens = 8192
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = listOf(Tool.googleSearch())
        )

    private val primarySearchResearchModel by lazy {
        createSearchResearchModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackSearchResearchModel by lazy {
        createSearchResearchModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val fastLiveSegmentGeneralModel by lazy {
        createFastGeneralModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, maxTokens = 320)
    }

    private val fallbackLiveSegmentGeneralModel by lazy {
        createFastGeneralModel("gemini-4-hydrogen", ThinkingLevel.LOW, maxTokens = 320)
    }

    private val fastCaptionGeneralModel by lazy {
        createFastGeneralModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, maxTokens = 256)
    }

    private val fallbackCaptionGeneralModel by lazy {
        createFastGeneralModel("gemini-4-hydrogen", ThinkingLevel.LOW, maxTokens = 256)
    }

    /**
     * Multi-step Search-Grounded Research via Firebase AI Logic (`Tool.googleSearch()`),
     * automatically falling back to standard synthesis if Search grounding isn't enabled on tier.
     */
    suspend fun runGroundedResearch(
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
            appendLine("4. Use clean plain text with clear headings and bullet points (no markdown tables that break on narrow screens, no emojis). Support Khmer or English naturally if requested.")
        }

        val citations = LinkedHashMap<String, ResearchCitation>()
        val reportBuffer = StringBuilder()

        suspend fun runResearchWithModels(primary: GenerativeModel, fallback: GenerativeModel) {
            runWithFallback(primary = primary, fallback = fallback) { model ->
                reportBuffer.clear()
                var movedToSynthesis = false
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        reportBuffer.append(delta)
                        if (!movedToSynthesis && reportBuffer.length > 180) {
                            movedToSynthesis = true
                        }
                        val pct = AiProgressMath.streamProgress(
                            base = 0.28f,
                            maxCap = 0.93f,
                            charsReceived = reportBuffer.length,
                            expectedChars = 3200
                        )
                        val phaseIdx = if (movedToSynthesis) 2 else 1
                        val label = if (movedToSynthesis) {
                            "Synthesizing comprehensive report..."
                        } else {
                            "Searching web sources & verifying facts..."
                        }
                        onProgress(phaseIdx, label, elapsed(), pct)
                    }
                    chunk.candidates.forEach { candidate ->
                        candidate.groundingMetadata?.groundingChunks?.forEach { gChunk ->
                            val web = gChunk.web
                            val uri = web?.uri?.trim().orEmpty()
                            if (uri.startsWith("http") && uri !in citations) {
                                val title = web?.title?.trim().orEmpty()
                                    .ifBlank { web?.domain?.trim().orEmpty() }
                                    .ifBlank { domainOf(uri) }
                                citations[uri] = ResearchCitation(title = title, url = uri)
                            }
                        }
                    }
                }
            }
        }

        var usedSearchGrounding = true
        try {
            runResearchWithModels(primarySearchResearchModel, fallbackSearchResearchModel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Google Search tool failed (${e.message}); falling back to standard Gemini synthesis", e)
            usedSearchGrounding = false
            onProgress(2, "Synthesizing research brief...", elapsed(), 0.45f)
            runResearchWithModels(primaryModel, fallbackModel)
        }

        val reportText = reportBuffer.toString().trim()
        if (reportText.isBlank()) {
            throw IllegalStateException("Research returned an empty report. Please try again.")
        }

        onProgress(2, "Collecting verified citations...", elapsed(), 0.96f)
        MARKDOWN_LINK_REGEX.findAll(reportText).forEach { match ->
            val title = match.groupValues[1].trim()
            val url = match.groupValues[2].trim()
            if (url.startsWith("http") && url !in citations) {
                citations[url] = ResearchCitation(title.ifBlank { domainOf(url) }, url)
            }
        }
        BARE_URL_REGEX.findAll(reportText).forEach { match ->
            val url = match.value.trimEnd('.', ',', ')', ']', ';')
            if (url !in citations) {
                citations[url] = ResearchCitation(domainOf(url), url)
            }
        }

        onProgress(3, "Report ready", elapsed(), 1.0f)
        return DeepResearchResult(
            interactionId = "firebase-${System.currentTimeMillis()}",
            query = query,
            reportText = reportText,
            citations = citations.values.take(18),
            durationSeconds = elapsed().coerceAtLeast(1),
            engineLabel = if (usedSearchGrounding) "Search-Grounded Gemini" else "Gemini Research Synthesis"
        )
    }

    /**
     * Real-time VAD speech segment processor for Live Captions:
     * supports both `LiveSessionMode.TRANSLATE` (source caption + translation)
     * and `LiveSessionMode.AI_REPLY` (source caption + helpful conversational AI reply).
     * Streams partial caption and output text progressively as tokens arrive.
     */
    suspend fun processLiveAudioSegment(
        wavBytes: ByteArray,
        sourceLanguageName: String,
        targetLanguageName: String,
        mode: LiveSessionMode,
        recentTurns: List<Pair<String, String>> = emptyList(),
        onPartial: (sourceDraft: String, outputDraft: String) -> Unit = { _, _ -> }
    ): LiveAudioSegmentResult {
        val instruction = buildLiveSegmentPrompt(
            sourceLanguageName = sourceLanguageName,
            targetLanguageName = targetLanguageName,
            mode = mode,
            recentTurns = recentTurns
        )

        val prompt = content {
            inlineData(wavBytes, "audio/wav")
            text(instruction)
        }

        val raw = runWithFallback(
            primary = fastLiveSegmentGeneralModel,
            fallback = fallbackLiveSegmentGeneralModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    val parsed = parseLiveSegmentLines(buffer.toString())
                    if (parsed.hasSpeech) {
                        onPartial(parsed.sourceTranscript, parsed.outputText)
                    }
                }
            }
            buffer.toString()
        }

        return parseLiveSegmentLines(raw)
    }

    /**
     * Ultra-fast live segment captioning for continuous speech recording in Transcribe tab.
     */
    suspend fun transcribeLiveSegmentFast(
        wavBytes: ByteArray,
        languageHint: String
    ): String {
        val prompt = content {
            inlineData(wavBytes, "audio/wav")
            text(
                "Listen to this live microphone segment. Language hint: $languageHint. " +
                    "If there is only silence or background noise without clear speech, reply ONLY: NONE. " +
                    "Otherwise reply ONLY with the exact verbatim speech transcript preserving Khmer Unicode script (ភាសាខ្មែរ) and English words. " +
                    "No commentary, no emojis."
            )
        }
        val text = runWithFallback(
            primary = fastCaptionGeneralModel,
            fallback = fallbackCaptionGeneralModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString().trim()
        }
        if (text.isBlank() || text.equals("NONE", ignoreCase = true) || text.equals("\"NONE\"", ignoreCase = true)) {
            return ""
        }
        return text
    }

    /**
     * Generates a streaming AI reply directly from a live or uploaded audio transcript
     * (reply draft, summary, translation, action items, or custom question).
     */
    suspend fun replyToTranscriptStreaming(
        transcriptText: String,
        instruction: String,
        languageHint: String,
        onChunk: (String) -> Unit
    ): String {
        val prompt = buildString {
            appendLine("You are M-Scan's voice and transcript AI assistant. Respond clearly in plain text with no emojis.")
            appendLine("Language context: $languageHint. Preserve Khmer (ភាសាខ្មែរ) and English naturally.")
            appendLine()
            appendLine("Transcript:")
            appendLine(transcriptText.take(18_000))
            appendLine()
            appendLine("Request: $instruction")
        }

        val reply = runWithFallback { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
        if (reply.isBlank()) {
            throw IllegalStateException("AI returned an empty reply. Try asking again.")
        }
        return reply
    }

    suspend fun translateAudioTurn(
        wavBytes: ByteArray,
        sourceLanguageName: String,
        targetLanguageName: String
    ): Pair<String, String> {
        val res = processLiveAudioSegment(
            wavBytes = wavBytes,
            sourceLanguageName = sourceLanguageName,
            targetLanguageName = targetLanguageName,
            mode = LiveSessionMode.TRANSLATE
        )
        if (!res.hasSpeech || res.outputText.isBlank()) {
            throw IllegalStateException("No speech could be translated. Try speaking closer to the microphone.")
        }
        return res.sourceTranscript to res.outputText
    }

    suspend fun translateTextStreaming(
        text: String,
        sourceLanguageName: String,
        targetLanguageName: String,
        onChunk: (String) -> Unit
    ): String {
        ensureFirebaseInitialized()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val prompt = buildString {
            append("Translate the following text from $sourceLanguageName to $targetLanguageName. ")
            append("Preserve natural meaning, names, numbers, and script accurately (including Khmer Unicode). ")
            append("Return ONLY the translated text without quotes, labels, or explanations:\n\n")
            append(trimmed.take(6_000))
        }
        val fastTranslator = createFastGeneralModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, maxTokens = 1024)
        val fallbackTranslator = createFastGeneralModel("gemini-4-hydrogen", ThinkingLevel.LOW, maxTokens = 1024)
        return runWithFallback(primary = fastTranslator, fallback = fallbackTranslator) { model ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onChunk(accumulated.toString())
                }
            }
            accumulated.toString().trim()
        }
    }

    private fun domainOf(url: String): String =
        url.removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")

    private fun buildFilePromptContent(
        payload: UploadedDocumentPayload,
        instruction: String
    ): Content = content {
        val inline = payload.nativeInlineBytes
        if (inline != null) {
            inlineData(inline, payload.mimeType)
            text(instruction)
        } else {
            text(
                buildString {
                    appendLine(instruction)
                    appendLine()
                    appendLine("Extracted content from ${payload.fileName}:")
                    appendLine(payload.extractedOfficeText.orEmpty())
                }
            )
        }
    }

    private fun jsonArrayToList(array: org.json.JSONArray?): List<String> = buildList {
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optString(i).trim()
                if (item.isNotEmpty()) add(item)
            }
        }
    }

    companion object {
        private const val TAG = "FirebaseAiLogicRepo"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        const val FIREBASE_NOT_INIT_MESSAGE =
            "Firebase AI is not initialized in this build. Open Settings to add a Gemini API key, or reinstall the signed release."

        fun isSettingsRecoverableError(error: Throwable): Boolean {
            val raw = (error.message.orEmpty() + " " + error.cause?.message.orEmpty()).lowercase()
            return "default firebaseapp is not initialized" in raw ||
                "firebase ai is not initialized" in raw ||
                "app check" in raw ||
                "token is invalid" in raw ||
                "api key" in raw ||
                "403" in raw ||
                "401" in raw
        }

        fun formatFriendlyAiError(error: Throwable): String {
            val raw = error.message.orEmpty()
            val lower = (raw + " " + error.cause?.message.orEmpty()).lowercase()
            return when {
                "default firebaseapp is not initialized" in lower || "firebase ai is not initialized" in lower ->
                    FIREBASE_NOT_INIT_MESSAGE
                "app check" in lower || "token is invalid" in lower ->
                    "Firebase App Check rejected this build's token (common on sideloaded or custom-signed APKs). Tap Open Settings to add your own Gemini API key token so Gemini works immediately."
                error is TimeoutCancellationException || "timed out" in lower || "timeout" in lower ->
                    "Gemini AI timed out. Check your internet connection and try again."
                raw.isNotBlank() -> raw
                else -> "Unable to reach Gemini AI right now. Please try again."
            }
        }

        fun classifyFailureKind(error: Throwable): AiModelHealthTracker.FailureKind? {
            if (error is QuotaExceededException) return AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED
            if (error is RequestTimeoutException || error is TimeoutCancellationException) {
                return AiModelHealthTracker.FailureKind.TIMED_OUT
            }
            val combined = (error.message.orEmpty() + " " + error.cause?.message.orEmpty()).lowercase()
            return when {
                "quota" in combined || "429" in combined || "resource_exhausted" in combined ||
                    "resource exhausted" in combined || "rate limit" in combined || "too many requests" in combined ->
                    AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED
                "token limit" in combined || "context length" in combined || "exceeds the maximum" in combined ->
                    AiModelHealthTracker.FailureKind.TOKEN_LIMIT
                "timed out" in combined || "timeout" in combined || "deadline exceeded" in combined ||
                    "503" in combined || "504" in combined || "overloaded" in combined ->
                    AiModelHealthTracker.FailureKind.TIMED_OUT
                "not found" in combined || "404" in combined || "unsupported model" in combined ->
                    AiModelHealthTracker.FailureKind.UNAVAILABLE
                else -> null
            }
        }

        fun isTransientAiFailure(error: Throwable): Boolean {
            if (error is RequestTimeoutException || error is QuotaExceededException || error is TimeoutCancellationException) {
                return true
            }
            val combined = (error.message.orEmpty() + " " + error.cause?.message.orEmpty()).lowercase()
            if ("app check" in combined ||
                "token is invalid" in combined ||
                "api key" in combined ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combined)
            ) {
                return false
            }
            return error is ServerException ||
                TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(combined) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in combined }
        }

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:404|429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]{1,120})]\((https?://[^\s)]+)\)""")
        private val BARE_URL_REGEX = Regex("""https?://[^\s)\]>"]+""")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "spikes in demand",
            "try again later",
            "temporarily",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
            "timed out",
            "timeout",
            "token limit",
            "context length",
            "not found"
        )
    }
}
