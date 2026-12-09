package com.example.ui.assistant

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.pressScale
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalReducedMotion
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

val DefaultAiSuggestionPrompts = listOf(
    "Summarize key points",
    "Extract all dates and numbers",
    "List action items"
)

/**
 * Floating frosted-glass suggestion pills that let chat messages scroll smoothly behind them,
 * with a warm orange chat-bubble icon, 1dp white glass border, and soft right-edge fade mask.
 */
@Composable
fun SuggestionChips(
    visible: Boolean,
    suggestions: List<String> = DefaultAiSuggestionPrompts,
    onSelectSuggestion: (String) -> Unit,
    hazeState: HazeState? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val supportsBackdropBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && hazeState != null
    val duration = if (reducedMotion) 0 else 360

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = expandVertically(
            animationSpec = tween(duration),
            expandFrom = Alignment.Bottom
        ) + fadeIn(tween(if (reducedMotion) 0 else 260)),
        exit = shrinkVertically(
            animationSpec = tween(duration),
            shrinkTowards = Alignment.Bottom
        ) + fadeOut(tween(if (reducedMotion) 0 else 220))
    ) {
        val chipGradient = Brush.horizontalGradient(
            colors = listOf(colors.chipStart, colors.chipEnd)
        )
        LazyRow(
            contentPadding = PaddingValues(start = 4.dp, end = 24.dp, top = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0.0f to Color.Black,
                            0.88f to Color.Black,
                            1.0f to Color.Transparent
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
        ) {
            itemsIndexed(suggestions, key = { _, text -> text }) { index, prompt ->
                val chipShape = RoundedCornerShape(24.dp)
                val chipGlass = if (supportsBackdropBlur && hazeState != null) {
                    Modifier
                        .clip(chipShape)
                        .hazeEffect(state = hazeState) {
                            blurRadius = 18.dp
                            tints = listOf(HazeTint(colors.glassSurfaceScrolled))
                            fallbackTint = HazeTint(colors.glassSurfaceFallback)
                        }
                } else {
                    Modifier
                        .clip(chipShape)
                        .background(chipGradient)
                }

                Box(
                    modifier = Modifier
                        .height(46.dp)
                        .shadow(
                            elevation = 6.dp,
                            shape = chipShape,
                            ambientColor = colors.glassShadow,
                            spotColor = colors.glassShadow
                        )
                        .then(chipGlass)
                        .border(1.dp, colors.chipBorder, chipShape)
                        .pressScale(onClick = { onSelectSuggestion(prompt) })
                        .padding(start = 12.dp, end = 18.dp)
                        .testTag("ai_suggestion_chip_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        ThemedChatBubbleBadge(
                            bubbleColor = colors.chipIconTint,
                            dotColor = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = prompt,
                            style = AiHubType.suggestionChip,
                            color = colors.chipText,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemedChatBubbleBadge(
    bubbleColor: Color,
    dotColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.12f)
            cubicTo(w * 0.24f, h * 0.12f, w * 0.08f, h * 0.28f, w * 0.08f, h * 0.48f)
            cubicTo(w * 0.08f, h * 0.58f, w * 0.14f, h * 0.67f, w * 0.22f, h * 0.73f)
            lineTo(w * 0.18f, h * 0.90f)
            lineTo(w * 0.37f, h * 0.81f)
            cubicTo(w * 0.41f, h * 0.82f, w * 0.46f, h * 0.83f, w * 0.50f, h * 0.83f)
            cubicTo(w * 0.76f, h * 0.83f, w * 0.92f, h * 0.67f, w * 0.92f, h * 0.48f)
            cubicTo(w * 0.92f, h * 0.28f, w * 0.76f, h * 0.12f, w * 0.50f, h * 0.12f)
            close()
        }
        drawPath(path = path, color = bubbleColor)
        val r = w * 0.055f
        val cy = h * 0.48f
        drawCircle(color = dotColor, radius = r, center = Offset(w * 0.31f, cy))
        drawCircle(color = dotColor, radius = r, center = Offset(w * 0.50f, cy))
        drawCircle(color = dotColor, radius = r, center = Offset(w * 0.69f, cy))
    }
}
