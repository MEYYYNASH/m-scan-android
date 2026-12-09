package com.example.ui.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.pressScale
import com.example.ui.theme.AiChipGradEnd
import com.example.ui.theme.AiChipGradStart
import com.example.ui.theme.AiChipInnerBorder
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalReducedMotion

val DefaultAiSuggestionPrompts = listOf(
    "Summarize key points",
    "Extract all dates and numbers",
    "List action items"
)

/**
 * Dark slate suggestion pills with white chat-bubble icon and right-edge alpha fade mask (88% -> 0%),
 * collapsing cleanly in height & opacity while Gemini is thinking/streaming.
 */
@Composable
fun SuggestionChips(
    visible: Boolean,
    suggestions: List<String> = DefaultAiSuggestionPrompts,
    onSelectSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val duration = if (reducedMotion) 0 else 400

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = expandVertically(
            animationSpec = tween(duration),
            expandFrom = Alignment.Bottom
        ) + fadeIn(tween(if (reducedMotion) 0 else 280)),
        exit = shrinkVertically(
            animationSpec = tween(duration),
            shrinkTowards = Alignment.Bottom
        ) + fadeOut(tween(if (reducedMotion) 0 else 240))
    ) {
        val chipGradient = Brush.horizontalGradient(
            colors = listOf(AiChipGradStart, AiChipGradEnd)
        )
        LazyRow(
            contentPadding = PaddingValues(start = 4.dp, end = 24.dp, top = 4.dp, bottom = 12.dp),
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
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(chipGradient)
                        .border(2.dp, AiChipInnerBorder, RoundedCornerShape(24.dp))
                        .pressScale(onClick = { onSelectSuggestion(prompt) })
                        .padding(start = 12.dp, end = 20.dp)
                        .testTag("ai_suggestion_chip_$index"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = AiHubIcons.ChatBubbleFilled,
                            contentDescription = null,
                            tint = Color.Unspecified,
                            modifier = Modifier.size(24.dp)
                        )
                        Text(
                            text = prompt,
                            style = AiHubType.suggestionChip,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
