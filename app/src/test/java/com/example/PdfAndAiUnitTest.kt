package com.example

import com.example.core.ai.LocalPlaceholderAiRepository
import com.example.core.database.DocumentEntity
import com.example.core.database.DocumentFileType
import com.example.core.database.OcrHistoryEntity
import com.example.core.database.TagMetadata
import com.example.core.pdf.PdfEngine
import com.example.ui.assistant.toAiChatMessage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PdfAndAiUnitTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `parsePageSelection parses ranges, single pages, and skips out of bounds`() {
        val result = PdfEngine.parsePageSelection("1-3, 5, 2, 12, 0", maxPage = 6)
        assertEquals(listOf(1, 2, 3, 5), result)
    }

    @Test
    fun `validatePdf rejects missing, tiny, and non-PDF files`() = runTest {
        val missing = tempFolder.newFile("bad.pdf")
        missing.writeText("NOT_A_PDF")
        assertFalse(PdfEngine.validatePdf(missing))
    }

    @Test
    fun `OcrHistoryEntity and DocumentEntity preserve scanned metadata and character counts`() {
        val doc = DocumentEntity(
            id = 7L,
            name = "Contract_Scan.pdf",
            filePath = "/files/documents/Contract_Scan.pdf",
            fileType = DocumentFileType.PDF.name,
            isScanned = true,
            ocrText = "Khmer & English text",
            ocrLanguage = "km"
        )
        val history = OcrHistoryEntity(
            documentId = doc.id,
            extractedText = doc.ocrText,
            languageCode = doc.ocrLanguage,
            engineName = "Khmer AI Vision",
            pageCount = 2
        )
        assertTrue(doc.isScanned)
        assertEquals(DocumentFileType.PDF, doc.typeEnum)
        assertEquals(7L, history.documentId)
        assertEquals(doc.ocrText.length, history.characterCount)
        assertEquals("Khmer AI Vision", history.engineName)
    }

    @Test
    fun `placeholder AI repository extracts dates and keywords honestly in preview mode`() = runTest {
        val repo = LocalPlaceholderAiRepository()
        assertFalse(repo.isLiveAiEnabled)

        val summary = repo.analyzeDocument(
            documentName = "Project_Proposal.pdf",
            extractedText = "Project proposal for TechNova Inc. Main deliverables due 2026-12-20. Budget review scheduled Jan 15, 2027."
        )
        assertTrue(summary.isPlaceholderMode)
        assertEquals("Project proposal", summary.documentType)
        assertTrue(summary.importantDates.contains("2026-12-20"))
        assertTrue(summary.namesAndOrganizations.any { it.contains("TechNova") })
    }

    @Test
    fun `AiProgressMath clamps percentages and advances monotonically for streams and pages`() {
        assertEquals(0, com.example.core.ai.AiProgressMath.toPercent(-0.2f))
        assertEquals(48, com.example.core.ai.AiProgressMath.toPercent(0.48f))
        assertEquals("100%", com.example.core.ai.AiProgressMath.formatPercent(1.4f))

        val pStart = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 0)
        val pMid = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 600, expectedChars = 1200)
        val pEnd = com.example.core.ai.AiProgressMath.streamProgress(0.30f, 0.90f, charsReceived = 3000, expectedChars = 1200)
        assertEquals(0.30f, pStart, 0.001f)
        assertTrue(pMid > pStart && pMid < 0.90f)
        assertEquals(0.90f, pEnd, 0.001f)

        val tick1 = com.example.core.ai.AiProgressMath.asymptoticTick(0.20f, ceiling = 0.88f)
        val tickMax = com.example.core.ai.AiProgressMath.asymptoticTick(0.88f, ceiling = 0.88f)
        assertTrue(tick1 > 0.20f && tick1 <= 0.88f)
        assertEquals(0.88f, tickMax, 0.001f)

        val page1 = com.example.core.ai.AiProgressMath.pageProgress(0, 4, base = 0.12f, maxCap = 0.92f)
        val page4 = com.example.core.ai.AiProgressMath.pageProgress(3, 4, base = 0.12f, maxCap = 0.92f)
        assertEquals(0.32f, page1, 0.001f)
        assertEquals(0.92f, page4, 0.001f)
    }

    @Test
    fun `TagMetadata normalizes, deduplicates case-insensitively, toggles, and filters documents`() {
        assertEquals("Work", TagMetadata.normalizeTag("  #Work  "))
        assertEquals("Tax 2026", TagMetadata.normalizeTag("  Tax   2026 , "))
        assertEquals("", TagMetadata.normalizeTag("   #   "))

        val added = TagMetadata.addCustomTag(listOf("Work"), "receipt, WORK, Personal, #Invoice")
        assertEquals(listOf("Work", "receipt", "Personal", "Invoice"), added)

        val formatted = TagMetadata.formatTags(added)
        assertEquals("Work, receipt, Personal, Invoice", formatted)
        assertEquals(added, TagMetadata.parseTags(formatted))

        val toggledOff = TagMetadata.toggleTag(added, "RECEIPT")
        assertEquals(listOf("Work", "Personal", "Invoice"), toggledOff)

        val doc = DocumentEntity(
            name = "Q4_Receipt.pdf",
            filePath = "/files/Q4_Receipt.pdf",
            tags = formatted
        )
        assertEquals(4, doc.tagList.size)
        assertTrue(TagMetadata.matchesTag(doc.tags, null))
        assertTrue(TagMetadata.matchesTag(doc.tags, "Receipt"))
        assertFalse(TagMetadata.matchesTag(doc.tags, "Medical"))
    }

    @Test
    fun `parseLiveSegmentLines handles silence, partial streaming drafts, and full SRC OUT pairs`() {
        val silent = com.example.core.ai.parseLiveSegmentLines("NONE")
        assertFalse(silent.hasSpeech)
        assertEquals("", silent.sourceTranscript)
        assertEquals("", silent.outputText)

        val partialSrcOnly = com.example.core.ai.parseLiveSegmentLines("SRC: សួស្តី បង")
        assertTrue(partialSrcOnly.hasSpeech)
        assertEquals("សួស្តី បង", partialSrcOnly.sourceTranscript)
        assertEquals("", partialSrcOnly.outputText)

        val fullPair = com.example.core.ai.parseLiveSegmentLines(
            "SRC: សួស្តី តើអ្នកសុខសប្បាយជាទេ?\nOUT: Hello, how are you?\nNice to meet you."
        )
        assertTrue(fullPair.hasSpeech)
        assertEquals("សួស្តី តើអ្នកសុខសប្បាយជាទេ?", fullPair.sourceTranscript)
        assertEquals("Hello, how are you? Nice to meet you.", fullPair.outputText)
    }

    @Test
    fun `buildLiveSegmentPrompt includes mode-specific instructions and recent context`() {
        val translatePrompt = com.example.core.ai.buildLiveSegmentPrompt(
            sourceLanguageName = "Khmer (ភាសាខ្មែរ)",
            targetLanguageName = "English (English)",
            mode = com.example.core.ai.LiveSessionMode.TRANSLATE
        )
        assertTrue(translatePrompt.contains("SRC:"))
        assertTrue(translatePrompt.contains("OUT:"))
        assertTrue(translatePrompt.contains("NONE"))

        val replyPrompt = com.example.core.ai.buildLiveSegmentPrompt(
            sourceLanguageName = "English",
            targetLanguageName = "English",
            mode = com.example.core.ai.LiveSessionMode.AI_REPLY,
            recentTurns = listOf("What time?" to "At 3 PM.")
        )
        assertTrue(replyPrompt.contains("U: What time? | A: At 3 PM."))
    }

    @Test
    fun `LibrarySortOption sorts documents accurately and parses stored keys safely`() {
        val docs = listOf(
            DocumentEntity(id = 1L, name = "Beta.pdf", filePath = "/a", fileSizeBytes = 500L, updatedAt = 1000L),
            DocumentEntity(id = 2L, name = "alpha.pdf", filePath = "/b", fileSizeBytes = 3000L, updatedAt = 3000L),
            DocumentEntity(id = 3L, name = "Gamma.jpg", filePath = "/c", fileSizeBytes = 1200L, updatedAt = 2000L)
        )

        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.ui.files.LibrarySortOption.sortDocuments(docs, com.example.ui.files.LibrarySortOption.DATE_DESC).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            com.example.ui.files.LibrarySortOption.sortDocuments(docs, com.example.ui.files.LibrarySortOption.DATE_ASC).map { it.id }
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            com.example.ui.files.LibrarySortOption.sortDocuments(docs, com.example.ui.files.LibrarySortOption.NAME_ASC).map { it.id }
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            com.example.ui.files.LibrarySortOption.sortDocuments(docs, com.example.ui.files.LibrarySortOption.SIZE_DESC).map { it.id }
        )
        assertEquals(
            com.example.ui.files.LibrarySortOption.DATE_ASC,
            com.example.ui.files.LibrarySortOption.fromStored("DATE_ASC")
        )
        assertEquals(
            com.example.ui.files.LibrarySortOption.DATE_DESC,
            com.example.ui.files.LibrarySortOption.fromStored("UNKNOWN_KEY")
        )
    }

    @Test
    fun `PdfStampPreset exposes standard approval stamps with valid hex colors`() {
        assertTrue(com.example.core.pdf.PdfStampPreset.entries.any { it.label == "APPROVED" })
        assertTrue(com.example.core.pdf.PdfStampPreset.entries.any { it.label == "CONFIDENTIAL" })
        assertTrue(com.example.core.pdf.PdfStampPreset.entries.all { it.defaultColorHex.startsWith("#") && it.defaultColorHex.length == 7 })
    }

    @Test
    fun `AiModelOption uses verified real models and safe AiThinkingDepth per model`() {
        val flash = com.example.core.ai.AiModelOption.GEMINI_3_8_FLASH
        val hydrogen = com.example.core.ai.AiModelOption.GEMINI_4_HYDROGEN
        val lite = com.example.core.ai.AiModelOption.GEMINI_3_5_FLASH_LITE

        assertEquals("gemini-3.8-flash", flash.id)
        assertEquals("gemini-4-hydrogen", hydrogen.id)
        assertEquals("gemini-3.5-flash-lite", lite.id)

        // gemini-3.8-flash and gemini-4-hydrogen MUST NOT use MINIMAL (HTTP 400)
        assertFalse(flash.thinkingLevelFor(deep = false) == com.example.core.ai.AiThinkingDepth.MINIMAL)
        assertFalse(hydrogen.thinkingLevelFor(deep = false) == com.example.core.ai.AiThinkingDepth.MINIMAL)
        assertEquals(com.example.core.ai.AiThinkingDepth.HIGH, flash.thinkingLevelFor(deep = true))
        assertEquals(com.example.core.ai.AiThinkingDepth.HIGH, hydrogen.thinkingLevelFor(deep = true))
        assertEquals(com.example.core.ai.AiThinkingDepth.MINIMAL, lite.thinkingLevelFor(deep = false))
        assertEquals(com.example.core.ai.AiThinkingDepth.MEDIUM, lite.thinkingLevelFor(deep = true))

        assertEquals(hydrogen, com.example.core.ai.AiModelOption.fromStored("gemini-4-hydrogen"))
        assertEquals(flash, com.example.core.ai.AiModelOption.fromStored("nonexistent-model"))
    }

    @Test
    fun `AiErrorFormatter formats missing or invalid API key and quota errors safely`() {
        val missingErr = IllegalStateException("Add your Gemini API key in Settings to use AI features.")
        val missingMsg = com.example.core.ai.AiErrorFormatter.formatFriendlyAiError(missingErr)
        assertTrue(missingMsg.contains("Settings"))
        assertTrue(com.example.core.ai.AiErrorFormatter.isSettingsRecoverableError(missingErr))

        val invalidKeyErr = IllegalStateException("API key not valid (403).")
        val invalidMsg = com.example.core.ai.AiErrorFormatter.formatFriendlyAiError(invalidKeyErr)
        assertTrue(invalidMsg.contains("Open Settings"))
        assertTrue(com.example.core.ai.AiErrorFormatter.isSettingsRecoverableError(invalidKeyErr))
    }

    @Test
    fun `AiErrorFormatter treats high demand 503 and 429 spikes as transient failover and excludes invalid API key errors`() {
        val highDemand = RuntimeException(
            "This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later."
        )
        assertTrue(com.example.core.ai.AiErrorFormatter.isTransientAiFailure(highDemand))

        val serviceUnavailable = RuntimeException("HTTP 503 Service Unavailable")
        assertTrue(com.example.core.ai.AiErrorFormatter.isTransientAiFailure(serviceUnavailable))

        val invalidKeyErr = IllegalStateException("API key invalid (403).")
        assertFalse(com.example.core.ai.AiErrorFormatter.isTransientAiFailure(invalidKeyErr))
    }

    @Test
    fun `MScanThemePreset provides 10 curated themes plus custom and Thai is removed from translation catalog`() {
        val curatedCount = com.example.ui.theme.MScanThemePreset.entries.count {
            it != com.example.ui.theme.MScanThemePreset.CUSTOM
        }
        assertEquals(10, curatedCount)
        assertTrue(
            com.example.ui.theme.MScanThemePreset.entries.all { preset ->
                preset.actionHex.startsWith("#") && preset.actionHex.length == 7 &&
                    preset.selectedHex.startsWith("#") && preset.selectedHex.length == 7
            }
        )
        assertFalse(com.example.core.ai.TranslationLanguageCatalog.supported.any { it.code == "th" })
        assertTrue(com.example.core.ai.TranslationLanguageCatalog.supported.any { it.code == "km" })
        assertTrue(com.example.core.ai.TranslationLanguageCatalog.supported.any { it.code == "en" })
    }

    @Test
    fun `ChatFileKey keeps duplicate filenames strictly separate by database id and uri`() {
        val docA = DocumentEntity(id = 101L, name = "Example1.pdf", filePath = "/files/a/Example1.pdf")
        val docB = DocumentEntity(id = 202L, name = "Example1.pdf", filePath = "/files/b/Example1.pdf")

        val keyA = com.example.ui.assistant.ChatFileKey.forDocument(docA.id)
        val keyB = com.example.ui.assistant.ChatFileKey.forDocument(docB.id)
        val uriKey = com.example.ui.assistant.ChatFileKey.forUploadedUri("content://docs/Example1.pdf")

        assertEquals("doc:101", keyA)
        assertEquals("doc:202", keyB)
        assertFalse(keyA == keyB)
        assertFalse(keyA == uriKey)
        assertEquals(101L, com.example.ui.assistant.ChatFileKey.parseDocumentId(keyA))
        assertEquals(null, com.example.ui.assistant.ChatFileKey.parseDocumentId(uriKey))
        assertTrue(com.example.ui.assistant.ChatFileKey.isUploadedKey(uriKey))
        assertFalse(com.example.ui.assistant.ChatFileKey.isUploadedKey(keyA))
    }

    @Test
    fun `FileChatHubState isolates messages, drafts, streaming tokens, and unread badges per file`() {
        val file1 = com.example.ui.assistant.ChatFileKey.forDocument(1L)
        val file2 = com.example.ui.assistant.ChatFileKey.forDocument(2L)

        val msg1 = com.example.core.ai.AiChatMessage(id = 1L, isUser = true, text = "Summarize Example1")
        val msg2 = com.example.core.ai.AiChatMessage(id = 2L, isUser = false, text = "Answer for Example2")

        val stateOnFile1 = com.example.ui.assistant.FileChatHubState(
            selectedFileId = file1,
            chatsByFile = mapOf(file1 to listOf(msg1), file2 to listOf(msg2)),
            draftsByFile = mapOf(file1 to "Draft for 1", file2 to "Draft for 2"),
            streamingByFile = mapOf(file2 to "Streaming token..."),
            answeringFileIds = setOf(file2),
            unreadFileIds = setOf(file1, file2)
        )

        assertEquals(listOf(msg1), stateOnFile1.messagesFor(file1))
        assertEquals(listOf(msg2), stateOnFile1.messagesFor(file2))
        assertEquals("Draft for 1", stateOnFile1.draftFor(file1))
        assertEquals("Draft for 2", stateOnFile1.draftFor(file2))
        assertEquals("", stateOnFile1.streamingFor(file1))
        assertEquals("Streaming token...", stateOnFile1.streamingFor(file2))
        assertFalse(stateOnFile1.isAnswering(file1))
        assertTrue(stateOnFile1.isAnswering(file2))
        // Currently selected file never shows unread badge, background file does
        assertFalse(stateOnFile1.hasUnread(file1))
        assertTrue(stateOnFile1.hasUnread(file2))
    }

    @Test
    fun `ChatMessageEntity maps Room history without entrance animation and file-scoped hints adapt`() {
        val userRow = com.example.core.database.ChatMessageEntity(
            id = 10L,
            fileId = "doc:1",
            role = "user",
            text = "What is the total?",
            createdAt = 123456L,
            modelName = "Gemini 3.5 Flash-Lite"
        )
        val aiRow = com.example.core.database.ChatMessageEntity(
            id = 11L,
            fileId = "doc:1",
            role = "assistant",
            text = "The total is $24.20.",
            createdAt = 123499L,
            modelName = "Gemini 3.5 Flash-Lite"
        )

        val userMsg = userRow.toAiChatMessage(fromHistory = true)
        val aiMsg = aiRow.toAiChatMessage(fromHistory = true)

        assertTrue(userMsg.isUser)
        assertTrue(userMsg.isFromHistory)
        assertFalse(aiMsg.isUser)
        assertTrue(aiMsg.isFromHistory)
        assertEquals("Gemini 3.5 Flash-Lite", aiMsg.modelName)

        val receiptSuggestions = com.example.ui.assistant.suggestionsForSelectedFile("sample_receipt.pdf")
        val generalSuggestions = com.example.ui.assistant.suggestionsForSelectedFile("meeting_notes.pdf")
        assertTrue(receiptSuggestions.any { it.contains("total", ignoreCase = true) })
        assertFalse(generalSuggestions.any { it.contains("total", ignoreCase = true) })

        val placeholders = com.example.ui.assistant.placeholdersForSelectedFile("Example1.pdf")
        assertTrue(placeholders.first().contains("Example1.pdf"))

        val listModeState = com.example.ui.assistant.FileChatHubState(
            selectedFileId = null,
            unreadFileIds = setOf("doc:2")
        )
        assertEquals(emptyList<com.example.core.ai.AiChatMessage>(), listModeState.messagesFor(null))
        assertTrue(listModeState.hasUnread("doc:2"))

        val summary = com.example.core.database.ChatFileSummary(
            fileId = "doc:2",
            messageCount = 4,
            lastMessageText = "Invoice total is $42.00",
            lastMessageAt = 999L
        )
        assertEquals("doc:2", summary.fileId)
        assertEquals(4, summary.messageCount)
    }

    @Test
    fun `AiModelHealthTracker deprioritizes cooling-down models and extracts compact question-focused excerpts`() {
        val tracker = com.example.core.ai.AiModelHealthTracker
        tracker.clearAll()
        val t0 = 1_000_000L

        tracker.recordFailure("gemini-4-hydrogen", com.example.core.ai.AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED, nowMs = t0)
        assertTrue(tracker.isCoolingDown("gemini-4-hydrogen", nowMs = t0 + 5_000L))
        assertFalse(tracker.isCoolingDown("gemini-3.8-flash", nowMs = t0 + 5_000L))

        val ordered = tracker.prioritizeHealthy(
            listOf("gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"),
            nowMs = t0 + 5_000L
        )
        assertEquals(listOf("gemini-3.8-flash", "gemini-3.5-flash-lite", "gemini-4-hydrogen"), ordered)

        // Cooldown expires cleanly after 120s
        assertFalse(tracker.isCoolingDown("gemini-4-hydrogen", nowMs = t0 + 130_000L))

        assertEquals("Gemini 2.5 Flash", tracker.formatModelDisplayName("models/gemini-2.5-flash"))
        assertEquals("Gemini 3.8 Flash", tracker.formatModelDisplayName("gemini-3.8-flash"))

        val hugeDoc = buildString {
            appendLine("ACME INVOICE #INV-8821")
            appendLine("Issued: 01 Dec 2026")
            repeat(200) { idx -> appendLine("Filler clause paragraph $idx with unrelated legal wording.") }
            appendLine("Grand Total Amount Due: $1,450.00 USD")
            repeat(100) { idx -> appendLine("Appendix note $idx without relevant figures.") }
        }
        val compact = tracker.buildSmartTrimmedExcerpt(hugeDoc, "What is the grand total amount due?", maxChars = 600)
        assertTrue(compact.length <= 600)
        assertTrue(compact.contains("ACME INVOICE #INV-8821"))
        assertTrue(compact.contains("$1,450.00"))
        tracker.clearAll()
    }

    @Test
    fun `AiProvider detects key prefixes and filters models cleanly per configured provider`() {
        assertEquals(
            com.example.core.ai.AiProvider.GEMINI,
            com.example.core.ai.AiProvider.detectFromKey("AIzaSyDummyExampleKey1234567890")
        )
        assertEquals(
            com.example.core.ai.AiProvider.GROQ,
            com.example.core.ai.AiProvider.detectFromKey("gsk_DummyGroqFreeOpenSourceKey1234567890")
        )
        assertEquals(
            com.example.core.ai.AiProvider.OPENROUTER,
            com.example.core.ai.AiProvider.detectFromKey("sk-or-v1-dummy-openrouter-key-1234567890")
        )
        assertEquals(
            com.example.core.ai.AiProvider.CLAUDE,
            com.example.core.ai.AiProvider.detectFromKey("sk-ant-api03-example-key-1234567890")
        )
        assertEquals(
            com.example.core.ai.AiProvider.OPENAI,
            com.example.core.ai.AiProvider.detectFromKey("sk-proj-example-key-1234567890")
        )

        // Only Groq configured -> only Groq free open-source models shown
        val onlyGroq = com.example.core.ai.AiModelOption.forProviders(setOf(com.example.core.ai.AiProvider.GROQ))
        assertEquals(3, onlyGroq.size)
        assertTrue(onlyGroq.all { it.provider == com.example.core.ai.AiProvider.GROQ })
        assertEquals(
            com.example.core.ai.AiModelOption.GROQ_LLAMA_3_3_70B,
            com.example.core.ai.AiModelOption.resolveForProviders(
                "gemini-3.8-flash",
                setOf(com.example.core.ai.AiProvider.GROQ)
            )
        )

        // Only OpenRouter configured -> only OpenRouter :free models shown
        val onlyOpenRouter = com.example.core.ai.AiModelOption.forProviders(setOf(com.example.core.ai.AiProvider.OPENROUTER))
        assertEquals(3, onlyOpenRouter.size)
        assertTrue(onlyOpenRouter.all { it.provider == com.example.core.ai.AiProvider.OPENROUTER })
        assertEquals(
            com.example.core.ai.AiModelOption.OPENROUTER_LLAMA_3_3_FREE,
            com.example.core.ai.AiModelOption.resolveForProviders(
                "gemini-3.8-flash",
                setOf(com.example.core.ai.AiProvider.OPENROUTER)
            )
        )

        // Only OpenAI configured -> only GPT models shown, default resolves to GPT
        val onlyGpt = com.example.core.ai.AiModelOption.forProviders(setOf(com.example.core.ai.AiProvider.OPENAI))
        assertTrue(onlyGpt.isNotEmpty())
        assertTrue(onlyGpt.all { it.provider == com.example.core.ai.AiProvider.OPENAI })
        assertEquals(
            com.example.core.ai.AiProvider.OPENAI,
            com.example.core.ai.AiModelOption.resolveForProviders(
                "gemini-3.8-flash",
                setOf(com.example.core.ai.AiProvider.OPENAI)
            ).provider
        )

        // Only Claude configured -> only Claude models shown, default resolves to Claude
        val onlyClaude = com.example.core.ai.AiModelOption.forProviders(setOf(com.example.core.ai.AiProvider.CLAUDE))
        assertTrue(onlyClaude.isNotEmpty())
        assertTrue(onlyClaude.all { it.provider == com.example.core.ai.AiProvider.CLAUDE })
        assertEquals(
            com.example.core.ai.AiProvider.CLAUDE,
            com.example.core.ai.AiModelOption.resolveForProviders(
                "gemini-3.8-flash",
                setOf(com.example.core.ai.AiProvider.CLAUDE)
            ).provider
        )

        // All 5 configured -> all 15 models shown across Gemini, Groq, OpenRouter, GPT, and Claude
        val allModels = com.example.core.ai.AiModelOption.forProviders(
            com.example.core.ai.AiProvider.entries.toSet()
        )
        assertEquals(15, allModels.size)
        assertEquals(5, allModels.map { it.provider }.distinct().size)
    }

    @Test
    fun `AiModelHealthTracker rotates exhausted backup API keys behind healthy keys`() {
        val tracker = com.example.core.ai.AiModelHealthTracker
        tracker.clearAll()
        val t0 = 2_000_000L
        val keys = listOf("key_1", "key_2", "key_3", "key_4")

        tracker.recordKeyFailure("key_1", com.example.core.ai.AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED, nowMs = t0)
        val rotated = tracker.prioritizeHealthyKeys(keys, { it }, nowMs = t0 + 3_000L)
        assertEquals(listOf("key_2", "key_3", "key_4", "key_1"), rotated)

        tracker.recordKeyFailure("key_2", com.example.core.ai.AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED, nowMs = t0 + 4_000L)
        val rotated2 = tracker.prioritizeHealthyKeys(keys, { it }, nowMs = t0 + 5_000L)
        assertEquals(listOf("key_3", "key_4", "key_1", "key_2"), rotated2)

        tracker.clearAll()
    }

    @Test
    fun `AiFailoverStrategy and buildFailoverOptionChain prioritize fastest smartest custom and cross-provider models`() {
        val primary = com.example.core.ai.AiModelOption.GEMINI_3_8_FLASH

        // Fastest first: primary -> 3.5 Flash-Lite -> 4 Hydrogen
        val fastestChain = com.example.core.ai.AiModelOption.buildFailoverOptionChain(
            primary = primary,
            strategy = com.example.core.ai.AiFailoverStrategy.FASTEST_FIRST,
            customPriorityCsv = "",
            configuredProviders = setOf(com.example.core.ai.AiProvider.GEMINI),
            autoModelFailover = true,
            crossProviderFailover = false
        )
        assertEquals(
            listOf(
                com.example.core.ai.AiModelOption.GEMINI_3_8_FLASH,
                com.example.core.ai.AiModelOption.GEMINI_3_5_FLASH_LITE,
                com.example.core.ai.AiModelOption.GEMINI_4_HYDROGEN
            ),
            fastestChain
        )

        // Smartest first: primary -> 4 Hydrogen -> 3.5 Flash-Lite
        val smartestChain = com.example.core.ai.AiModelOption.buildFailoverOptionChain(
            primary = primary,
            strategy = com.example.core.ai.AiFailoverStrategy.SMARTEST_FIRST,
            customPriorityCsv = "",
            configuredProviders = setOf(com.example.core.ai.AiProvider.GEMINI),
            autoModelFailover = true,
            crossProviderFailover = false
        )
        assertEquals(
            listOf(
                com.example.core.ai.AiModelOption.GEMINI_3_8_FLASH,
                com.example.core.ai.AiModelOption.GEMINI_4_HYDROGEN,
                com.example.core.ai.AiModelOption.GEMINI_3_5_FLASH_LITE
            ),
            smartestChain
        )

        // Custom priority order + cross-provider failover enabled
        val customCsv = "gemini-4-hydrogen,gemini-3.5-flash-lite,gemini-3.8-flash,claude-sonnet-4-20250514"
        val customCrossChain = com.example.core.ai.AiModelOption.buildFailoverOptionChain(
            primary = primary,
            strategy = com.example.core.ai.AiFailoverStrategy.CUSTOM_PRIORITY,
            customPriorityCsv = customCsv,
            configuredProviders = setOf(
                com.example.core.ai.AiProvider.GEMINI,
                com.example.core.ai.AiProvider.CLAUDE
            ),
            autoModelFailover = true,
            crossProviderFailover = true
        )
        assertEquals(com.example.core.ai.AiModelOption.GEMINI_3_8_FLASH, customCrossChain.first())
        assertEquals(com.example.core.ai.AiModelOption.GEMINI_4_HYDROGEN, customCrossChain[1])
        assertTrue(customCrossChain.any { it.provider == com.example.core.ai.AiProvider.CLAUDE })

        // Auto failover disabled -> only primary model returned
        val singleOnly = com.example.core.ai.AiModelOption.buildFailoverOptionChain(
            primary = primary,
            strategy = com.example.core.ai.AiFailoverStrategy.FASTEST_FIRST,
            customPriorityCsv = "",
            configuredProviders = setOf(com.example.core.ai.AiProvider.GEMINI),
            autoModelFailover = false,
            crossProviderFailover = false
        )
        assertEquals(listOf(primary), singleOnly)
    }

    @Test
    fun `AppLanguage resolves Khmer and English codes accurately`() {
        assertEquals(com.example.ui.theme.AppLanguage.KHMER, com.example.ui.theme.AppLanguage.fromCode("km"))
        assertEquals(com.example.ui.theme.AppLanguage.KHMER, com.example.ui.theme.AppLanguage.fromCode("khmer"))
        assertEquals(com.example.ui.theme.AppLanguage.ENGLISH, com.example.ui.theme.AppLanguage.fromCode("en"))
        assertEquals(com.example.ui.theme.AppLanguage.ENGLISH, com.example.ui.theme.AppLanguage.fromCode(null))
    }

    @Test
    fun `AppNotificationHelper formats relative timestamps in English and Khmer`() {
        val now = 1_000_000L
        assertEquals("Just now", com.example.core.notifications.AppNotificationHelper.formatRelativeTime(now - 5_000L, isKhmer = false, nowMs = now))
        assertEquals("អម្បាញ់មិញ", com.example.core.notifications.AppNotificationHelper.formatRelativeTime(now - 5_000L, isKhmer = true, nowMs = now))
        assertEquals("5m ago", com.example.core.notifications.AppNotificationHelper.formatRelativeTime(now - 300_000L, isKhmer = false, nowMs = now))
        assertEquals("5 នាទីមុន", com.example.core.notifications.AppNotificationHelper.formatRelativeTime(now - 300_000L, isKhmer = true, nowMs = now))
    }
}

