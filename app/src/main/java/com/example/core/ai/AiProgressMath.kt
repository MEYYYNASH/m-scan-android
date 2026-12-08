package com.example.core.ai

import kotlin.math.roundToInt

/**
 * Deterministic progress calculations for multi-stage AI analysis, streaming outputs,
 * and asynchronous research polling.
 */
object AiProgressMath {

    fun clampFraction(value: Float): Float = value.coerceIn(0f, 1f)

    fun toPercent(fraction: Float): Int =
        (clampFraction(fraction) * 100f).roundToInt().coerceIn(0, 100)

    fun formatPercent(fraction: Float): String = "${toPercent(fraction)}%"

    /**
     * Smoothly maps streamed character output into [base, maxCap] using an ease-out curve.
     */
    fun streamProgress(
        base: Float,
        maxCap: Float,
        charsReceived: Int,
        expectedChars: Int = 1800
    ): Float {
        if (charsReceived <= 0) return clampFraction(base)
        val safeBase = clampFraction(base)
        val safeCap = clampFraction(maxCap).coerceAtLeast(safeBase)
        val normalized = (charsReceived.toFloat() / expectedChars.coerceAtLeast(100)).coerceIn(0f, 1f)
        val eased = 1f - (1f - normalized) * (1f - normalized)
        return clampFraction(safeBase + (safeCap - safeBase) * eased)
    }

    /**
     * Advances progress smoothly toward [ceiling] during model thinking or waiting phases.
     */
    fun asymptoticTick(
        current: Float,
        ceiling: Float,
        stepRatio: Float = 0.14f
    ): Float {
        val safeCurrent = clampFraction(current)
        val safeCeiling = clampFraction(ceiling)
        if (safeCurrent >= safeCeiling) return safeCurrent
        val delta = ((safeCeiling - safeCurrent) * stepRatio).coerceAtLeast(0.01f)
        return (safeCurrent + delta).coerceAtMost(safeCeiling)
    }

    /**
     * Maps zero-based page index [0..totalPages-1] into [base, maxCap].
     */
    fun pageProgress(
        pageIndexZeroBased: Int,
        totalPages: Int,
        base: Float = 0.12f,
        maxCap: Float = 0.92f
    ): Float {
        val safeTotal = totalPages.coerceAtLeast(1)
        val ratio = ((pageIndexZeroBased + 1).toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
        return clampFraction(base + (maxCap - base) * ratio)
    }
}
