package com.example.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

// m-scan Core Editorial Brand Tokens
val MScanInk = Color(0xFF111827)
val MScanPaper = Color(0xFFF8FAFC)
val MScanAccentOrange = Color(0xFFFF5A36)
val MScanMutedLight = Color(0xFF475569)
val MScanMutedDark = Color(0xFF94A3B8)

// Crisp Hairline Borders & Elevated Surfaces
val MScanSurfaceLight = Color(0xFFFFFFFF)
val MScanSurfaceVariantLight = Color(0xFFF1F5F9)
val MScanBorderLight = Color(0xFFE2E8F0)

val MScanSurfaceDark = Color(0xFF1E293B)
val MScanSurfaceVariantDark = Color(0xFF293548)
val MScanBorderDark = Color(0xFF334155)

// Compatibility aliases preserving downstream references while enforcing clean Ink/Paper/Orange palette
val MScanOrange = MScanAccentOrange
val MScanOrangeDeep = Color(0xFFD93F1E)
val MScanLime = Color(0xFFFFEDE8)
val MScanLimeDark = Color(0xFFFFD8CF)
val MScanCreamLight = MScanPaper
val MScanNearBlackDark = MScanInk
val MScanInkLight = MScanInk
val MScanInkSecondaryLight = MScanMutedLight
val MScanInkDark = MScanPaper
val MScanInkSecondaryDark = MScanMutedDark

// Semantic Status Colors (>= 4.5:1 accessible)
val MScanVerifiedLight = Color(0xFF0F766E)
val MScanVerifiedDark = Color(0xFF34D399)
val MScanErrorLight = Color(0xFFDC2626)
val MScanErrorDark = Color(0xFFF87171)
val MScanWarningLight = Color(0xFFB45309)
val MScanWarningDark = Color(0xFFFBBF24)

// My Library Design System Color Roles (matching CSS variables: --bg1..--pop)
val LibraryLightBg1 = Color(0xFFF9F7F4)
val LibraryLightBg2 = Color(0xFFF2EFEA)
val LibraryLightCard = Color(0xFFFFFFFF)
val LibraryLightInk = Color(0xFF141518)
val LibraryLightSub = Color(0xFF6B7280)
val LibraryLightLine = Color(0xFFE7E4DE)
val LibraryLightAcc = Color(0xFFFF5A36)
val LibraryLightAccT = Color(0xFFFFEFEA)
val LibraryLightAccD = Color(0xFFD93F1E)
val LibraryLightPop = Color(0xFFFFFFFF)

val LibraryDarkBg1 = Color(0xFF0F131A)
val LibraryDarkBg2 = Color(0xFF161C27)
val LibraryDarkCard = Color(0xFF1C2432)
val LibraryDarkInk = Color(0xFFF8FAFC)
val LibraryDarkSub = Color(0xFF94A3B8)
val LibraryDarkLine = Color(0xFF2B3548)
val LibraryDarkAcc = Color(0xFFFF6B47)
val LibraryDarkAccT = Color(0x2EFF5A36)
val LibraryDarkAccD = Color(0xFFFF8A6B)
val LibraryDarkPop = Color(0xFF212B3B)

// AI Hub Design System Color Roles (matching CSS variables: --bg1..--onuser + always-dark composer)
val AiHubLightBg1 = Color(0xFFD9EAEF)
val AiHubLightBg2 = Color(0xFFF4F6F9)
val AiHubLightCard = Color(0xCCFFFFFF)
val AiHubLightInk = Color(0xFF14202B)
val AiHubLightSub = Color(0xFF566472)
val AiHubLightLine = Color(0x1714202B)
val AiHubLightTeal = Color(0xFF0F766E)
val AiHubLightTealT = Color(0xFFDDF1EE)
val AiHubLightTealD = Color(0xFF0F766E)
val AiHubLightUser = Color(0xFF14202B)
val AiHubLightOnUser = Color(0xFFFFFFFF)

val AiHubDarkBg1 = Color(0xFF0E161B)
val AiHubDarkBg2 = Color(0xFF141820)
val AiHubDarkCard = Color(0x12FFFFFF)
val AiHubDarkInk = Color(0xFFEAF1F5)
val AiHubDarkSub = Color(0xFF9AA8B4)
val AiHubDarkLine = Color(0x1AFFFFFF)
val AiHubDarkTeal = Color(0xFF0F766E)
val AiHubDarkTealT = Color(0xFF12332F)
val AiHubDarkTealD = Color(0xFF7DD9CE)
val AiHubDarkUser = Color(0xFFEAF1F5)
val AiHubDarkOnUser = Color(0xFF14202B)

val AiAmbientBlobTeal = Color(0xFF5EEAD4)
val AiAmbientBlobIndigo = Color(0xFFA5B4FC)

// Always-Dark AI Hub Composer & Suggestion Chips
val AiComposerSurface = Color(0xFF18181B)
val AiComposerBorder = Color(0xFF2A2A2F)
val AiComposerFocusBorder = Color(0xFF5B5BD6)
val AiComposerFocusGlow = Color(0x406366F1)
val AiComposerText = Color(0xFFF4F4F5)
val AiComposerPill = Color(0xFF27272C)
val AiComposerPillHover = Color(0xFF303036)
val AiComposerHint = Color(0xFF8C8C94)
val AiComposerIconMuted = Color(0xFFA1A1AA)
val AiComposerSendIdle = Color(0xFF3E3C6E)
val AiComposerSendIdleIcon = Color(0xFF9C9CB8)
val AiComposerSendActive = Color(0xFF6366F1)
val AiComposerListening = Color(0xFFE5484D)
val AiComposerDeepActive = Color(0xFF3A3980)
val AiComposerDeepOnActive = Color(0xFFE0E0FF)
val AiComposerMenuBg = Color(0xFF232328)
val AiComposerMenuBorder = Color(0xFF34343A)
val AiComposerMenuHover = Color(0xFF2E2E35)
val AiComposerMenuSub = Color(0xFF9A9AA4)
val AiComposerMenuCheck = Color(0xFF818CF8)
val AiComposerRingIndigo = Color(0xFF6366F1)
val AiComposerRingTeal = Color(0xFF14B8A6)
val AiComposerRingPink = Color(0xFFF472B6)
val AiChipGradStart = Color(0xFF3A4555)
val AiChipGradEnd = Color(0xFF566174)
val AiChipInnerBorder = Color(0x47FFFFFF)

/**
 * Curated m-scan themes plus Custom color theme support.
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
        displayName = "m-scan Editorial",
        subtitle = "Ink, paper & signal orange",
        actionHex = "#FF5A36",
        selectedHex = "#FFEDE8",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    ),
    EMBER_SAGE(
        displayName = "Warm Folio",
        subtitle = "Signal orange & stone",
        actionHex = "#EA580C",
        selectedHex = "#FFEDD5",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    ),
    AMBER_PINE(
        displayName = "Slate Sage",
        subtitle = "Deep teal & slate paper",
        actionHex = "#0F766E",
        selectedHex = "#CCFBF1",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    ),
    COBALT_MIST(
        displayName = "Cobalt Ledger",
        subtitle = "Precision blue & cool paper",
        actionHex = "#2563EB",
        selectedHex = "#DBEAFE",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    ),
    PLUM_GOLD(
        displayName = "Ink Archive",
        subtitle = "Monochrome ink & slate",
        actionHex = "#334155",
        selectedHex = "#E2E8F0",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    ),
    ROYAL_INDIGO(
        displayName = "Royal Indigo",
        subtitle = "Electric indigo & mist",
        actionHex = "#4F46E5",
        selectedHex = "#E0E7FF",
        lightBgHex = "#F7F8FC",
        darkBgHex = "#0F1322"
    ),
    EMERALD_LEAF(
        displayName = "Emerald Leaf",
        subtitle = "Fresh jade & crisp mint",
        actionHex = "#059669",
        selectedHex = "#D1FAE5",
        lightBgHex = "#F5FBF8",
        darkBgHex = "#0C1814"
    ),
    ROSE_QUARTZ(
        displayName = "Rose Quartz",
        subtitle = "Crimson rose & blush",
        actionHex = "#E11D48",
        selectedHex = "#FFE4E6",
        lightBgHex = "#FDF7F8",
        darkBgHex = "#1A1016"
    ),
    AMETHYST_DUSK(
        displayName = "Amethyst Dusk",
        subtitle = "Deep violet & lavender",
        actionHex = "#7C3AED",
        selectedHex = "#EDE9FE",
        lightBgHex = "#F9F7FD",
        darkBgHex = "#151022"
    ),
    OCEAN_CYAN(
        displayName = "Ocean Cyan",
        subtitle = "Cerulean sky & ice",
        actionHex = "#0284C7",
        selectedHex = "#E0F2FE",
        lightBgHex = "#F4FAFD",
        darkBgHex = "#0D1720"
    ),
    CUSTOM(
        displayName = "Custom",
        subtitle = "Your accent & surface tint",
        actionHex = "#FF5A36",
        selectedHex = "#FFEDE8",
        lightBgHex = "#F8FAFC",
        darkBgHex = "#111827"
    );

    fun actionColor(): Color = parseHexColor(actionHex, MScanAccentOrange)
    fun selectedColor(): Color = parseHexColor(selectedHex, MScanLime)
    fun lightBackground(): Color = parseHexColor(lightBgHex, MScanPaper)
    fun darkBackground(): Color = parseHexColor(darkBgHex, MScanInk)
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
 * WCAG 2.1 contrast ratio helper to verify >= 4.5:1 text readability on paper, ink, and accent surfaces.
 */
fun contrastRatio(foreground: Color, background: Color): Double {
    val l1 = foreground.luminance().toDouble()
    val l2 = background.luminance().toDouble()
    val bright = max(l1, l2)
    val dark = min(l1, l2)
    return (bright + 0.05) / (dark + 0.05)
}

fun accessibleContentColor(background: Color): Color {
    val onWhite = contrastRatio(Color.White, background)
    val onInk = contrastRatio(MScanInk, background)
    return if (onWhite >= 4.5) Color.White else if (onInk >= onWhite) MScanInk else Color.White
}

/**
 * Curated swatches for the Custom color theme picker.
 */
val CustomActionSwatches = listOf(
    "#FF5A36",
    "#DC2626",
    "#D97706",
    "#0F766E",
    "#2563EB",
    "#4F46E5",
    "#334155",
    "#111827"
)

val CustomSelectedSwatches = listOf(
    "#FFEDE8",
    "#E2E8F0",
    "#CCFBF1",
    "#DBEAFE",
    "#FEF3C7",
    "#E0E7FF",
    "#F1F5F9",
    "#FCE7F3"
)
