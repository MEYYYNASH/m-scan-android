package com.example.core.scanner.processor

import android.graphics.PointF
import com.example.core.scanner.NormalizedQuad
import kotlin.math.hypot

/**
 * Pure perspective quadrilateral geometry helpers for interactive manual crop handles.
 * Keeps corners strictly convex and inside [0..1] while allowing natural trapezoidal/skewed
 * perspective adjustments without bow-tie inversions or dead-zone sticking.
 */
object QuadGeometry {

    const val CORNER_TL = 0
    const val CORNER_TR = 1
    const val CORNER_BR = 2
    const val CORNER_BL = 3

    const val EDGE_TOP = 0
    const val EDGE_RIGHT = 1
    const val EDGE_BOTTOM = 2
    const val EDGE_LEFT = 3

    fun cornersOf(quad: NormalizedQuad): List<PointF> = listOf(
        quad.topLeft,
        quad.topRight,
        quad.bottomRight,
        quad.bottomLeft
    )

    fun edgeMidpoints(quad: NormalizedQuad): List<PointF> = listOf(
        midpoint(quad.topLeft, quad.topRight),
        midpoint(quad.topRight, quad.bottomRight),
        midpoint(quad.bottomRight, quad.bottomLeft),
        midpoint(quad.bottomLeft, quad.topLeft)
    )

    private fun midpoint(a: PointF, b: PointF): PointF = PointF(
        (a.x + b.x) * 0.5f,
        (a.y + b.y) * 0.5f
    )

    /**
     * Checks that TL -> TR -> BR -> BL forms a strictly convex clockwise quadrilateral
     * in screen coordinates (origin top-left, +Y downward).
     */
    fun isStrictlyConvex(quad: NormalizedQuad): Boolean = isStrictlyConvexCoords(
        quad.topLeft.x, quad.topLeft.y,
        quad.topRight.x, quad.topRight.y,
        quad.bottomRight.x, quad.bottomRight.y,
        quad.bottomLeft.x, quad.bottomLeft.y
    )

    fun isStrictlyConvexCoords(
        tlX: Float, tlY: Float,
        trX: Float, trY: Float,
        brX: Float, brY: Float,
        blX: Float, blY: Float
    ): Boolean {
        val xs = floatArrayOf(tlX, trX, brX, blX)
        val ys = floatArrayOf(tlY, trY, brY, blY)
        val eps = 1e-4f
        for (i in 0 until 4) {
            val ax = xs[i]; val ay = ys[i]
            val bx = xs[(i + 1) % 4]; val by = ys[(i + 1) % 4]
            val cx = xs[(i + 2) % 4]; val cy = ys[(i + 2) % 4]
            val cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx)
            if (cross <= eps) return false
        }
        return true
    }

    /**
     * Validates that a quad stays within normalized bounds, has no inverted/bow-tie edges,
     * and preserves a usable minimum edge length and area.
     */
    fun isValidPerspectiveQuad(
        quad: NormalizedQuad,
        minEdge: Float = 0.08f,
        minArea: Float = 0.025f
    ): Boolean {
        val pts = cornersOf(quad)
        if (pts.any { it.x < -1e-4f || it.x > 1.0001f || it.y < -1e-4f || it.y > 1.0001f }) {
            return false
        }
        if (!isStrictlyConvex(quad)) return false
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val len = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()).toFloat()
            if (len < minEdge) return false
        }
        return quad.areaFraction() >= minArea
    }

    /**
     * Moves a single corner toward [target] while preserving strict convexity.
     * If the full step would invert the polygon, binary-searches to glide smoothly right up
     * to the nearest valid convex position.
     */
    fun moveCornerSafely(
        quad: NormalizedQuad,
        cornerIndex: Int,
        target: PointF
    ): NormalizedQuad {
        val clamped = PointF(target.x.coerceIn(0f, 1f), target.y.coerceIn(0f, 1f))
        val direct = replaceCorner(quad, cornerIndex, clamped)
        if (isValidPerspectiveQuad(direct)) return direct

        val origin = cornersOf(quad).getOrNull(cornerIndex) ?: return quad
        var lo = 0f
        var hi = 1f
        var best = quad
        repeat(8) {
            val mid = (lo + hi) * 0.5f
            val candidatePt = PointF(
                (origin.x + (clamped.x - origin.x) * mid).coerceIn(0f, 1f),
                (origin.y + (clamped.y - origin.y) * mid).coerceIn(0f, 1f)
            )
            val candidate = replaceCorner(quad, cornerIndex, candidatePt)
            if (isValidPerspectiveQuad(candidate)) {
                best = candidate
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    /**
     * Translates both endpoints of an edge by (dx, dy) in normalized image space while keeping
     * all corners inside [0..1] and strictly convex.
     */
    fun moveEdgeSafely(
        quad: NormalizedQuad,
        edgeIndex: Int,
        dx: Float,
        dy: Float
    ): NormalizedQuad {
        val (idxA, idxB) = when (edgeIndex) {
            EDGE_TOP -> CORNER_TL to CORNER_TR
            EDGE_RIGHT -> CORNER_TR to CORNER_BR
            EDGE_BOTTOM -> CORNER_BR to CORNER_BL
            EDGE_LEFT -> CORNER_BL to CORNER_TL
            else -> return quad
        }
        val pts = cornersOf(quad)
        val a = pts[idxA]
        val b = pts[idxB]

        fun buildCandidate(scale: Float): NormalizedQuad {
            val nextA = PointF((a.x + dx * scale).coerceIn(0f, 1f), (a.y + dy * scale).coerceIn(0f, 1f))
            val nextB = PointF((b.x + dx * scale).coerceIn(0f, 1f), (b.y + dy * scale).coerceIn(0f, 1f))
            return replaceCorner(replaceCorner(quad, idxA, nextA), idxB, nextB)
        }

        val direct = buildCandidate(1f)
        if (isValidPerspectiveQuad(direct)) return direct

        var lo = 0f
        var hi = 1f
        var best = quad
        repeat(8) {
            val mid = (lo + hi) * 0.5f
            val candidate = buildCandidate(mid)
            if (isValidPerspectiveQuad(candidate)) {
                best = candidate
                lo = mid
            } else {
                hi = mid
            }
        }
        return best
    }

    /**
     * Bilinearly interpolates a normalized point (u, v) in [0..1]^2 across a tilted quad,
     * used to render crisp perspective-aligned rule-of-thirds grid lines.
     */
    fun bilinearPoint(quad: NormalizedQuad, u: Float, v: Float): PointF {
        val topX = quad.topLeft.x + (quad.topRight.x - quad.topLeft.x) * u
        val topY = quad.topLeft.y + (quad.topRight.y - quad.topLeft.y) * u
        val botX = quad.bottomLeft.x + (quad.bottomRight.x - quad.bottomLeft.x) * u
        val botY = quad.bottomLeft.y + (quad.bottomRight.y - quad.bottomLeft.y) * u
        return PointF(
            topX + (botX - topX) * v,
            topY + (botY - topY) * v
        )
    }

    private fun replaceCorner(quad: NormalizedQuad, cornerIndex: Int, pt: PointF): NormalizedQuad =
        when (cornerIndex) {
            CORNER_TL -> quad.copy(topLeft = pt)
            CORNER_TR -> quad.copy(topRight = pt)
            CORNER_BR -> quad.copy(bottomRight = pt)
            CORNER_BL -> quad.copy(bottomLeft = pt)
            else -> quad
        }
}
