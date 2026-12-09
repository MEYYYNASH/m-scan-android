package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiProgressMath
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay

/**
 * Atmospheric frosted-glass backdrop: silky Ink/Paper base wash with soft ambient
 * light blooms so translucent glass cards visibly float with depth and clarity.
 */
@Composable
fun MScanGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalMScanColors.current
    val bgTop = if (ext.isDark) Color(0xFF0A0F1D) else Color(0xFFF8FAFC)
    val bgBottom = if (ext.isDark) Color(0xFF111827) else Color(0xFFEEF3FA)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val baseWash = Brush.verticalGradient(
                    colors = listOf(bgTop, bgBottom)
                )
                val primaryCenter = Offset(size.width * 0.14f, size.height * 0.12f)
                val primaryRadius = (size.maxDimension * 0.58f).coerceAtLeast(1f)
                val primaryBloom = Brush.radialGradient(
                    colors = listOf(ext.orbPrimary, Color.Transparent),
                    center = primaryCenter,
                    radius = primaryRadius
                )
                val secondaryCenter = Offset(size.width * 0.88f, size.height * 0.20f)
                val secondaryRadius = (size.maxDimension * 0.52f).coerceAtLeast(1f)
                val secondaryBloom = Brush.radialGradient(
                    colors = listOf(ext.orbSecondary, Color.Transparent),
                    center = secondaryCenter,
                    radius = secondaryRadius
                )
                val tertiaryCenter = Offset(size.width * 0.48f, size.height * 0.84f)
                val tertiaryRadius = (size.maxDimension * 0.62f).coerceAtLeast(1f)
                val tertiaryBloom = Brush.radialGradient(
                    colors = listOf(ext.orbTertiary, Color.Transparent),
                    center = tertiaryCenter,
                    radius = tertiaryRadius
                )
                onDrawBehind {
                    drawRect(baseWash)
                    drawRect(primaryBloom)
                    drawRect(secondaryBloom)
                    drawRect(tertiaryBloom)
                }
            },
        content = content
    )
}

/**
 * Opaque clipped route container for detail screens (PDF Studio, OCR, AI Assistant, Viewer).
 */
@Composable
fun MScanRouteBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    MScanGlassBackdrop(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
        content = content
    )
}

/**
 * Architectural frosted-glass container featuring:
 * - Translucent vertical glass fill gradient catching overhead ambient light
 * - Directional top-left specular rim highlight fading toward the bottom-right edge
 * - Soft ambient drop shadow when shadowElevation > 0.dp
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MScanRadii.CardShape,
    strong: Boolean = false,
    fillColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalMScanColors.current
    val resolvedFill = fillColor ?: if (strong) ext.glassSurfaceStrong else ext.glassSurface
    val topSheen = if (ext.isDark) {
        Color(
            red = (resolvedFill.red + 0.055f).coerceAtMost(1f),
            green = (resolvedFill.green + 0.065f).coerceAtMost(1f),
            blue = (resolvedFill.blue + 0.085f).coerceAtMost(1f),
            alpha = (resolvedFill.alpha + 0.08f).coerceAtMost(1f)
        )
    } else {
        Color(
            red = (resolvedFill.red + 0.04f).coerceAtMost(1f),
            green = (resolvedFill.green + 0.04f).coerceAtMost(1f),
            blue = (resolvedFill.blue + 0.04f).coerceAtMost(1f),
            alpha = (resolvedFill.alpha + 0.14f).coerceAtMost(0.98f)
        )
    }
    val fillBrush = remember(resolvedFill, topSheen) {
        Brush.verticalGradient(colors = listOf(topSheen, resolvedFill))
    }

    val baseEdge = borderColor ?: ext.glassBorder
    val leadingEdge = borderColor?.copy(alpha = (borderColor.alpha + 0.26f).coerceAtMost(1f))
        ?: ext.glassTopHighlight
    val trailingEdge = baseEdge.copy(alpha = (baseEdge.alpha * 0.55f).coerceAtLeast(0.08f))
    val specularBorder = remember(leadingEdge, baseEdge, trailingEdge) {
        Brush.linearGradient(
            colors = listOf(leadingEdge, baseEdge, trailingEdge)
        )
    }

    val shadowModifier = if (shadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = ext.glassShadow,
            spotColor = ext.glassShadow
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(shadowModifier)
            .clip(shape)
            .background(brush = fillBrush, shape = shape)
            .border(width = borderWidth, brush = specularBorder, shape = shape),
        content = content
    )
}

/**
 * Restrained tactile press feedback: scale to 0.96 over 120 ms (respecting reduced motion).
 */
fun Modifier.pressScale(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) MScanMotion.PressScale else 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else MScanMotion.PressDurationMs),
        label = "press_scale"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            enabled = enabled,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
}

/**
 * Springy pill switch matching HTML .sw (50x30 track, 24dp bouncy thumb) with accessible 48dp touch target.
 */
@Composable
fun MScanSpringSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    labelDescription: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 23.dp else 3.dp,
        animationSpec = if (reducedMotion) tween(0) else MScanMotion.toggleSpring(),
        label = "switch_thumb"
    )

    Box(
        modifier = modifier
            .size(width = 52.dp, height = 48.dp)
            .semantics { contentDescription = labelDescription }
            .clickable(
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(width = 50.dp, height = 30.dp)
                .clip(CircleShape)
                .background(
                    if (checked) ext.actionAccent
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = if (ext.isDark) 0.16f else 0.10f)
                )
                .border(1.dp, ext.glassEdge, CircleShape)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .shadow(4.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Clean container wrapper — avoids re-triggering blink/jump pop-ins on tab switches
 * so screen transitions stay crisp and cohesive.
 */
@Composable
fun StaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier) { content() }
}

/**
 * Clean static-friendly glass skeleton placeholder for loading states.
 */
@Composable
fun GlassSkeletonCard(
    height: Dp = 84.dp,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        shape = MScanRadii.CardShape,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(MScanRadii.SmallShape)
                    .background(ext.skeletonBase)
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(14.dp)
                        .clip(MScanRadii.PillShape)
                        .background(ext.skeletonBase)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.4f)
                        .height(10.dp)
                        .clip(MScanRadii.PillShape)
                        .background(ext.skeletonHighlight)
                )
            }
        }
    }
}

@Composable
fun GlassOfflineBanner(
    message: String = "You are offline. Local scanning, viewing, and OCR still work.",
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = MScanRadii.SmallShape,
        borderColor = ext.warningAmber.copy(alpha = 0.45f),
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = MScanIcons.WifiOff,
                contentDescription = "Offline",
                tint = ext.warningAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun GlassErrorCard(
    title: String,
    message: String,
    fixLabel: String,
    onFix: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    val ext = LocalMScanColors.current
    val errColor = MaterialTheme.colorScheme.error
    val tintedFill = Color(
        red = (ext.glassSurfaceStrong.red * 0.92f + errColor.red * 0.08f).coerceIn(0f, 1f),
        green = (ext.glassSurfaceStrong.green * 0.92f + errColor.green * 0.08f).coerceIn(0f, 1f),
        blue = (ext.glassSurfaceStrong.blue * 0.92f + errColor.blue * 0.08f).coerceIn(0f, 1f),
        alpha = ext.glassSurfaceStrong.alpha
    )
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = MScanRadii.CardShape,
        strong = true,
        fillColor = tintedFill,
        borderColor = errColor.copy(alpha = 0.42f),
        borderWidth = 1.1.dp,
        shadowElevation = 12.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(MScanRadii.SmallShape)
                        .background(errColor.copy(alpha = 0.14f))
                        .border(1.dp, errColor.copy(alpha = 0.28f), MScanRadii.SmallShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = MScanIcons.AlertCircle,
                        contentDescription = "Error",
                        tint = errColor,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onFix,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = fixLabel,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
                if (secondaryLabel != null && onSecondary != null) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = onSecondary,
                        shape = MScanRadii.PillShape,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = secondaryLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GlassEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = MScanRadii.CardShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = MScanRadii.SmallShape,
                color = ext.selectedTint,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = ext.onSelectedTint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    shape = MScanRadii.PillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ext.actionAccent,
                        contentColor = ext.onActionAccent
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * Determinate glass AI progress card showing smooth 0%–100% numeric completion,
 * a rounded progress bar, and the active analysis stage label.
 */
@Composable
fun GlassAiProgressCard(
    title: String,
    progressFraction: Float,
    stageLabel: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = MScanIcons.Sparkle,
    trailingHint: String? = null,
    testTagPrefix: String = "ai_progress"
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val targetFraction = AiProgressMath.clampFraction(progressFraction)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (reducedMotion) tween(0) else tween(durationMillis = 220),
        label = "ai_progress_fraction"
    )
    val percentInt = AiProgressMath.toPercent(animatedFraction)

    GlassSurface(
        shape = MScanRadii.CardShape,
        strong = true,
        borderColor = ext.actionAccent.copy(alpha = 0.50f),
        borderWidth = 1.2.dp,
        shadowElevation = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(MScanRadii.SmallShape)
                            .background(ext.selectedTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = title,
                            tint = ext.onSelectedTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!trailingHint.isNullOrBlank()) {
                        Text(
                            text = trailingHint,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = MScanRadii.PillShape,
                        color = ext.actionAccent
                    ) {
                        Text(
                            text = "$percentInt%",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = ext.onActionAccent,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("${testTagPrefix}_percent")
                        )
                    }
                }
            }

            LinearProgressIndicator(
                progress = { animatedFraction },
                color = ext.actionAccent,
                trackColor = ext.glassEdge,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(9.dp)
                    .clip(MScanRadii.PillShape)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stageLabel.ifBlank { "Analyzing with Gemini AI..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "$percentInt% done",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = ext.actionAccent
                )
            }
        }
    }
}

