package com.example.core.ai

import com.google.firebase.ai.type.ThinkingLevel

/**
 * Verified Gemini models supported by Firebase AI Logic (no Blaze billing required)
 * paired with safe ThinkingLevel configurations and REST API fallbacks for user API keys.
 *
 * Note: gemini-3.8-flash and gemini-4-hydrogen reject ThinkingLevel.MINIMAL with HTTP 400,
 * so they always use ThinkingLevel.LOW by default and ThinkingLevel.HIGH when Deep is enabled.
 */
enum class AiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val defaultThinking: ThinkingLevel,
    val deepThinking: ThinkingLevel,
    val restCandidates: List<String>
) {
    GEMINI_3_8_FLASH(
        id = "gemini-3.8-flash",
        displayName = "Gemini 3.8 Flash",
        subtitle = "Fast answers",
        defaultThinking = ThinkingLevel.LOW,
        deepThinking = ThinkingLevel.HIGH,
        restCandidates = listOf("gemini-3.8-flash", "gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-flash-latest")
    ),
    GEMINI_4_HYDROGEN(
        id = "gemini-4-hydrogen",
        displayName = "Gemini 4 Hydrogen",
        subtitle = "Best for long documents",
        defaultThinking = ThinkingLevel.LOW,
        deepThinking = ThinkingLevel.HIGH,
        restCandidates = listOf("gemini-4-hydrogen", "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.5-flash-lite")
    ),
    GEMINI_3_5_FLASH_LITE(
        id = "gemini-3.5-flash-lite",
        displayName = "Gemini 3.5 Flash-Lite",
        subtitle = "Lowest cost",
        defaultThinking = ThinkingLevel.MINIMAL,
        deepThinking = ThinkingLevel.MEDIUM,
        restCandidates = listOf("gemini-3.5-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash")
    );

    fun thinkingLevelFor(deep: Boolean): ThinkingLevel =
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
    }
}
