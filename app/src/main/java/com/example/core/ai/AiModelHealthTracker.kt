package com.example.core.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

/**
 * Tracks temporary per-model cooldowns whenever a Gemini model hits quota/token limits,
 * times out, or reports unavailability. Healthy models are automatically tried first so
 * subsequent messages skip exhausted or slow models without wasting 20-second waits.
 */
object AiModelHealthTracker {

    enum class FailureKind(val cooldownMs: Long, val userLabel: String) {
        QUOTA_EXHAUSTED(120_000L, "Quota limit"),
        TIMED_OUT(45_000L, "Timed out"),
        TOKEN_LIMIT(0L, "Too large"),
        UNAVAILABLE(600_000L, "Unavailable")
    }

    data class CooldownEntry(
        val modelId: String,
        val kind: FailureKind,
        val expiresAtMs: Long
    )

    private val cooldowns = ConcurrentHashMap<String, CooldownEntry>()
    private val _cooldownSnapshot = MutableStateFlow<Map<String, CooldownEntry>>(emptyMap())
    val cooldownSnapshot: StateFlow<Map<String, CooldownEntry>> = _cooldownSnapshot.asStateFlow()

    private val keyCooldowns = ConcurrentHashMap<String, CooldownEntry>()
    private val _keyCooldownSnapshot = MutableStateFlow<Map<String, CooldownEntry>>(emptyMap())
    val keyCooldownSnapshot: StateFlow<Map<String, CooldownEntry>> = _keyCooldownSnapshot.asStateFlow()

    fun recordFailure(modelId: String, kind: FailureKind, nowMs: Long = System.currentTimeMillis()) {
        val key = normalizeId(modelId)
        if (kind.cooldownMs <= 0L) return
        cooldowns[key] = CooldownEntry(
            modelId = key,
            kind = kind,
            expiresAtMs = nowMs + kind.cooldownMs
        )
        publishSnapshot(nowMs)
    }

    fun recordSuccess(modelId: String, nowMs: Long = System.currentTimeMillis()) {
        val key = normalizeId(modelId)
        if (cooldowns.remove(key) != null) {
            publishSnapshot(nowMs)
        }
    }

    fun isCoolingDown(modelId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val key = normalizeId(modelId)
        val entry = cooldowns[key] ?: return false
        if (entry.expiresAtMs <= nowMs) {
            cooldowns.remove(key)
            publishSnapshot(nowMs)
            return false
        }
        return true
    }

    fun remainingCooldownSeconds(modelId: String, nowMs: Long = System.currentTimeMillis()): Int {
        val key = normalizeId(modelId)
        val entry = cooldowns[key] ?: return 0
        val remainingMs = entry.expiresAtMs - nowMs
        if (remainingMs <= 0L) {
            cooldowns.remove(key)
            publishSnapshot(nowMs)
            return 0
        }
        return ceil(remainingMs / 1000.0).toInt().coerceAtLeast(1)
    }

    /**
     * Records a temporary cooldown on a specific API key (identified by its keyId)
     * when that key hits quota/rate limits, so backup keys rotate in immediately on subsequent calls.
     */
    fun recordKeyFailure(keyId: String, kind: FailureKind, nowMs: Long = System.currentTimeMillis()) {
        val clean = keyId.trim()
        if (clean.isEmpty() || kind.cooldownMs <= 0L) return
        keyCooldowns[clean] = CooldownEntry(
            modelId = clean,
            kind = kind,
            expiresAtMs = nowMs + kind.cooldownMs
        )
        publishKeySnapshot(nowMs)
    }

    fun recordKeySuccess(keyId: String, nowMs: Long = System.currentTimeMillis()) {
        val clean = keyId.trim()
        if (keyCooldowns.remove(clean) != null) {
            publishKeySnapshot(nowMs)
        }
    }

    fun isKeyCoolingDown(keyId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val clean = keyId.trim()
        val entry = keyCooldowns[clean] ?: return false
        if (entry.expiresAtMs <= nowMs) {
            keyCooldowns.remove(clean)
            publishKeySnapshot(nowMs)
            return false
        }
        return true
    }

    fun <T> prioritizeHealthyKeys(
        entries: List<T>,
        keyIdSelector: (T) -> String,
        nowMs: Long = System.currentTimeMillis()
    ): List<T> {
        val healthy = mutableListOf<T>()
        val cooling = mutableListOf<T>()
        for (entry in entries) {
            if (isKeyCoolingDown(keyIdSelector(entry), nowMs)) {
                cooling += entry
            } else {
                healthy += entry
            }
        }
        return healthy + cooling
    }

    /**
     * Reorders candidate model IDs so healthy (non-cooling-down) models are attempted first,
     * while preserving relative preference order within healthy and cooling-down groups.
     */
    fun prioritizeHealthy(
        candidates: List<String>,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        val distinct = candidates.map { normalizeId(it) }.distinct()
        val healthy = mutableListOf<String>()
        val cooling = mutableListOf<String>()
        for (id in distinct) {
            if (isCoolingDown(id, nowMs)) {
                cooling += id
            } else {
                healthy += id
            }
        }
        return healthy + cooling
    }

    fun clearAll() {
        cooldowns.clear()
        _cooldownSnapshot.value = emptyMap()
        keyCooldowns.clear()
        _keyCooldownSnapshot.value = emptyMap()
    }

    fun formatModelDisplayName(rawModelId: String): String {
        val parts = rawModelId.split(" · ", limit = 2)
        val clean = normalizeId(parts.first())
        val suffix = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val matched = AiModelOption.entries.firstOrNull { it.id.equals(clean, ignoreCase = true) }?.displayName
        val baseName = matched ?: clean
            .substringAfterLast('/')
            .removeSuffix(":free")
            .split("-")
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                if (part.firstOrNull()?.isDigit() == true) part
                else part.replaceFirstChar(Char::titlecase)
            }
            .ifBlank { rawModelId }
        return if (suffix != null) "$baseName · $suffix" else baseName
    }

    /**
     * Builds a compact, high-signal document excerpt focused on the user's question so a fast
     * rescue retry can still answer accurately when full-document requests time out or exceed tokens.
     */
    fun buildSmartTrimmedExcerpt(
        fullText: String,
        question: String,
        maxChars: Int = 4_500
    ): String {
        val clean = fullText.trim()
        if (clean.length <= maxChars) return clean

        val lines = clean.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return clean.take(maxChars)

        val queryTerms = question.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 }
            .distinct()

        val acceptedIndices = LinkedHashSet<Int>()
        var usedChars = 0
        fun tryAdd(idx: Int): Boolean {
            if (idx !in lines.indices || idx in acceptedIndices) return false
            val needed = lines[idx].length + 1
            if (usedChars + needed > maxChars) return false
            acceptedIndices += idx
            usedChars += needed
            return true
        }

        // Always keep opening header lines for document identity (title, vendor, date)
        for (i in 0 until minOf(3, lines.size)) {
            tryAdd(i)
        }

        // Score every line by question keyword overlap + financial/date signals
        val scored = lines.indices.map { idx ->
            val line = lines[idx]
            val lower = line.lowercase()
            var score = 0
            for (term in queryTerms) {
                if (term in lower) score += 10
            }
            if (line.any { it.isDigit() }) score += 2
            if ("total" in lower || "amount" in lower || "date" in lower || "due" in lower) score += 4
            idx to score
        }.sortedByDescending { it.second }

        // Pack the highest-scoring lines FIRST so relevant answers are never crowded out by earlier filler
        for ((idx, score) in scored) {
            if (score <= 0 && acceptedIndices.size >= 12) break
            tryAdd(idx)
            if (score >= 10) {
                tryAdd(idx - 1)
                tryAdd(idx + 1)
            }
            if (usedChars >= maxChars - 32) break
        }

        val sb = StringBuilder()
        for (idx in acceptedIndices.sorted()) {
            sb.appendLine(lines[idx])
        }
        val result = sb.toString().trim()
        return if (result.isNotBlank()) result else clean.take(maxChars)
    }

    private fun normalizeId(modelId: String): String =
        modelId.trim().removePrefix("models/").lowercase()

    private fun publishSnapshot(nowMs: Long) {
        val active = cooldowns.entries
            .filter { it.value.expiresAtMs > nowMs }
            .associate { it.key to it.value }
        _cooldownSnapshot.value = active
    }

    private fun publishKeySnapshot(nowMs: Long) {
        val active = keyCooldowns.entries
            .filter { it.value.expiresAtMs > nowMs }
            .associate { it.key to it.value }
        _keyCooldownSnapshot.value = active
    }
}

/**
 * Shared user-facing error classifier and formatter for user-key AI operations.
 */
object AiErrorFormatter {

    fun isSettingsRecoverableError(error: Throwable): Boolean {
        val raw = (error.localizedMessage ?: error.message ?: "").lowercase()
        return "api key" in raw ||
            "api_key" in raw ||
            "add your" in raw ||
            "in settings" in raw ||
            "quota" in raw ||
            "resource_exhausted" in raw ||
            "rate limit" in raw ||
            "429" in raw ||
            "401" in raw ||
            "403" in raw ||
            "permission_denied" in raw ||
            "unauthenticated" in raw ||
            "unauthorized" in raw
    }

    fun formatFriendlyAiError(error: Throwable): String {
        val raw = (error.localizedMessage ?: error.message ?: "").trim()
        val lower = raw.lowercase()
        return when {
            "add your" in lower && "in settings" in lower -> raw
            "api_key_invalid" in lower || "invalid api key" in lower || "not valid" in lower || "401" in lower || "unauthorized" in lower ->
                "Your API key is invalid or unauthorized. Open Settings → AI API Keys to check or add a valid key."
            "quota" in lower || "resource_exhausted" in lower || "429" in lower || "rate limit" in lower ->
                "All configured API keys reached their quota or rate limit. Open Settings to add another backup API key or wait a moment."
            "permission_denied" in lower || "403" in lower ->
                "Your API key does not have permission for this model. Open Settings → AI API Keys to check your key or add a free Gemini key from Google AI Studio."
            "unable to resolve host" in lower || "failed to connect" in lower || "network is unreachable" in lower ->
                "Unable to reach AI servers. Please check your internet connection."
            "timeout" in lower || "timed out" in lower ->
                "AI request timed out. Please try again."
            raw.isNotEmpty() -> raw
            else -> "AI request could not be completed. Open Settings to check your API key and try again."
        }
    }

    fun isTransientAiFailure(e: Exception): Boolean {
        val msg = (e.localizedMessage ?: e.message ?: "").lowercase()
        if ("api_key_invalid" in msg || "invalid api key" in msg || "api key invalid" in msg || "not valid" in msg || "401" in msg || "403" in msg) {
            return false
        }
        return "timeout" in msg ||
            "timed out" in msg ||
            "503" in msg ||
            "502" in msg ||
            "504" in msg ||
            "overloaded" in msg ||
            "high demand" in msg ||
            "spikes in demand" in msg ||
            "temporary" in msg ||
            "unavailable" in msg ||
            "connection reset" in msg ||
            "429" in msg ||
            "rate" in msg ||
            "resource_exhausted" in msg
    }
}

data class UploadedFileAnalysis(
    val fileName: String,
    val documentType: String = "Document",
    val summaryParagraph: String = "",
    val keyPoints: List<String> = emptyList(),
    val structuredData: List<String> = emptyList(),
    val importantDates: List<String> = emptyList(),
    val notes: String = ""
)

enum class LiveSessionMode(val label: String) {
    TRANSLATE("Live Translate"),
    AI_REPLY("Live AI Reply")
}

data class LiveAudioSegmentResult(
    val sourceTranscript: String,
    val outputText: String,
    val hasSpeech: Boolean
)

