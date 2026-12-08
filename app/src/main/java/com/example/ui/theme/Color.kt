package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

// M-Scan Core Glass Brand Tokens
val MScanOrange = Color(0xFFFF7A1A)
val MScanOrangeDeep = Color(0xFFD95B00)
val MScanLime = Color(0xFFE4F1B4)
val MScanLimeDark = Color(0xFFCDE283)

// Light & Dark Base Canvas Tokens
val MScanCreamLight = Color(0xFFF6F5EF)
val MScanNearBlackDark = Color(0xFF111314)

// High-Contrast Text Tokens (>= 4.5:1 on glass surfaces)
val MScanInkLight = Color(0xFF17191A)
val MScanInkSecondaryLight = Color(0xFF4F5459)
val MScanInkDark = Color(0xFFF4F5F2)
val MScanInkSecondaryDark = Color(0xFFB3B8BC)

// Semantic Status Colors
val MScanVerifiedLight = Color(0xFF0F8A5F)
val MScanVerifiedDark = Color(0xFF4ADE80)
val MScanErrorLight = Color(0xFFCC2B2B)
val MScanErrorDark = Color(0xFFFF6B6B)
val MScanWarningLight = Color(0xFFB45309)
val MScanWarningDark = Color(0xFFFBBF24)

/**
 * Five curated M-Scan themes plus full Custom color theme support.
 */
enum class MScanThemePreset(
    val displayName: String,
    val subtitle: String,
    val actionHex: String,
    val selectedHex: String,
    val lightBgHex: String,
    val darkBgHex: String
) {
    CITRUS_GLASS(
        displayName = "Citrus glass",
        subtitle = "Signature orange & lime",
        actionHex = "#FF7A1A",
        selectedHex = "#E4F1B4",
        lightBgHex = "#F6F5EF",
        darkBgHex = "#111314"
    ),
    EMBER_SAGE(
        displayName = "Ember sage",
        subtitle = "Terracotta & soft sage",
        actionHex = "#E4572E",
        selectedHex = "#D8EDD5",
        lightBgHex = "#F7F4EE",
        darkBgHex = "#131412"
    ),
    AMBER_PINE(
        displayName = "Amber pine",
        subtitle = "Warm amber & pine mist",
        actionHex = "#D97706",
        selectedHex = "#D4ECE5",
        lightBgHex = "#F4F6F1",
        darkBgHex = "#101414"
    ),
    COBALT_MIST(
        displayName = "Cobalt mist",
        subtitle = "Crisp cobalt & sky tint",
        actionHex = "#2563EB",
        selectedHex = "#DCEBFE",
        lightBgHex = "#F3F5FA",
        darkBgHex = "#0F1218"
    ),
    PLUM_GOLD(
        displayName = "Plum gold",
        subtitle = "Velvet plum & champagne",
        actionHex = "#8B3DFF",
        selectedHex = "#F1E5BA",
        lightBgHex = "#F7F4FA",
        darkBgHex = "#141118"
    ),
    CUSTOM(
        displayName = "Custom",
        subtitle = "Your accent & glass tint",
        actionHex = "#FF7A1A",
        selectedHex = "#E4F1B4",
        lightBgHex = "#F6F5EF",
        darkBgHex = "#111314"
    );

    fun actionColor(): Color = parseHexColor(actionHex, MScanOrange)
    fun selectedColor(): Color = parseHexColor(selectedHex, MScanLime)
    fun lightBackground(): Color = parseHexColor(lightBgHex, MScanCreamLight)
    fun darkBackground(): Color = parseHexColor(darkBgHex, MScanNearBlackDark)
}

fun parseHexColor(hex: String, fallback: Color): Color {
    val cleaned = hex.trim().removePrefix("#")
    if (cleaned.length != 6 && cleaned.length != 8) return fallback
    return runCatching {
        val value = cleaned.toLong(16)
        if (cleaned.length == 6) {
            Color(0xFF000000L or value)
        } else {
            Color(value)
        }
    }.getOrDefault(fallback)
}

fun Color.toHexString(): String {
    val r = (red * 255).toInt().coerceIn(0, 255)
    val g = (green * 255).toInt().coerceIn(0, 255)
    val b = (blue * 255).toInt().coerceIn(0, 255)
    return String.format("#%02X%02X%02X", r, g, b)
}

/**
 * WCAG 2.1 contrast ratio helper to verify >= 4.5:1 text readability on glass and custom colors.
 */
fun contrastRatio(foreground: Color, background: Color): Double {
    val l1 = foreground.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val bright = max(l1, l2)
    val dark = min(l1, l2)
    return (bright + 0.05) / (dark + 0.05)
}

fun accessibleContentColor(background: Color): Color {
    val onDark = contrastRatio(Color.White, background)
    val onLight = contrastRatio(MScanInkLight, background)
    return if (onDark >= onLight) Color.White else MScanInkLight
}

/**
 * Curated swatches for the Custom color theme picker.
 */
val CustomActionSwatches = listOf(
    "#FF7A1A",
    "#E5484D",
    "#D97706",
    "#0D9488",
    "#2563EB",
    "#7C3AED",
    "#DB2777",
    "#16A34A"
)

val CustomSelectedSwatches = listOf(
    "#E4F1B4",
    "#D8EDD5",
    "#D4ECE5",
    "#DCEBFE",
    "#F1E5BA",
    "#FBE0D4",
    "#EAE2FE",
    "#FCE2EE"
)
