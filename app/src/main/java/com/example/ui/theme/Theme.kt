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
    val SmallShape = RoundedCornerShape(16.dp)
    val CardShape = RoundedCornerShape(26.dp)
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
    const val TabExitDurationMs = 80
    const val TabEnterDurationMs = 230
    const val TabEnterDelayMs = 45
    const val TabDurationMs = 230
    const val DetailDurationMs = 320
    const val DetailPopDurationMs = 280
    const val RevealDurationMs = 180
    const val RevealStaggerMs = 0
    const val IslandAutoCollapseMs = 2600L
    const val PressScale = 0.965f

    fun <T> islandSpring() = spring<T>(
        dampingRatio = 0.78f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> menuSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> toggleSpring() = spring<T>(
        dampingRatio = 0.72f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> popSpring() = spring<T>(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessMedium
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
    val glassTopHighlight: Color,
    val glassShadow: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val verifiedGreen: Color,
    val warningAmber: Color,
    val navIslandSurface: Color,
    val navIslandBorder: Color,
    val navInactiveIcon: Color,
    val skeletonBase: Color,
    val skeletonHighlight: Color,
    // Compatibility aliases
    val limeAccent: Color = selectedTint,
    val limeSoftHeader: Color = selectedTint.copy(alpha = if (isDark) 0.22f else 0.52f),
    val onLimeAccent: Color = onSelectedTint,
    val orangeHero: Color = actionAccent,
    val onOrangeHero: Color = onActionAccent,
    val cardSubtleSurface: Color = glassSurface
)

private fun buildExtendedColors(
    darkTheme: Boolean,
    action: Color,
    selected: Color
): MScanExtendedColors {
    val onAction = accessibleContentColor(action)
    val onSelected = accessibleContentColor(selected)
    return if (!darkTheme) {
        MScanExtendedColors(
            isDark = false,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = selected,
            onSelectedTint = onSelected,
            // Crisp luminous ceramic white surfaces with refined hairline border (zero muddy gray fog)
            glassSurface = Color(0xFAFFFFFF),
            glassSurfaceStrong = Color(0xFFFFFFFF),
            glassBorder = Color(0xFFE7E5DD),
            glassTopHighlight = Color(0xFFFFFFFF),
            glassShadow = Color(0x0E111314),
            orbPrimary = action.copy(alpha = 0.11f),
            orbSecondary = selected.copy(alpha = 0.34f),
            verifiedGreen = MScanVerifiedLight,
            warningAmber = MScanWarningLight,
            navIslandSurface = Color(0xFAFFFFFF),
            navIslandBorder = Color(0xFFE2E0D8),
            navInactiveIcon = Color(0xFF5D6268),
            skeletonBase = Color(0xFFECEBE4),
            skeletonHighlight = Color(0xFFF6F5F0)
        )
    } else {
        MScanExtendedColors(
            isDark = true,
            actionAccent = action,
            onActionAccent = onAction,
            selectedTint = selected,
            onSelectedTint = onSelected,
            // Crisp elevated obsidian surfaces with subtle specular top edge
            glassSurface = Color(0xF5191C20),
            glassSurfaceStrong = Color(0xFF1F2328),
            glassBorder = Color(0xFF2C3138),
            glassTopHighlight = Color(0x18FFFFFF),
            glassShadow = Color(0x52000000),
            orbPrimary = action.copy(alpha = 0.12f),
            orbSecondary = selected.copy(alpha = 0.09f),
            verifiedGreen = MScanVerifiedDark,
            warningAmber = MScanWarningDark,
            navIslandSurface = Color(0xF71B1F24),
            navIslandBorder = Color(0xFF30363E),
            navInactiveIcon = Color(0xFF9EA5AC),
            skeletonBase = Color(0xFF23282E),
            skeletonHighlight = Color(0xFF2E343C)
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
