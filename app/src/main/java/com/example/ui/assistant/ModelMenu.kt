package com.example.ui.assistant

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiModelOption
import com.example.ui.theme.AiComposerMenuBg
import com.example.ui.theme.AiComposerMenuBorder
import com.example.ui.theme.AiComposerMenuCheck
import com.example.ui.theme.AiComposerMenuHover
import com.example.ui.theme.AiComposerMenuSub
import com.example.ui.theme.AiComposerText
import com.example.ui.theme.AiHubType
import com.example.ui.theme.LocalReducedMotion
import kotlinx.coroutines.delay

/**
 * Always-dark model picker popover scaling from the bottom-left corner of the model pill
 * (TransformOrigin(0f, 1f)), with 45ms staggered row entrances and a drawing checkmark path.
 */
@Composable
fun ModelMenu(
    expanded: Boolean,
    selectedModel: AiModelOption,
    onSelectModel: (AiModelOption) -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val scale by animateFloatAsState(
        targetValue = if (expanded) 1f else 0.7f,
        animationSpec = if (reducedMotion) {
            tween(0)
        } else if (expanded) {
            spring(dampingRatio = 0.76f, stiffness = 460f)
        } else {
            tween(160)
        },
        label = "model_menu_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = tween(if (reducedMotion) 0 else 150),
        label = "model_menu_alpha"
    )

    if (!expanded && alpha <= 0.01f) return

    val menuShape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .width(268.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 1f)
                scaleX = scale
                scaleY = scale
                this.alpha = alpha
            }
            .shadow(
                elevation = 22.dp,
                shape = menuShape,
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = Color.Black.copy(alpha = 0.45f)
            )
            .clip(menuShape)
            .background(AiComposerMenuBg)
            .border(1.dp, AiComposerMenuBorder, menuShape)
            .padding(8.dp)
            .testTag("ai_model_menu")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            AiModelOption.entries.forEachIndexed { index, option ->
                ModelMenuRow(
                    option = option,
                    index = index,
                    menuOpen = expanded,
                    isSelected = option == selectedModel,
                    onClick = { onSelectModel(option) }
                )
            }
        }
    }
}

@Composable
private fun ModelMenuRow(
    option: AiModelOption,
    index: Int,
    menuOpen: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val reducedMotion = LocalReducedMotion.current
    val rowAlpha = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val rowOffsetPx = with(LocalDensity.current) { 8.dp.toPx() }
    val rowTranslation = remember { Animatable(if (reducedMotion) 0f else rowOffsetPx) }

    LaunchedEffect(menuOpen, reducedMotion) {
        if (reducedMotion) {
            rowAlpha.snapTo(if (menuOpen) 1f else 0f)
            rowTranslation.snapTo(0f)
        } else if (menuOpen) {
            rowAlpha.snapTo(0f)
            rowTranslation.snapTo(rowOffsetPx)
            delay(60L + index * 45L)
            rowAlpha.animateTo(1f, tween(250, easing = FastOutSlowInEasing))
            rowTranslation.animateTo(0f, tween(300, easing = FastOutSlowInEasing))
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
            delay(50L + index * 30L)
            checkProgress.animateTo(1f, tween(350, easing = FastOutSlowInEasing))
        } else if (!isSelected) {
            checkProgress.animateTo(0f, tween(140))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .graphicsLayer {
                alpha = rowAlpha.value
                translationY = rowTranslation.value
            }
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) AiComposerMenuHover.copy(alpha = 0.65f) else Color.Transparent)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("ai_model_option_${option.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = option.displayName,
                style = AiHubType.menuTitle,
                color = AiComposerText
            )
            Text(
                text = option.subtitle,
                style = AiHubType.menuSub,
                color = AiComposerMenuSub
            )
        }
        Spacer(Modifier.width(10.dp))
        DrawingCheckmark(
            progress = checkProgress.value,
            color = AiComposerMenuCheck,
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
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}
