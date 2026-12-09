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
    }

    fun formatModelDisplayName(rawModelId: String): String {
        val clean = normalizeId(rawModelId)
        AiModelOption.entries.firstOrNull { it.id.equals(clean, ignoreCase = true) }?.let {
            return it.displayName
        }
        return clean.split("-")
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                if (part.firstOrNull()?.isDigit() == true) part
                else part.replaceFirstChar(Char::titlecase)
            }
            .ifBlank { rawModelId }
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
}
