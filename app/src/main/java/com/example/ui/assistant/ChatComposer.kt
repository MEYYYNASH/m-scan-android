package com.example.ui.assistant

import android.graphics.Matrix
import android.graphics.SweepGradient
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiModelOption
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val ROTATING_PLACEHOLDERS = listOf(
    "Ask anything about this document…",
    "What is the total amount due?",
    "Who is this invoice from?",
    "Summarize this in three bullets"
)

/**
 * Floating frosted-glass AI Hub chat composer with rich spring physics:
 * - Real Haze backdrop blur (22dp) on Android 12+; solid 87% glass fallback on API <= 30
 * - Animated Model pill with flipping chevron & sliding model name swap
 * - Deep toggle celebration: pop scale, expanding ring, 16 radial sparks, spinning sparkle icon,
 *   moving orange/gold shine sweep, and soft pulsing aura around the input card
 * - Busy state: rotating gradient border (orange/peach/rose; gold & faster when Deep is active),
 *   soft diagonal light sweep across the card, pulsing orb + shimmering status text replacing hint
 *   while keeping the input field 100% typeable, and a real Stop button that cancels generation.
 */
@Composable
fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    selectedModel: AiModelOption,
    modelMenuExpanded: Boolean,
    onToggleModelMenu: () -> Unit,
    deepThinking: Boolean,
    onToggleDeep: () -> Unit,
    isBusy: Boolean,
    busyStatusText: String = "Thinking…",
    isListening: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit = {},
    onVoiceClick: () -> Unit,
    placeholders: List<String> = ROTATING_PLACEHOLDERS,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null
    var isFocused by remember { mutableStateOf(false) }
    val shaderMatrix = remember { Matrix() }
    val activePlaceholders = placeholders.ifEmpty { ROTATING_PLACEHOLDERS }

    // Rotating placeholder every 3.4s while empty, idle, and not listening
    var placeholderIndex by remember(activePlaceholders) { mutableIntStateOf(0) }
    var placeholderOut by remember(activePlaceholders) { mutableStateOf(false) }
    LaunchedEffect(value.isEmpty(), isListening, isBusy, reducedMotion, activePlaceholders) {
        if (value.isNotEmpty() || isListening || isBusy) {
            placeholderOut = false
            return@LaunchedEffect
        }
        while (true) {
            delay(3400L)
            if (!reducedMotion) {
                placeholderOut = true
                delay(320L)
            }
            placeholderIndex = (placeholderIndex + 1) % activePlaceholders.size
            placeholderOut = false
        }
    }

    val placeholderAlpha by animateFloatAsState(
        targetValue = when {
            value.isNotEmpty() || isBusy -> 0f
            placeholderOut -> 0f
            else -> 1f
        },
        animationSpec = tween(if (reducedMotion) 0 else 320),
        label = "composer_ph_alpha"
    )
    val phOffsetPx = with(LocalDensity.current) { (-10).dp.toPx() }
    val placeholderTranslationY by animateFloatAsState(
        targetValue = if (placeholderOut && !reducedMotion) phOffsetPx else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 320),
        label = "composer_ph_y"
    )

    // Continuous animations for busy dynamic color cycling, rotating gradient border, shimmer sweep, and Deep aura
    val infiniteTransition = rememberInfiniteTransition(label = "composer_infinite")
    val normalRingAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "composer_ring_normal"
    )
    val deepRingAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "composer_ring_deep"
    )
    val colorCyclePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (deepThinking) 2600 else 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "composer_color_cycle"
    )
    val busyBreath by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (deepThinking) 900 else 1300, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "composer_busy_breath"
    )
    val lightSweepProgress by infiniteTransition.animateFloat(
        initialValue = -0.55f,
        targetValue = 1.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (deepThinking) 1550 else 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "composer_light_sweep"
    )
    val deepAuraPulse by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "composer_deep_aura"
    )

    // Smoothly morphing multi-hue palette for busy/thinking state (harmonized with active theme accent)
    val busyPalette = remember(deepThinking, colors.teal, colors.ringColor1, colors.deepRing1) {
        if (deepThinking) {
            listOf(
                Color(0xFFF59E0B), // Radiant Gold
                Color(0xFFFF6B1A), // Solar Amber
                Color(0xFFF43F5E), // Luminous Rose
                Color(0xFF6366F1), // Electric Indigo
                Color(0xFFFDE047)  // Warm Champagne
            )
        } else {
            listOf(
                colors.teal,       // Active theme accent
                Color(0xFFFF7E5F), // Coral Peach
                Color(0xFFEC4899), // Vivid Rose
                Color(0xFF8B5CF6), // Soft Violet
                Color(0xFF14B8A6)  // Luminous Teal
            )
        }
    }
    val effectiveCycle = if (reducedMotion) 0f else colorCyclePhase
    val liveBusyPrimary = sampleCyclicColor(busyPalette, effectiveCycle)
    val liveBusySecondary = sampleCyclicColor(busyPalette, (effectiveCycle + 0.33f) % 1f)
    val liveBusyTertiary = sampleCyclicColor(busyPalette, (effectiveCycle + 0.66f) % 1f)

    val ringAlpha by animateFloatAsState(
        targetValue = if (isBusy) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 350),
        label = "composer_ring_alpha"
    )
    val deepGlowFactor by animateFloatAsState(
        targetValue = if (deepThinking) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 360),
        label = "composer_deep_glow_factor"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            isBusy -> Color.Transparent
            deepThinking -> colors.deepRing2.copy(alpha = 0.65f)
            isFocused -> colors.composerFocusBorder
            else -> colors.composerBorder
        },
        animationSpec = tween(if (reducedMotion) 0 else 260),
        label = "composer_border_color"
    )

    val hasText = value.trim().isNotEmpty()
    val canSend = hasText && !isBusy
    val composerShape = RoundedCornerShape(28.dp)

    val glassModifier = if (supportsBackdropBlur && hazeState != null) {
        Modifier
            .clip(composerShape)
            .hazeEffect(state = hazeState) {
                blurRadius = 22.dp
                tints = listOf(HazeTint(colors.composerSurface))
                fallbackTint = HazeTint(colors.composerSurfaceFallback)
            }
    } else {
        Modifier
            .clip(composerShape)
            .background(colors.composerSurfaceFallback)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val radiusPx = 28.dp.toPx()

                // Pulsing warm glow on input card when Deep is active (even before sending)
                if (deepGlowFactor > 0.01f && !isBusy) {
                    val pulse = if (reducedMotion) 0.45f else deepAuraPulse
                    val glowStroke = 6.dp.toPx()
                    drawRoundRect(
                        color = colors.deepRing1.copy(alpha = 0.24f * deepGlowFactor * pulse),
                        topLeft = Offset(-glowStroke / 2f, -glowStroke / 2f),
                        size = Size(size.width + glowStroke, size.height + glowStroke),
                        cornerRadius = CornerRadius(radiusPx + glowStroke / 2f),
                        style = Stroke(width = glowStroke)
                    )
                }

                // Focus halo ring
                if (isFocused && !isBusy && !deepThinking) {
                    val glowStroke = 4.dp.toPx()
                    drawRoundRect(
                        color = colors.composerFocusGlow,
                        topLeft = Offset(-glowStroke / 2f, -glowStroke / 2f),
                        size = Size(size.width + glowStroke, size.height + glowStroke),
                        cornerRadius = CornerRadius(radiusPx + glowStroke / 2f),
                        style = Stroke(width = glowStroke)
                    )
                }

                // Dynamic color-cycling outer breathing halo + rotating sweep-gradient border while busy
                if (ringAlpha > 0.01f) {
                    val breath = if (reducedMotion) 0.6f else busyBreath
                    val haloStroke = (5.5f + 3.5f * breath).dp.toPx()
                    drawRoundRect(
                        color = liveBusyPrimary.copy(alpha = 0.20f * ringAlpha * breath),
                        topLeft = Offset(-haloStroke / 2f, -haloStroke / 2f),
                        size = Size(size.width + haloStroke, size.height + haloStroke),
                        cornerRadius = CornerRadius(radiusPx + haloStroke / 2f),
                        style = Stroke(width = haloStroke)
                    )

                    val ringStroke = 2.9.dp.toPx()
                    val halfStroke = ringStroke / 2f
                    val outerRadius = radiusPx + halfStroke
                    val activeAngle = if (deepThinking) deepRingAngle else normalRingAngle

                    val sweepShader = SweepGradient(
                        center.x,
                        center.y,
                        intArrayOf(
                            liveBusyPrimary.copy(alpha = ringAlpha).toArgb(),
                            liveBusySecondary.copy(alpha = ringAlpha).toArgb(),
                            liveBusyTertiary.copy(alpha = ringAlpha).toArgb(),
                            liveBusyPrimary.copy(alpha = ringAlpha).toArgb()
                        ),
                        null
                    )
                    shaderMatrix.reset()
                    shaderMatrix.setRotate(if (reducedMotion) 0f else activeAngle, center.x, center.y)
                    sweepShader.setLocalMatrix(shaderMatrix)
                    drawRoundRect(
                        brush = ShaderBrush(sweepShader),
                        topLeft = Offset(-halfStroke, -halfStroke),
                        size = Size(size.width + ringStroke, size.height + ringStroke),
                        cornerRadius = CornerRadius(outerRadius),
                        style = Stroke(width = ringStroke)
                    )
                }
            }
            .shadow(
                elevation = if (colors.isDark) 18.dp else 14.dp,
                shape = composerShape,
                ambientColor = colors.glassShadow,
                spotColor = colors.glassShadow
            )
            .then(glassModifier)
            .drawWithContent {
                drawContent()
                // Dual-layer dynamic color-cycling prism shimmer sweep across the glass card while busy
                if (isBusy && !reducedMotion) {
                    val sweepWidth = size.width * 0.54f
                    val startX = lightSweepProgress * size.width - sweepWidth * 0.5f
                    val alphaPeak = if (colors.isDark) 0.16f else 0.24f
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                liveBusyPrimary.copy(alpha = alphaPeak * 0.65f),
                                liveBusySecondary.copy(alpha = alphaPeak),
                                liveBusyTertiary.copy(alpha = alphaPeak * 0.55f),
                                Color.Transparent
                            ),
                            start = Offset(startX, 0f),
                            end = Offset(startX + sweepWidth, size.height)
                        )
                    )
                }
            }
            .border(1.dp, borderColor, composerShape)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp)
            .testTag("ai_chat_composer")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Auto-growing text input: stays typeable even while busy; shows shimmering orb+status when empty & busy
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 30.dp, max = 132.dp)
                    .padding(end = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (isBusy && value.isEmpty()) {
                    ComposerBusyStatusHint(
                        statusText = busyStatusText,
                        primaryColor = liveBusyPrimary,
                        secondaryColor = liveBusySecondary,
                        tertiaryColor = liveBusyTertiary,
                        deepThinking = deepThinking
                    )
                } else if (value.isEmpty() || placeholderAlpha > 0.01f) {
                    val safeIndex = placeholderIndex.coerceIn(0, activePlaceholders.lastIndex)
                    Text(
                        text = if (isListening) "Listening…" else activePlaceholders[safeIndex],
                        style = AiHubType.composer,
                        color = if (isListening) colors.tealD else colors.composerHint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = if (isListening) 1f else placeholderAlpha
                                translationY = if (isListening) 0f else placeholderTranslationY
                            }
                    )
                }

                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = AiHubType.composer.copy(color = colors.composerText),
                    cursorBrush = SolidColor(if (isBusy) liveBusyPrimary else colors.composerSendActive),
                    minLines = 1,
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = { if (canSend) onSend() }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { isFocused = it.isFocused }
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown &&
                                event.key == Key.Enter &&
                                !event.isShiftPressed
                            ) {
                                if (canSend) onSend()
                                true
                            } else {
                                false
                            }
                        }
                        .testTag("ai_chat_input_field")
                )
            }

            // Live color-cycling hairline shimmer bar if the user is typing a follow-up while Gemini is busy
            if (isBusy && value.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    liveBusyPrimary.copy(alpha = 0.25f),
                                    liveBusySecondary,
                                    liveBusyTertiary,
                                    liveBusyPrimary.copy(alpha = 0.25f)
                                )
                            )
                        )
                )
                Spacer(Modifier.height(6.dp))
            } else {
                Spacer(Modifier.height(12.dp))
            }

            // Bottom control bar: left group (Model + Deep) and right-pinned Mic/Send/Stop orb
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Model picker pill with flipping chevron & sliding model name swap
                    AnimatedModelPill(
                        selectedModel = selectedModel,
                        expanded = modelMenuExpanded,
                        onClick = onToggleModelMenu,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    // Deep toggle pill with pop, expanding ring, 16 sparks, spinning icon, and moving orange shine
                    AnimatedDeepTogglePill(
                        active = deepThinking,
                        onToggle = onToggleDeep
                    )
                }

                // 52dp Morphing Mic / Send / Stop circular button pinned cleanly to the right edge
                ComposerActionOrb(
                    hasText = hasText,
                    isBusy = isBusy,
                    busyRingColor = liveBusyPrimary,
                    isListening = isListening,
                    onClick = {
                        when {
                            isBusy -> onStop()
                            hasText -> onSend()
                            else -> onVoiceClick()
                        }
                    }
                )
            }
        }
    }
}

/**
 * Smoothly interpolates along a closed cyclic palette of colors for phase in [0f, 1f).
 */
internal fun sampleCyclicColor(palette: List<Color>, phase: Float): Color {
    if (palette.isEmpty()) return Color(0xFFCC4A0A)
    if (palette.size == 1) return palette.first()
    val wrapped = ((phase % 1f) + 1f) % 1f
    val scaled = wrapped * palette.size
    val idx0 = scaled.toInt() % palette.size
    val idx1 = (idx0 + 1) % palette.size
    val fraction = scaled - scaled.toInt()
    return lerp(palette[idx0], palette[idx1], fraction)
}

@Composable
private fun ComposerBusyStatusHint(
    statusText: String,
    primaryColor: Color,
    secondaryColor: Color,
    tertiaryColor: Color,
    deepThinking: Boolean
) {
    val reducedMotion = LocalReducedMotion.current
    val infinite = rememberInfiniteTransition(label = "composer_busy_hint")
    val orbScale by infinite.animateFloat(
        initialValue = 0.80f,
        targetValue = 1.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (deepThinking) 560 else 720, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "busy_orb_scale"
    )
    val rippleProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (deepThinking) 1050 else 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "busy_orb_ripple"
    )
    val arcAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (deepThinking) 1100 else 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "busy_orb_arc"
    )
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI.toFloat()),
        animationSpec = infiniteRepeatable(
            animation = tween(if (deepThinking) 850 else 1150, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "busy_wave_phase"
    )
    val shimmerX by infinite.animateFloat(
        initialValue = -180f,
        targetValue = 540f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (deepThinking) 1100 else 1450, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "busy_text_shimmer"
    )

    val textBrush = if (reducedMotion) {
        Brush.linearGradient(listOf(primaryColor, secondaryColor))
    } else {
        Brush.linearGradient(
            colors = listOf(primaryColor, secondaryColor, tertiaryColor, primaryColor),
            start = Offset(shimmerX, 0f),
            end = Offset(shimmerX + 210f, 0f)
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("ai_composer_busy_status")
    ) {
        // Multi-ring pulsing AI core orb with expanding sonar ripple + orbiting arc
        Canvas(modifier = Modifier.size(22.dp)) {
            val coreBase = size.minDimension * 0.25f
            if (!reducedMotion) {
                // Expanding sonar ripple
                val rippleR = coreBase + rippleProgress * (size.minDimension * 0.34f)
                drawCircle(
                    color = primaryColor.copy(alpha = (1f - rippleProgress) * 0.55f),
                    radius = rippleR,
                    center = center,
                    style = Stroke(width = 1.6.dp.toPx())
                )
                // Orbiting gradient arc
                val arcInset = 2.dp.toPx()
                drawArc(
                    brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
                    startAngle = arcAngle,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(arcInset, arcInset),
                    size = Size(size.width - arcInset * 2f, size.height - arcInset * 2f),
                    style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            // Breathing radial-gradient core
            val coreRadius = coreBase * (if (reducedMotion) 1f else orbScale)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(tertiaryColor, secondaryColor, primaryColor),
                    center = center,
                    radius = coreRadius * 1.25f
                ),
                radius = coreRadius,
                center = center
            )
        }

        // Smoothly crossfading shimmering status label
        AnimatedContent(
            targetState = statusText,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (fadeIn(tween(240)) + slideInVertically(tween(260)) { it / 3 })
                        .togetherWith(fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 3 })
                }
            },
            label = "busy_status_phase_swap",
            modifier = Modifier.weight(1f, fill = false)
        ) { phaseLabel ->
            Text(
                text = phaseLabel,
                style = AiHubType.composer.copy(
                    fontWeight = FontWeight.SemiBold,
                    brush = textBrush
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 3-bar mini thinking wave micro-interaction
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            for (barIndex in 0 until 3) {
                val factor = if (reducedMotion) {
                    0.55f
                } else {
                    (0.5f + 0.5f * sin(wavePhase + barIndex * 1.05f)).coerceIn(0.15f, 1f)
                }
                val barColor = when (barIndex) {
                    0 -> primaryColor
                    1 -> secondaryColor
                    else -> tertiaryColor
                }
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(14.dp)
                        .graphicsLayer {
                            scaleY = 0.35f + 0.65f * factor
                            alpha = 0.6f + 0.4f * factor
                        }
                        .clip(CircleShape)
                        .background(barColor)
                )
            }
        }
    }
}

@Composable
private fun AnimatedModelPill(
    selectedModel: AiModelOption,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "model_pill_press"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.70f, stiffness = 400f)
        },
        label = "model_chevron_rotation"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (expanded) colors.teal.copy(alpha = 0.65f) else colors.glassBorder,
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "model_pill_border"
    )

    Row(
        modifier = modifier
            .height(48.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .background(colors.composerPill)
            .border(1.dp, pillBorder, CircleShape)
            .semantics {
                contentDescription = "Select AI model, currently ${selectedModel.displayName}"
                stateDescription = if (expanded) "Expanded" else "Collapsed"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.DropdownList,
                onClick = onClick
            )
            .padding(start = 15.dp, end = 12.dp)
            .testTag("ai_model_picker_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Animated sliding swap whenever the model name changes
        AnimatedContent(
            targetState = selectedModel.displayName,
            transitionSpec = {
                if (reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    (slideInVertically(spring(dampingRatio = 0.80f, stiffness = 420f)) { it / 2 } +
                        fadeIn(tween(200)))
                        .togetherWith(
                            slideOutVertically(tween(150)) { -it / 2 } + fadeOut(tween(140))
                        )
                }
            },
            label = "model_name_slide",
            modifier = Modifier.weight(1f, fill = false)
        ) { modelName ->
            Text(
                text = modelName,
                style = AiHubType.modelPill,
                color = colors.composerText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Icon(
            imageVector = AiHubIcons.ChevronDown,
            contentDescription = null,
            tint = if (expanded) colors.tealD else colors.composerIconMuted,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = chevronRotation }
        )
    }
}

@Composable
private fun AnimatedDeepTogglePill(
    active: Boolean,
    onToggle: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    // One-shot celebration timeline when toggled ON: pop + expanding ring + 16 radial sparks
    var previousActive by remember { mutableStateOf(active) }
    val burstProgress = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    val spinAngle = remember { Animatable(if (active) 360f else 0f) }

    LaunchedEffect(active, reducedMotion) {
        val turningOn = active && !previousActive
        val turningOff = !active && previousActive
        previousActive = active

        if (reducedMotion) {
            burstProgress.snapTo(0f)
            popScale.snapTo(1f)
            spinAngle.snapTo(if (active) 360f else 0f)
            return@LaunchedEffect
        }

        if (turningOn) {
            burstProgress.snapTo(0f)
            popScale.snapTo(1f)
            spinAngle.snapTo(0f)
            // Pop bounce + sparkle 360 spin + 16-spark burst
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 360
                    1.0f at 0
                    1.14f at 120 using FastOutSlowInEasing
                    0.96f at 250 using FastOutSlowInEasing
                    1.0f at 360
                }
            )
        } else if (turningOff) {
            popScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 240
                    1.0f at 0
                    0.92f at 100
                    1.0f at 240
                }
            )
        }
    }

    LaunchedEffect(active, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        if (active) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
        } else {
            burstProgress.snapTo(0f)
        }
    }

    LaunchedEffect(active, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        if (active) {
            spinAngle.snapTo(0f)
            spinAngle.animateTo(360f, spring(dampingRatio = 0.68f, stiffness = 240f))
        } else {
            spinAngle.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 320f))
        }
    }

    // Moving orange/gold shine sweep across the Deep pill while active
    val infinite = rememberInfiniteTransition(label = "deep_pill_shine")
    val shineX by infinite.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "deep_shine_x"
    )

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "deep_press"
    )
    val deepBg by animateColorAsState(
        targetValue = if (active) colors.composerDeepActive else colors.composerPill,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "deep_bg"
    )
    val deepContent by animateColorAsState(
        targetValue = if (active) colors.composerDeepOnActive else colors.composerIconMuted,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "deep_content"
    )
    val deepBorder by animateColorAsState(
        targetValue = if (active) colors.deepRing3.copy(alpha = 0.80f) else colors.glassBorder,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "deep_border"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.drawBehind {
            val t = burstProgress.value
            if (active && !reducedMotion && t > 0.01f && t < 0.99f) {
                val fade = (1f - t).coerceIn(0f, 1f)
                // Expanding ring around pill
                val expand = 18.dp.toPx() * t
                drawRoundRect(
                    color = colors.deepRing2.copy(alpha = fade * 0.55f),
                    topLeft = Offset(-expand, -expand * 0.65f),
                    size = Size(size.width + expand * 2f, size.height + expand * 1.3f),
                    cornerRadius = CornerRadius(size.height / 2f + expand),
                    style = Stroke(width = 2.dp.toPx() * fade)
                )
                // 16 radial orange/gold sparks bursting outward
                val sparkCount = 16
                val baseRx = size.width * 0.46f
                val baseRy = size.height * 0.48f
                val travel = 24.dp.toPx() * t
                for (i in 0 until sparkCount) {
                    val angle = (2.0 * PI * i / sparkCount) + 0.14
                    val cosA = cos(angle).toFloat()
                    val sinA = sin(angle).toFloat()
                    val startDist = if (i % 2 == 0) 0.92f else 0.78f
                    val sparkLen = (if (i % 2 == 0) 6.5.dp else 4.dp).toPx() * fade
                    val p0 = Offset(
                        center.x + (baseRx * startDist + travel * 0.65f) * cosA,
                        center.y + (baseRy * startDist + travel * 0.65f) * sinA
                    )
                    val p1 = Offset(
                        p0.x + sparkLen * cosA,
                        p0.y + sparkLen * sinA
                    )
                    val sparkColor = when (i % 3) {
                        0 -> colors.deepRing1
                        1 -> colors.deepRing2
                        else -> colors.deepRing3
                    }
                    drawLine(
                        color = sparkColor.copy(alpha = fade * 0.95f),
                        start = p0,
                        end = p1,
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .graphicsLayer {
                    val combined = popScale.value * pressScale
                    scaleX = combined
                    scaleY = combined
                }
                .clip(CircleShape)
                .background(deepBg)
                .drawWithContent {
                    drawContent()
                    // Moving warm orange/gold shine across active Deep pill
                    if (active && !reducedMotion) {
                        val band = size.width * 0.55f
                        val sx = shineX * size.width - band * 0.5f
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0x55FFF3C4),
                                    Color.Transparent
                                ),
                                start = Offset(sx, 0f),
                                end = Offset(sx + band, size.height)
                            )
                        )
                    }
                }
                .border(1.dp, deepBorder, CircleShape)
                .semantics {
                    contentDescription = "Deep reasoning mode"
                    stateDescription = if (active) "On" else "Off"
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Switch,
                    onClick = onToggle
                )
                .padding(horizontal = 14.dp)
                .testTag("ai_deep_toggle_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = AiHubIcons.Sparkle,
                contentDescription = null,
                tint = deepContent,
                modifier = Modifier
                    .size(17.dp)
                    .graphicsLayer {
                        rotationZ = spinAngle.value
                    }
            )
            Text(
                text = "Deep",
                style = AiHubType.deepPill,
                color = deepContent,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ComposerActionOrb(
    hasText: Boolean,
    isBusy: Boolean,
    busyRingColor: Color,
    isListening: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.70f, stiffness = 500f),
        label = "orb_press"
    )
    val orbBg by animateColorAsState(
        targetValue = when {
            isListening -> AiComposerListening
            isBusy -> Color(0xFF2A2420)
            hasText -> colors.composerSendActive
            else -> colors.composerSendIdle
        },
        animationSpec = tween(if (reducedMotion) 0 else 260),
        label = "send_orb_bg"
    )
    val orbIconColor = Color.White
    val orbScale by animateFloatAsState(
        targetValue = if (hasText && !isBusy) 1.05f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.68f, stiffness = 420f),
        label = "send_orb_scale"
    )

    val slidePx = with(LocalDensity.current) { 14.dp.toPx() }
    val showSendIcon = hasText && !isBusy
    val showMicIcon = !hasText && !isBusy
    val showStopIcon = isBusy

    val upAlpha by animateFloatAsState(if (showSendIcon) 1f else 0f, tween(if (reducedMotion) 0 else 220), label = "up_a")
    val upScale by animateFloatAsState(if (showSendIcon) 1f else 0.4f, if (reducedMotion) tween(0) else spring(0.7f, 420f), label = "up_s")
    val upY by animateFloatAsState(if (showSendIcon) 0f else slidePx, if (reducedMotion) tween(0) else spring(0.7f, 420f), label = "up_y")

    val micAlpha by animateFloatAsState(if (showMicIcon) 1f else 0f, tween(if (reducedMotion) 0 else 220), label = "mic_a")
    val micScale by animateFloatAsState(if (showMicIcon) 1f else 0.4f, if (reducedMotion) tween(0) else spring(0.7f, 420f), label = "mic_s")
    val micY by animateFloatAsState(if (showMicIcon) 0f else -slidePx, if (reducedMotion) tween(0) else spring(0.7f, 420f), label = "mic_y")

    val stopAlpha by animateFloatAsState(if (showStopIcon) 1f else 0f, tween(if (reducedMotion) 0 else 220), label = "stop_a")
    val stopScale by animateFloatAsState(if (showStopIcon) 1f else 0.45f, if (reducedMotion) tween(0) else spring(0.7f, 420f), label = "stop_s")

    val infinite = rememberInfiniteTransition(label = "orb_pulse")
    val listeningWave by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "listening_ring"
    )
    val stopPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1250, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "stop_busy_ring"
    )

    val actionLabel = when {
        isBusy -> "Stop generating answer"
        isListening -> "Stop voice input"
        hasText -> "Send question"
        else -> "Voice input"
    }

    Box(
        modifier = Modifier
            .size(52.dp)
            .drawBehind {
                if (isListening && !reducedMotion) {
                    val radius = (size.minDimension / 2f) + listeningWave * 16.dp.toPx()
                    drawCircle(
                        color = AiComposerListening.copy(alpha = (1f - listeningWave) * 0.55f),
                        radius = radius,
                        center = center
                    )
                } else if (isBusy && !reducedMotion) {
                    val radius = (size.minDimension / 2f) + stopPulse * 10.dp.toPx()
                    drawCircle(
                        color = busyRingColor.copy(alpha = (1f - stopPulse) * 0.55f),
                        radius = radius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }
            .graphicsLayer {
                val combined = orbScale * pressScale
                scaleX = combined
                scaleY = combined
            }
            .clip(CircleShape)
            .background(orbBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = actionLabel }
            .testTag(if (isBusy) "ai_stop_generation_btn" else "ai_send_question_btn"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = AiHubIcons.Mic,
            contentDescription = null,
            tint = orbIconColor,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    alpha = micAlpha
                    scaleX = micScale
                    scaleY = micScale
                    translationY = micY
                }
        )
        Icon(
            imageVector = AiHubIcons.ArrowUp,
            contentDescription = null,
            tint = orbIconColor,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    alpha = upAlpha
                    scaleX = upScale
                    scaleY = upScale
                    translationY = upY
                }
        )
        // Crisp rounded Stop square while busy
        Box(
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    alpha = stopAlpha
                    scaleX = stopScale
                    scaleY = stopScale
                }
                .clip(RoundedCornerShape(4.dp))
                .background(orbIconColor)
        )
    }
}
