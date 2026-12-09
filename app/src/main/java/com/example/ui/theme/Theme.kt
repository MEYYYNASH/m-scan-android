package com.example.ui.theme

import android.provider.Settings
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

/**
 * Strict three-radius geometry system for M-Scan glass UI:
 * - 16.dp for small controls, badges, inputs, and chips
 * - 26.dp for cards, popovers, dialogs, and sheets
 * - Full pill (CircleShape) for buttons and floating islands
 */
object MScanRadii {
    val Small = 16.dp
    val Card = 26.dp
    val Hero = 30.dp
    val Island = 36.dp
    val LibraryCard = 22.dp
    val LibraryThumb = 14.dp
    val SmallShape = RoundedCornerShape(16.dp)
    val CardShape = RoundedCornerShape(26.dp)
    val HeroShape = RoundedCornerShape(30.dp)
    val IslandShape = RoundedCornerShape(36.dp)
    val LibraryCardShape = RoundedCornerShape(22.dp)
    val LibraryThumbShape = RoundedCornerShape(14.dp)
    val PillShape = CircleShape
}

object MScanSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object MScanMotion {
    const val TabExitDurationMs = 200
    const val TabEnterDurationMs = 220
    const val TabEnterDelayMs = 0
    const val TabDurationMs = 220
    const val DetailDurationMs = 240
    const val DetailPopDurationMs = 220
    const val PressDurationMs = 120
    const val CornerSnapDurationMs = 200
    const val SaveItemDurationMs = 250
    const val RevealDurationMs = 200
    const val RevealStaggerMs = 0
    const val IslandAutoCollapseMs = 2400L
    const val PressScale = 0.96f

    fun <T> islandSpring() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = 480f
    )

    fun <T> menuSpring() = spring<T>(
        dampingRatio = 0.88f,
        stiffness = 520f
    )

    fun <T> toggleSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = 520f
    )

    fun <T> popSpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = 540f
    )
}

@Immutable
data class MScanExtendedColors(
    val isDark: Boolean,
    val actionAccent: Color,
    val onActionAccent: Color,
    val selectedTint: Color,
    val onSelectedTint: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val glassEdge: Color,
    val glassTopHighlight: Color,
    val glassShadow: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbTertiary: Color,
    val verifiedGreen: Color,
    val warningAmber: Color,
    val navIslandSurface: Color,
    val navIslandBorder: Color,
    val navInactiveIcon: Color,
    val skeletonBase: Color,
    val skeletonHighlight: Color,
    // Compatibility aliases
    val limeAccent: Color = selectedTint,
    val limeSoftHeader: Color = selectedTint.copy(alpha = if (isDark) 0.42f else 0.85f),
    val onLimeAccent: Color = onSelectedTint,
    val orangeHero: Color = actionAccent,
    val onOrangeHero: Color = onActionAccent,
    val cardSubtleSurface: Color = glassSurface
)

private fun blendColors(base: Color, target: Color, ratio: Float): Color {
    val t = ratio.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = base.red * inv + target.red * t,
        green = base.green * inv + target.green * t,
        blue = base.blue * inv + target.blue * t,
        alpha = 1f
    )
}

private fun buildExtendedColors(
    darkTheme: Boolean,
    action: Color,
    selected: Color
): MScanExtendedColors {
    val onAction = accessibleContentColor(action)
    val darkSelectedTint = blendColors(MScanSurfaceDark, action, 0.22f)
    val resolvedSelected = if (darkTheme) darkSelectedTint else selected
    val onSelected = if (darkTheme) MScanPaper else accessibleContentColor(selected)

    return if (!darkTheme) {
        MScanExtendedColors(
            isDark = false,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = resolvedSelected,
            onSelectedTint = onSelected,
            glassSurface = Color(0xBDFFFFFF),
            glassSurfaceStrong = Color(0xE3FFFFFF),
            glassBorder = Color(0x99CBD5E1),
            glassEdge = Color(0x140F172A),
            glassTopHighlight = Color(0xFAFFFFFF),
            glassShadow = Color(0x180F172A),
            orbPrimary = Color(0x3893C5FD),
            orbSecondary = action.copy(alpha = 0.13f),
            orbTertiary = Color(0x45CBD5E1),
            verifiedGreen = MScanVerifiedLight,
            warningAmber = MScanWarningLight,
            navIslandSurface = Color(0xD8FFFFFF),
            navIslandBorder = Color(0xCCFFFFFF),
            navInactiveIcon = MScanMutedLight,
            skeletonBase = Color(0xFFE2E8F0),
            skeletonHighlight = Color(0xFFF1F5F9)
        )
    } else {
        MScanExtendedColors(
            isDark = true,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = resolvedSelected,
            onSelectedTint = onSelected,
            glassSurface = Color(0xA3162033),
            glassSurfaceStrong = Color(0xCF1D293F),
            glassBorder = Color(0x28E2E8F0),
            glassEdge = Color(0x18FFFFFF),
            glassTopHighlight = Color(0x45FFFFFF),
            glassShadow = Color(0x70000000),
            orbPrimary = Color(0x362563EB),
            orbSecondary = action.copy(alpha = 0.18f),
            orbTertiary = Color(0x240EA5E9),
            verifiedGreen = MScanVerifiedDark,
            warningAmber = MScanWarningDark,
            navIslandSurface = Color(0xC2131C2E),
            navIslandBorder = Color(0x38FFFFFF),
            navInactiveIcon = MScanMutedDark,
            skeletonBase = Color(0xFF1E293B),
            skeletonHighlight = Color(0xFF334155)
        )
    }
}

@Immutable
data class LibraryColorRoles(
    val bg1: Color,
    val bg2: Color,
    val card: Color,
    val ink: Color,
    val sub: Color,
    val line: Color,
    val acc: Color,
    val accT: Color,
    val accD: Color,
    val pop: Color
)

private fun buildLibraryColorRoles(darkTheme: Boolean, accent: Color): LibraryColorRoles {
    val isDefaultOrange = accent == MScanAccentOrange
    return if (!darkTheme) {
        LibraryColorRoles(
            bg1 = LibraryLightBg1,
            bg2 = LibraryLightBg2,
            card = LibraryLightCard,
            ink = LibraryLightInk,
            sub = LibraryLightSub,
            line = LibraryLightLine,
            acc = if (isDefaultOrange) LibraryLightAcc else accent,
            accT = if (isDefaultOrange) LibraryLightAccT else accent.copy(alpha = 0.12f),
            accD = if (isDefaultOrange) LibraryLightAccD else blendColors(accent, Color.Black, 0.18f),
            pop = LibraryLightPop
        )
    } else {
        LibraryColorRoles(
            bg1 = LibraryDarkBg1,
            bg2 = LibraryDarkBg2,
            card = LibraryDarkCard,
            ink = LibraryDarkInk,
            sub = LibraryDarkSub,
            line = LibraryDarkLine,
            acc = if (isDefaultOrange) LibraryDarkAcc else accent,
            accT = if (isDefaultOrange) LibraryDarkAccT else accent.copy(alpha = 0.20f),
            accD = if (isDefaultOrange) LibraryDarkAccD else blendColors(accent, Color.White, 0.22f),
            pop = LibraryDarkPop
        )
    }
}

@Immutable
data class AiHubColorRoles(
    val isDark: Boolean,
    val bg1: Color,
    val bg2: Color,
    val card: Color,
    val ink: Color,
    val sub: Color,
    val line: Color,
    val teal: Color,
    val tealT: Color,
    val tealD: Color,
    val user: Color,
    val onUser: Color,
    val blobAlpha: Float
)

private fun buildAiHubColorRoles(darkTheme: Boolean): AiHubColorRoles =
    if (!darkTheme) {
        AiHubColorRoles(
            isDark = false,
            bg1 = AiHubLightBg1,
            bg2 = AiHubLightBg2,
            card = AiHubLightCard,
            ink = AiHubLightInk,
            sub = AiHubLightSub,
            line = AiHubLightLine,
            teal = AiHubLightTeal,
            tealT = AiHubLightTealT,
            tealD = AiHubLightTealD,
            user = AiHubLightUser,
            onUser = AiHubLightOnUser,
            blobAlpha = 0.50f
        )
    } else {
        AiHubColorRoles(
            isDark = true,
            bg1 = AiHubDarkBg1,
            bg2 = AiHubDarkBg2,
            card = AiHubDarkCard,
            ink = AiHubDarkInk,
            sub = AiHubDarkSub,
            line = AiHubDarkLine,
            teal = AiHubDarkTeal,
            tealT = AiHubDarkTealT,
            tealD = AiHubDarkTealD,
            user = AiHubDarkUser,
            onUser = AiHubDarkOnUser,
            blobAlpha = 0.22f
        )
    }

val LocalMScanColors = staticCompositionLocalOf {
    buildExtendedColors(darkTheme = false, action = MScanAccentOrange, selected = MScanLime)
}

val LocalLibraryColors = staticCompositionLocalOf {
    buildLibraryColorRoles(darkTheme = false, accent = MScanAccentOrange)
}

val LocalAiHubColors = staticCompositionLocalOf {
    buildAiHubColorRoles(darkTheme = false)
}

val LocalReducedMotion = staticCompositionLocalOf { false }

val MScanShapes = Shapes(
    small = MScanRadii.SmallShape,
    medium = MScanRadii.CardShape,
    large = MScanRadii.CardShape,
    extraLarge = MScanRadii.PillShape
)

@Composable
fun MScanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    themePreset: MScanThemePreset = MScanThemePreset.CITRUS_GLASS,
    customActionHex: String = MScanThemePreset.CITRUS_GLASS.actionHex,
    customSelectedHex: String = MScanThemePreset.CITRUS_GLASS.selectedHex,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) {
        val transitionScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
        }.getOrDefault(1f)
        val animatorScale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        transitionScale == 0f || animatorScale == 0f
    }

    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val actionColor = if (themePreset == MScanThemePreset.CUSTOM) {
        parseHexColor(customActionHex, MScanAccentOrange)
    } else {
        themePreset.actionColor()
    }
    val selectedColor = if (themePreset == MScanThemePreset.CUSTOM) {
        parseHexColor(customSelectedHex, MScanLime)
    } else {
        themePreset.selectedColor()
    }
    val lightBg = themePreset.lightBackground()
    val darkBg = themePreset.darkBackground()
    val onAction = accessibleContentColor(actionColor)
    val onSelected = accessibleContentColor(selectedColor)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = actionColor,
            onPrimary = onAction,
            primaryContainer = actionColor.copy(alpha = 0.20f),
            onPrimaryContainer = MScanPaper,
            secondary = selectedColor,
            onSecondary = onSelected,
            secondaryContainer = MScanSurfaceVariantDark,
            onSecondaryContainer = MScanPaper,
            tertiary = selectedColor,
            onTertiary = onSelected,
            background = darkBg,
            onBackground = MScanPaper,
            surface = MScanSurfaceDark,
            onSurface = MScanPaper,
            surfaceVariant = MScanSurfaceVariantDark,
            onSurfaceVariant = MScanMutedDark,
            outline = MScanBorderDark,
            error = MScanErrorDark,
            onError = MScanInk
        )
    } else {
        lightColorScheme(
            primary = actionColor,
            onPrimary = onAction,
            primaryContainer = actionColor.copy(alpha = 0.14f),
            onPrimaryContainer = MScanInk,
            secondary = selectedColor,
            onSecondary = onSelected,
            secondaryContainer = selectedColor,
            onSecondaryContainer = MScanInk,
            tertiary = MScanInk,
            onTertiary = MScanPaper,
            background = lightBg,
            onBackground = MScanInk,
            surface = MScanSurfaceLight,
            onSurface = MScanInk,
            surfaceVariant = MScanSurfaceVariantLight,
            onSurfaceVariant = MScanMutedLight,
            outline = MScanBorderLight,
            error = MScanErrorLight,
            onError = Color.White
        )
    }

    val extended = remember(darkTheme, actionColor, selectedColor) {
        buildExtendedColors(darkTheme, actionColor, selectedColor)
    }
    val libraryColors = remember(darkTheme, actionColor) {
        buildLibraryColorRoles(darkTheme, actionColor)
    }
    val aiHubColors = remember(darkTheme) {
        buildAiHubColorRoles(darkTheme)
    }

    CompositionLocalProvider(
        LocalMScanColors provides extended,
        LocalLibraryColors provides libraryColors,
        LocalAiHubColors provides aiHubColors,
        LocalReducedMotion provides reducedMotion
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = MScanShapes,
            content = content
        )
    }
}
