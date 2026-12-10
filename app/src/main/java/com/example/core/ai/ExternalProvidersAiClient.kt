package com.example.core.ai

import com.example.core.security.StoredApiKeyEntry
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

/**
 * Direct REST + SSE streaming client for OpenAI-compatible providers (ChatGPT, Groq, OpenRouter)
 * and Anthropic (Claude) APIs, featuring automatic unlimited backup API key rotation on
 * HTTP 429 / quota / auth failures and automatic model failover across candidate models.
 *
 * API keys are transmitted strictly in HTTPS headers (`Authorization: Bearer` / `x-api-key`)
 * and never logged or placed in URLs.
 */
class ExternalProvidersAiClient(
    private val client: OkHttpClient
) {
    private sealed interface StreamAttempt {
        data class Success(val text: String) : StreamAttempt
        data class KeyQuotaOrAuth(val message: String, val isInvalidKey: Boolean = false) : StreamAttempt
        data class ModelUnavailable(val message: String) : StreamAttempt
        data class Transient(val message: String) : StreamAttempt
        data class Fatal(val message: String) : StreamAttempt
    }

    /**
     * Streams a chat completion from OpenAI (ChatGPT) across all saved OpenAI keys & fallback models.
     */
    suspend fun streamOpenAi(
        keys: List<StoredApiKeyEntry>,
        modelOption: AiModelOption,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048,
        candidateModels: List<String> = modelOption.restCandidates,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String = streamOpenAiCompatible(
        providerName = "ChatGPT",
        providerShortTag = "GPT",
        endpointUrl = OPENAI_CHAT_URL,
        extraHeaders = emptyMap(),
        keys = keys,
        modelOption = modelOption,
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        maxTokens = maxTokens,
        candidateModels = candidateModels,
        timeoutSeconds = timeoutSeconds,
        onStatusUpdate = onStatusUpdate,
        onModelResolved = onModelResolved,
        onChunk = onChunk
    )

    /**
     * Streams a chat completion from Groq (free open-source Llama 3.3 / Qwen 3 inference)
     * across all saved Groq keys & fallback models.
     */
    suspend fun streamGroq(
        keys: List<StoredApiKeyEntry>,
        modelOption: AiModelOption,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048,
        candidateModels: List<String> = modelOption.restCandidates,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String = streamOpenAiCompatible(
        providerName = "Groq",
        providerShortTag = "Groq",
        endpointUrl = GROQ_CHAT_URL,
        extraHeaders = emptyMap(),
        keys = keys,
        modelOption = modelOption,
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        maxTokens = maxTokens,
        candidateModels = candidateModels,
        timeoutSeconds = timeoutSeconds,
        onStatusUpdate = onStatusUpdate,
        onModelResolved = onModelResolved,
        onChunk = onChunk
    )

    /**
     * Streams a chat completion from OpenRouter (free open-source `:free` models: Llama 3.3,
     * DeepSeek R1, Gemma 3) across all saved OpenRouter keys & fallback models.
     */
    suspend fun streamOpenRouter(
        keys: List<StoredApiKeyEntry>,
        modelOption: AiModelOption,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048,
        candidateModels: List<String> = modelOption.restCandidates,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String = streamOpenAiCompatible(
        providerName = "OpenRouter",
        providerShortTag = "OpenRouter",
        endpointUrl = OPENROUTER_CHAT_URL,
        extraHeaders = mapOf(
            "HTTP-Referer" to OPENROUTER_REFERER,
            "X-Title" to OPENROUTER_TITLE
        ),
        keys = keys,
        modelOption = modelOption,
        systemPrompt = systemPrompt,
        userPrompt = userPrompt,
        maxTokens = maxTokens,
        candidateModels = candidateModels,
        timeoutSeconds = timeoutSeconds,
        onStatusUpdate = onStatusUpdate,
        onModelResolved = onModelResolved,
        onChunk = onChunk
    )

    private suspend fun streamOpenAiCompatible(
        providerName: String,
        providerShortTag: String,
        endpointUrl: String,
        extraHeaders: Map<String, String>,
        keys: List<StoredApiKeyEntry>,
        modelOption: AiModelOption,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        candidateModels: List<String>,
        timeoutSeconds: Int,
        onStatusUpdate: (String) -> Unit,
        onModelResolved: (String) -> Unit,
        onChunk: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) {
            throw IllegalStateException("Add your $providerName API key in Settings to use ${modelOption.displayName}.")
        }
        val prioritizedKeys = AiModelHealthTracker.prioritizeHealthyKeys(keys, { it.id })
        val prioritizedModels = AiModelHealthTracker.prioritizeHealthy(
            candidateModels.ifEmpty { modelOption.restCandidates }
        )
        var lastError = "Unable to reach $providerName API right now."

        for ((keyIdx, keyEntry) in prioritizedKeys.withIndex()) {
            if (keyIdx > 0) {
                onStatusUpdate("Switching to ${keyEntry.label}…")
            }
            var rotateKey = false
            for ((modelIdx, modelId) in prioritizedModels.withIndex()) {
                if (modelIdx > 0 && !rotateKey) {
                    onStatusUpdate("Switching to ${AiModelHealthTracker.formatModelDisplayName(modelId)}…")
                }
                when (
                    val attempt = executeOpenAiCompatibleStream(
                        providerName = providerName,
                        endpointUrl = endpointUrl,
                        extraHeaders = extraHeaders,
                        apiKey = keyEntry.token,
                        modelId = modelId,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        maxTokens = maxTokens,
                        timeoutSeconds = timeoutSeconds,
                        onChunk = onChunk
                    )
                ) {
                    is StreamAttempt.Success -> {
                        AiModelHealthTracker.recordKeySuccess(keyEntry.id)
                        AiModelHealthTracker.recordSuccess(modelId)
                        onModelResolved("$modelId · $providerShortTag")
                        return@withContext attempt.text
                    }
                    is StreamAttempt.KeyQuotaOrAuth -> {
                        val kind = if (attempt.isInvalidKey) {
                            AiModelHealthTracker.FailureKind.UNAVAILABLE
                        } else {
                            AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED
                        }
                        AiModelHealthTracker.recordKeyFailure(keyEntry.id, kind)
                        lastError = attempt.message
                        rotateKey = true
                        if (keyIdx < prioritizedKeys.lastIndex) {
                            val reason = if (attempt.isInvalidKey) "Key rejected" else "Quota limit"
                            onStatusUpdate("$reason on ${keyEntry.label} — rotating key…")
                            delay(180L)
                        }
                        break
                    }
                    is StreamAttempt.ModelUnavailable -> {
                        AiModelHealthTracker.recordFailure(modelId, AiModelHealthTracker.FailureKind.UNAVAILABLE)
                        lastError = attempt.message
                    }
                    is StreamAttempt.Transient -> {
                        AiModelHealthTracker.recordFailure(modelId, AiModelHealthTracker.FailureKind.TIMED_OUT)
                        lastError = attempt.message
                        delay(200L)
                    }
                    is StreamAttempt.Fatal -> throw IOException(attempt.message)
                }
            }
        }
        throw IOException(lastError)
    }

    /**
     * Streams a message from Anthropic (Claude) across all saved Claude keys & fallback models.
     */
    suspend fun streamClaude(
        keys: List<StoredApiKeyEntry>,
        modelOption: AiModelOption,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 2048,
        candidateModels: List<String> = modelOption.restCandidates,
        timeoutSeconds: Int = 20,
        onStatusUpdate: (String) -> Unit = {},
        onModelResolved: (String) -> Unit = {},
        onChunk: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (keys.isEmpty()) {
            throw IllegalStateException("Add your Claude (Anthropic) API key in Settings to use ${modelOption.displayName}.")
        }
        val prioritizedKeys = AiModelHealthTracker.prioritizeHealthyKeys(keys, { it.id })
        val prioritizedModels = AiModelHealthTracker.prioritizeHealthy(
            candidateModels.ifEmpty { modelOption.restCandidates }
        )
        var lastError = "Unable to reach Claude API right now."

        for ((keyIdx, keyEntry) in prioritizedKeys.withIndex()) {
            if (keyIdx > 0) {
                onStatusUpdate("Switching to ${keyEntry.label}…")
            }
            var rotateKey = false
            for ((modelIdx, modelId) in prioritizedModels.withIndex()) {
                if (modelIdx > 0 && !rotateKey) {
                    onStatusUpdate("Switching to ${AiModelHealthTracker.formatModelDisplayName(modelId)}…")
                }
                when (
                    val attempt = executeClaudeStream(
                        apiKey = keyEntry.token,
                        modelId = modelId,
                        systemPrompt = systemPrompt,
                        userPrompt = userPrompt,
                        maxTokens = maxTokens,
                        timeoutSeconds = timeoutSeconds,
                        onChunk = onChunk
                    )
                ) {
                    is StreamAttempt.Success -> {
                        AiModelHealthTracker.recordKeySuccess(keyEntry.id)
                        AiModelHealthTracker.recordSuccess(modelId)
                        onModelResolved("$modelId · Claude")
                        return@withContext attempt.text
                    }
                    is StreamAttempt.KeyQuotaOrAuth -> {
                        val kind = if (attempt.isInvalidKey) {
                            AiModelHealthTracker.FailureKind.UNAVAILABLE
                        } else {
                            AiModelHealthTracker.FailureKind.QUOTA_EXHAUSTED
                        }
                        AiModelHealthTracker.recordKeyFailure(keyEntry.id, kind)
                        lastError = attempt.message
                        rotateKey = true
                        if (keyIdx < prioritizedKeys.lastIndex) {
                            val reason = if (attempt.isInvalidKey) "Key rejected" else "Quota limit"
                            onStatusUpdate("$reason on ${keyEntry.label} — rotating key…")
                            delay(180L)
                        }
                        break
                    }
                    is StreamAttempt.ModelUnavailable -> {
                        AiModelHealthTracker.recordFailure(modelId, AiModelHealthTracker.FailureKind.UNAVAILABLE)
                        lastError = attempt.message
                    }
                    is StreamAttempt.Transient -> {
                        AiModelHealthTracker.recordFailure(modelId, AiModelHealthTracker.FailureKind.TIMED_OUT)
                        lastError = attempt.message
                        delay(200L)
                    }
                    is StreamAttempt.Fatal -> throw IOException(attempt.message)
                }
            }
        }
        throw IOException(lastError)
    }

    private fun executeOpenAiCompatibleStream(
        providerName: String,
        endpointUrl: String,
        extraHeaders: Map<String, String>,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        timeoutSeconds: Int,
        onChunk: (String) -> Unit
    ): StreamAttempt {
        val bodyJson = JSONObject().apply {
            put("model", modelId)
            put("stream", true)
            put("max_tokens", maxTokens)
            put("temperature", 0.3)
            put(
                "messages",
                JSONArray().apply {
                    if (systemPrompt.isNotBlank()) {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                    }
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
            )
        }.toString()

        val requestBuilder = Request.Builder()
            .url(endpointUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
        extraHeaders.forEach { (headerName, headerValue) ->
            requestBuilder.header(headerName, headerValue)
        }
        val request = requestBuilder
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val callClient = client.newBuilder()
            .readTimeout(timeoutSeconds.coerceIn(8, 60).toLong(), java.util.concurrent.TimeUnit.SECONDS)
            .build()

        return try {
            callClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use classifyProviderHttpError(
                        providerName = providerName,
                        modelId = modelId,
                        code = response.code,
                        rawBody = response.body?.string().orEmpty()
                    )
                }
                val source = response.body?.source()
                    ?: return@use StreamAttempt.Fatal("Empty response stream from $providerName.")
                val accumulated = StringBuilder()
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val delta = runCatching {
                        val deltaObj = JSONObject(data)
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("delta")
                        deltaObj?.optString("content").orEmpty()
                    }.getOrNull().orEmpty()
                    if (delta.isNotEmpty()) {
                        accumulated.append(delta)
                        onChunk(accumulated.toString())
                    }
                }
                val finalText = stripThinkingBlocks(accumulated.toString()).trim()
                if (finalText.isEmpty()) {
                    StreamAttempt.Transient("$providerName returned an empty response.")
                } else {
                    StreamAttempt.Success(finalText)
                }
            }
        } catch (_: SocketTimeoutException) {
            StreamAttempt.Transient("$providerName model $modelId timed out.")
        } catch (_: InterruptedIOException) {
            StreamAttempt.Transient("$providerName model $modelId timed out while streaming.")
        } catch (e: IOException) {
            StreamAttempt.Transient(e.message?.ifBlank { null } ?: "Network error reaching $providerName.")
        }
    }

    /**
     * Strips `<think>...</think>` scratchpad tags emitted by reasoning open-source models
     * like Qwen 3 or DeepSeek R1 so users receive clean final answers.
     */
    private fun stripThinkingBlocks(raw: String): String {
        val cleaned = THINK_BLOCK_REGEX.replace(raw, "").trim()
        return cleaned.ifEmpty { raw }
    }

    private fun executeClaudeStream(
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        timeoutSeconds: Int,
        onChunk: (String) -> Unit
    ): StreamAttempt {
        val bodyJson = JSONObject().apply {
            put("model", modelId)
            put("max_tokens", maxTokens)
            put("stream", true)
            if (systemPrompt.isNotBlank()) {
                put("system", systemPrompt)
            }
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().apply {
                        put("role", "user")
                        put("content", userPrompt)
                    })
                }
            )
        }.toString()

        val request = Request.Builder()
            .url(ANTHROPIC_MESSAGES_URL)
            .header("x-api-key", apiKey)
            .header("anthropic-version", ANTHROPIC_VERSION)
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val callClient = client.newBuilder()
            .readTimeout(timeoutSeconds.coerceIn(8, 60).toLong(), java.util.concurrent.TimeUnit.SECONDS)
            .build()

        return try {
            callClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@use classifyProviderHttpError(
                        providerName = "Claude",
                        modelId = modelId,
                        code = response.code,
                        rawBody = response.body?.string().orEmpty()
                    )
                }
                val source = response.body?.source()
                    ?: return@use StreamAttempt.Fatal("Empty response stream from Claude.")
                val accumulated = StringBuilder()
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    val json = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    if (json.optString("type") == "content_block_delta") {
                        val delta = json.optJSONObject("delta")?.optString("text").orEmpty()
                        if (delta.isNotEmpty()) {
                            accumulated.append(delta)
                            onChunk(accumulated.toString())
                        }
                    }
                }
                val finalText = accumulated.toString().trim()
                if (finalText.isEmpty()) {
                    StreamAttempt.Transient("Claude returned an empty response.")
                } else {
                    StreamAttempt.Success(finalText)
                }
            }
        } catch (_: SocketTimeoutException) {
            StreamAttempt.Transient("Claude model $modelId timed out.")
        } catch (_: InterruptedIOException) {
            StreamAttempt.Transient("Claude model $modelId timed out while streaming.")
        } catch (e: IOException) {
            StreamAttempt.Transient(e.message?.ifBlank { null } ?: "Network error reaching Claude.")
        }
    }

    private fun classifyProviderHttpError(
        providerName: String,
        modelId: String,
        code: Int,
        rawBody: String
    ): StreamAttempt {
        val serverMsg = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message")
        }.getOrNull().orEmpty()
        val lower = serverMsg.lowercase()

        if (code == 401 || code == 403 || "invalid_api_key" in lower || "authentication" in lower) {
            return StreamAttempt.KeyQuotaOrAuth(
                message = "Invalid or unauthorized $providerName API key. Check your key in Settings.",
                isInvalidKey = true
            )
        }
        if (code == 429 || "quota" in lower || "rate_limit" in lower || "rate limit" in lower || "credit" in lower || "insufficient" in lower) {
            return StreamAttempt.KeyQuotaOrAuth(
                message = serverMsg.ifBlank { "$providerName API key reached its quota or billing limit." },
                isInvalidKey = false
            )
        }
        if (code == 404 || "model_not_found" in lower || "not found" in lower || "does not exist" in lower) {
            return StreamAttempt.ModelUnavailable(
                serverMsg.ifBlank { "$providerName model $modelId is not available on this API key." }
            )
        }
        if (code == 500 || code == 502 || code == 503 || code == 504 || code == 529 || "overloaded" in lower) {
            return StreamAttempt.Transient(
                serverMsg.ifBlank { "$providerName is temporarily busy (HTTP $code)." }
            )
        }
        return StreamAttempt.Fatal(
            serverMsg.ifBlank { "$providerName API returned HTTP $code." }
        )
    }

    companion object {
        private const val OPENAI_CHAT_URL = "https://api.openai.com/v1/chat/completions"
        private const val GROQ_CHAT_URL = "https://api.groq.com/openai/v1/chat/completions"
        private const val OPENROUTER_CHAT_URL = "https://openrouter.ai/api/v1/chat/completions"
        private const val OPENROUTER_REFERER = "https://github.com/MEYYYNASH/m-scan-android"
        private const val OPENROUTER_TITLE = "M-Scan"
        private const val ANTHROPIC_MESSAGES_URL = "https://api.anthropic.com/v1/messages"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val THINK_BLOCK_REGEX = Regex("<think>[\\s\\S]*?</think>\\s*", RegexOption.IGNORE_CASE)
    }
}
