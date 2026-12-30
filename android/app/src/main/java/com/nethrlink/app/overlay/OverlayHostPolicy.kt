package com.nethrlink.app.overlay

/**
 * Pure, JVM-testable policy rules for resolving cursor overlay host layers,
 * verifying attached view health across connect/disconnect cycles, and guarding
 * against premature fallback or stale detached overlay references.
 */
object OverlayHostPolicy {

    enum class OverlayFallbackPolicy(val prefValue: String, val label: String, val summary: String) {
        AUTO(
            prefValue = "auto",
            label = "Auto (Accessibility -> App Overlay)",
            summary = "Uses Accessibility overlay above system shades; falls back to Display over other apps if blocked."
        ),
        ACCESSIBILITY_ONLY(
            prefValue = "accessibility_only",
            label = "Accessibility Overlay Only",
            summary = "Renders strictly via NethrLink Input Service without SYSTEM_ALERT_WINDOW fallback."
        );

        companion object {
            fun fromPref(value: String?): OverlayFallbackPolicy =
                entries.firstOrNull { it.prefValue.equals(value, ignoreCase = true) } ?: AUTO
        }
    }

    const val ATTACH_GRACE_MS = 350L
    const val VERIFY_DELAY_MS = 150L

    fun resolveDesiredHostMode(
        a11yRunning: Boolean,
        a11yHostBlocked: Boolean,
        canDrawOverlays: Boolean,
        fallbackPolicy: OverlayFallbackPolicy = OverlayFallbackPolicy.AUTO
    ): CursorOverlayController.HostMode {
        if (a11yRunning && !a11yHostBlocked) {
            return CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY
        }
        val allowAppFallback = fallbackPolicy == OverlayFallbackPolicy.AUTO && canDrawOverlays
        return if (allowAppFallback) {
            CursorOverlayController.HostMode.APPLICATION_OVERLAY
        } else {
            CursorOverlayController.HostMode.NONE
        }
    }

    fun isViewHealthyOrAttaching(
        hasView: Boolean,
        isVisible: Boolean,
        isAttached: Boolean,
        hasWindowToken: Boolean,
        hasDisplay: Boolean,
        attachedAgeMs: Long,
        unexpectedlyDetached: Boolean
    ): Boolean {
        if (!hasView || !isVisible || unexpectedlyDetached) return false
        if (attachedAgeMs > ATTACH_GRACE_MS && (!isAttached || !hasWindowToken || !hasDisplay)) {
            return false
        }
        return true
    }

    fun isViewHealthyForVisibleDisplay(
        hasView: Boolean,
        isAttached: Boolean,
        hasWindowToken: Boolean,
        hasDisplay: Boolean,
        isVisible: Boolean,
        windowVisible: Boolean,
        width: Int,
        height: Int,
        unexpectedlyDetached: Boolean
    ): Boolean {
        if (!hasView || unexpectedlyDetached) return false
        if (!isAttached || !hasWindowToken || !hasDisplay) return false
        if (!isVisible || !windowVisible) return false
        return width > 0 && height > 0
    }

    fun isViewStaleDetached(
        hasView: Boolean,
        isAttached: Boolean,
        hasWindowToken: Boolean,
        attachedAgeMs: Long,
        unexpectedlyDetached: Boolean
    ): Boolean {
        if (!hasView) return false
        if (unexpectedlyDetached) return true
        return attachedAgeMs > ATTACH_GRACE_MS && (!isAttached || !hasWindowToken)
    }

    fun shouldForceApplicationFallback(
        previousMode: CursorOverlayController.HostMode,
        canDrawOverlays: Boolean,
        consecutiveVerifyFailures: Int,
        fallbackPolicy: OverlayFallbackPolicy = OverlayFallbackPolicy.AUTO
    ): Boolean =
        fallbackPolicy == OverlayFallbackPolicy.AUTO &&
            previousMode == CursorOverlayController.HostMode.ACCESSIBILITY_OVERLAY &&
            canDrawOverlays &&
            consecutiveVerifyFailures >= 2

    fun shouldAttachWindowOnIdleChange(targetVisible: Boolean): Boolean = targetVisible
}
