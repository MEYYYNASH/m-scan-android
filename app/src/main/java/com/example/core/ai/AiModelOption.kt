package com.example.core.ai

/**
 * Supported BYOK (Bring Your Own Key) AI providers in M-Scan.
 * Users can add unlimited keys per provider (auto-rotated on quota/rate limits).
 */
enum class AiProvider(
    val id: String,
    val displayName: String,
    val shortTag: String,
    val keyUrl: String,
    val keyHint: String,
    val isFreeTierAvailable: Boolean
) {
    GEMINI(
        id = "gemini",
        displayName = "Gemini",
        shortTag = "Gemini",
        keyUrl = "https://aistudio.google.com/apikey",
        keyHint = "AIza…",
        isFreeTierAvailable = true
    ),
    OPENAI(
        id = "openai",
        displayName = "ChatGPT",
        shortTag = "GPT",
        keyUrl = "https://platform.openai.com/api-keys",
        keyHint = "sk-…",
        isFreeTierAvailable = false
    ),
    CLAUDE(
        id = "claude",
        displayName = "Claude",
        shortTag = "Claude",
        keyUrl = "https://console.anthropic.com/settings/keys",
        keyHint = "sk-ant-…",
        isFreeTierAvailable = false
    );

    companion object {
        fun fromId(value: String?): AiProvider =
            entries.firstOrNull {
                it.id.equals(value, ignoreCase = true) ||
                    it.name.equals(value, ignoreCase = true) ||
                    it.displayName.equals(value, ignoreCase = true)
            } ?: GEMINI

        /**
         * Auto-detects the AI provider from standard API key prefixes when pasted.
         */
        fun detectFromKey(rawKey: String): AiProvider? {
            val k = rawKey.trim()
            return when {
                k.startsWith("sk-ant-", ignoreCase = true) -> CLAUDE
                k.startsWith("AIza") -> GEMINI
                k.startsWith("sk-", ignoreCase = true) -> OPENAI
                else -> null
            }
        }
    }
}

/**
 * Reasoning depth preset paired with each model option.
 */
enum class AiThinkingDepth {
    MINIMAL,
    LOW,
    MEDIUM,
    HIGH
}

/**
 * Selectable AI models across Gemini, ChatGPT (OpenAI), and Claude (Anthropic).
 * Each option carries prioritized fallback model IDs for automatic failover when a
 * model hits quota limits, times out, or is unavailable on the user's API plan.
 */
enum class AiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val provider: AiProvider,
    val tierTag: String,
    val defaultThinking: AiThinkingDepth,
    val deepThinking: AiThinkingDepth,
    val restCandidates: List<String>
) {
    // --- Google Gemini ---
    GEMINI_3_8_FLASH(
        id = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        subtitle = "Fast answers",
        provider = AiProvider.GEMINI,
        tierTag = "SMART",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-flash-latest")
    ),
    GEMINI_4_HYDROGEN(
        id = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        subtitle = "Best for long documents",
        provider = AiProvider.GEMINI,
        tierTag = "PRO",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("gemini-4-hydrogen", "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite")
    ),
    GEMINI_3_5_FLASH_LITE(
        id = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        subtitle = "Lowest cost",
        provider = AiProvider.GEMINI,
        tierTag = "FAST",
        defaultThinking = AiThinkingDepth.MINIMAL,
        deepThinking = AiThinkingDepth.MEDIUM,
        restCandidates = listOf("gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash")
    ),

    // --- OpenAI ChatGPT ---
    GPT_4_1_MINI(
        id = "gpt-4.1-mini",
        displayName = "GPT-4.1 Mini",
        subtitle = "Fast & affordable",
        provider = AiProvider.OPENAI,
        tierTag = "FAST",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.MEDIUM,
        restCandidates = listOf("gpt-4.1-mini", "gpt-4o-mini", "gpt-4o")
    ),
    GPT_4O(
        id = "gpt-4o",
        displayName = "GPT-4o",
        subtitle = "Balanced & versatile",
        provider = AiProvider.OPENAI,
        tierTag = "SMART",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("gpt-4o", "gpt-4.1", "gpt-4.1-mini", "gpt-4o-mini")
    ),
    GPT_4_1(
        id = "gpt-4.1",
        displayName = "GPT-4.1",
        subtitle = "Deep document reasoning",
        provider = AiProvider.OPENAI,
        tierTag = "PRO",
        defaultThinking = AiThinkingDepth.MEDIUM,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("gpt-4.1", "gpt-4o", "gpt-4.1-mini")
    ),

    // --- Anthropic Claude ---
    CLAUDE_3_5_HAIKU(
        id = "claude-3-5-haiku-latest",
        displayName = "Claude 3.5 Haiku",
        subtitle = "Ultra-fast replies",
        provider = AiProvider.CLAUDE,
        tierTag = "FAST",
        defaultThinking = AiThinkingDepth.MINIMAL,
        deepThinking = AiThinkingDepth.MEDIUM,
        restCandidates = listOf("claude-3-5-haiku-latest", "claude-3-5-haiku-20241022", "claude-3-7-sonnet-latest")
    ),
    CLAUDE_3_7_SONNET(
        id = "claude-3-7-sonnet-latest",
        displayName = "Claude 3.7 Sonnet",
        subtitle = "Detailed document analysis",
        provider = AiProvider.CLAUDE,
        tierTag = "SMART",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("claude-3-7-sonnet-latest", "claude-sonnet-4-20250514", "claude-3-5-haiku-latest")
    ),
    CLAUDE_SONNET_4(
        id = "claude-sonnet-4-20250514",
        displayName = "Claude Sonnet 4",
        subtitle = "Top writing & reasoning",
        provider = AiProvider.CLAUDE,
        tierTag = "PRO",
        defaultThinking = AiThinkingDepth.MEDIUM,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("claude-sonnet-4-20250514", "claude-3-7-sonnet-latest", "claude-3-5-haiku-latest")
    );

    fun thinkingLevelFor(deep: Boolean): AiThinkingDepth =
        if (deep) deepThinking else defaultThinking

    companion object {
        fun fromStored(value: String?): AiModelOption {
            if (value.isNullOrBlank()) return GEMINI_3_8_FLASH
            return entries.firstOrNull {
                it.id.equals(value, ignoreCase = true) ||
                    it.name.equals(value, ignoreCase = true) ||
                    it.displayName.equals(value, ignoreCase = true)
            } ?: GEMINI_3_8_FLASH
        }

        /**
         * Returns only models whose provider is in [configuredProviders].
         * If no providers are configured yet, falls back to Gemini models for preview.
         */
        fun forProviders(configuredProviders: Set<AiProvider>): List<AiModelOption> {
            if (configuredProviders.isEmpty()) {
                return entries.filter { it.provider == AiProvider.GEMINI }
            }
            return entries.filter { it.provider in configuredProviders }
        }

        /**
         * Ensures the active selected model always belongs to one of the user's configured
         * providers (so adding only an OpenAI or Claude key auto-selects that provider's model).
         */
        fun resolveForProviders(
            storedId: String?,
            configuredProviders: Set<AiProvider>
        ): AiModelOption {
            val preferred = fromStored(storedId)
            if (configuredProviders.isEmpty() || preferred.provider in configuredProviders) {
                return preferred
            }
            return when {
                AiProvider.GEMINI in configuredProviders -> GEMINI_3_8_FLASH
                AiProvider.OPENAI in configuredProviders -> GPT_4_1_MINI
                AiProvider.CLAUDE in configuredProviders -> CLAUDE_SONNET_4
                else -> GEMINI_3_8_FLASH
            }
        }
    }
}
