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
    val onAccent: Color,
    val tealT: Color,
    val tealD: Color,
    val user: Color,
    val onUser: Color,
    val blobPrimary: Color,
    val blobSecondary: Color,
    val blobTertiary: Color,
    val blobAlpha: Float,
    // Floating glass pill & card tokens (blur + solid fallback)
    val glassSurfaceScrolled: Color,
    val glassSurfaceTop: Color,
    val glassSurfaceFallback: Color,
    val glassBorder: Color,
    val glassButtonBg: Color,
    val glassShadow: Color,
    val badgeBg: Color,
    val badgeRing: Color,
    // Adaptive Light/Dark + theme-tinted composer, menu, and suggestion chip roles
    val composerSurface: Color,
    val composerSurfaceFallback: Color,
    val composerBorder: Color,
    val composerFocusBorder: Color,
    val composerFocusGlow: Color,
    val composerText: Color,
    val composerHint: Color,
    val composerPill: Color,
    val composerIconMuted: Color,
    val composerSendIdle: Color,
    val composerSendIdleIcon: Color,
    val composerSendActive: Color,
    val composerOnSendActive: Color,
    val composerDeepActive: Color,
    val composerDeepOnActive: Color,
    val composerMenuBg: Color,
    val composerMenuBorder: Color,
    val composerMenuHover: Color,
    val composerMenuSub: Color,
    val composerMenuCheck: Color,
    val ringColor1: Color,
    val ringColor2: Color,
    val ringColor3: Color,
    val deepRing1: Color,
    val deepRing2: Color,
    val deepRing3: Color,
    val chipStart: Color,
    val chipEnd: Color,
    val chipText: Color,
    val chipBorder: Color,
    val chipIconTint: Color
)

private fun buildAiHubColorRoles(
    darkTheme: Boolean,
    accent: Color,
    selected: Color,
    lightBg: Color,
    darkBg: Color
): AiHubColorRoles {
    val warmOrange = Color(0xFFCC4A0A)
    val resolvedAccent = if (accent == MScanAccentOrange) warmOrange else accent
    val onAccent = accessibleContentColor(resolvedAccent)
    val accessibleLightAccent = if (contrastRatio(resolvedAccent, Color.White) >= 4.5) {
        resolvedAccent
    } else {
        blendColors(resolvedAccent, Color(0xFF2A2420), 0.25f)
    }
    val accessibleDarkAccent = blendColors(resolvedAccent, Color.White, 0.32f)

    // Warm busy ring (orange, peach, rose) + golden Deep busy ring
    val busyOrange = resolvedAccent
    val busyPeach = Color(0xFFF6A67E)
    val busyRose = Color(0xFFE86B7A)
    val deepGold1 = Color(0xFFF59E0B)
    val deepGold2 = Color(0xFFFF7A1A)
    val deepGold3 = Color(0xFFFDE68A)

    return if (!darkTheme) {
        AiHubColorRoles(
            isDark = false,
            bg1 = Color(0xFFF9E2D3),
            bg2 = Color(0xFFFBF1E9),
            card = Color(0xCCFFFFFF),
            ink = Color(0xFF2A2420),
            sub = Color(0xFF6B5F55),
            line = Color(0xBFFFFFFF),
            teal = resolvedAccent,
            onAccent = onAccent,
            tealT = blendColors(Color(0xFFFDF3EC), resolvedAccent, 0.14f),
            tealD = accessibleLightAccent,
            user = resolvedAccent,
            onUser = Color.White,
            blobPrimary = Color(0xFFFF8F4D),
            blobSecondary = Color(0xFFCC4A0A),
            blobTertiary = Color(0xFFF7B08A),
            blobAlpha = 0.32f,
            glassSurfaceScrolled = Color(0x8CFFFFFF), // 55% white
            glassSurfaceTop = Color(0x59FFFFFF),      // 35% white at very top
            glassSurfaceFallback = Color(0xE0FFFFFF), // 88% solid white fallback on API <= 30
            glassBorder = Color(0xBFFFFFFF),          // 75% white 1dp border
            glassButtonBg = Color(0xB3FFFFFF),        // 70% white round buttons
            glassShadow = Color(0x267A3410),          // soft warm peach-brown shadow
            badgeBg = resolvedAccent,
            badgeRing = Color(0xFFFBF1E9),
            composerSurface = Color(0x8CFFFFFF),      // 55% white glass
            composerSurfaceFallback = Color(0xDEFFFFFF), // 87% white fallback
            composerBorder = Color(0xBFFFFFFF),
            composerFocusBorder = resolvedAccent.copy(alpha = 0.72f),
            composerFocusGlow = resolvedAccent.copy(alpha = 0.24f),
            composerText = Color(0xFF2A2420),
            composerHint = Color(0xFF6B5F55),         // high-contrast >= 4.5:1 muted warm ink
            composerPill = Color(0xB3FFFFFF),
            composerIconMuted = Color(0xFF6B5F55),
            composerSendIdle = resolvedAccent,
            composerSendIdleIcon = Color.White,
            composerSendActive = resolvedAccent,
            composerOnSendActive = Color.White,
            composerDeepActive = resolvedAccent,
            composerDeepOnActive = Color.White,
            composerMenuBg = Color(0xF5FFFBF8),
            composerMenuBorder = Color(0xCCFFFFFF),
            composerMenuHover = blendColors(Color(0xFFFDF3EC), resolvedAccent, 0.14f),
            composerMenuSub = Color(0xFF6B5F55),
            composerMenuCheck = accessibleLightAccent,
            ringColor1 = busyOrange,
            ringColor2 = busyPeach,
            ringColor3 = busyRose,
            deepRing1 = deepGold1,
            deepRing2 = deepGold2,
            deepRing3 = deepGold3,
            chipStart = Color(0x99FFFFFF),
            chipEnd = Color(0x8CFFF5EE),
            chipText = Color(0xFF2A2420),
            chipBorder = Color(0xC7FFFFFF),
            chipIconTint = resolvedAccent
        )
    } else {
        AiHubColorRoles(
            isDark = true,
            bg1 = Color(0xFF1B1512),
            bg2 = Color(0xFF120F0D),
            card = Color(0x24FFFFFF),
            ink = Color(0xFFF6EFEA),
            sub = Color(0xFFB9ACA2),
            line = Color(0x29FFFFFF),
            teal = accessibleDarkAccent,
            onAccent = Color(0xFF1A120E),
            tealT = blendColors(Color(0xFF261C17), resolvedAccent, 0.34f),
            tealD = accessibleDarkAccent,
            user = resolvedAccent,
            onUser = Color.White,
            blobPrimary = Color(0xFFCC4A0A),
            blobSecondary = Color(0xFFE87A42),
            blobTertiary = Color(0xFFA83E12),
            blobAlpha = 0.22f,
            glassSurfaceScrolled = Color(0x99241D19), // 60% dark warm glass
            glassSurfaceTop = Color(0x66241D19),      // 40% dark warm glass at top
            glassSurfaceFallback = Color(0xE6221B17), // 90% solid dark fallback
            glassBorder = Color(0x33FFFFFF),          // 20% crisp white hairline
            glassButtonBg = Color(0x29FFFFFF),
            glassShadow = Color(0x70000000),
            badgeBg = resolvedAccent,
            badgeRing = Color(0xFF1B1512),
            composerSurface = Color(0xA6221B17),
            composerSurfaceFallback = Color(0xEB221B17),
            composerBorder = Color(0x33FFFFFF),
            composerFocusBorder = accessibleDarkAccent.copy(alpha = 0.75f),
            composerFocusGlow = resolvedAccent.copy(alpha = 0.32f),
            composerText = Color(0xFFF6EFEA),
            composerHint = Color(0xFFB9ACA2),
            composerPill = Color(0x24FFFFFF),
            composerIconMuted = Color(0xFFCBBDB3),
            composerSendIdle = resolvedAccent,
            composerSendIdleIcon = Color.White,
            composerSendActive = resolvedAccent,
            composerOnSendActive = Color.White,
            composerDeepActive = resolvedAccent,
            composerDeepOnActive = Color.White,
            composerMenuBg = Color(0xF5221B17),
            composerMenuBorder = Color(0x38FFFFFF),
            composerMenuHover = blendColors(Color(0xFF2C221D), resolvedAccent, 0.34f),
            composerMenuSub = Color(0xFFB9ACA2),
            composerMenuCheck = accessibleDarkAccent,
            ringColor1 = busyOrange,
            ringColor2 = busyPeach,
            ringColor3 = busyRose,
            deepRing1 = deepGold1,
            deepRing2 = deepGold2,
            deepRing3 = deepGold3,
            chipStart = Color(0x8A28201B),
            chipEnd = Color(0x7A2F241D),
            chipText = Color(0xFFF6EFEA),
            chipBorder = Color(0x33FFFFFF),
            chipIconTint = accessibleDarkAccent
        )
    }
}

val LocalMScanColors = staticCompositionLocalOf {
    buildExtendedColors(darkTheme = false, action = MScanAccentOrange, selected = MScanLime)
}

val LocalLibraryColors = staticCompositionLocalOf {
    buildLibraryColorRoles(darkTheme = false, accent = MScanAccentOrange)
}

val LocalAiHubColors = staticCompositionLocalOf {
    buildAiHubColorRoles(
        darkTheme = false,
        accent = MScanAccentOrange,
        selected = MScanLime,
        lightBg = MScanPaper,
        darkBg = MScanInk
    )
}

val LocalReducedMotion = staticCompositionLocalOf { false }

val MScanShapes = Shapes(
    small = MScanRadii.SmallShape,
    medium = MScanRadii.CardShape,
    large = MScanRadii.CardShape,
    extraLarge = RoundedCornerShape(28.dp)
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
    val aiHubColors = remember(darkTheme, actionColor, selectedColor, lightBg, darkBg) {
        buildAiHubColorRoles(
            darkTheme = darkTheme,
            accent = actionColor,
            selected = selectedColor,
            lightBg = lightBg,
            darkBg = darkBg
        )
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
