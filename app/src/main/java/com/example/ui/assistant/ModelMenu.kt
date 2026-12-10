package com.example.ui.assistant

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.ai.AiModelOption
import com.example.core.ai.AiProvider
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.delay

/**
 * Distinct semantic brand colors for multi-provider tags in the Chat model picker and pill.
 */
fun aiProviderBrandColor(provider: AiProvider, fallbackAccent: Color): Color = when (provider) {
    AiProvider.GEMINI -> fallbackAccent
    AiProvider.GROQ -> Color(0xFF7C3AED)
    AiProvider.OPENROUTER -> Color(0xFF0284C7)
    AiProvider.OPENAI -> Color(0xFF10A37F)
    AiProvider.CLAUDE -> Color(0xFFD97706)
}

/**
 * Floating frosted-glass Multi-Provider Model Popover:
 * - When ONLY 1 provider has keys (e.g., Groq only, OpenRouter only, ChatGPT only, or Claude only),
 *   displays ONLY that provider's models cleanly without clutter.
 * - When 2+ providers have keys, shows instant filter chips (All | Gemini | Groq | OpenRouter | GPT | Claude)
 *   and displays every model with a colored provider tag badge.
 */
@Composable
fun ModelMenu(
    expanded: Boolean,
    selectedModel: AiModelOption,
    onSelectModel: (AiModelOption) -> Unit,
    configuredProviders: Set<AiProvider> = emptySet(),
    keyCountByProvider: Map<AiProvider, Int> = emptyMap(),
    coolingDownIds: Set<String> = emptySet(),
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null

    val effectiveProviders = remember(configuredProviders) {
        if (configuredProviders.isEmpty()) setOf(AiProvider.GEMINI) else configuredProviders
    }
    val showMultiProviderFilter = effectiveProviders.size >= 2
    // null = "All" configured providers; non-null = filter to one specific provider
    var activeFilter by remember(effectiveProviders) { mutableStateOf<AiProvider?>(null) }
    val visibleModels = remember(effectiveProviders, activeFilter) {
        val base = AiModelOption.forProviders(effectiveProviders)
        if (activeFilter != null && activeFilter in effectiveProviders) {
            base.filter { it.provider == activeFilter }
        } else {
            base
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.78f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else if (expanded) {
            spring(dampingRatio = 0.72f, stiffness = 420f)
        } else {
            tween(150, easing = FastOutSlowInEasing)
        },
        label = "model_menu_scale"
    )
    val slideY by animateFloatAsState(
        targetValue = if (expanded) 0f else 18f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else if (expanded) {
            spring(dampingRatio = 0.76f, stiffness = 420f)
        } else {
            tween(150)
        },
        label = "model_menu_slide_y"
    )
    val alpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 150),
        label = "model_menu_alpha"
    )

    if (!expanded && alpha <= 0.01f) return

    val menuShape = RoundedCornerShape(28.dp)
    val surfaceMod = if (supportsBackdropBlur && hazeState != null) {
        Modifier
            .clip(menuShape)
            .hazeEffect(state = hazeState) {
                blurRadius = 22.dp
                tints = listOf(HazeTint(colors.composerSurface))
                fallbackTint = HazeTint(colors.composerSurfaceFallback)
            }
    } else {
        Modifier
            .clip(menuShape)
            .background(colors.composerSurfaceFallback)
    }
    val glassSheenBrush = remember(colors.isDark) {
        if (colors.isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.08f),
                    Color.Transparent,
                    Color.Black.copy(alpha = 0.06f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.30f),
                    Color.White.copy(alpha = 0.06f),
                    Color.Transparent
                )
            )
        }
    }

    val headerText = remember(effectiveProviders, activeFilter, keyCountByProvider) {
        val singleProvider = activeFilter ?: effectiveProviders.singleOrNull()
        if (singleProvider != null) {
            val kCount = keyCountByProvider[singleProvider] ?: 0
            val rotateSuffix = if (kCount >= 2) " · $kCount KEYS AUTO-ROTATE" else ""
            "${singleProvider.displayName.uppercase()} MODELS$rotateSuffix"
        } else {
            "ALL AI MODELS (${visibleModels.size})"
        }
    }

    Box(
        modifier = modifier
            .width(308.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.08f, 1f)
                scaleX = scale
                scaleY = scale
                translationY = slideY
                this.alpha = alpha
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isDark) 18.dp else 14.dp,
                    shape = menuShape,
                    ambientColor = colors.glassShadow,
                    spotColor = colors.glassShadow
                )
                .then(surfaceMod)
                .background(glassSheenBrush)
                .border(1.dp, colors.composerBorder, menuShape)
                .padding(10.dp)
                .testTag("ai_model_menu")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = headerText,
                style = AiHubType.badge.copy(
                    fontSize = 10.5.sp,
                    letterSpacing = 0.8.sp
                ),
                color = colors.sub,
                modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 2.dp)
            )

            if (showMultiProviderFilter) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProviderFilterChip(
                        label = "All",
                        selected = activeFilter == null,
                        accent = colors.teal,
                        testTag = "ai_model_filter_all",
                        onClick = { activeFilter = null }
                    )
                    AiProvider.entries
                        .filter { it in effectiveProviders }
                        .forEach { provider ->
                            val kCount = keyCountByProvider[provider] ?: 0
                            val chipLabel = if (kCount >= 2) "${provider.shortTag} ($kCount)" else provider.shortTag
                            ProviderFilterChip(
                                label = chipLabel,
                                selected = activeFilter == provider,
                                accent = aiProviderBrandColor(provider, colors.teal),
                                testTag = "ai_model_filter_${provider.id}",
                                onClick = { activeFilter = provider }
                            )
                        }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                visibleModels.forEachIndexed { index, option ->
                    ModelMenuRow(
                        option = option,
                        index = index,
                        menuOpen = expanded,
                        isSelected = option == selectedModel,
                        showProviderTag = showMultiProviderFilter || option.provider != AiProvider.GEMINI,
                        isCoolingDown = option.id.lowercase() in coolingDownIds,
                        onClick = { onSelectModel(option) }
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun ProviderFilterChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val colors = LocalAiHubColors.current
    Box(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .clip(CircleShape)
            .background(if (selected) accent else accent.copy(alpha = 0.12f))
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = AiHubType.badge.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = if (selected) Color.White else if (colors.isDark) colors.composerText else accent
        )
    }
}

@Composable
private fun ModelMenuRow(
    option: AiModelOption,
    index: Int,
    menuOpen: Boolean,
    isSelected: Boolean,
    showProviderTag: Boolean,
    isCoolingDown: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val providerColor = aiProviderBrandColor(option.provider, colors.teal)

    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "model_row_press"
    )
    val rowBg by animateColorAsState(
        targetValue = if (isSelected) {
            colors.composerMenuHover.copy(alpha = if (colors.isDark) 0.56f else 0.52f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(if (reducedMotion) 0 else 220),
        label = "model_row_bg"
    )

    val rowAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val rowOffsetPx = with(LocalDensity.current) { 10.dp.toPx() }
    val rowTranslation = remember { Animatable(if (reducedMotion) 0f else rowOffsetPx) }

    LaunchedEffect(menuOpen, reducedMotion) {
        if (reducedMotion) {
            rowAlpha.snapTo(if (menuOpen) 1f else 0f)
            rowTranslation.snapTo(0f)
        } else if (menuOpen) {
            rowAlpha.snapTo(0f)
            rowTranslation.snapTo(rowOffsetPx)
            delay(35L + (index.coerceAtMost(6) * 35L))
            rowAlpha.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
            rowTranslation.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 420f))
        } else {
            rowAlpha.snapTo(0f)
            rowTranslation.snapTo(rowOffsetPx)
        }
    }

    val checkProgress = remember { Animatable(if (isSelected) 1f else 0f) }
    LaunchedEffect(isSelected, menuOpen, reducedMotion) {
        if (reducedMotion) {
            checkProgress.snapTo(if (isSelected) 1f else 0f)
        } else if (isSelected && menuOpen) {
            checkProgress.snapTo(0f)
            delay(50L + (index.coerceAtMost(6) * 28L))
            checkProgress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
        } else if (!isSelected) {
            checkProgress.animateTo(0f, tween(130))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                alpha = rowAlpha.value
                translationY = rowTranslation.value
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(rowBg)
            .border(
                width = 1.dp,
                color = if (isSelected) providerColor.copy(alpha = 0.42f) else Color.Transparent,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("ai_model_option_${option.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = option.displayName,
                    style = AiHubType.menuTitle,
                    color = colors.composerText
                )
                if (showProviderTag) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(providerColor.copy(alpha = if (isSelected) 1f else 0.16f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = option.provider.shortTag,
                            style = AiHubType.badge.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = if (isSelected) Color.White else providerColor
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isSelected && !showProviderTag) colors.teal else colors.tealT)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = option.tierTag,
                        style = AiHubType.badge.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = if (isSelected && !showProviderTag) Color.White else colors.tealD
                    )
                }
            }
            Text(
                text = if (isCoolingDown) "Temporarily busy · auto-failover active" else option.subtitle,
                style = AiHubType.menuSub,
                color = if (isCoolingDown) colors.tealD else colors.composerMenuSub
            )
        }
        Spacer(Modifier.width(10.dp))
        DrawingCheckmark(
            progress = checkProgress.value,
            color = providerColor,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun DrawingCheckmark(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (progress <= 0.01f) return@Canvas
        val fullPath = Path().apply {
            moveTo(size.width * 0.21f, size.height * 0.52f)
            lineTo(size.width * 0.40f, size.height * 0.71f)
            lineTo(size.width * 0.79f, size.height * 0.29f)
        }
        val measure = PathMeasure().apply { setPath(fullPath, false) }
        val drawPath = Path()
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), drawPath, true)
        drawPath(
            path = drawPath,
            color = color,
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
