package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanAccentOrange
import com.example.ui.theme.MScanInk
import com.example.ui.theme.MScanPaper
import com.example.ui.theme.MScanWordmarkStyle

enum class MScanLogoVariant {
    AUTO,
    LIGHT,
    DARK,
    MONO,
    ORANGE_SQUARE
}

/**
 * Single source of truth for the exact 120x120 m-scan document geometry:
 * - Page outline: M72 14 H30 V106 H94 V36 L72 14
 * - Fold (filled): M72 14 L94 36 H72 Z
 * - "m": M44 86 V58 M44 68 a9 9 0 0 1 18 0 V86 M62 68 a9 9 0 0 1 18 0 V86
 */
object MScanMarkGeometry {
    const val GRID_SIZE = 120f
    const val STROKE_WIDTH_GRID = 6.5f

    fun buildPageOutlinePath(scale: Float, closedForClip: Boolean = false): Path {
        return Path().apply {
            moveTo(72f * scale, 14f * scale)
            lineTo(30f * scale, 14f * scale)
            lineTo(30f * scale, 106f * scale)
            lineTo(94f * scale, 106f * scale)
            lineTo(94f * scale, 36f * scale)
            lineTo(72f * scale, 14f * scale)
            if (closedForClip) close()
        }
    }

    fun buildFoldPath(scale: Float): Path {
        return Path().apply {
            moveTo(72f * scale, 14f * scale)
            lineTo(94f * scale, 36f * scale)
            lineTo(72f * scale, 36f * scale)
            close()
        }
    }

    fun buildLetterMPath(scale: Float): Path {
        return Path().apply {
            // M44 86 V58
            moveTo(44f * scale, 86f * scale)
            lineTo(44f * scale, 58f * scale)
            // M44 68 a9 9 0 0 1 18 0 V86
            moveTo(44f * scale, 68f * scale)
            arcTo(
                rect = Rect(44f * scale, 59f * scale, 62f * scale, 77f * scale),
                startAngleDegrees = 180f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            lineTo(62f * scale, 86f * scale)
            // M62 68 a9 9 0 0 1 18 0 V86
            moveTo(62f * scale, 68f * scale)
            arcTo(
                rect = Rect(62f * scale, 59f * scale, 80f * scale, 77f * scale),
                startAngleDegrees = 180f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            lineTo(80f * scale, 86f * scale)
        }
    }
}

@Composable
fun MScanMonolineMark(
    modifier: Modifier = Modifier,
    variant: MScanLogoVariant = MScanLogoVariant.AUTO,
    size: Dp = 28.dp,
    contentDescription: String? = "m-scan mark"
) {
    val ext = LocalMScanColors.current
    val resolvedVariant = if (variant == MScanLogoVariant.AUTO) {
        if (ext.isDark) MScanLogoVariant.DARK else MScanLogoVariant.LIGHT
    } else {
        variant
    }

    val strokeColor = when (resolvedVariant) {
        MScanLogoVariant.LIGHT, MScanLogoVariant.ORANGE_SQUARE -> MScanInk
        MScanLogoVariant.DARK -> MScanPaper
        MScanLogoVariant.MONO -> MaterialTheme.colorScheme.onSurface
        MScanLogoVariant.AUTO -> MScanInk
    }
    val foldColor = when (resolvedVariant) {
        MScanLogoVariant.MONO -> strokeColor.copy(alpha = 0.22f)
        MScanLogoVariant.ORANGE_SQUARE -> MScanInk.copy(alpha = 0.22f)
        else -> MScanAccentOrange
    }

    val markSemantics = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }

    if (resolvedVariant == MScanLogoVariant.ORANGE_SQUARE) {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(size * 0.24f))
                .background(MScanAccentOrange)
                .then(markSemantics),
            contentAlignment = Alignment.Center
        ) {
            MonolineCanvas(
                strokeColor = MScanInk,
                foldColor = MScanInk,
                modifier = Modifier.size(size * 0.68f)
            )
        }
    } else {
        MonolineCanvas(
            strokeColor = strokeColor,
            foldColor = foldColor,
            modifier = modifier
                .size(size)
                .then(markSemantics)
        )
    }
}

@Composable
fun MScanAppBadge(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    orangeVariant: Boolean = false
) {
    val bg = if (orangeVariant) MScanAccentOrange else MScanInk
    val stroke = if (orangeVariant) MScanInk else Color.White
    val fold = if (orangeVariant) MScanInk else MScanAccentOrange
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        MonolineCanvas(
            strokeColor = stroke,
            foldColor = fold,
            modifier = Modifier.size(size * 0.68f)
        )
    }
}

@Composable
private fun MonolineCanvas(
    strokeColor: Color,
    foldColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val scale = size.minDimension / MScanMarkGeometry.GRID_SIZE
        val strokeWidthPx = MScanMarkGeometry.STROKE_WIDTH_GRID * scale
        val strokeStyle = Stroke(
            width = strokeWidthPx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )

        val clipShape = MScanMarkGeometry.buildPageOutlinePath(scale, closedForClip = true)
        clipPath(clipShape) {
            drawPath(
                path = MScanMarkGeometry.buildFoldPath(scale),
                color = foldColor
            )
        }
        drawPath(
            path = MScanMarkGeometry.buildPageOutlinePath(scale),
            color = strokeColor,
            style = strokeStyle
        )
        drawPath(
            path = MScanMarkGeometry.buildLetterMPath(scale),
            color = strokeColor,
            style = strokeStyle
        )
    }
}

@Composable
fun MScanWordmark(
    modifier: Modifier = Modifier,
    markSize: Dp = 26.dp,
    variant: MScanLogoVariant = MScanLogoVariant.AUTO,
    textStyle: TextStyle = MScanWordmarkStyle,
    textColor: Color = MaterialTheme.colorScheme.onBackground
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        MScanMonolineMark(
            variant = variant,
            size = markSize,
            contentDescription = "m-scan"
        )
        Text(
            text = "m-scan",
            style = textStyle,
            color = textColor
        )
    }
}

@Composable
fun MScanLogoPill(modifier: Modifier = Modifier) {
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        strong = true
    ) {
        MScanWordmark(
            markSize = 22.dp,
            textStyle = MScanWordmarkStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit.Unspecified),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
