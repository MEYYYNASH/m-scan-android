package com.example.core.scanner.processor

import android.graphics.PointF
import com.example.core.scanner.NormalizedQuad
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * OpenCV Contour & Quadrilateral Corner Detector:
 * Finds contours -> approxPolyDP -> validates convexity, area, edge ratios, and corner angles ->
 * scores document candidates -> orders corners deterministically as TL, TR, BR, BL.
 */
object CornerDetector {

    data class ScoredQuad(
        val quad: NormalizedQuad,
        val confidence: Float,
        val areaFraction: Float,
        val hasClippedCorner: Boolean,
        val maxAngleDeviationDeg: Float
    )

    fun detectBestDocumentQuad(
        edgeOutput: EdgeDetector.EdgeDetectionOutput,
        highAccuracy: Boolean = false
    ): ScoredQuad? {
        val w = edgeOutput.edgeMat.cols().toFloat().coerceAtLeast(1f)
        val h = edgeOutput.edgeMat.rows().toFloat().coerceAtLeast(1f)

        var best = findBestQuadFromBinary(edgeOutput.edgeMat, w, h, useConvexHullFallback = highAccuracy)
        if (!highAccuracy && best != null && best.confidence >= 0.58f) {
            return best
        }

        // Pass 2: Otsu binary mask for bright documents on dark desks
        val otsuMask = EdgeDetector.detectThresholdEdges(edgeOutput.grayMat)
        val otsuCandidate = try {
            findBestQuadFromBinary(otsuMask, w, h, useConvexHullFallback = highAccuracy)
        } finally {
            otsuMask.release()
        }
        best = pickHigherConfidence(best, otsuCandidate)

        if (!highAccuracy || (best != null && best.confidence >= 0.84f)) {
            return best
        }

        // Pass 3: Inverted Otsu mask for dark cards/documents on light surfaces
        val invMask = EdgeDetector.detectInvertedThresholdEdges(edgeOutput.grayMat)
        val invCandidate = try {
            findBestQuadFromBinary(invMask, w, h, useConvexHullFallback = true)
        } finally {
            invMask.release()
        }
        best = pickHigherConfidence(best, invCandidate)

        if (best != null && best.confidence >= 0.84f) {
            return best
        }

        // Pass 4: Adaptive Gaussian gradient mask for low-contrast / shadowed documents
        val adaptiveMask = EdgeDetector.detectAdaptiveGradientEdges(edgeOutput.grayMat)
        val adaptiveCandidate = try {
            findBestQuadFromBinary(adaptiveMask, w, h, useConvexHullFallback = true)
        } finally {
            adaptiveMask.release()
        }
        return pickHigherConfidence(best, adaptiveCandidate)
    }

    private fun pickHigherConfidence(a: ScoredQuad?, b: ScoredQuad?): ScoredQuad? = when {
        a != null && b != null -> if (a.confidence >= b.confidence) a else b
        a != null -> a
        else -> b
    }

    private fun findBestQuadFromBinary(
        binaryMat: Mat,
        width: Float,
        height: Float,
        useConvexHullFallback: Boolean = false
    ): ScoredQuad? {
        val contours = mutableListOf<MatOfPoint>()
        val hierarchy = Mat()
        val working = binaryMat.clone()
        val imageArea = (width * height).toDouble().coerceAtLeast(1.0)
        var best: ScoredQuad? = null

        try {
            Imgproc.findContours(working, contours, hierarchy, Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)
            val sorted = contours
                .map { it to Imgproc.contourArea(it) }
                .filter { (_, area) -> area >= imageArea * 0.08 && area <= imageArea * 0.97 }
                .sortedByDescending { it.second }
                .take(12)

            for ((contour, area) in sorted) {
                val quadPts = approximateContourToConvexQuad(contour, useConvexHullFallback)
                if (quadPts != null && quadPts.size == 4) {
                    val scored = scoreAndNormalizeQuad(quadPts, width, height, (area / imageArea).toFloat())
                    if (scored != null && (best == null || scored.confidence > best.confidence)) {
                        best = scored
                    }
                }
            }
            return best
        } finally {
            contours.forEach { it.release() }
            hierarchy.release()
            working.release()
        }
    }

    private fun approximateContourToConvexQuad(
        contour: MatOfPoint,
        useConvexHullFallback: Boolean
    ): Array<Point>? {
        val direct = tryApproxQuad(contour)
        if (direct != null) return direct
        if (!useConvexHullFallback) return null

        // Convex hull repairs minor edge indentations from shadows, paper curls, or fingers
        val hullIndices = org.opencv.core.MatOfInt()
        val hullContour = MatOfPoint()
        return try {
            Imgproc.convexHull(contour, hullIndices)
            val pts = contour.toArray()
            val idxArr = hullIndices.toArray()
            if (idxArr.size < 4) return null
            val hullPts = Array(idxArr.size) { i -> pts[idxArr[i]] }
            hullContour.fromArray(*hullPts)
            tryApproxQuad(hullContour)
        } finally {
            hullIndices.release()
            hullContour.release()
        }
    }

    private fun tryApproxQuad(contour: MatOfPoint): Array<Point>? {
        val curve = MatOfPoint2f(*contour.toArray())
        val approx = MatOfPoint2f()
        return try {
            val peri = Imgproc.arcLength(curve, true)
            for (eps in doubleArrayOf(0.02, 0.03, 0.04, 0.05, 0.065)) {
                Imgproc.approxPolyDP(curve, approx, eps * peri, true)
                if (approx.total() == 4L) {
                    val asInt = MatOfPoint(*approx.toArray())
                    val convex = Imgproc.isContourConvex(asInt)
                    asInt.release()
                    if (convex) {
                        return approx.toArray()
                    }
                }
            }
            null
        } finally {
            curve.release()
            approx.release()
        }
    }

    /**
     * Orders 4 image points into (TL, TR, BR, BL), validates perspective geometry
     * (angles, aspect ratios, opposite-edge consistency), and computes a [0..1] confidence score.
     */
    fun scoreAndNormalizeQuad(
        pts: Array<Point>,
        width: Float,
        height: Float,
        areaFraction: Float
    ): ScoredQuad? {
        val ordered = orderCorners(pts)
        val tl = ordered[0]
        val tr = ordered[1]
        val br = ordered[2]
        val bl = ordered[3]

        val topLen = hypot(tr.x - tl.x, tr.y - tl.y)
        val botLen = hypot(br.x - bl.x, br.y - bl.y)
        val leftLen = hypot(bl.x - tl.x, bl.y - tl.y)
        val rightLen = hypot(br.x - tr.x, br.y - tr.y)

        if (minOf(topLen, botLen, leftLen, rightLen) < min(width, height) * 0.16) {
            return null
        }

        // Check opposite edge ratios (reject extreme wedges/triangles)
        val horizRatio = min(topLen, botLen) / max(topLen, botLen).coerceAtLeast(1.0)
        val vertRatio = min(leftLen, rightLen) / max(leftLen, rightLen).coerceAtLeast(1.0)
        if (horizRatio < 0.45 || vertRatio < 0.45) return null

        // Check interior corner angles (valid perspective document corners sit within 42°..138°)
        val angles = listOf(
            cornerAngleDeg(bl, tl, tr),
            cornerAngleDeg(tl, tr, br),
            cornerAngleDeg(tr, br, bl),
            cornerAngleDeg(br, bl, tl)
        )
        val maxAngleDev = angles.maxOf { abs(90.0 - it) }.toFloat()
        if (maxAngleDev > 48f) return null

        // Normalize into [0..1] image coordinates
        val nTl = PointF((tl.x / width).toFloat().coerceIn(0f, 1f), (tl.y / height).toFloat().coerceIn(0f, 1f))
        val nTr = PointF((tr.x / width).toFloat().coerceIn(0f, 1f), (tr.y / height).toFloat().coerceIn(0f, 1f))
        val nBr = PointF((br.x / width).toFloat().coerceIn(0f, 1f), (br.y / height).toFloat().coerceIn(0f, 1f))
        val nBl = PointF((bl.x / width).toFloat().coerceIn(0f, 1f), (bl.y / height).toFloat().coerceIn(0f, 1f))

        val marginThreshold = 0.015f
        val hasClippedCorner = listOf(nTl, nTr, nBr, nBl).any { p ->
            p.x <= marginThreshold || p.x >= 1f - marginThreshold ||
                p.y <= marginThreshold || p.y >= 1f - marginThreshold
        }

        // Score combines ideal area (22%..84%), rectangularity (angle deviation), and symmetry
        val areaScore = when {
            areaFraction in 0.20f..0.86f -> 1f
            areaFraction < 0.20f -> (areaFraction / 0.20f).coerceIn(0.2f, 1f)
            else -> ((1f - areaFraction) / 0.14f).coerceIn(0.35f, 1f)
        }
        val angleScore = (1f - (maxAngleDev / 52f)).coerceIn(0f, 1f)
        val symmetryScore = ((horizRatio + vertRatio) * 0.5).toFloat().coerceIn(0f, 1f)
        val clipPenalty = if (hasClippedCorner) 0.85f else 1f
        val confidence = ((areaScore * 0.36f + angleScore * 0.38f + symmetryScore * 0.26f) * clipPenalty)
            .coerceIn(0f, 1f)

        return ScoredQuad(
            quad = NormalizedQuad(nTl, nTr, nBr, nBl),
            confidence = confidence,
            areaFraction = areaFraction,
            hasClippedCorner = hasClippedCorner,
            maxAngleDeviationDeg = maxAngleDev
        )
    }

    /**
     * Canonical corner ordering:
     * TL = min(x+y), BR = max(x+y), TR = min(y-x), BL = max(y-x).
     */
    fun orderCorners(pts: Array<Point>): Array<Point> {
        val sortedBySum = pts.sortedBy { it.x + it.y }
        val tl = sortedBySum.first()
        val br = sortedBySum.last()
        val remaining = pts.filter { it !== tl && it !== br }
        val sortedByDiff = if (remaining.size == 2) {
            remaining.sortedBy { it.y - it.x }
        } else {
            pts.sortedBy { it.y - it.x }
        }
        val tr = sortedByDiff.first()
        val bl = sortedByDiff.last()
        return arrayOf(tl, tr, br, bl)
    }

    private fun cornerAngleDeg(a: Point, vertex: Point, b: Point): Double {
        val v1x = a.x - vertex.x
        val v1y = a.y - vertex.y
        val v2x = b.x - vertex.x
        val v2y = b.y - vertex.y
        val mag1 = hypot(v1x, v1y)
        val mag2 = hypot(v2x, v2y)
        if (mag1 < 1e-4 || mag2 < 1e-4) return 0.0
        val cosVal = ((v1x * v2x + v1y * v2y) / (mag1 * mag2)).coerceIn(-1.0, 1.0)
        return Math.toDegrees(acos(cosVal))
    }
}
