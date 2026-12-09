package com.example.ui.assistant

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.MScanIcons
import com.example.ui.theme.AiComposerListening
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Floating frosted-glass pill top bar for focused single-file chat:
 * - 12dp horizontal margin, 10dp below status bar, fully rounded (32dp)
 * - 64dp expanded -> 54dp shrunk when scrolled down >40dp (single animated height value)
 * - Real 22dp backdrop blur via Haze on Android 12+ (API 31+); 88% solid warm white fallback on API <= 30
 * - More transparent (35% white, faint shadow) at top; full blur & warm shadow once content scrolls beneath
 * - Round 48dp Back & Menu buttons (scale to 44dp via transform when shrunk, 0.92 press scale)
 * - Orange count badge with 2dp light ring, "9+" past 9, hidden at 0, pops 1 -> 1.18 -> 1 over 450ms on increase
 * - Busy state expands bar and replaces subtitle with pulsing orange dot + shimmering orange gradient status text
 * - Zero gradient borders or particles; full dark mode & reduced-motion support.
 */
@Composable
fun FloatingGlassTopBar(
    title: String,
    subtitle: String,
    busyStatusText: String,
    isBusy: Boolean,
    isScrolledDown: Boolean,
    hasContentBeneath: Boolean,
    badgeCount: Int,
    hasMessages: Boolean,
    showRunOcrAction: Boolean,
    hasBackgroundActivityElsewhere: Boolean,
    hazeState: HazeState,
    onBack: () -> Unit,
    onRunOcr: () -> Unit,
    onClearChatConfirmed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    var menuExpanded by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    // Busy forces the bar back to its expanded 64dp state
    val isShrunk = isScrolledDown && !isBusy

    // Single animated height value (64dp <-> 54dp), spring ~400ms
    val barHeight by animateDpAsState(
        targetValue = if (isShrunk) 54.dp else 64.dp,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.80f, stiffness = 280f)
        },
        label = "floating_bar_height"
    )

    // Transform-only shrink animations for buttons, subtitle fade, and title optical recenter
    val buttonVisualScale by animateFloatAsState(
        targetValue = if (isShrunk) (44f / 48f) else 1f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.80f, stiffness = 280f)
        },
        label = "floating_bar_btn_scale"
    )
    val subtitleAlpha by animateFloatAsState(
        targetValue = if (isShrunk) 0f else 1f,
        animationSpec = tween(if (reducedMotion) 0 else 240, easing = FastOutSlowInEasing),
        label = "floating_bar_sub_alpha"
    )
    val titleRecenterPx = with(LocalDensity.current) { 7.dp.toPx() }
    val titleTranslationY by animateFloatAsState(
        targetValue = if (isShrunk) titleRecenterPx else 0f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.80f, stiffness = 280f)
        },
        label = "floating_bar_title_y"
    )

    // Adaptive surface opacity & shadow: lighter at top, full frosted glass once content scrolls beneath
    val activeGlassFill = hasContentBeneath || isBusy
    val animatedTint by animateColorAsState(
        targetValue = when {
            !supportsBackdropBlur -> colors.glassSurfaceFallback
            activeGlassFill -> colors.glassSurfaceScrolled
            else -> colors.glassSurfaceTop
        },
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "floating_bar_tint"
    )
    val shadowElevation by animateDpAsState(
        targetValue = if (activeGlassFill) 14.dp else 3.dp,
        animationSpec = tween(if (reducedMotion) 0 else 280),
        label = "floating_bar_shadow"
    )

    // Badge pop animation (1 -> 1.18 -> 1 over 450ms) whenever count increases
    var previousBadgeCount by remember { mutableIntStateOf(badgeCount) }
    val badgePopScale = remember { Animatable(1f) }
    LaunchedEffect(badgeCount, reducedMotion) {
        if (badgeCount > previousBadgeCount && badgeCount > 0 && !reducedMotion) {
            badgePopScale.snapTo(1f)
            badgePopScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 450
                    1.0f at 0
                    1.18f at 160 using FastOutSlowInEasing
                    0.97f at 330 using FastOutSlowInEasing
                    1.0f at 450
                }
            )
        }
        previousBadgeCount = badgeCount
    }

    val pillShape = RoundedCornerShape(32.dp)
    val glassModifier = if (supportsBackdropBlur) {
        Modifier
            .clip(pillShape)
            .hazeEffect(state = hazeState) {
                blurRadius = if (activeGlassFill) 22.dp else 10.dp
                tints = listOf(HazeTint(animatedTint))
                fallbackTint = HazeTint(colors.glassSurfaceFallback)
            }
    } else {
        Modifier
            .clip(pillShape)
            .background(colors.glassSurfaceFallback)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .shadow(
                    elevation = shadowElevation,
                    shape = pillShape,
                    ambientColor = colors.glassShadow,
                    spotColor = colors.glassShadow
                )
                .then(glassModifier)
                .border(1.dp, colors.glassBorder, pillShape)
                .padding(horizontal = 8.dp)
                .testTag("ai_floating_glass_top_bar"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left: Round Back Button (48dp -> scales to 44dp when shrunk, press scale 0.92)
            GlassCircleActionButton(
                visualScale = buttonVisualScale,
                contentDesc = if (hasBackgroundActivityElsewhere) {
                    "Back to documents, activity in another chat"
                } else {
                    "Back to documents"
                },
                onClick = onBack,
                testTag = "ai_focused_chat_back_btn"
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = AiHubIcons.Back,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp)
                    )
                    if (hasBackgroundActivityElsewhere) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 8.dp, y = (-8).dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(colors.badgeBg)
                                .border(1.5.dp, colors.badgeRing, CircleShape)
                        )
                    }
                }
            }

            // Center: 14sp SemiBold title over 12sp muted subtitle (or shimmering busy status)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    style = AiHubType.topBarTitle,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer { translationY = titleTranslationY }
                        .testTag("ai_focused_file_title")
                )

                Box(
                    modifier = Modifier.graphicsLayer { alpha = subtitleAlpha }
                ) {
                    if (isBusy) {
                        BusyTopBarSubtitle(statusText = busyStatusText)
                    } else {
                        Text(
                            text = subtitle,
                            style = AiHubType.topBarSub,
                            color = colors.sub,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Right: Round Menu Button (48dp -> 44dp transform) with popping orange count badge
            val badgeText = when {
                badgeCount <= 0 -> ""
                badgeCount > 9 -> "9+"
                else -> badgeCount.toString()
            }
            val menuContentDesc = if (badgeCount > 0) {
                "Options for $title, $badgeCount messages in chat"
            } else {
                "Options for $title"
            }

            Box {
                GlassCircleActionButton(
                    visualScale = buttonVisualScale,
                    contentDesc = menuContentDesc,
                    onClick = { menuExpanded = true },
                    testTag = "ai_focused_chat_menu_btn"
                ) {
                    Icon(
                        imageVector = AiHubIcons.MoreVert,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 1.dp, y = (-1).dp)
                            .graphicsLayer {
                                val s = badgePopScale.value * buttonVisualScale
                                scaleX = s
                                scaleY = s
                            }
                            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                            .clip(CircleShape)
                            .background(colors.badgeBg)
                            .border(2.dp, colors.badgeRing, CircleShape)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                            .testTag("ai_top_bar_count_badge"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badgeText,
                            style = AiHubType.badge,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = colors.composerMenuBg
                ) {
                    if (showRunOcrAction) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Run OCR",
                                    style = AiHubType.fileChip.copy(fontWeight = FontWeight.Medium),
                                    color = colors.ink
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = MScanIcons.OcrText,
                                    contentDescription = null,
                                    tint = colors.tealD,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onRunOcr()
                            },
                            modifier = Modifier.testTag("ai_header_run_ocr_item")
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (hasMessages) "Clear chat" else "Chat is empty",
                                style = AiHubType.fileChip.copy(fontWeight = FontWeight.Medium),
                                color = if (hasMessages) AiComposerListening else colors.sub
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = AiHubIcons.Trash,
                                contentDescription = null,
                                tint = if (hasMessages) AiComposerListening else colors.sub,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        enabled = hasMessages,
                        onClick = {
                            menuExpanded = false
                            showClearConfirm = true
                        },
                        modifier = Modifier.testTag("ai_chip_clear_chat_item")
                    )
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = colors.composerMenuBg,
            titleContentColor = colors.ink,
            textContentColor = colors.sub,
            title = {
                Text(
                    text = "Clear chat?",
                    style = AiHubType.title,
                    color = colors.ink
                )
            },
            text = {
                Text(
                    text = "This removes all saved messages for \"$title\" only. Chats for your other files stay untouched.",
                    style = AiHubType.message,
                    color = colors.sub
                )
            },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    modifier = Modifier.testTag("ai_clear_chat_cancel_btn")
                ) {
                    Text("Cancel", color = colors.sub)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearChatConfirmed()
                    },
                    modifier = Modifier.testTag("ai_clear_chat_confirm_btn")
                ) {
                    Text("Clear chat", color = AiComposerListening, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun GlassCircleActionButton(
    visualScale: Float,
    contentDesc: String,
    onClick: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else {
            spring(dampingRatio = 0.72f, stiffness = 520f)
        },
        label = "glass_btn_press"
    )

    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                val combined = visualScale * pressScale
                scaleX = combined
                scaleY = combined
            }
            .clip(CircleShape)
            .background(colors.glassButtonBg)
            .border(1.dp, colors.glassBorder, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = contentDesc }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun BusyTopBarSubtitle(statusText: String) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current

    val infinite = rememberInfiniteTransition(label = "topbar_busy_shimmer")
    val dotPulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(620, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "topbar_busy_dot"
    )
    val shimmerOffset by infinite.animateFloat(
        initialValue = -160f,
        targetValue = 420f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "topbar_busy_gradient"
    )

    val shimmerBrush = if (reducedMotion) {
        Brush.linearGradient(listOf(colors.tealD, colors.tealD))
    } else {
        Brush.linearGradient(
            colors = listOf(
                colors.tealD,
                Color(0xFFFF8F4D),
                colors.tealD
            ),
            start = Offset(shimmerOffset, 0f),
            end = Offset(shimmerOffset + 150f, 0f)
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .graphicsLayer {
                    val pulse = if (reducedMotion) 1f else dotPulse
                    alpha = pulse
                    val s = 0.85f + 0.25f * pulse
                    scaleX = s
                    scaleY = s
                }
                .clip(CircleShape)
                .background(colors.teal)
        )
        Text(
            text = statusText,
            style = AiHubType.topBarSub.copy(
                fontWeight = FontWeight.Medium,
                brush = shimmerBrush
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
