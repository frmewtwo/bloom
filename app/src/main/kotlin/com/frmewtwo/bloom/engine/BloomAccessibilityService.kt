package com.frmewtwo.bloom.engine

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Primary sub-second foreground app detector using TYPE_WINDOW_STATE_CHANGED
 * and TYPE_WINDOWS_CHANGED (never TYPE_WINDOW_CONTENT_CHANGED).
 * Filters service.windows strictly to TYPE_APPLICATION + isFocused with PiP bounds area tie-break.
 */
class BloomAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        EngineBus.setA11yConnected(true)
        emitBestWindow()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            if (event == null) return
            when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                -> {
                    val pkg = resolveFocusedAppPackage() ?: event.packageName?.toString()
                    if (!pkg.isNullOrBlank()) {
                        EngineBus.emitForegroundCandidate(pkg)
                    }
                }
            }
        } catch (_: Throwable) {
            // Malformed accessibility nodes must never crash or deactivate the service.
        }
    }

    private fun emitBestWindow() {
        try {
            resolveFocusedAppPackage()?.let { EngineBus.emitForegroundCandidate(it) }
        } catch (_: Throwable) {
        }
    }

    private fun resolveFocusedAppPackage(): String? {
        val interactive = windows ?: return null
        val appWindows = interactive.filter { w ->
            w.type == AccessibilityWindowInfo.TYPE_APPLICATION && w.isFocused
        }
        val candidates = if (appWindows.isNotEmpty()) {
            appWindows
        } else {
            interactive.filter { w -> w.type == AccessibilityWindowInfo.TYPE_APPLICATION && w.isActive }
        }
        if (candidates.isEmpty()) return null

        val rect = Rect()
        val best = candidates.maxByOrNull { w ->
            w.getBoundsInScreen(rect)
            rect.width().toLong() * rect.height().toLong()
        } ?: return null

        val root = best.root ?: return null
        return try {
            root.packageName?.toString()
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        EngineBus.setA11yConnected(false)
        super.onDestroy()
    }
}
