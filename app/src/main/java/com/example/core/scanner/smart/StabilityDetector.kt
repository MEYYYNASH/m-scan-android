package com.example.core.scanner.smart

import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.NormalizedQuad

data class StabilityResult(
    val trackedQuad: NormalizedQuad?,
    val state: FrameDetectionState,
    val stableFrameCount: Int,
    val confidence: Float
)

/**
 * Temporal corner tracker & stability detector.
 * Smooths detected document quads using EMA filtering, prevents single-frame drop flicker,
 * supports explicit Frame Lock, and emits Green (stable) / Yellow (unstable) / Hidden states.
 */
class StabilityDetector(
    private val smoothingAlpha: Float = 0.38f,
    private val stableDeltaThreshold: Float = 0.032f,
    private val minStableConfidence: Float = 0.52f,
    private val requiredStableFramesForGreen: Int = 3,
    private val maxMissedFramesBeforeHide: Int = 2
) {
    private var smoothedQuad: NormalizedQuad? = null
    private var stableFrames: Int = 0
    private var missedFrames: Int = 0
    private var lastConfidence: Float = 0f

    var isFrameLocked: Boolean = false
        private set

    fun toggleFrameLock(): Boolean {
        if (smoothedQuad == null) {
            isFrameLocked = false
            return false
        }
        isFrameLocked = !isFrameLocked
        return isFrameLocked
    }

    fun setFrameLocked(locked: Boolean) {
        isFrameLocked = locked && smoothedQuad != null
    }

    fun reset() {
        smoothedQuad = null
        stableFrames = 0
        missedFrames = 0
        lastConfidence = 0f
        isFrameLocked = false
    }

    fun update(rawQuad: NormalizedQuad?, confidence: Float): StabilityResult {
        // When user explicitly locked the frame, preserve locked corners until unlocked
        if (isFrameLocked && smoothedQuad != null) {
            return StabilityResult(
                trackedQuad = smoothedQuad,
                state = FrameDetectionState.STABLE_GREEN,
                stableFrameCount = maxOf(stableFrames, requiredStableFramesForGreen),
                confidence = maxOf(lastConfidence, 0.85f)
            )
        }

        if (rawQuad == null || confidence < 0.30f) {
            missedFrames += 1
            stableFrames = 0
            if (missedFrames > maxMissedFramesBeforeHide || smoothedQuad == null) {
                smoothedQuad = null
                lastConfidence = 0f
                return StabilityResult(null, FrameDetectionState.HIDDEN, 0, 0f)
            }
            return StabilityResult(
                trackedQuad = smoothedQuad,
                state = FrameDetectionState.UNSTABLE_YELLOW,
                stableFrameCount = 0,
                confidence = lastConfidence * 0.7f
            )
        }

        missedFrames = 0
        lastConfidence = confidence
        val prev = smoothedQuad
        if (prev == null) {
            smoothedQuad = rawQuad
            stableFrames = 0
            return StabilityResult(
                trackedQuad = rawQuad,
                state = FrameDetectionState.UNSTABLE_YELLOW,
                stableFrameCount = 0,
                confidence = confidence
            )
        }

        val delta = prev.maxCornerDelta(rawQuad)
        // Jump quickly if document moved significantly; smooth smoothly when holding steady
        val effectiveAlpha = if (delta > 0.14f) 0.75f else smoothingAlpha
        val nextQuad = prev.lerpTo(rawQuad, effectiveAlpha)
        smoothedQuad = nextQuad

        if (delta <= stableDeltaThreshold && confidence >= minStableConfidence) {
            stableFrames += 1
        } else {
            stableFrames = 0
        }

        val state = if (stableFrames >= requiredStableFramesForGreen) {
            FrameDetectionState.STABLE_GREEN
        } else {
            FrameDetectionState.UNSTABLE_YELLOW
        }

        return StabilityResult(
            trackedQuad = nextQuad,
            state = state,
            stableFrameCount = stableFrames,
            confidence = confidence
        )
    }
}
