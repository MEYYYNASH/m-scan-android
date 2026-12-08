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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanMotion
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.delay

/**
 * Ambient blurred orange & lime light shapes placed behind every screen
 * so glass surfaces always have luminous depth without heavy GPU blur stutter on mid-range phones.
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
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Top-left soft lime orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbSecondary,
                        ext.orbSecondary.copy(alpha = ext.orbSecondary.alpha * 0.45f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.16f, h * 0.11f),
                    radius = w * 0.72f
                ),
                radius = w * 0.72f,
                center = Offset(w * 0.16f, h * 0.11f)
            )

            // Mid-right soft orange orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbPrimary,
                        ext.orbPrimary.copy(alpha = ext.orbPrimary.alpha * 0.4f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.88f, h * 0.36f),
                    radius = w * 0.68f
                ),
                radius = w * 0.68f,
                center = Offset(w * 0.88f, h * 0.36f)
            )

            // Lower-left soft lime/orange blend orb
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ext.orbSecondary.copy(alpha = ext.orbSecondary.alpha * 0.75f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.24f, h * 0.84f),
                    radius = w * 0.62f
                ),
                radius = w * 0.62f,
                center = Offset(w * 0.24f, h * 0.84f)
            )
        }
        content()
    }
}

/**
 * Reusable M-Scan glass container:
 * - Translucent surface tint maintaining >= 4.5:1 text contrast
 * - 1dp crisp light edge
 * - Faint inner top specular highlight
 * - Soft ambient shadow
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = MScanRadii.CardShape,
    strong: Boolean = false,
    fillColor: Color? = null,
    borderColor: Color? = null,
    borderWidth: Dp = 1.dp,
    shadowElevation: Dp = 10.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val ext = LocalMScanColors.current
    val resolvedFill = fillColor ?: if (strong) ext.glassSurfaceStrong else ext.glassSurface
    val resolvedBorder = borderColor ?: ext.glassBorder

    Box(
        modifier = modifier
            .shadow(
                elevation = shadowElevation,
                shape = shape,
                ambientColor = ext.glassShadow,
                spotColor = ext.glassShadow,
                clip = false
            )
            .clip(shape)
            .background(resolvedFill)
            .drawWithContent {
                drawContent()
                // Faint inner top specular highlight
                val highlightHeight = (size.height * 0.24f).coerceIn(10.dp.toPx(), 28.dp.toPx())
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            ext.glassTopHighlight.copy(alpha = if (ext.isDark) 0.16f else 0.55f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = highlightHeight
                    )
                )
            }
            .border(BorderStroke(borderWidth, resolvedBorder), shape),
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
 * Springy pill switch with accessible 48dp minimum touch target.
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
        targetValue = if (checked) 22.dp else 2.dp,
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
                .size(width = 48.dp, height = 28.dp)
                .clip(CircleShape)
                .background(
                    if (checked) ext.actionAccent
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
                )
                .border(1.dp, ext.glassBorder, CircleShape)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = thumbOffset)
                    .size(24.dp)
                    .shadow(3.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

/**
 * Single ordered reveal for page content. Runs once on composition; never loops.
 */
@Composable
fun StaggeredReveal(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    var visible by remember { mutableStateOf(reducedMotion) }

    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            delay((index * MScanMotion.RevealStaggerMs).toLong().coerceAtMost(280L))
            visible = true
        }
    }

    if (reducedMotion) {
        Box(modifier = modifier) { content() }
    } else {
        AnimatedVisibility(
            visible = visible,
            modifier = modifier,
            enter = fadeIn(tween(MScanMotion.RevealDurationMs)) +
                slideInVertically(tween(MScanMotion.RevealDurationMs)) { it / 6 }
        ) {
            content()
        }
    }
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
