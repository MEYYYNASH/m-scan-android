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
 * Ambient blurred orange & lime light shapes placed behind screens.
 * Uses drawWithCache so radial gradient shaders are allocated ONCE per size/theme change
 * instead of every draw frame (critical for locked 60-120fps frame budgets).
 */
@Composable
fun MScanGlassBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalMScanColors.current
    val bg = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .drawWithCache {
                val w = size.width.coerceAtLeast(1f)
                val h = size.height.coerceAtLeast(1f)

                val b1Center = Offset(w * 0.94f, h * 0.05f)
                val b1Radius = w * 0.68f
                val b1Brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbPrimary,
                        ext.orbPrimary.copy(alpha = ext.orbPrimary.alpha * 0.48f),
                        Color.Transparent
                    ),
                    center = b1Center,
                    radius = b1Radius
                )

                val b2Center = Offset(w * -0.08f, h * 0.42f)
                val b2Radius = w * 0.66f
                val b2Brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbSecondary,
                        ext.orbSecondary.copy(alpha = ext.orbSecondary.alpha * 0.45f),
                        Color.Transparent
                    ),
                    center = b2Center,
                    radius = b2Radius
                )

                val b3Center = Offset(w * 0.88f, h * 0.95f)
                val b3Radius = w * 0.58f
                val b3Brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbTertiary,
                        ext.orbTertiary.copy(alpha = ext.orbTertiary.alpha * 0.42f),
                        Color.Transparent
                    ),
                    center = b3Center,
                    radius = b3Radius
                )

                onDrawBehind {
                    drawCircle(brush = b1Brush, radius = b1Radius, center = b1Center)
                    drawCircle(brush = b2Brush, radius = b2Radius, center = b2Center)
                    drawCircle(brush = b3Brush, radius = b3Radius, center = b3Center)
                }
            },
        content = content
    )
}

/**
 * Opaque clipped route container for detail screens (PDF Studio, OCR, AI Assistant, Viewer).
 * Prevents transparent bleed-through / double-exposure ghosting during horizontal slide
 * and Android Predictive Back gestures.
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
 * Reusable M-Scan glass container matching the HTML .glass specification:
 * - Translucent frosted surface letting ambient orange/lime light breathe through
 * - Crisp 1dp light edge (--line)
 * - Subtle vertical specular sheen without RenderNode inner-box shadow artifacts
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MScanRadii.CardShape,
    strong: Boolean = false,
    fillColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 12.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalMScanColors.current
    val resolvedFill = fillColor ?: if (strong) ext.glassSurfaceStrong else ext.glassSurface
    val resolvedBorder = borderColor ?: ext.glassBorder
    val topSheen = if (ext.isDark) {
        resolvedFill.copy(alpha = (resolvedFill.alpha + 0.06f).coerceAtMost(0.95f))
    } else {
        resolvedFill.copy(alpha = (resolvedFill.alpha + 0.08f).coerceAtMost(0.96f))
    }
    val surfaceBrush = remember(topSheen, resolvedFill) {
        Brush.verticalGradient(colors = listOf(topSheen, resolvedFill))
    }
    val borderStroke = remember(borderWidth, resolvedBorder) {
        BorderStroke(borderWidth, resolvedBorder)
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(brush = surfaceBrush, shape = shape)
            .border(borderStroke, shape),
        content = content
    )
}

/**
 * Tactile 96% scale-on-press feedback respecting reduced motion.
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
        animationSpec = MScanMotion.menuSpring(),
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
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = MScanRadii.CardShape,
        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = MScanIcons.AlertCircle,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onFix,
                shape = MScanRadii.PillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.height(48.dp)
            ) {
                Text(fixLabel, style = MaterialTheme.typography.labelLarge)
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

