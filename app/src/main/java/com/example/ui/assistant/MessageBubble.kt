package com.example.ui.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

/**
 * Spring-popping message bubble matching `.msg`, `.msg.ai`, `.msg.me`, `.cr`, and `.act` / `.ab`
 * in mscan-ai-chat-v2.html.
 */
@Composable
fun MessageBubble(
    text: String,
    isUser: Boolean,
    isStreaming: Boolean = false,
    animateEntrance: Boolean = true,
    showActions: Boolean = false,
    showSettingsAction: Boolean = false,
    showRetryAction: Boolean = false,
    modelBadge: String? = null,
    onCopy: () -> Unit = {},
    onSaveNote: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onRetry: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val shouldAnimate = animateEntrance && !reducedMotion
    val startOffsetPx = with(LocalDensity.current) { 16.dp.toPx() }

    val animProgress = remember(shouldAnimate) { Animatable(if (shouldAnimate) 0f else 1f) }
    LaunchedEffect(shouldAnimate) {
        if (shouldAnimate) {
            animProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f)
            )
        }
    }

    val shape = if (isUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 6.dp, bottomStart = 20.dp)
    } else {
        RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
    }

    // Blinking teal cursor while streaming (700ms cadence)
    val cursorAlpha = if (isStreaming) {
        if (reducedMotion) {
            1f
        } else {
            val inf = rememberInfiniteTransition(label = "stream_cursor")
            val blink by inf.animateFloat(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(350, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "cursor_blink"
            )
            if (blink > 0.5f) 1f else 0f
        }
    } else {
        0f
    }

    var copied by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1600L)
            copied = false
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = animProgress.value
                alpha = p.coerceIn(0f, 1f)
                translationY = (1f - p) * startOffsetPx
                val s = 0.9f + 0.1f * p
                scaleX = s
                scaleY = s
                transformOrigin = if (isUser) TransformOrigin(1f, 1f) else TransformOrigin(0f, 1f)
            },
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(shape)
                .background(if (isUser) colors.user else colors.card)
                .then(
                    if (isUser) Modifier
                    else Modifier.border(1.dp, colors.line, shape)
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            if (isStreaming) {
                Text(
                    text = buildAnnotatedString {
                        append(text)
                        withStyle(
                            SpanStyle(
                                color = colors.teal.copy(alpha = cursorAlpha),
                                fontWeight = FontWeight.Bold
                            )
                        ) {
                            append("▍")
                        }
                    },
                    style = AiHubType.message,
                    color = colors.ink
                )
            } else {
                Text(
                    text = text,
                    style = AiHubType.message,
                    color = if (isUser) colors.onUser else colors.ink
                )
            }

            if (!isUser && !isStreaming && !modelBadge.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = modelBadge,
                    style = AiHubType.badge.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.sub
                )
            }

            if (!isUser && !isStreaming && (showActions || showSettingsAction || showRetryAction)) {
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var actionIdx = 0
                    if (showRetryAction) {
                        StaggeredBubbleActionButton(
                            index = actionIdx++,
                            animateEntrance = shouldAnimate,
                            icon = AiHubIcons.Swap,
                            label = "Retry AI",
                            highlighted = true,
                            onClick = onRetry,
                            testTag = "ai_msg_retry_btn"
                        )
                    }
                    if (showSettingsAction) {
                        StaggeredBubbleActionButton(
                            index = actionIdx++,
                            animateEntrance = shouldAnimate,
                            icon = AiHubIcons.Sparkle,
                            label = "Settings",
                            highlighted = !showRetryAction,
                            onClick = onOpenSettings,
                            testTag = "ai_msg_open_settings_btn"
                        )
                    }
                    if (showActions) {
                        StaggeredBubbleActionButton(
                            index = actionIdx++,
                            animateEntrance = shouldAnimate,
                            icon = if (copied) AiHubIcons.Check else AiHubIcons.Copy,
                            label = if (copied) "Copied" else "Copy",
                            highlighted = false,
                            onClick = {
                                onCopy()
                                copied = true
                            },
                            testTag = "ai_msg_copy_btn"
                        )
                        StaggeredBubbleActionButton(
                            index = actionIdx,
                            animateEntrance = shouldAnimate,
                            icon = if (saved) AiHubIcons.Check else AiHubIcons.Bookmark,
                            label = if (saved) "Saved" else "Save note",
                            highlighted = false,
                            onClick = {
                                onSaveNote()
                                saved = true
                            },
                            testTag = "ai_msg_save_note_btn"
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StaggeredBubbleActionButton(
    index: Int,
    animateEntrance: Boolean,
    icon: ImageVector,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val colors = LocalAiHubColors.current
    val risePx = with(LocalDensity.current) { 8.dp.toPx() }
    val anim = remember(animateEntrance) { Animatable(if (animateEntrance) 0f else 1f) }

    LaunchedEffect(animateEntrance) {
        if (animateEntrance) {
            delay(index * 90L)
            anim.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
        }
    }

    Box(
        modifier = Modifier
            .height(48.dp)
            .graphicsLayer {
                alpha = anim.value
                translationY = (1f - anim.value) * risePx
            }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(34.dp)
                .clip(CircleShape)
                .background(if (highlighted) colors.teal else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = if (highlighted) colors.teal else colors.line,
                    shape = CircleShape
                )
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlighted) colors.onAccent else colors.ink,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = AiHubType.fileChip.copy(fontSize = 13.sp),
                color = if (highlighted) colors.onAccent else colors.ink,
                maxLines = 1
            )
        }
    }
}

/**
 * Shimmering status bubble displayed while Gemini is processing before the first token arrives:
 * - Normal: "Reading <file>…" -> "Writing answer…"
 * - Deep: "Reading <file>…" -> "Thinking it through…" -> "Checking details…" -> "Writing answer…"
 */
@Composable
fun ThinkingStatusBubble(
    fileName: String,
    deepThinking: Boolean,
    liveStatusText: String? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current

    val steps = remember(fileName, deepThinking) {
        if (deepThinking) {
            listOf(
                "Reading $fileName…",
                "Thinking it through…",
                "Checking details…",
                "Writing answer…"
            )
        } else {
            listOf(
                "Reading $fileName…",
                "Writing answer…"
            )
        }
    }

    var stepIndex by remember(fileName, deepThinking) { mutableIntStateOf(0) }
    LaunchedEffect(steps) {
        stepIndex = 0
        while (stepIndex < steps.lastIndex) {
            delay(if (deepThinking) 750L else 650L)
            stepIndex++
        }
    }

    val shimmerShift = if (reducedMotion) {
        0.5f
    } else {
        val infinite = rememberInfiniteTransition(label = "thinking_shimmer")
        val shift by infinite.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(
                animation = tween(1300, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_x"
        )
        shift
    }

    val displayText = liveStatusText?.takeIf { it.isNotBlank() } ?: steps[stepIndex]
    val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Box(
            modifier = Modifier
                .clip(shape)
                .background(colors.card)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val brush = Brush.linearGradient(
                colors = listOf(colors.sub, colors.ink, colors.sub),
                start = Offset(shimmerShift * 260f, 0f),
                end = Offset(shimmerShift * 260f + 180f, 0f)
            )
            Text(
                text = displayText,
                style = AiHubType.message.copy(
                    fontWeight = FontWeight.Medium,
                    brush = if (reducedMotion) null else brush
                ),
                color = if (reducedMotion) colors.sub else Color.Unspecified
            )
        }
    }
}
