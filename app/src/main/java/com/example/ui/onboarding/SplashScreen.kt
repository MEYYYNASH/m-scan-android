package com.example.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.MScanMarkGeometry
import com.example.ui.theme.LocalMScanColors
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanAccentOrange
import com.example.ui.theme.MScanInk
import com.example.ui.theme.MScanMutedDark
import com.example.ui.theme.MScanMutedLight
import com.example.ui.theme.MScanPaper
import com.example.ui.theme.MScanWordmarkStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Choreographed ~2.3s m-scan splash sequence:
 * 1. 0.15s -> 1.00s: Page outline draws via PathMeasure (ease-in-out)
 * 2. 0.75s -> 1.01s: #FF5A36 fold slides in from top-right (ease-out)
 * 3. 0.85s -> 1.55s: Lowercase "m" draws via PathMeasure
 * 4. 1.55s -> 2.35s: Single #FF5A36 scan line sweeps top -> bottom, fading in and out
 * 5. 1.70s: Wordmark "m-scan" rises and fades in; 1.90s: tagline rises and fades in
 *
 * Respects Reduce Motion (static finished logo, immediate transition when ready).
 * Displays a slim indeterminate bar ONLY if initialization extends beyond the ~2.35s intro.
 */
@Composable
fun SplashScreen(
    isAppReady: Boolean,
    onSplashFinished: () -> Unit
) {
    val ext = LocalMScanColors.current
    val reducedMotion = LocalReducedMotion.current
    val currentOnSplashFinished by rememberUpdatedState(onSplashFinished)

    val bgColor = if (ext.isDark) MScanInk else MScanPaper
    val strokeColor = if (ext.isDark) MScanPaper else MScanInk
    val mutedColor = if (ext.isDark) MScanMutedDark else MScanMutedLight

    val outlineProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val foldProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val letterMProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val scanLineProgress = remember { Animatable(0f) }
    val wordmarkProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val taglineProgress = remember { Animatable(if (reducedMotion) 1f else 0f) }

    var introFinished by remember { mutableStateOf(false) }

    val density = LocalDensity.current
    val risePx = remember(density) { with(density) { 12.dp.toPx() } }

    LaunchedEffect(reducedMotion) {
        if (reducedMotion) {
            outlineProgress.snapTo(1f)
            foldProgress.snapTo(1f)
            letterMProgress.snapTo(1f)
            scanLineProgress.snapTo(0f)
            wordmarkProgress.snapTo(1f)
            taglineProgress.snapTo(1f)
            delay(250L)
            introFinished = true
            return@LaunchedEffect
        }

        val easeInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
        val easeOut = CubicBezierEasing(0f, 0f, 0.2f, 1f)
        val textEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

        coroutineScope {
            // 1. Page outline (0.15s delay, 0.85s duration)
            launch {
                outlineProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 850, delayMillis = 150, easing = easeInOut)
                )
            }
            // 2. Orange fold corner slide-in (0.75s delay, 0.25s duration)
            launch {
                foldProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 250, delayMillis = 750, easing = easeOut)
                )
            }
            // 3. Lowercase "m" draw (0.85s delay, 0.70s duration)
            launch {
                letterMProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 700, delayMillis = 850, easing = easeInOut)
                )
            }
            // 4. Single scan line top->bottom sweep (1.55s delay, 0.85s duration)
            launch {
                scanLineProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 850, delayMillis = 1550, easing = easeInOut)
                )
            }
            // 5a. Wordmark "m-scan" rise + fade (1.70s delay, 0.36s duration)
            launch {
                wordmarkProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 360, delayMillis = 1700, easing = textEaseOut)
                )
            }
            // 5b. Tagline rise + fade (1.90s delay, 0.36s duration)
            launch {
                taglineProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 360, delayMillis = 1900, easing = textEaseOut)
                )
            }
        }
        introFinished = true
    }

    LaunchedEffect(introFinished, isAppReady) {
        if (introFinished && isAppReady) {
            currentOnSplashFinished()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .testTag("mscan_splash_screen"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        ) {
            val outlineMeasure = remember { PathMeasure() }
            val letterMMeasure = remember { PathMeasure() }
            val outlineSegment = remember { Path() }
            val letterMSegment = remember { Path() }

            Canvas(modifier = Modifier.size(112.dp)) {
                val scale = size.minDimension / MScanMarkGeometry.GRID_SIZE
                val strokePx = MScanMarkGeometry.STROKE_WIDTH_GRID * scale
                val strokeStyle = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )

                val pageClip = MScanMarkGeometry.buildPageOutlinePath(scale, closedForClip = true)
                val fullPage = MScanMarkGeometry.buildPageOutlinePath(scale, closedForClip = false)
                val fullFold = MScanMarkGeometry.buildFoldPath(scale)
                val fullLetterM = MScanMarkGeometry.buildLetterMPath(scale)

                // Fold corner clipped cleanly inside the page silhouette
                val fProg = foldProgress.value
                if (fProg > 0.001f) {
                    clipPath(pageClip) {
                        val slideOffset = (1f - fProg) * 22f * scale
                        translate(left = slideOffset, top = -slideOffset) {
                            drawPath(
                                path = fullFold,
                                color = MScanAccentOrange.copy(alpha = fProg.coerceIn(0f, 1f))
                            )
                        }
                    }
                }

                // Step 1: Page outline stroke draw
                val oProg = outlineProgress.value
                if (oProg > 0.001f) {
                    outlineMeasure.setPath(fullPage, forceClosed = false)
                    outlineSegment.reset()
                    outlineMeasure.getSegment(0f, outlineMeasure.length * oProg, outlineSegment, true)
                    drawPath(
                        path = outlineSegment,
                        color = strokeColor,
                        style = strokeStyle
                    )
                }

                // Step 3: Lowercase "m" stroke draw
                val mProg = letterMProgress.value
                if (mProg > 0.001f) {
                    letterMMeasure.setPath(fullLetterM, forceClosed = false)
                    letterMSegment.reset()
                    letterMMeasure.getSegment(0f, letterMMeasure.length * mProg, letterMSegment, true)
                    drawPath(
                        path = letterMSegment,
                        color = strokeColor,
                        style = strokeStyle
                    )
                }

                // Step 4: One clean orange scan line sweep from top (14) to bottom (106)
                val sProg = scanLineProgress.value
                if (sProg > 0.001f && sProg < 0.999f) {
                    val alpha = when {
                        sProg < 0.18f -> sProg / 0.18f
                        sProg > 0.82f -> (1f - sProg) / 0.18f
                        else -> 1f
                    }.coerceIn(0f, 1f)
                    val y = (16f + (104f - 16f) * sProg) * scale
                    clipPath(pageClip) {
                        drawLine(
                            color = MScanAccentOrange.copy(alpha = alpha),
                            start = Offset(24f * scale, y),
                            end = Offset(100f * scale, y),
                            strokeWidth = 3.5f * scale,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Wordmark "m-scan"
            Text(
                text = "m-scan",
                style = MScanWordmarkStyle.copy(fontSize = 30.sp, lineHeight = 34.sp),
                color = strokeColor,
                modifier = Modifier.graphicsLayer {
                    val p = wordmarkProgress.value
                    alpha = p
                    translationY = (1f - p) * risePx
                }
            )

            Spacer(Modifier.height(6.dp))

            // Tagline
            Text(
                text = stringResource(R.string.app_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = mutedColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    val p = taglineProgress.value
                    alpha = p
                    translationY = (1f - p) * risePx
                }
            )

            // Slim indeterminate bar ONLY when initialization extends past the intro sequence
            Spacer(Modifier.height(22.dp))
            Box(
                modifier = Modifier.height(6.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = introFinished && !isAppReady,
                    enter = fadeIn(tween(180))
                ) {
                    LinearProgressIndicator(
                        color = MScanAccentOrange,
                        trackColor = strokeColor.copy(alpha = 0.12f),
                        modifier = Modifier
                            .width(120.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .testTag("splash_loading_bar")
                    )
                }
            }
        }
    }
}
