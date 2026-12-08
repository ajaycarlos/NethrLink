package com.nethrlink.app.accessibility

/**
 * Pure, testable node scoring and window prioritization helpers for finding the active
 * text-input target across standard Views, Jetpack Compose, WebViews, Flutter, and custom editors.
 */
object InputTargetSelector {

    const val MAX_TRAVERSE_DEPTH = 128
    const val MAX_TRAVERSE_NODES = 4096

    data class NodeDescriptor(
        val isEnabled: Boolean,
        val isEditable: Boolean,
        val isFocused: Boolean,
        val isFocusable: Boolean,
        val isAccessibilityFocused: Boolean = false,
        val isVisibleToUser: Boolean = true,
        val supportsSetText: Boolean = false,
        val supportsPaste: Boolean = false,
        val supportsImeEnter: Boolean = false,
        val inputType: Int = 0,
        val className: String? = null,
        val packageName: String? = null,
        val viewIdResourceName: String? = null,
        val hintText: String? = null
    )

    data class WindowDescriptor(
        val index: Int,
        val windowId: Int,
        val type: Int,
        val isFocused: Boolean,
        val isActive: Boolean
    )

    private val likelyInputClassTokens = listOf(
        "EditText",
        "AutoCompleteTextView",
        "MultiAutoCompleteTextView",
        "ExtractEditText",
        "SearchAutoComplete",
        "TextInputEditText"
    )

    fun isLikelyInputClassName(className: String?): Boolean {
        if (className.isNullOrBlank()) return false
        return likelyInputClassTokens.any { token ->
            className.endsWith(token) || className.contains(".$token")
        }
    }

    fun isDirectEditable(node: NodeDescriptor): Boolean =
        node.isEnabled && (node.isEditable || node.supportsSetText)

    fun isTextInputCandidate(node: NodeDescriptor): Boolean {
        if (!node.isEnabled) return false
        if (node.isEditable || node.supportsSetText) return true
        val hasFocusSignal = node.isFocused || node.isFocusable
        return hasFocusSignal && (
            node.supportsPaste ||
                node.inputType != 0 ||
                isLikelyInputClassName(node.className)
            )
    }

    /**
     * Scores a candidate node for text input dispatch. Returns -1 when ineligible.
     * Higher scores strictly prefer focused, visible, editable/SET_TEXT leaf inputs
     * over outer paste-capable containers such as WebView or AndroidComposeView.
     */
    fun scoreCandidate(node: NodeDescriptor, requireFocused: Boolean): Int {
        if (!isTextInputCandidate(node)) return -1
        if (requireFocused && !node.isFocused) return -1

        var score = 0
        if (node.isFocused) score += 1000
        if (node.isVisibleToUser) score += 400
        if (node.isEditable) score += 200
        if (node.supportsSetText) score += 150
        if (node.supportsPaste) score += 80
        if (node.inputType != 0) score += 40
        if (isLikelyInputClassName(node.className)) score += 20
        if (node.isAccessibilityFocused) score += 10
        return score
    }

    /**
     * Orders accessibility windows for focus resolution, filtering out overlays and IME
     * windows and prioritizing focused/active windows while preserving top-most z-order.
     */
    fun prioritizeWindows(
        windows: List<WindowDescriptor>,
        accessibilityOverlayType: Int,
        inputMethodType: Int
    ): List<WindowDescriptor> {
        return windows
            .asReversed()
            .filter { it.type != accessibilityOverlayType && it.type != inputMethodType }
            .sortedByDescending { w ->
                when {
                    w.isFocused && w.isActive -> 3
                    w.isFocused -> 2
                    w.isActive -> 1
                    else -> 0
                }
            }
    }
}
