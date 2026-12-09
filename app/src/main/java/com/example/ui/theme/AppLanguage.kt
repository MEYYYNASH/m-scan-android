package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Supported in-app UI languages for M-Scan (English and Khmer / ភាសាខ្មែរ).
 */
enum class AppLanguage(
    val code: String,
    val displayName: String,
    val nativeName: String
) {
    ENGLISH(
        code = "en",
        displayName = "English",
        nativeName = "English"
    ),
    KHMER(
        code = "km",
        displayName = "Khmer",
        nativeName = "ភាសាខ្មែរ"
    );

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull {
                it.code.equals(code, ignoreCase = true) ||
                    it.name.equals(code, ignoreCase = true)
            } ?: ENGLISH
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

/**
 * Returns [km] when the active app language is Khmer (ភាសាខ្មែរ), or [en] otherwise.
 */
@Composable
@ReadOnlyComposable
fun tr(en: String, km: String): String =
    if (LocalAppLanguage.current == AppLanguage.KHMER) km else en

fun tr(language: AppLanguage, en: String, km: String): String =
    if (language == AppLanguage.KHMER) km else en
