package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM, LIGHT, DARK
}

@Immutable
data class MScanExtendedColors(
    val limeAccent: Color,
    val limeSoftHeader: Color,
    val onLimeAccent: Color,
    val orangeHero: Color,
    val onOrangeHero: Color,
    val verifiedGreen: Color,
    val navPillBackground: Color,
    val navPillActiveCircle: Color,
    val navPillActiveIcon: Color,
    val navPillInactiveIcon: Color,
    val cardSubtleSurface: Color
)

private val LightExtendedColors = MScanExtendedColors(
    limeAccent = MScanLime,
    limeSoftHeader = Color(0xFFE7F3BE),
    onLimeAccent = MScanTextPrimaryLight,
    orangeHero = MScanOrange,
    onOrangeHero = Color.White,
    verifiedGreen = MScanVerifiedEmerald,
    navPillBackground = MScanCharcoalPill,
    navPillActiveCircle = Color.White,
    navPillActiveIcon = MScanTextPrimaryLight,
    navPillInactiveIcon = Color(0xFFA8A8A8),
    cardSubtleSurface = Color(0xFFF3F3EF)
)

private val DarkExtendedColors = MScanExtendedColors(
    limeAccent = MScanLimeVivid,
    limeSoftHeader = Color(0xFF232917),
    onLimeAccent = Color(0xFF141414),
    orangeHero = MScanOrange,
    onOrangeHero = Color.White,
    verifiedGreen = MScanVerifiedEmeraldDark,
    navPillBackground = Color(0xFF252525),
    navPillActiveCircle = MScanLimeVivid,
    navPillActiveIcon = Color(0xFF141414),
    navPillInactiveIcon = Color(0xFFB5B5B5),
    cardSubtleSurface = Color(0xFF2B2B2B)
)

val LocalMScanColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColorScheme = lightColorScheme(
    primary = MScanOrange,
    onPrimary = Color.White,
    primaryContainer = MScanOrangeSoft,
    onPrimaryContainer = MScanOrangeDark,
    secondary = MScanLime,
    onSecondary = MScanTextPrimaryLight,
    secondaryContainer = MScanLimeSoft,
    onSecondaryContainer = MScanTextPrimaryLight,
    tertiary = MScanCharcoalPill,
    onTertiary = MScanLime,
    background = MScanBgLight,
    onBackground = MScanTextPrimaryLight,
    surface = MScanSurfaceLight,
    onSurface = MScanTextPrimaryLight,
    surfaceVariant = MScanSurfaceVariantLight,
    onSurfaceVariant = MScanTextSecondaryLight,
    outline = MScanOutlineLight,
    error = MScanErrorRed,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = MScanOrange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3E220D),
    onPrimaryContainer = Color(0xFFFFBA85),
    secondary = MScanLimeVivid,
    onSecondary = Color(0xFF141414),
    secondaryContainer = Color(0xFF2A3314),
    onSecondaryContainer = MScanLime,
    tertiary = MScanLimeVivid,
    onTertiary = Color(0xFF141414),
    background = MScanBgDark,
    onBackground = MScanTextPrimaryDark,
    surface = MScanSurfaceDark,
    onSurface = MScanTextPrimaryDark,
    surfaceVariant = MScanSurfaceElevatedDark,
    onSurfaceVariant = MScanTextSecondaryDark,
    outline = MScanOutlineDark,
    error = MScanErrorRedDark,
    onError = Color(0xFF141414)
)

val MScanShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MScanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalMScanColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = MScanShapes,
            content = content
        )
    }
}
