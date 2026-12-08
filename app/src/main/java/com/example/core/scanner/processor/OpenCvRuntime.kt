package com.example.core.scanner.processor

import org.opencv.android.OpenCVLoader
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Thread-safe OpenCV native runtime bootstrap.
 * Calls OpenCVLoader.initLocal() once on device and fails gracefully on non-Android JVM test hosts.
 */
object OpenCvRuntime {
    private val attempted = AtomicBoolean(false)

    @Volatile
    var isAvailable: Boolean = false
        private set

    fun ensureInitialized(): Boolean {
        if (isAvailable) return true
        if (attempted.compareAndSet(false, true)) {
            isAvailable = runCatching { OpenCVLoader.initLocal() }.getOrDefault(false)
        }
        return isAvailable
    }
}
