package com.example.ui.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.ui.theme.AiHubType
import com.example.ui.theme.AppLanguage
import com.example.ui.theme.LocalAiHubColors
import com.example.ui.theme.LocalAppLanguage
import com.example.ui.theme.LocalReducedMotion

enum class AiHubTab(
    val routeKey: String,
    val label: String,
    val labelKm: String,
    val icon: ImageVector,
    val testTag: String
) {
    DOCS("docs", "Docs", "ឯកសារ", AiHubIcons.Doc, "ai_tab_docs"),
    TRANSLATE("translate", "Translate", "បកប្រែ", AiHubIcons.Translate, "ai_tab_translate"),
    TRANSCRIBE("transcribe", "Transcribe", "សំឡេង", AiHubIcons.Wave, "ai_tab_transcribe");

    companion object {
        fun fromKey(key: String?): AiHubTab = when (key?.lowercase()) {
            "translate", "live_translate" -> TRANSLATE
            "transcribe", "audio" -> TRANSCRIBE
            else -> DOCS
        }
    }
}

/**
 * Segmented 3-tab control (Docs, Translate, Transcribe) with a spring-sliding teal pill indicator,
 * matching `.seg` / `.ind` / `.tb` in mscan-ai-chat-v2.html.
 */
@Composable
fun AiSegmentedTabs(
    activeTab: AiHubTab,
    onSelectTab: (AiHubTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalAiHubColors.current
    val reducedMotion = LocalReducedMotion.current
    val tabs = AiHubTab.entries
    val selectedIndex = tabs.indexOf(activeTab).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 6.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(27.dp))
            .padding(5.dp)
    ) {
        val segmentWidth = maxWidth / tabs.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = if (reducedMotion) {
                tween(0)
            } else {
                spring(
                    dampingRatio = 0.72f,
                    stiffness = 380f
                )
            },
            label = "ai_tab_indicator_offset"
        )

        // Sliding teal pill indicator
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.teal)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            tabs.forEach { tab ->
                val isSelected = tab == activeTab
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) colors.onAccent else colors.sub,
                    animationSpec = tween(if (reducedMotion) 0 else 280),
                    label = "ai_tab_color_${tab.name}"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .semantics { selected = isSelected }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) }
                        )
                        .testTag(tab.testTag),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (LocalAppLanguage.current == AppLanguage.KHMER) tab.labelKm else tab.label,
                            style = AiHubType.tab,
                            color = contentColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Directional 28dp horizontal slide + fade stage transition matching `.pn` / `.pn.lf` / `.pn.on`.
 */
@Composable
fun AiTabStage(
    activeTab: AiHubTab,
    modifier: Modifier = Modifier,
    content: @Composable (AiHubTab) -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val slidePx = with(LocalDensity.current) { 28.dp.roundToPx() }

    AnimatedContent(
        targetState = activeTab,
        modifier = modifier,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val forward = targetState.ordinal >= initialState.ordinal
                val enter = fadeIn(tween(350)) + slideInHorizontally(
                    animationSpec = tween(420),
                    initialOffsetX = { if (forward) slidePx else -slidePx }
                )
                val exit = fadeOut(tween(240)) + slideOutHorizontally(
                    animationSpec = tween(320),
                    targetOffsetX = { if (forward) -slidePx else slidePx }
                )
                enter togetherWith exit
            }
        },
        label = "ai_tab_stage"
    ) { tab ->
        content(tab)
    }
}
