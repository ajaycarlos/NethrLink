package com.nethrlink.app

import android.view.accessibility.AccessibilityWindowInfo
import com.nethrlink.app.accessibility.InputTargetSelector
import com.nethrlink.app.accessibility.InputTargetSelector.NodeDescriptor
import com.nethrlink.app.accessibility.InputTargetSelector.WindowDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputTargetSelectorTest {

    @Test
    fun composeContainerIsNotDirectEditableWhileDeepEditTextScoresHighest() {
        val composeHost = NodeDescriptor(
            isEnabled = true,
            isEditable = false,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = true,
            supportsSetText = false,
            supportsPaste = false,
            className = "androidx.compose.ui.platform.AndroidComposeView",
            packageName = "com.openai.chatgpt"
        )
        assertFalse(InputTargetSelector.isDirectEditable(composeHost))
        assertFalse(InputTargetSelector.isTextInputCandidate(composeHost))
        assertEquals(-1, InputTargetSelector.scoreCandidate(composeHost, requireFocused = true))

        val chatGptEditText = NodeDescriptor(
            isEnabled = true,
            isEditable = true,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = true,
            supportsSetText = true,
            supportsPaste = true,
            className = "android.widget.EditText",
            packageName = "com.openai.chatgpt"
        )
        assertTrue(InputTargetSelector.isDirectEditable(chatGptEditText))
        assertTrue(InputTargetSelector.isTextInputCandidate(chatGptEditText))
        assertTrue(InputTargetSelector.scoreCandidate(chatGptEditText, requireFocused = true) > 1700)
    }

    @Test
    fun innerFocusedEditableNodeStrictlyOutscoresOuterPasteCapableWebView() {
        val outerWebView = NodeDescriptor(
            isEnabled = true,
            isEditable = false,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = true,
            supportsSetText = false,
            supportsPaste = true,
            className = "android.webkit.WebView"
        )
        val innerInput = NodeDescriptor(
            isEnabled = true,
            isEditable = true,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = true,
            supportsSetText = true,
            supportsPaste = true,
            className = "android.widget.EditText"
        )

        val outerScore = InputTargetSelector.scoreCandidate(outerWebView, requireFocused = true)
        val innerScore = InputTargetSelector.scoreCandidate(innerInput, requireFocused = true)
        assertTrue(outerScore > 0)
        assertTrue(innerScore > outerScore)
    }

    @Test
    fun acceptsCustomFocusedInputViaInputTypeClassOrPasteWithoutEditableFlag() {
        val customInputTypeNode = NodeDescriptor(
            isEnabled = true,
            isEditable = false,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = true,
            supportsSetText = false,
            supportsPaste = false,
            inputType = 1,
            className = "io.flutter.embedding.engine.CustomInputView"
        )
        assertTrue(InputTargetSelector.isTextInputCandidate(customInputTypeNode))
        assertTrue(InputTargetSelector.scoreCandidate(customInputTypeNode, requireFocused = true) > 1000)

        val unfocusedDisabled = customInputTypeNode.copy(isEnabled = false)
        assertFalse(InputTargetSelector.isTextInputCandidate(unfocusedDisabled))
        assertEquals(-1, InputTargetSelector.scoreCandidate(unfocusedDisabled, requireFocused = false))

        val invisibleFocusedEdit = NodeDescriptor(
            isEnabled = true,
            isEditable = true,
            isFocused = true,
            isFocusable = true,
            isVisibleToUser = false,
            supportsSetText = false,
            supportsPaste = true,
            className = "androidx.appcompat.widget.AppCompatEditText"
        )
        assertTrue(InputTargetSelector.scoreCandidate(invisibleFocusedEdit, requireFocused = true) > 1000)
        assertEquals(-1, InputTargetSelector.scoreCandidate(invisibleFocusedEdit.copy(isFocused = false), requireFocused = true))
    }

    @Test
    fun prioritizesFocusedAndActiveApplicationWindowsOverImeAndOverlays() {
        val windows = listOf(
            WindowDescriptor(index = 0, windowId = 10, type = AccessibilityWindowInfo.TYPE_APPLICATION, isFocused = false, isActive = false),
            WindowDescriptor(index = 1, windowId = 11, type = AccessibilityWindowInfo.TYPE_SYSTEM, isFocused = false, isActive = false),
            WindowDescriptor(index = 2, windowId = 12, type = AccessibilityWindowInfo.TYPE_APPLICATION, isFocused = true, isActive = true),
            WindowDescriptor(index = 3, windowId = 13, type = AccessibilityWindowInfo.TYPE_INPUT_METHOD, isFocused = false, isActive = false),
            WindowDescriptor(index = 4, windowId = 14, type = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY, isFocused = false, isActive = false)
        )

        val ordered = InputTargetSelector.prioritizeWindows(
            windows = windows,
            accessibilityOverlayType = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
            inputMethodType = AccessibilityWindowInfo.TYPE_INPUT_METHOD
        )

        assertEquals(listOf(12, 11, 10), ordered.map { it.windowId })
    }

    @Test
    fun excludesDisabledOrInvisibleNonFocusedNodesFromSelection() {
        val hiddenNode = NodeDescriptor(
            isEnabled = true,
            isEditable = false,
            isFocused = false,
            isFocusable = false,
            isVisibleToUser = false,
            supportsSetText = false,
            supportsPaste = true,
            className = "android.widget.EditText"
        )
        assertEquals(-1, InputTargetSelector.scoreCandidate(hiddenNode, requireFocused = true))
        assertEquals(-1, InputTargetSelector.scoreCandidate(hiddenNode, requireFocused = false))
    }

    @Test
    fun excludesImeAndAccessibilityOverlayWindowsEvenWhenActive() {
        val windows = listOf(
            WindowDescriptor(index = 0, windowId = 21, type = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY, isFocused = true, isActive = true),
            WindowDescriptor(index = 1, windowId = 22, type = AccessibilityWindowInfo.TYPE_INPUT_METHOD, isFocused = true, isActive = false),
            WindowDescriptor(index = 2, windowId = 23, type = AccessibilityWindowInfo.TYPE_APPLICATION, isFocused = false, isActive = true)
        )
        val ordered = InputTargetSelector.prioritizeWindows(
            windows = windows,
            accessibilityOverlayType = AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
            inputMethodType = AccessibilityWindowInfo.TYPE_INPUT_METHOD
        )
        assertEquals(listOf(23), ordered.map { it.windowId })
    }

    @Test
    fun scoresFocusedEditableHigherThanUnfocusedEditableSibling() {
        val focused = NodeDescriptor(
            isEnabled = true, isEditable = true, isFocused = true, isFocusable = true,
            isVisibleToUser = true, supportsSetText = true, supportsPaste = true,
            className = "android.widget.EditText"
        )
        val unfocused = focused.copy(isFocused = false)
        assertTrue(InputTargetSelector.scoreCandidate(focused, requireFocused = false) > InputTargetSelector.scoreCandidate(unfocused, requireFocused = false))
    }

    @Test
    fun webViewNodeIsEligibleWhenEditableOrFocusedWithPasteSupport() {
        val wv = NodeDescriptor(
            isEnabled = true, isEditable = false, isFocused = true, isFocusable = true,
            isVisibleToUser = true, supportsSetText = false, supportsPaste = true,
            className = "android.webkit.WebView"
        )
        assertTrue(InputTargetSelector.isTextInputCandidate(wv))
    }

    @Test
    fun nativeEditTextOutscoresPlainNonEditableView() {
        val edit = NodeDescriptor(
            isEnabled = true, isEditable = true, isFocused = true, isFocusable = true,
            isVisibleToUser = true, supportsSetText = true, supportsPaste = true,
            className = "android.widget.EditText"
        )
        val fallbackPaste = NodeDescriptor(
            isEnabled = true, isEditable = false, isFocused = true, isFocusable = true,
            isVisibleToUser = true, supportsSetText = false, supportsPaste = true,
            className = "android.widget.TextView"
        )
        assertTrue(InputTargetSelector.scoreCandidate(edit, requireFocused = true) > InputTargetSelector.scoreCandidate(fallbackPaste, requireFocused = true))
    }
}
