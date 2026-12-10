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
    GROQ(
        id = "groq",
        displayName = "Groq",
        shortTag = "Groq",
        keyUrl = "https://console.groq.com/keys",
        keyHint = "gsk_…",
        isFreeTierAvailable = true
    ),
    OPENROUTER(
        id = "openrouter",
        displayName = "OpenRouter",
        shortTag = "OpenRouter",
        keyUrl = "https://openrouter.ai/keys",
        keyHint = "sk-or-…",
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
         * Checks `sk-ant-` and `sk-or-` BEFORE generic `sk-` so Claude & OpenRouter
         * keys are never misclassified as OpenAI.
         */
        fun detectFromKey(rawKey: String): AiProvider? {
            val k = rawKey.trim()
            return when {
                k.startsWith("sk-ant-", ignoreCase = true) -> CLAUDE
                k.startsWith("sk-or-", ignoreCase = true) -> OPENROUTER
                k.startsWith("gsk_", ignoreCase = true) -> GROQ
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

    // --- Groq (Free Open-Source Cloud Inference) ---
    GROQ_LLAMA_3_3_70B(
        id = "llama-3.3-70b-versatile",
        displayName = "Llama 3.3 70B",
        subtitle = "Free open-source · ultra-fast",
        provider = AiProvider.GROQ,
        tierTag = "SMART",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("llama-3.3-70b-versatile", "qwen/qwen3-32b", "llama-3.1-8b-instant")
    ),
    GROQ_LLAMA_3_1_8B(
        id = "llama-3.1-8b-instant",
        displayName = "Llama 3.1 8B",
        subtitle = "Free open-source · instant replies",
        provider = AiProvider.GROQ,
        tierTag = "FAST",
        defaultThinking = AiThinkingDepth.MINIMAL,
        deepThinking = AiThinkingDepth.MEDIUM,
        restCandidates = listOf("llama-3.1-8b-instant", "llama-3.3-70b-versatile")
    ),
    GROQ_QWEN_3_32B(
        id = "qwen/qwen3-32b",
        displayName = "Qwen 3 32B",
        subtitle = "Free open-source · multilingual & reasoning",
        provider = AiProvider.GROQ,
        tierTag = "PRO",
        defaultThinking = AiThinkingDepth.MEDIUM,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf("qwen/qwen3-32b", "llama-3.3-70b-versatile", "llama-3.1-8b-instant")
    ),

    // --- OpenRouter (Free Open-Source :free Models) ---
    OPENROUTER_LLAMA_3_3_FREE(
        id = "meta-llama/llama-3.3-70b-instruct:free",
        displayName = "Llama 3.3 70B Free",
        subtitle = "Free open-source · balanced",
        provider = AiProvider.OPENROUTER,
        tierTag = "SMART",
        defaultThinking = AiThinkingDepth.LOW,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "google/gemma-3-27b-it:free",
            "deepseek/deepseek-r1-0528:free",
            "openrouter/free"
        )
    ),
    OPENROUTER_DEEPSEEK_R1_FREE(
        id = "deepseek/deepseek-r1-0528:free",
        displayName = "DeepSeek R1 Free",
        subtitle = "Free open-source · deep reasoning",
        provider = AiProvider.OPENROUTER,
        tierTag = "PRO",
        defaultThinking = AiThinkingDepth.MEDIUM,
        deepThinking = AiThinkingDepth.HIGH,
        restCandidates = listOf(
            "deepseek/deepseek-r1-0528:free",
            "deepseek/deepseek-r1:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "openrouter/free"
        )
    ),
    OPENROUTER_GEMMA_3_FREE(
        id = "google/gemma-3-27b-it:free",
        displayName = "Gemma 3 27B Free",
        subtitle = "Free open-source · fast & Khmer-friendly",
        provider = AiProvider.OPENROUTER,
        tierTag = "FAST",
        defaultThinking = AiThinkingDepth.MINIMAL,
        deepThinking = AiThinkingDepth.MEDIUM,
        restCandidates = listOf(
            "google/gemma-3-27b-it:free",
            "meta-llama/llama-3.3-70b-instruct:free",
            "openrouter/free"
        )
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
                AiProvider.GROQ in configuredProviders -> GROQ_LLAMA_3_3_70B
                AiProvider.OPENROUTER in configuredProviders -> OPENROUTER_LLAMA_3_3_FREE
                AiProvider.OPENAI in configuredProviders -> GPT_4_1_MINI
                AiProvider.CLAUDE in configuredProviders -> CLAUDE_SONNET_4
                else -> GEMINI_3_8_FLASH
            }
        }

        /**
         * Builds the ordered list of fallback [AiModelOption]s according to the user's
         * selected [strategy], custom priority CSV, and whether cross-provider failover is enabled.
         */
        fun buildFailoverOptionChain(
            primary: AiModelOption,
            strategy: AiFailoverStrategy,
            customPriorityCsv: String,
            configuredProviders: Set<AiProvider>,
            autoModelFailover: Boolean,
            crossProviderFailover: Boolean
        ): List<AiModelOption> {
            if (!autoModelFailover) return listOf(primary)

            val allowedProviders = when {
                configuredProviders.isEmpty() -> setOf(primary.provider)
                crossProviderFailover -> configuredProviders
                else -> setOf(primary.provider)
            }
            val pool = entries.filter { it.provider in allowedProviders }

            val orderedAlternatives = when (strategy) {
                AiFailoverStrategy.FASTEST_FIRST -> pool.sortedWith(
                    compareBy<AiModelOption> {
                        if (it.provider == primary.provider) 0 else 1
                    }.thenBy {
                        when (it.tierTag) {
                            "FAST" -> 0
                            "SMART" -> 1
                            else -> 2
                        }
                    }
                )
                AiFailoverStrategy.SMARTEST_FIRST -> pool.sortedWith(
                    compareBy<AiModelOption> {
                        if (it.provider == primary.provider) 0 else 1
                    }.thenBy {
                        when (it.tierTag) {
                            "PRO" -> 0
                            "SMART" -> 1
                            else -> 2
                        }
                    }
                )
                AiFailoverStrategy.CUSTOM_PRIORITY -> {
                    val customOrder = parseCustomOrder(customPriorityCsv)
                    val rankMap = customOrder.withIndex().associate { (idx, opt) -> opt to idx }
                    pool.sortedWith(
                        compareBy<AiModelOption> { rankMap[it] ?: Int.MAX_VALUE }
                            .thenBy { if (it.provider == primary.provider) 0 else 1 }
                    )
                }
            }

            return buildList {
                add(primary)
                orderedAlternatives.forEach { candidate ->
                    if (candidate != primary) add(candidate)
                }
            }
        }

        /**
         * Orders the REST candidate model IDs for a single provider according to [strategy]
         * and [customPriorityCsv].
         */
        fun buildRestCandidatesForStrategy(
            primary: AiModelOption,
            strategy: AiFailoverStrategy,
            customPriorityCsv: String,
            autoModelFailover: Boolean
        ): List<String> {
            if (!autoModelFailover) {
                return listOf(primary.restCandidates.firstOrNull() ?: primary.id)
            }
            val sameProviderOptions = buildFailoverOptionChain(
                primary = primary,
                strategy = strategy,
                customPriorityCsv = customPriorityCsv,
                configuredProviders = setOf(primary.provider),
                autoModelFailover = true,
                crossProviderFailover = false
            )
            return buildList {
                sameProviderOptions.forEach { opt ->
                    opt.restCandidates.forEach { candidateId ->
                        if (candidateId !in this) add(candidateId)
                    }
                }
            }
        }

        fun parseCustomOrder(csv: String?): List<AiModelOption> {
            val parsed = csv.orEmpty()
                .split(",")
                .mapNotNull { token ->
                    val clean = token.trim()
                    if (clean.isEmpty()) null
                    else entries.firstOrNull {
                        it.id.equals(clean, ignoreCase = true) ||
                            it.name.equals(clean, ignoreCase = true)
                    }
                }
                .distinct()
            val missing = entries.filterNot { it in parsed }
            return parsed + missing
        }

        fun defaultCustomOrderCsv(): String =
            entries.joinToString(",") { it.id }
    }
}

/**
 * User-configurable failover strategy when an AI model hits rate limits (HTTP 429),
 * quota exhaustion, or timeout.
 */
enum class AiFailoverStrategy(
    val id: String,
    val titleEn: String,
    val titleKm: String,
    val subtitleEn: String,
    val subtitleKm: String
) {
    FASTEST_FIRST(
        id = "FASTEST_FIRST",
        titleEn = "Fastest first",
        titleKm = "ម៉ូដែលលឿនមុនគេ",
        subtitleEn = "Prioritize FAST / Lite models immediately when rate limits or timeouts occur",
        subtitleKm = "ប្ដូរទៅម៉ូដែលលឿន (FAST / Lite) ភ្លាមៗពេលអស់ Quota ឬអស់ម៉ោង"
    ),
    SMARTEST_FIRST(
        id = "SMARTEST_FIRST",
        titleEn = "Smartest first",
        titleKm = "ម៉ូដែលឆ្លាតមុនគេ",
        subtitleEn = "Prioritize PRO / SMART reasoning models before falling back to Lite",
        subtitleKm = "ប្ដូរទៅម៉ូដែលឆ្លាត (PRO / SMART) មុននឹងចុះទៅម៉ូដែល Lite"
    ),
    CUSTOM_PRIORITY(
        id = "CUSTOM_PRIORITY",
        titleEn = "Custom priority",
        titleKm = "តាមលំដាប់កំណត់ផ្ទាល់",
        subtitleEn = "Follow your custom ordered model failover chain below",
        subtitleKm = "ប្ដូរម៉ូដែលតាមលំដាប់អាទិភាពដែលអ្នកបានរៀបចំខាងក្រោម"
    );

    companion object {
        fun fromId(value: String?): AiFailoverStrategy =
            entries.firstOrNull {
                it.id.equals(value, ignoreCase = true) ||
                    it.name.equals(value, ignoreCase = true)
            } ?: FASTEST_FIRST
    }
}

