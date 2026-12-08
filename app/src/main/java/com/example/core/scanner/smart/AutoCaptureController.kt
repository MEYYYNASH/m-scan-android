package com.example.core.scanner.smart

import com.example.core.scanner.FrameDetectionState
import com.example.core.scanner.processor.QualityIssueKind
import com.example.core.scanner.processor.ScanQualityReport
import kotlin.math.ceil

data class AutoCaptureDecision(
    val shouldCaptureNow: Boolean = false,
    val progress: Float = 0f,
    val countdownNumber: Int? = null,
    val statusHint: String = "Align document inside frame",
    val activeWarning: QualityIssueKind? = null
)

/**
 * Automatic Capture Controller:
 * - Waits for STABLE_GREEN corners + acceptable blur/glare/lighting quality
 * - Runs a smooth ~1.0s capture countdown (3 -> 2 -> 1)
 * - Enforces a post-capture cooldown (2.0s) so duplicate pages are never captured back-to-back
 * - Never blocks manual shutter; cleanly toggleable by user
 */
class AutoCaptureController(
    private val holdDurationMs: Long = 1050L,
    private val cooldownDurationMs: Long = 2000L
) {
    private var stableSinceMs: Long? = null
    private var cooldownUntilMs: Long = 0L

    fun notifyCaptureTriggered(nowMs: Long = System.currentTimeMillis()) {
        stableSinceMs = null
        cooldownUntilMs = nowMs + cooldownDurationMs
    }

    fun reset() {
        stableSinceMs = null
        cooldownUntilMs = 0L
    }

    fun evaluate(
        autoCaptureEnabled: Boolean,
        isCapturing: Boolean,
        stability: StabilityResult,
        quality: ScanQualityReport,
        nowMs: Long = System.currentTimeMillis()
    ): AutoCaptureDecision {
        val primaryWarning = quality.primaryWarning

        if (isCapturing) {
            stableSinceMs = null
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = 1f,
                countdownNumber = null,
                statusHint = "Capturing page...",
                activeWarning = null
            )
        }

        if (!autoCaptureEnabled) {
            stableSinceMs = null
            val hint = when {
                stability.state == FrameDetectionState.STABLE_GREEN -> "Document aligned — tap shutter"
                stability.state == FrameDetectionState.UNSTABLE_YELLOW -> "Hold steady — tap shutter anytime"
                else -> "Manual mode — tap shutter to scan"
            }
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = 0f,
                countdownNumber = null,
                statusHint = hint,
                activeWarning = primaryWarning
            )
        }

        if (nowMs < cooldownUntilMs) {
            stableSinceMs = null
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = 0f,
                countdownNumber = null,
                statusHint = "Page captured — move to next page",
                activeWarning = null
            )
        }

        if (stability.state == FrameDetectionState.HIDDEN || stability.trackedQuad == null) {
            stableSinceMs = null
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = 0f,
                countdownNumber = null,
                statusHint = primaryWarning?.suggestion ?: "Place document on a contrasting surface",
                activeWarning = primaryWarning
            )
        }

        if (stability.state == FrameDetectionState.UNSTABLE_YELLOW) {
            stableSinceMs = null
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = (stability.stableFrameCount / 4f).coerceIn(0f, 0.25f),
                countdownNumber = null,
                statusHint = primaryWarning?.title ?: "Hold steady to lock edges",
                activeWarning = primaryWarning
            )
        }

        // STABLE_GREEN, check image quality before auto-triggering (manual shutter always stays enabled)
        if (quality.hasBlockingAutoCaptureIssue) {
            stableSinceMs = null
            return AutoCaptureDecision(
                shouldCaptureNow = false,
                progress = 0.2f,
                countdownNumber = null,
                statusHint = primaryWarning?.title ?: "Adjust lighting or focus",
                activeWarning = primaryWarning
            )
        }

        val startedAt = stableSinceMs ?: nowMs.also { stableSinceMs = it }
        val elapsed = (nowMs - startedAt).coerceAtLeast(0L)
        val progress = (elapsed.toFloat() / holdDurationMs.toFloat()).coerceIn(0f, 1f)
        val remainingSec = ceil(((holdDurationMs - elapsed).coerceAtLeast(1L)) / 350.0).toInt().coerceIn(1, 3)

        if (elapsed >= holdDurationMs) {
            notifyCaptureTriggered(nowMs)
            return AutoCaptureDecision(
                shouldCaptureNow = true,
                progress = 1f,
                countdownNumber = null,
                statusHint = "Capturing...",
                activeWarning = null
            )
        }

        return AutoCaptureDecision(
            shouldCaptureNow = false,
            progress = progress,
            countdownNumber = remainingSec,
            statusHint = "Hold still... $remainingSec",
            activeWarning = primaryWarning
        )
    }
}
