package com.example.core.ai

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ResearchCitation(
    val title: String,
    val url: String
)

data class DeepResearchResult(
    val interactionId: String,
    val query: String,
    val reportText: String,
    val citations: List<ResearchCitation>,
    val durationSeconds: Int,
    val engineLabel: String = "Deep Research Agent"
)

data class DeepResearchUiState(
    val query: String = "",
    val isRunning: Boolean = false,
    val phaseIndex: Int = 0,
    val phaseLabel: String = "",
    val elapsedSeconds: Int = 0,
    val progressFraction: Float = 0f,
    val result: DeepResearchResult? = null,
    val error: String? = null
)

private class ResearchAgentFallbackException(
    val httpCode: Int,
    message: String
) : IOException(message)

/**
 * Multi-tier Gemini Deep Research orchestrator:
 * 1. If a personal Gemini API key is configured, attempts the autonomous Interactions API agent
 *    (`deep-research-preview-04-2026`).
 * 2. If no API key is set OR the preview agent returns HTTP 429 / 404 / 403 (quota = 0 or agent
 *    unavailable on tier), automatically falls back to Firebase AI Logic Search-Grounded Research
 *    (`Tool.googleSearch()` on `gemini-4-hydrogen` / `gemini-3.5-flash-lite`) with zero failure.
 */
class DeepResearchClient(
    private val firebaseAiRepo: FirebaseAiLogicRepository? = null,
    private val userKeyAiRepo: GeminiUserKeyAiRepository? = null
) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun runResearch(
        apiKey: String?,
        query: String,
        onProgress: (phaseIndex: Int, phaseLabel: String, elapsedSeconds: Int, progressFraction: Float) -> Unit
    ): DeepResearchResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.orEmpty().trim()
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            throw IllegalArgumentException("Enter a research question first.")
        }

        val startMs = System.currentTimeMillis()
        fun elapsedSec() = ((System.currentTimeMillis() - startMs) / 1000L).toInt()

        if (cleanKey.isNotEmpty()) {
            try {
                onProgress(0, "Submitting research brief to Deep Research agent...", 0, 0.10f)
                val interactionId = startInteraction(cleanKey, cleanQuery)
                Log.d(TAG, "Deep Research started: id=$interactionId")

                while (currentCoroutineContext().isActive) {
                    val elapsed = elapsedSec()
                    if (elapsed > MAX_POLL_SECONDS) {
                        throw IOException("Deep Research timed out after ${MAX_POLL_SECONDS / 60} minutes. Try narrowing the topic.")
                    }

                    val poll = pollInteraction(cleanKey, interactionId)
                    when (poll.status.lowercase()) {
                        "completed", "succeeded", "done" -> {
                            onProgress(3, "Report ready", elapsed, 1.0f)
                            if (poll.reportText.isBlank()) {
                                throw IOException("Deep Research finished without returning report text.")
                            }
                            return@withContext DeepResearchResult(
                                interactionId = interactionId,
                                query = cleanQuery,
                                reportText = poll.reportText,
                                citations = poll.citations,
                                durationSeconds = elapsed.coerceAtLeast(1),
                                engineLabel = "Deep Research Agent"
                            )
                        }
                        "failed", "cancelled", "canceled", "error" -> {
                            val err = poll.errorMessage.ifBlank { "Deep Research failed (${poll.status})." }
                            if (isQuotaOrAgentUnavailableMessage(err)) {
                                throw ResearchAgentFallbackException(429, err)
                            }
                            throw IOException(err)
                        }
                        else -> {
                            val (phaseIdx, label, pct) = when {
                                elapsed < 12 -> Triple(
                                    1,
                                    "Planning research queries & exploring web sources...",
                                    0.22f + (elapsed / 12f) * 0.24f
                                )
                                elapsed < 35 -> Triple(
                                    2,
                                    "Reading sources & cross-checking facts...",
                                    0.46f + ((elapsed - 12f) / 23f) * 0.26f
                                )
                                else -> Triple(
                                    2,
                                    "Synthesizing comprehensive cited report...",
                                    0.72f + (((elapsed - 35f) / 45f).coerceIn(0f, 1f)) * 0.18f
                                )
                            }
                            onProgress(phaseIdx, label, elapsed, AiProgressMath.clampFraction(pct))
                        }
                    }

                    delay(POLL_INTERVAL_MS)
                }
                throw CancellationException("Research cancelled by user.")
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: ResearchAgentFallbackException) {
                Log.w(TAG, "Autonomous agent unavailable (HTTP ${e.httpCode}: ${e.message}); falling back to fast Gemini synthesis")
                if (userKeyAiRepo != null) {
                    onProgress(0, "Launching Gemini Direct Research...", elapsedSec(), 0.16f)
                    return@withContext userKeyAiRepo.runGroundedResearchWithKey(
                        apiKey = cleanKey,
                        query = cleanQuery,
                        onProgress = { phaseIdx, label, repoElapsed, pct ->
                            onProgress(phaseIdx, label, elapsedSec().coerceAtLeast(repoElapsed), pct)
                        }
                    )
                }
                if (firebaseAiRepo == null) throw e
            }
        }

        val repo = firebaseAiRepo
            ?: throw IllegalStateException("Search-Grounded Research repository is unavailable.")

        onProgress(0, "Launching Search-Grounded Gemini research...", elapsedSec(), 0.16f)
        return@withContext repo.runGroundedResearch(
            query = cleanQuery,
            onProgress = { phaseIdx, label, repoElapsed, pct ->
                onProgress(phaseIdx, label, elapsedSec().coerceAtLeast(repoElapsed), pct)
            }
        )
    }

    private fun startInteraction(apiKey: String, query: String): String {
        val payload = JSONObject()
            .put("input", query)
            .put("agent", DEEP_RESEARCH_AGENT)
            .put("background", true)
            .toString()

        val request = Request.Builder()
            .url(INTERACTIONS_URL)
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val friendly = extractFriendlyHttpError(response.code, body)
                if (response.code == 429 || response.code == 404 || response.code == 403 || response.code == 400) {
                    throw ResearchAgentFallbackException(response.code, friendly)
                }
                throw IOException(friendly)
            }
            val root = JSONObject(body)
            val id = root.optString("id").ifBlank { root.optString("name").substringAfterLast('/') }
            if (id.isBlank()) {
                throw ResearchAgentFallbackException(502, "Deep Research did not return an interaction ID.")
            }
            return id
        }
    }

    private data class PollSnapshot(
        val status: String,
        val reportText: String,
        val citations: List<ResearchCitation>,
        val errorMessage: String
    )

    private fun pollInteraction(apiKey: String, interactionId: String): PollSnapshot {
        val request = Request.Builder()
            .url("$INTERACTIONS_URL/$interactionId")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val friendly = extractFriendlyHttpError(response.code, body)
                if (response.code == 429 || response.code == 404 || response.code == 403) {
                    throw ResearchAgentFallbackException(response.code, friendly)
                }
                throw IOException(friendly)
            }
            val root = JSONObject(body)
            val status = root.optString("status").ifBlank {
                if (root.optBoolean("done", false)) "completed" else "in_progress"
            }
            val errorMsg = root.optJSONObject("error")?.optString("message").orEmpty()
            val (text, citations) = extractOutputsAndCitations(root)
            return PollSnapshot(
                status = status,
                reportText = text,
                citations = citations,
                errorMessage = errorMsg
            )
        }
    }

    private fun isQuotaOrAgentUnavailableMessage(msg: String): Boolean {
        val lower = msg.lowercase()
        return "quota" in lower || "rate" in lower || "429" in lower ||
            "resource_exhausted" in lower || "unavailable" in lower || "not found" in lower
    }

    private fun extractOutputsAndCitations(root: JSONObject): Pair<String, List<ResearchCitation>> {
        val textParts = mutableListOf<String>()
        val citations = LinkedHashMap<String, ResearchCitation>()

        val outputs = root.optJSONArray("outputs")
        if (outputs != null) {
            for (i in 0 until outputs.length()) {
                val item = outputs.optJSONObject(i) ?: continue
                val directText = item.optString("text").trim()
                if (directText.isNotEmpty()) {
                    textParts += directText
                }
                val contentParts = item.optJSONObject("content")?.optJSONArray("parts")
                if (contentParts != null) {
                    for (p in 0 until contentParts.length()) {
                        val pt = contentParts.optJSONObject(p)?.optString("text")?.trim().orEmpty()
                        if (pt.isNotEmpty()) textParts += pt
                    }
                }
                collectCitationsFromArray(item.optJSONArray("annotations"), citations)
                collectCitationsFromArray(item.optJSONArray("citations"), citations)
            }
        }

        val reportText = textParts.lastOrNull { it.length >= 60 }
            ?: textParts.joinToString("\n\n").trim()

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

        return reportText to citations.values.take(18)
    }

    private fun collectCitationsFromArray(
        arr: JSONArray?,
        out: MutableMap<String, ResearchCitation>
    ) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val url = obj.optString("url").ifBlank { obj.optString("uri") }.trim()
            if (url.startsWith("http") && url !in out) {
                val title = obj.optString("title").ifBlank { domainOf(url) }.trim()
                out[url] = ResearchCitation(title, url)
            }
        }
    }

    private fun domainOf(url: String): String =
        url.removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.")

    private fun extractFriendlyHttpError(code: Int, body: String): String {
        val serverMsg = runCatching {
            JSONObject(body).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()
        return when (code) {
            401, 403 -> "API key is unauthorized for Gemini Deep Research."
            404 -> serverMsg.ifBlank { "Deep Research endpoint or agent is unavailable for this API key." }
            429 -> "Deep Research quota or rate limit reached."
            else -> serverMsg.ifBlank { "Deep Research returned HTTP $code." }
        }
    }

    companion object {
        private const val TAG = "DeepResearchClient"
        private const val DEEP_RESEARCH_AGENT = "deep-research-preview-04-2026"
        private const val INTERACTIONS_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
        private const val POLL_INTERVAL_MS = 4_000L
        private const val MAX_POLL_SECONDS = 600
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val MARKDOWN_LINK_REGEX = Regex("""\[([^\]]{1,120})]\((https?://[^\s)]+)\)""")
        private val BARE_URL_REGEX = Regex("""https?://[^\s)\]>"]+""")
    }
}
