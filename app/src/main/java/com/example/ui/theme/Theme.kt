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
    val SmallShape = RoundedCornerShape(16.dp)
    val CardShape = RoundedCornerShape(26.dp)
    val HeroShape = RoundedCornerShape(30.dp)
    val IslandShape = RoundedCornerShape(36.dp)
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
    const val TabExitDurationMs = 140
    const val TabEnterDurationMs = 340
    const val TabEnterDelayMs = 0
    const val TabDurationMs = 340
    const val DetailDurationMs = 380
    const val DetailPopDurationMs = 320
    const val RevealDurationMs = 240
    const val RevealStaggerMs = 0
    const val IslandAutoCollapseMs = 2600L
    const val PressScale = 0.96f

    fun <T> islandSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = 360f
    )

    fun <T> menuSpring() = spring<T>(
        dampingRatio = 0.74f,
        stiffness = 420f
    )

    fun <T> toggleSpring() = spring<T>(
        dampingRatio = 0.62f,
        stiffness = 420f
    )

    fun <T> popSpring() = spring<T>(
        dampingRatio = 0.52f,
        stiffness = 460f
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
    val limeSoftHeader: Color = selectedTint.copy(alpha = if (isDark) 0.42f else 0.78f),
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
    val darkSelectedTint = blendColors(Color(0xFF191D16), selected, 0.24f)
    val resolvedSelected = if (darkTheme) darkSelectedTint else selected
    val onSelected = if (darkTheme) Color(0xFFF2F1EC) else accessibleContentColor(selected)

    return if (!darkTheme) {
        val warmOrb1 = blendColors(action, Color(0xFFFFD4A8), 0.38f)
        val warmOrb2 = blendColors(selected, Color(0xFFD5EB8E), 0.25f)
        val warmOrb3 = blendColors(action, Color(0xFFFFE5CC), 0.62f)
        MScanExtendedColors(
            isDark = false,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = resolvedSelected,
            onSelectedTint = onSelected,
            // Authentic frosted glass matching HTML --glass (.55-.64) & --glass2 (.78-.86) with >=4.5:1 ink contrast
            glassSurface = Color(0x9EFFFFFF),
            glassSurfaceStrong = Color(0xDBFFFFFF),
            glassBorder = Color(0xB8FFFFFF),
            glassEdge = Color(0x141B1D1F),
            glassTopHighlight = Color(0xCCFFFFFF),
            glassShadow = Color(0x1C3C280A),
            orbPrimary = warmOrb1.copy(alpha = 0.56f),
            orbSecondary = warmOrb2.copy(alpha = 0.62f),
            orbTertiary = warmOrb3.copy(alpha = 0.52f),
            verifiedGreen = MScanVerifiedLight,
            warningAmber = MScanWarningLight,
            navIslandSurface = Color(0xB3FFFFFF),
            navIslandBorder = Color(0xC8FFFFFF),
            navInactiveIcon = Color(0xFF6C6F6B),
            skeletonBase = Color(0xFFE8E6DD),
            skeletonHighlight = Color(0xFFF4F3EC)
        )
    } else {
        val darkOrb1 = blendColors(action, Color(0xFFFFB26B), 0.30f)
        val darkOrb2 = blendColors(selected, Color(0xFFD5EB8E), 0.25f)
        val darkOrb3 = blendColors(action, Color(0xFFFFD9B8), 0.45f)
        MScanExtendedColors(
            isDark = true,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = resolvedSelected,
            onSelectedTint = onSelected,
            // Translucent dark obsidian glass matching HTML dark --glass & --glass2
            glassSurface = Color(0x99282B2A),
            glassSurfaceStrong = Color(0xCC3C403E),
            glassBorder = Color(0x21FFFFFF),
            glassEdge = Color(0x17FFFFFF),
            glassTopHighlight = Color(0x24FFFFFF),
            glassShadow = Color(0x66000000),
            orbPrimary = darkOrb1.copy(alpha = 0.22f),
            orbSecondary = darkOrb2.copy(alpha = 0.18f),
            orbTertiary = darkOrb3.copy(alpha = 0.18f),
            verifiedGreen = MScanVerifiedDark,
            warningAmber = MScanWarningDark,
            navIslandSurface = Color(0xAD282B2A),
            navIslandBorder = Color(0x24FFFFFF),
            navInactiveIcon = Color(0xFF9A9D98),
            skeletonBase = Color(0xFF252829),
            skeletonHighlight = Color(0xFF323638)
        )
    }
}

val LocalMScanColors = staticCompositionLocalOf {
    buildExtendedColors(darkTheme = false, action = MScanOrange, selected = MScanLime)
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
        parseHexColor(customActionHex, MScanOrange)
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
            primaryContainer = actionColor.copy(alpha = 0.22f),
            onPrimaryContainer = MScanInkDark,
            secondary = selectedColor,
            onSecondary = onSelected,
            secondaryContainer = selectedColor.copy(alpha = 0.22f),
            onSecondaryContainer = MScanInkDark,
            tertiary = selectedColor,
            onTertiary = onSelected,
            background = darkBg,
            onBackground = MScanInkDark,
            surface = Color(0xFF1A1D1F),
            onSurface = MScanInkDark,
            surfaceVariant = Color(0xFF24282B),
            onSurfaceVariant = MScanInkSecondaryDark,
            outline = Color(0xFF343A3E),
            error = MScanErrorDark,
            onError = MScanNearBlackDark
        )
    } else {
        lightColorScheme(
            primary = actionColor,
            onPrimary = onAction,
            primaryContainer = actionColor.copy(alpha = 0.14f),
            onPrimaryContainer = MScanInkLight,
            secondary = selectedColor,
            onSecondary = onSelected,
            secondaryContainer = selectedColor.copy(alpha = 0.72f),
            onSecondaryContainer = MScanInkLight,
            tertiary = MScanInkLight,
            onTertiary = selectedColor,
            background = lightBg,
            onBackground = MScanInkLight,
            surface = Color(0xFFFFFFFF),
            onSurface = MScanInkLight,
            surfaceVariant = Color(0xFFECEBE4),
            onSurfaceVariant = MScanInkSecondaryLight,
            outline = Color(0xFFD9D8D0),
            error = MScanErrorLight,
            onError = Color.White
        )
    }

    val extended = remember(darkTheme, actionColor, selectedColor) {
        buildExtendedColors(darkTheme, actionColor, selectedColor)
    }

    CompositionLocalProvider(
        LocalMScanColors provides extended,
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
