package com.example.ui.onboarding

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.components.GlassSurface
import com.example.ui.components.MScanGlassBackdrop
import com.example.ui.components.MScanIcons
import com.example.ui.components.MScanMonolineMark
import com.example.ui.components.MScanWordmark
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.MScanAccentOrange
import com.example.ui.theme.MScanRadii
import kotlinx.coroutines.launch

private data class OnboardingSlide(
    val titleRes: Int,
    val descRes: Int,
    val badgeText: String,
    val stepIndex: Int
)

@Composable
fun OnboardingScreen(
    onFinished: () -> Unit
) {
    val slides = listOf(
        OnboardingSlide(
            titleRes = R.string.onboarding_title_1,
            descRes = R.string.onboarding_desc_1,
            badgeText = "01 · Capture",
            stepIndex = 0
        ),
        OnboardingSlide(
            titleRes = R.string.onboarding_title_2,
            descRes = R.string.onboarding_desc_2,
            badgeText = "02 · Clean & batch",
            stepIndex = 1
        ),
        OnboardingSlide(
            titleRes = R.string.onboarding_title_3,
            descRes = R.string.onboarding_desc_3,
            badgeText = "03 · Tag & export PDF",
            stepIndex = 2
        )
    )

    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    val ext = LocalMScanColors.current

    MScanGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MScanWordmark(markSize = 24.dp)

                TextButton(
                    onClick = onFinished,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("onboarding_skip_button")
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_skip),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .weight(1f)
            ) { page ->
                val slide = slides[page]
                OnboardingIllustrationStage(
                    slide = slide,
                    modifier = Modifier.fillMaxSize()
                )
            }

            GlassSurface(
                shape = MScanRadii.CardShape,
                strong = true,
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Clean page dots
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(slides.size) { index ->
                            val selected = pagerState.currentPage == index
                            Box(
                                modifier = Modifier
                                    .height(7.dp)
                                    .width(if (selected) 22.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MScanAccentOrange
                                        else MaterialTheme.colorScheme.outline
                                    )
                            )
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    val current = slides[pagerState.currentPage]
                    Text(
                        text = stringResource(current.titleRes),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(8.dp))

                    Text(
                        text = stringResource(current.descRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MScanRadii.SmallShape)
                            .background(ext.glassEdge)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = MScanIcons.Shield,
                            contentDescription = null,
                            tint = MScanAccentOrange,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.onboarding_camera_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    val isLast = pagerState.currentPage == slides.lastIndex
                    Button(
                        onClick = {
                            if (isLast) {
                                onFinished()
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                }
                            }
                        },
                        shape = MScanRadii.PillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ext.actionAccent,
                            contentColor = ext.onActionAccent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("onboarding_primary_button")
                    ) {
                        Text(
                            text = if (isLast) {
                                stringResource(R.string.onboarding_get_started)
                            } else {
                                stringResource(R.string.onboarding_continue)
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
        }
    }
}

/**
 * Calm editorial static illustration using the monoline m-scan mark on a clean paper/ink card.
 */
@Composable
private fun OnboardingIllustrationStage(
    slide: OnboardingSlide,
    modifier: Modifier = Modifier
) {
    val ext = LocalMScanColors.current
    val strokeTint = MaterialTheme.colorScheme.onSurface

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(210.dp)
                .clip(MScanRadii.CardShape)
                .background(ext.glassSurface)
                .border(1.dp, ext.glassBorder, MScanRadii.CardShape),
            contentAlignment = Alignment.Center
        ) {
            // Subtle step framing cue inside the card
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 22.dp.toPx()
                val corner = 18.dp.toPx()
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                when (slide.stepIndex) {
                    0 -> {
                        // Scan brackets + static scan rule
                        val guideColor = MScanAccentOrange
                        drawLine(guideColor, Offset(pad, pad), Offset(pad + corner, pad), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(pad, pad), Offset(pad, pad + corner), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - pad, pad), Offset(size.width - pad - corner, pad), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - pad, pad), Offset(size.width - pad, pad + corner), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(pad, size.height - pad), Offset(pad + corner, size.height - pad), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(pad, size.height - pad), Offset(pad, size.height - pad - corner), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - corner, size.height - pad), stroke.width, StrokeCap.Round)
                        drawLine(guideColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - corner), stroke.width, StrokeCap.Round)
                    }
                    1 -> {
                        // Crop / straighten dashed guide
                        val frameColor = strokeTint.copy(alpha = 0.16f)
                        drawRect(
                            color = frameColor,
                            topLeft = Offset(pad, pad),
                            size = androidx.compose.ui.geometry.Size(size.width - pad * 2f, size.height - pad * 2f),
                            style = stroke
                        )
                    }
                    else -> {
                        // Indexed sheet ruled lines in background
                        val lineColor = strokeTint.copy(alpha = 0.08f)
                        for (i in 1..4) {
                            val y = size.height * (0.22f + i * 0.14f)
                            drawLine(lineColor, Offset(pad, y), Offset(size.width - pad, y), 1.5.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }

            MScanMonolineMark(
                size = 104.dp,
                contentDescription = stringResource(slide.titleRes)
            )
        }

        Spacer(Modifier.height(14.dp))

        Surface(
            shape = MScanRadii.PillShape,
            color = ext.selectedTint
        ) {
            Text(
                text = slide.badgeText,
                style = MaterialTheme.typography.labelMedium,
                color = ext.onSelectedTint,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}
