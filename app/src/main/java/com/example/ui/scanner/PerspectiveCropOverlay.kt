package com.example.ui.scanner

import android.graphics.Bitmap
import android.graphics.PointF
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.core.scanner.NormalizedQuad
import com.example.core.scanner.processor.QuadGeometry
import com.example.ui.theme.LocalReducedMotion
import com.example.ui.theme.MScanRadii
import com.example.ui.theme.tr
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val HANDLE_NONE = -1
private const val HANDLE_TYPE_CORNER = 1
private const val HANDLE_TYPE_EDGE = 2

/**
 * Interactive OpenCV Document Corner Detection & Manual Perspective Crop Overlay.
 *
 * Features:
 * - Even-odd dimmed backdrop outside the detected 4-corner polygon
 * - Perspective-interpolated 3x3 alignment grid inside the quad
 * - 4 draggable corner handles + 4 draggable edge midpoint handles with convex-quad safety
 * - 2.5x circular magnifier loupe positioned opposite the active corner while dragging
 * - Smooth spring snapping when OpenCV Auto Detect or Full Page updates the quad
 * - Floating OpenCV detection confidence / manual status badge
 */
@Composable
fun PerspectiveCropOverlay(
    bitmap: Bitmap?,
    quad: NormalizedQuad,
    widthPx: Float,
    heightPx: Float,
    accentColor: Color,
    selectedColor: Color,
    isDetecting: Boolean = false,
    detectionConfidence: Float? = null,
    isManualAdjusted: Boolean = false,
    onQuadChanged: (NormalizedQuad) -> Unit,
    onDragCommitted: (startQuad: NormalizedQuad) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current

    val latestQuad by rememberUpdatedState(quad)
    val latestOnQuadChanged by rememberUpdatedState(onQuadChanged)
    val latestOnDragCommitted by rememberUpdatedState(onDragCommitted)

    var activeHandleType by remember { mutableIntStateOf(HANDLE_NONE) }
    var activeHandleIndex by remember { mutableIntStateOf(-1) }
    var dragStartQuad by remember { mutableStateOf(quad) }
    var liveQuad by remember(quad) { mutableStateOf(quad) }

    val isDragging = activeHandleType != HANDLE_NONE && activeHandleIndex >= 0
    val isDraggingCorner = activeHandleType == HANDLE_TYPE_CORNER && activeHandleIndex in 0..3

    val cornerCaptureRadiusPx = with(density) { 46.dp.toPx() }
    val edgeCaptureRadiusPx = with(density) { 36.dp.toPx() }

    // Smooth spring animation when Auto Detect / Full Page snaps the quad (instant during manual drag)
    val snapSpec = remember(reducedMotion) {
        if (reducedMotion) tween<Float>(0)
        else spring<Float>(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
    }
    val animTlX by animateFloatAsState(liveQuad.topLeft.x, if (isDragging) tween(0) else snapSpec, label = "crop_tl_x")
    val animTlY by animateFloatAsState(liveQuad.topLeft.y, if (isDragging) tween(0) else snapSpec, label = "crop_tl_y")
    val animTrX by animateFloatAsState(liveQuad.topRight.x, if (isDragging) tween(0) else snapSpec, label = "crop_tr_x")
    val animTrY by animateFloatAsState(liveQuad.topRight.y, if (isDragging) tween(0) else snapSpec, label = "crop_tr_y")
    val animBrX by animateFloatAsState(liveQuad.bottomRight.x, if (isDragging) tween(0) else snapSpec, label = "crop_br_x")
    val animBrY by animateFloatAsState(liveQuad.bottomRight.y, if (isDragging) tween(0) else snapSpec, label = "crop_br_y")
    val animBlX by animateFloatAsState(liveQuad.bottomLeft.x, if (isDragging) tween(0) else snapSpec, label = "crop_bl_x")
    val animBlY by animateFloatAsState(liveQuad.bottomLeft.y, if (isDragging) tween(0) else snapSpec, label = "crop_bl_y")

    val renderQuad = if (isDragging) {
        liveQuad
    } else {
        NormalizedQuad(
            topLeft = PointF(animTlX, animTlY),
            topRight = PointF(animTrX, animTrY),
            bottomRight = PointF(animBrX, animBrY),
            bottomLeft = PointF(animBlX, animBlY)
        )
    }

    val safeImageBitmap = remember(bitmap) {
        bitmap?.takeIf { !it.isRecycled }?.let { runCatching { it.asImageBitmap() }.getOrNull() }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("perspective_crop_overlay")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(widthPx, heightPx) {
                    detectDragGestures(
                        onDragStart = { start ->
                            val q = latestQuad
                            liveQuad = q
                            dragStartQuad = q

                            val corners = QuadGeometry.cornersOf(q).map {
                                Offset(it.x * widthPx, it.y * heightPx)
                            }
                            val nearestCornerIdx = corners.indices.minByOrNull { idx ->
                                hypot((corners[idx].x - start.x).toDouble(), (corners[idx].y - start.y).toDouble())
                            } ?: -1
                            val cornerDist = if (nearestCornerIdx >= 0) {
                                hypot(
                                    (corners[nearestCornerIdx].x - start.x).toDouble(),
                                    (corners[nearestCornerIdx].y - start.y).toDouble()
                                ).toFloat()
                            } else Float.MAX_VALUE

                            if (cornerDist <= cornerCaptureRadiusPx) {
                                activeHandleType = HANDLE_TYPE_CORNER
                                activeHandleIndex = nearestCornerIdx
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                return@detectDragGestures
                            }

                            val midpoints = QuadGeometry.edgeMidpoints(q).map {
                                Offset(it.x * widthPx, it.y * heightPx)
                            }
                            val nearestEdgeIdx = midpoints.indices.minByOrNull { idx ->
                                hypot((midpoints[idx].x - start.x).toDouble(), (midpoints[idx].y - start.y).toDouble())
                            } ?: -1
                            val edgeDist = if (nearestEdgeIdx >= 0) {
                                hypot(
                                    (midpoints[nearestEdgeIdx].x - start.x).toDouble(),
                                    (midpoints[nearestEdgeIdx].y - start.y).toDouble()
                                ).toFloat()
                            } else Float.MAX_VALUE

                            if (edgeDist <= edgeCaptureRadiusPx) {
                                activeHandleType = HANDLE_TYPE_EDGE
                                activeHandleIndex = nearestEdgeIdx
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            } else {
                                activeHandleType = HANDLE_NONE
                                activeHandleIndex = -1
                            }
                        },
                        onDragEnd = {
                            if (activeHandleType != HANDLE_NONE && activeHandleIndex >= 0) {
                                latestOnDragCommitted(dragStartQuad)
                            }
                            activeHandleType = HANDLE_NONE
                            activeHandleIndex = -1
                        },
                        onDragCancel = {
                            activeHandleType = HANDLE_NONE
                            activeHandleIndex = -1
                        },
                        onDrag = { change, dragAmount ->
                            if (activeHandleType == HANDLE_NONE || activeHandleIndex < 0) return@detectDragGestures
                            change.consume()
                            val dx = dragAmount.x / widthPx.coerceAtLeast(1f)
                            val dy = dragAmount.y / heightPx.coerceAtLeast(1f)
                            val updated = when (activeHandleType) {
                                HANDLE_TYPE_CORNER -> {
                                    val oldPt = QuadGeometry.cornersOf(liveQuad)[activeHandleIndex]
                                    QuadGeometry.moveCornerSafely(
                                        quad = liveQuad,
                                        cornerIndex = activeHandleIndex,
                                        target = PointF(oldPt.x + dx, oldPt.y + dy)
                                    )
                                }
                                HANDLE_TYPE_EDGE -> {
                                    QuadGeometry.moveEdgeSafely(
                                        quad = liveQuad,
                                        edgeIndex = activeHandleIndex,
                                        dx = dx,
                                        dy = dy
                                    )
                                }
                                else -> liveQuad
                            }
                            if (updated != liveQuad) {
                                liveQuad = updated
                                latestOnQuadChanged(updated)
                            }
                        }
                    )
                }
        ) {
            val p1 = Offset(renderQuad.topLeft.x * size.width, renderQuad.topLeft.y * size.height)
            val p2 = Offset(renderQuad.topRight.x * size.width, renderQuad.topRight.y * size.height)
            val p3 = Offset(renderQuad.bottomRight.x * size.width, renderQuad.bottomRight.y * size.height)
            val p4 = Offset(renderQuad.bottomLeft.x * size.width, renderQuad.bottomLeft.y * size.height)

            // 1. Even-odd dimmed backdrop outside the crop quadrilateral
            val maskPath = Path().apply {
                addRect(Rect(0f, 0f, size.width, size.height))
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                lineTo(p4.x, p4.y)
                close()
                fillType = PathFillType.EvenOdd
            }
            drawPath(maskPath, color = Color.Black.copy(alpha = if (isDragging) 0.56f else 0.48f))

            // 2. Subtle tinted highlight inside the quad
            val quadPath = Path().apply {
                moveTo(p1.x, p1.y)
                lineTo(p2.x, p2.y)
                lineTo(p3.x, p3.y)
                lineTo(p4.x, p4.y)
                close()
            }
            drawPath(quadPath, color = selectedColor.copy(alpha = if (isDragging) 0.08f else 0.12f))

            // 3. Perspective-aligned 3x3 rule-of-thirds grid inside the quad
            val gridAlpha = if (isDragging) 0.48f else 0.22f
            val gridColor = Color.White.copy(alpha = gridAlpha)
            val gridStroke = 1.dp.toPx()
            listOf(1f / 3f, 2f / 3f).forEach { frac ->
                val vStart = QuadGeometry.bilinearPoint(renderQuad, frac, 0f)
                val vEnd = QuadGeometry.bilinearPoint(renderQuad, frac, 1f)
                drawLine(
                    color = gridColor,
                    start = Offset(vStart.x * size.width, vStart.y * size.height),
                    end = Offset(vEnd.x * size.width, vEnd.y * size.height),
                    strokeWidth = gridStroke
                )
                val hStart = QuadGeometry.bilinearPoint(renderQuad, 0f, frac)
                val hEnd = QuadGeometry.bilinearPoint(renderQuad, 1f, frac)
                drawLine(
                    color = gridColor,
                    start = Offset(hStart.x * size.width, hStart.y * size.height),
                    end = Offset(hEnd.x * size.width, hEnd.y * size.height),
                    strokeWidth = gridStroke
                )
            }

            // 4. Outer dark contrast stroke + crisp accent polygon outline
            drawPath(
                path = quadPath,
                color = Color.Black.copy(alpha = 0.42f),
                style = Stroke(width = 4.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawPath(
                path = quadPath,
                color = accentColor,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // 5. Four edge midpoint pill handles aligned along each polygon edge
            val edges = listOf(p1 to p2, p2 to p3, p3 to p4, p4 to p1)
            edges.forEachIndexed { idx, (a, b) ->
                val edgeLen = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
                if (edgeLen > 52.dp.toPx()) {
                    val mid = Offset((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
                    val ux = (b.x - a.x) / edgeLen
                    val uy = (b.y - a.y) / edgeLen
                    val isEdgeActive = activeHandleType == HANDLE_TYPE_EDGE && activeHandleIndex == idx
                    val halfPill = if (isEdgeActive) 15.dp.toPx() else 11.dp.toPx()
                    val s = Offset(mid.x - ux * halfPill, mid.y - uy * halfPill)
                    val e = Offset(mid.x + ux * halfPill, mid.y + uy * halfPill)
                    drawLine(
                        color = Color.Black.copy(alpha = 0.42f),
                        start = s,
                        end = e,
                        strokeWidth = if (isEdgeActive) 9.dp.toPx() else 7.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = if (isEdgeActive) accentColor else Color.White,
                        start = s,
                        end = e,
                        strokeWidth = if (isEdgeActive) 5.5.dp.toPx() else 4.2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // 6. Four precision corner handles with crosshair targeting while dragging
            listOf(p1, p2, p3, p4).forEachIndexed { idx, pt ->
                val isCornerActive = activeHandleType == HANDLE_TYPE_CORNER && activeHandleIndex == idx
                val outerR = if (isCornerActive) 17.dp.toPx() else 12.5.dp.toPx()
                // Soft dark drop halo for contrast on white paper
                drawCircle(
                    color = Color.Black.copy(alpha = 0.36f),
                    radius = outerR + 2.dp.toPx(),
                    center = pt
                )
                if (isCornerActive) {
                    // See-through targeting reticle when actively dragging
                    drawCircle(
                        color = accentColor.copy(alpha = 0.24f),
                        radius = outerR,
                        center = pt
                    )
                    drawCircle(
                        color = accentColor,
                        radius = outerR,
                        center = pt,
                        style = Stroke(width = 2.8.dp.toPx())
                    )
                    val cross = 7.dp.toPx()
                    drawLine(Color.White, Offset(pt.x - cross, pt.y), Offset(pt.x + cross, pt.y), 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(Color.White, Offset(pt.x, pt.y - cross), Offset(pt.x, pt.y + cross), 1.6.dp.toPx(), StrokeCap.Round)
                } else {
                    drawCircle(color = accentColor, radius = outerR, center = pt)
                    drawCircle(color = Color.White, radius = outerR * 0.62f, center = pt)
                    drawCircle(color = accentColor, radius = outerR * 0.22f, center = pt)
                }
            }
        }

        // 7. Floating OpenCV status pill (hidden while magnifier loupe is visible to keep canvas clean)
        AnimatedVisibility(
            visible = !isDraggingCorner,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        ) {
            val confidencePct = detectionConfidence?.let { (it * 100f).roundToInt().coerceIn(1, 99) }
            val dotColor = when {
                isDetecting -> accentColor
                isManualAdjusted -> accentColor
                confidencePct != null && confidencePct >= 60 -> Color(0xFF34D399)
                else -> Color(0xFFFBBF24)
            }
            val labelText = when {
                isDetecting -> tr("OpenCV detecting corners…", "OpenCV កំពុងស្វែងរកជ្រុង…")
                isManualAdjusted -> tr("Manual perspective crop", "កាត់តម្រឹមដោយដៃ")
                confidencePct != null && confidencePct >= 40 -> tr(
                    "OpenCV Auto · $confidencePct%",
                    "OpenCV ស្វ័យប្រវត្តិ · $confidencePct%"
                )
                else -> tr("Drag corners or edges", "អូសជ្រុង ឬគែមដើម្បីតម្រឹម")
            }

            Row(
                modifier = Modifier
                    .clip(MScanRadii.PillShape)
                    .background(Color(0xC8111314))
                    .border(1.dp, Color.White.copy(alpha = 0.20f), MScanRadii.PillShape)
                    .padding(horizontal = 11.dp, vertical = 5.dp)
                    .testTag("crop_opencv_status_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (isDetecting) {
                    CircularProgressIndicator(
                        color = accentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(12.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Text(
                    text = labelText,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White
                )
            }
        }

        // 8. 2.5x Circular Magnifier Loupe positioned away from user's dragging finger
        val activeCornerPt = if (isDraggingCorner) {
            QuadGeometry.cornersOf(liveQuad).getOrNull(activeHandleIndex)
        } else null
        val placeLoupeOnRight = (activeCornerPt?.x ?: 0f) < 0.5f

        AnimatedVisibility(
            visible = isDraggingCorner && safeImageBitmap != null && activeCornerPt != null,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f, animationSpec = tween(120)),
            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.85f, animationSpec = tween(100)),
            modifier = Modifier
                .align(if (placeLoupeOnRight) Alignment.TopEnd else Alignment.TopStart)
                .padding(12.dp)
        ) {
            val img = safeImageBitmap
            val pt = activeCornerPt
            if (img != null && pt != null) {
                CornerMagnifierLoupe(
                    imageBitmap = img,
                    quad = liveQuad,
                    cornerIndex = activeHandleIndex,
                    accentColor = accentColor
                )
            }
        }
    }
}

@Composable
private fun CornerMagnifierLoupe(
    imageBitmap: androidx.compose.ui.graphics.ImageBitmap,
    quad: NormalizedQuad,
    cornerIndex: Int,
    accentColor: Color
) {
    val cornerLabels = remember { listOf("TL", "TR", "BR", "BL") }
    val label = cornerLabels.getOrElse(cornerIndex) { "" }

    Box(
        modifier = Modifier
            .size(104.dp)
            .shadow(12.dp, CircleShape)
            .clip(CircleShape)
            .background(Color(0xFF111314))
            .border(2.5.dp, accentColor, CircleShape)
            .testTag("crop_magnifier_loupe"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bmpW = imageBitmap.width
            val bmpH = imageBitmap.height
            if (bmpW <= 0 || bmpH <= 0) return@Canvas

            val corners = QuadGeometry.cornersOf(quad)
            val pt = corners.getOrNull(cornerIndex) ?: return@Canvas

            // Sample a compact square patch (~14% of min bitmap side) zoomed 2.5x onto the circular loupe
            val patchSide = (minOf(bmpW, bmpH) * 0.16f).roundToInt().coerceIn(48, minOf(bmpW, bmpH))
            val halfPatch = patchSide / 2
            val centerSrcX = (pt.x * bmpW).roundToInt()
            val centerSrcY = (pt.y * bmpH).roundToInt()

            val srcLeft = (centerSrcX - halfPatch).coerceIn(0, (bmpW - patchSide).coerceAtLeast(0))
            val srcTop = (centerSrcY - halfPatch).coerceIn(0, (bmpH - patchSide).coerceAtLeast(0))
            val srcW = patchSide.coerceAtMost(bmpW - srcLeft).coerceAtLeast(1)
            val srcH = patchSide.coerceAtMost(bmpH - srcTop).coerceAtLeast(1)

            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset(srcLeft, srcTop),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            )

            // Project the actual corner and its 2 adjacent edges into loupe space
            fun toLoupeOffset(p: PointF): Offset {
                val px = p.x * bmpW
                val py = p.y * bmpH
                return Offset(
                    x = ((px - srcLeft) / srcW.toFloat()) * size.width,
                    y = ((py - srcTop) / srcH.toFloat()) * size.height
                )
            }

            val c = toLoupeOffset(pt)
            val prevCorner = toLoupeOffset(corners[(cornerIndex + 3) % 4])
            val nextCorner = toLoupeOffset(corners[(cornerIndex + 1) % 4])

            drawLine(accentColor, c, prevCorner, strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(accentColor, c, nextCorner, strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)

            // Precision crosshair centered on exact corner point
            val arm = 12.dp.toPx()
            drawLine(Color.Black.copy(alpha = 0.65f), Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Color.Black.copy(alpha = 0.65f), Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 3.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, Offset(c.x - arm, c.y), Offset(c.x + arm, c.y), 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), 1.5.dp.toPx(), StrokeCap.Round)
            drawCircle(accentColor, radius = 3.2.dp.toPx(), center = c)
        }

        // Subtle corner indicator badge at bottom of loupe
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 5.dp)
                .clip(MScanRadii.PillShape)
                .background(Color(0xC8111314))
                .padding(horizontal = 6.dp, vertical = 1.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
    }
}
