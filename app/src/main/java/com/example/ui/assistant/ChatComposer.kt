package com.example.ui.assistant

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import android.graphics.Matrix
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiModelOption
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

private val ROTATING_PLACEHOLDERS = listOf(
    "Ask anything about this document…",
    "What is the total amount due?",
    "Who is this invoice from?",
    "Summarize this in three bullets"
)

/**
 * Always-dark AI Hub chat composer matching `.cmp` in mscan-ai-chat-v2.html:
 * - 30dp radius, surface #18181B, border #2A2A2F (focused #5B5BD6 + subtle glow)
 * - Rotating conic/sweep gradient ring (#6366F1, #14B8A6, #F472B6) while busy
 * - Rotating placeholder every 3.4s with fade & 10dp upward slide
 * - Auto-growing text input up to 5 lines (Enter sends)
 * - 50dp Model picker pill + 50dp Deep toggle pill + 54dp morphing Mic/Send circle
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
    isListening: Boolean,
    onSend: () -> Unit,
    onVoiceClick: () -> Unit,
    placeholders: List<String> = ROTATING_PLACEHOLDERS,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    var isFocused by remember { mutableStateOf(false) }
    val shaderMatrix = remember { Matrix() }
    val activePlaceholders = placeholders.ifEmpty { ROTATING_PLACEHOLDERS }

    // Rotating placeholder every 3.4s while empty & not listening
    var placeholderIndex by remember(activePlaceholders) { mutableIntStateOf(0) }
    var placeholderOut by remember(activePlaceholders) { mutableStateOf(false) }
    LaunchedEffect(value.isEmpty(), isListening, reducedMotion, activePlaceholders) {
        if (value.isNotEmpty() || isListening) {
            placeholderOut = false
            return@LaunchedEffect
        }
        while (true) {
            delay(3400L)
            if (!reducedMotion) {
                placeholderOut = true
                delay(350L)
            }
            placeholderIndex = (placeholderIndex + 1) % activePlaceholders.size
            placeholderOut = false
        }
    }

    val placeholderAlpha by animateFloatAsState(
        targetValue = when {
            value.isNotEmpty() -> 0f
            placeholderOut -> 0f
            else -> 1f
        },
        animationSpec = tween(if (reducedMotion) 0 else 350),
        label = "composer_ph_alpha"
    )
    val phOffsetPx = with(LocalDensity.current) { (-10).dp.toPx() }
    val placeholderTranslationY by animateFloatAsState(
        targetValue = if (placeholderOut && !reducedMotion) phOffsetPx else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 350),
        label = "composer_ph_y"
    )

    // Rotating sweep-gradient thinking ring around composer (2.4s linear)
    val infiniteTransition = rememberInfiniteTransition(label = "composer_infinite")
    val ringAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "composer_ring_angle"
    )
    val ringAlpha by animateFloatAsState(
        targetValue = if (isBusy) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 400),
        label = "composer_ring_alpha"
    )

    val borderColor by animateColorAsState(
        targetValue = if (isFocused && !isBusy) colors.composerFocusBorder else colors.composerBorder,
        animationSpec = tween(if (reducedMotion) 0 else 250),
        label = "composer_border_color"
    )

    val hasText = value.trim().isNotEmpty()
    val canSend = hasText && !isBusy

    val composerShape = RoundedCornerShape(30.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val radiusPx = 30.dp.toPx()
                // Focus halo ring tinted with active theme color
                if (isFocused && !isBusy) {
                    val glowStroke = 4.dp.toPx()
                    drawRoundRect(
                        color = colors.composerFocusGlow,
                        topLeft = Offset(-glowStroke / 2f, -glowStroke / 2f),
                        size = Size(size.width + glowStroke, size.height + glowStroke),
                        cornerRadius = CornerRadius(radiusPx + glowStroke / 2f),
                        style = Stroke(width = glowStroke)
                    )
                }
                // Rotating sweep-gradient thinking ring (rotates shader colors only, keeping border stationary)
                if (ringAlpha > 0.01f) {
                    val ringStroke = 2.6.dp.toPx()
                    val halfStroke = ringStroke / 2f
                    val outerRadius = 30.dp.toPx() + halfStroke
                    val sweepShader = SweepGradient(
                        center.x,
                        center.y,
                        intArrayOf(
                            colors.ringColor1.copy(alpha = ringAlpha).toArgb(),
                            colors.ringColor2.copy(alpha = ringAlpha).toArgb(),
                            colors.ringColor3.copy(alpha = ringAlpha).toArgb(),
                            colors.ringColor1.copy(alpha = ringAlpha).toArgb()
                        ),
                        null
                    )
                    shaderMatrix.reset()
                    shaderMatrix.setRotate(if (reducedMotion) 0f else ringAngle, center.x, center.y)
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
                elevation = if (colors.isDark) 16.dp else 10.dp,
                shape = composerShape,
                ambientColor = Color(if (colors.isDark) 0x470A0E18 else 0x1F0F172A),
                spotColor = Color(if (colors.isDark) 0x470A0E18 else 0x1F0F172A)
            )
            .clip(composerShape)
            .background(colors.composerSurface)
            .border(1.dp, if (isBusy) Color.Transparent else borderColor, composerShape)
            .padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 14.dp)
            .testTag("ai_chat_composer")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Auto-growing text field with animated rotating placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 28.dp, max = 132.dp)
                    .padding(end = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty() || placeholderAlpha > 0.01f) {
                    val safeIndex = placeholderIndex.coerceIn(0, activePlaceholders.lastIndex)
                    Text(
                        text = if (isListening) "Listening…" else activePlaceholders[safeIndex],
                        style = AiHubType.composer,
                        color = if (isListening) colors.composerText else colors.composerHint,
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
                    cursorBrush = SolidColor(colors.composerSendActive),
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

            Spacer(Modifier.height(14.dp))

            // Bottom control bar: Model pill, Deep toggle, morphing Mic/Send circle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Model picker pill (50dp tall, fully rounded)
                val chevronRotation by animateFloatAsState(
                    targetValue = if (modelMenuExpanded) 180f else 0f,
                    animationSpec = if (reducedMotion) {
                        tween(0)
                    } else {
                        spring(dampingRatio = 0.72f, stiffness = 420f)
                    },
                    label = "model_chevron_rotation"
                )
                Row(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(colors.composerPill)
                        .semantics {
                            contentDescription = "Select AI model, currently ${selectedModel.displayName}"
                            stateDescription = if (modelMenuExpanded) "Expanded" else "Collapsed"
                        }
                        .clickable(role = Role.DropdownList, onClick = onToggleModelMenu)
                        .padding(start = 18.dp, end = 14.dp)
                        .testTag("ai_model_picker_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = selectedModel.displayName,
                        style = AiHubType.modelPill,
                        color = colors.composerText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = AiHubIcons.ChevronDown,
                        contentDescription = null,
                        tint = colors.composerIconMuted,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                // Deep thinking toggle pill (50dp tall, fully rounded)
                val deepBg by animateColorAsState(
                    targetValue = if (deepThinking) colors.composerDeepActive else colors.composerPill,
                    animationSpec = tween(if (reducedMotion) 0 else 280),
                    label = "deep_bg"
                )
                val deepContent by animateColorAsState(
                    targetValue = if (deepThinking) colors.composerDeepOnActive else colors.composerIconMuted,
                    animationSpec = tween(if (reducedMotion) 0 else 280),
                    label = "deep_content"
                )
                val sparkleRotation by animateFloatAsState(
                    targetValue = if (deepThinking) 180f else 0f,
                    animationSpec = if (reducedMotion) {
                        tween(0)
                    } else {
                        spring(dampingRatio = 0.65f, stiffness = 360f)
                    },
                    label = "deep_sparkle_rot"
                )
                val sparkleScale by animateFloatAsState(
                    targetValue = if (deepThinking) 1.15f else 1f,
                    animationSpec = if (reducedMotion) {
                        tween(0)
                    } else {
                        spring(dampingRatio = 0.65f, stiffness = 360f)
                    },
                    label = "deep_sparkle_scale"
                )
                Row(
                    modifier = Modifier
                        .height(50.dp)
                        .clip(CircleShape)
                        .background(deepBg)
                        .semantics {
                            contentDescription = "Deep reasoning mode"
                            stateDescription = if (deepThinking) "On" else "Off"
                        }
                        .clickable(role = Role.Switch, onClick = onToggleDeep)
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
                            .size(18.dp)
                            .graphicsLayer {
                                rotationZ = sparkleRotation
                                scaleX = sparkleScale
                                scaleY = sparkleScale
                            }
                    )
                    Text(
                        text = "Deep",
                        style = AiHubType.deepPill,
                        color = deepContent,
                        maxLines = 1
                    )
                }

                Spacer(Modifier.weight(0.001f))

                // 54dp Morphing Mic / Send circular button
                ComposerActionOrb(
                    hasText = hasText,
                    isBusy = isBusy,
                    isListening = isListening,
                    onClick = {
                        if (hasText) {
                            if (!isBusy) onSend()
                        } else if (!isBusy) {
                            onVoiceClick()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ComposerActionOrb(
    hasText: Boolean,
    isBusy: Boolean,
    isListening: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val sendActive = hasText && !isBusy

    val orbBg by animateColorAsState(
        targetValue = when {
            isListening -> AiComposerListening
            sendActive -> colors.composerSendActive
            else -> colors.composerSendIdle
        },
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "send_orb_bg"
    )
    val orbIconColor by animateColorAsState(
        targetValue = when {
            isListening -> Color.White
            sendActive -> colors.composerOnSendActive
            else -> colors.composerSendIdleIcon
        },
        animationSpec = tween(if (reducedMotion) 0 else 250),
        label = "send_orb_icon"
    )
    val orbScale by animateFloatAsState(
        targetValue = if (sendActive) 1.06f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "send_orb_scale"
    )

    val slidePx = with(LocalDensity.current) { 14.dp.toPx() }
    val showSendIcon = sendActive
    val upAlpha by animateFloatAsState(
        targetValue = if (showSendIcon) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 250),
        label = "send_up_alpha"
    )
    val upScale by animateFloatAsState(
        targetValue = if (showSendIcon) 1f else 0.4f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "send_up_scale"
    )
    val upY by animateFloatAsState(
        targetValue = if (showSendIcon) 0f else slidePx,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "send_up_y"
    )
    val micAlpha by animateFloatAsState(
        targetValue = if (showSendIcon) 0f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 250),
        label = "send_mic_alpha"
    )
    val micScale by animateFloatAsState(
        targetValue = if (showSendIcon) 0.4f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "send_mic_scale"
    )
    val micY by animateFloatAsState(
        targetValue = if (showSendIcon) -slidePx else 0f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.7f, stiffness = 420f),
        label = "send_mic_y"
    )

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
    val busyPulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "busy_pulse"
    )

    val actionLabel = when {
        isListening -> "Stop voice input"
        hasText -> "Send question"
        else -> "Voice input"
    }

    Box(
        modifier = Modifier
            .size(54.dp)
            .drawBehind {
                if (isListening && !reducedMotion) {
                    val radius = (size.minDimension / 2f) + listeningWave * 16.dp.toPx()
                    drawCircle(
                        color = AiComposerListening.copy(alpha = (1f - listeningWave) * 0.55f),
                        radius = radius,
                        center = center
                    )
                }
            }
            .graphicsLayer {
                scaleX = orbScale
                scaleY = orbScale
                alpha = if (isBusy && !reducedMotion) busyPulse else 1f
            }
            .clip(CircleShape)
            .background(orbBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = actionLabel }
            .testTag("ai_send_question_btn"),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = AiHubIcons.Mic,
            contentDescription = null,
            tint = orbIconColor,
            modifier = Modifier
                .size(26.dp)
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
                .size(26.dp)
                .graphicsLayer {
                    alpha = upAlpha
                    scaleX = upScale
                    scaleY = upScale
                    translationY = upY
                }
        )
    }
}
