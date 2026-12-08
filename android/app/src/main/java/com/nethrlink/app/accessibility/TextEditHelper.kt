package com.nethrlink.app.accessibility

import kotlin.math.max
import kotlin.math.min

/**
 * Pure caret- and selection-aware text editing helpers for AccessibilityNodeInfo fields.
 * Handles inline autocomplete selections (e.g. Chrome / Samsung Internet URL bars) by
 * replacing the active [selStart, selEnd) range instead of appending onto autocompleted tails.
 */
object TextEditHelper {

    enum class TextInjectionStrategy {
        SET_TEXT,
        CLIPBOARD_PASTE,
        NONE
    }

    enum class EnterResolution {
        IME_ENTER,
        INSERT_NEWLINE,
        NONE
    }

    fun chooseTextInjectionStrategy(
        isEditable: Boolean,
        supportsSetText: Boolean,
        supportsPaste: Boolean,
        isFocused: Boolean,
        setTextKnownIgnored: Boolean = false,
        hasInputHint: Boolean = false
    ): TextInjectionStrategy {
        if (setTextKnownIgnored && supportsPaste) return TextInjectionStrategy.CLIPBOARD_PASTE
        if (supportsSetText && !setTextKnownIgnored) return TextInjectionStrategy.SET_TEXT
        if (supportsPaste) return TextInjectionStrategy.CLIPBOARD_PASTE
        if ((isEditable || hasInputHint) && isFocused && !setTextKnownIgnored) return TextInjectionStrategy.SET_TEXT
        return TextInjectionStrategy.NONE
    }

    fun shouldVerifySetTextAsync(
        performReturned: Boolean,
        refreshed: Boolean,
        refreshedText: String?,
        preText: String,
        intendedText: String,
        supportsPaste: Boolean
    ): Boolean {
        if (!performReturned || !refreshed || !supportsPaste) return false
        if (preText == intendedText) return false
        return refreshedText == preText
    }

    fun resolveEnterAction(
        shift: Boolean,
        isMultiLine: Boolean,
        supportsImeEnter: Boolean,
        canInsertText: Boolean = true
    ): EnterResolution {
        if (shift && canInsertText) {
            return EnterResolution.INSERT_NEWLINE
        }
        if (supportsImeEnter) {
            return EnterResolution.IME_ENTER
        }
        if (isMultiLine && canInsertText) {
            return EnterResolution.INSERT_NEWLINE
        }
        return EnterResolution.IME_ENTER
    }

    data class EditResult(
        val newText: String,
        val cursorStart: Int,
        val cursorEnd: Int,
        val changed: Boolean
    )

    data class UndoSnapshot(
        val windowId: Int,
        val previousText: String,
        val selStart: Int,
        val selEnd: Int
    )

    data class EditSessionState(
        val windowId: Int,
        val viewIdResourceName: String?,
        val preText: String,
        val committedText: String,
        val caretPos: Int,
        val updatedAtMs: Long,
        val nodeSignature: String? = null,
        val placeholderText: String? = null
    )

    private fun sessionMatchesNode(
        session: EditSessionState?,
        windowId: Int,
        viewIdResourceName: String?,
        nodeSignature: String?
    ): Boolean {
        if (session == null) return false
        if (windowId != Int.MIN_VALUE && session.windowId != windowId) return false
        if (session.viewIdResourceName != null &&
            viewIdResourceName != null &&
            session.viewIdResourceName != viewIdResourceName
        ) {
            return false
        }
        if (session.nodeSignature != null &&
            nodeSignature != null &&
            session.nodeSignature != nodeSignature
        ) {
            return false
        }
        return true
    }

    private val browserPackageHints = listOf(
        "chrome",
        "chromium",
        "sbrowser",
        "firefox",
        "fenix",
        "brave",
        "opera",
        "emmx",
        "edge",
        "duckduckgo",
        "vivaldi",
        "kiwi",
        "ucbrowser",
        "yandex",
        "browser"
    )

    private val browserViewIdHints = listOf(
        "url_bar",
        "omnibox",
        "location_bar",
        "address_bar",
        "search_box_text",
        "search_src_text",
        "edit_url_view"
    )

    fun isBrowserLikeInput(packageName: String?, viewIdResourceName: String?): Boolean {
        val pkg = packageName?.lowercase().orEmpty()
        if (pkg.isNotEmpty() && browserPackageHints.any { pkg.contains(it) }) {
            return true
        }
        val vid = viewIdResourceName?.lowercase().orEmpty()
        return vid.isNotEmpty() && browserViewIdHints.any { vid.contains(it) }
    }

    /**
     * Resolves the true editable text and selection range before applying a key edit.
     * Guards against two browser-specific AccessibilityNodeInfo failure modes:
     * 1) Stale node snapshots immediately after an edit (`liveText == session.preText`).
     * 2) Inline URL autocomplete suffixes appended after the user's caret without
     *    selection coverage (e.g., Chromium `SpannableAutocompleteEditTextModel` reporting
     *    `"twitter.com"` with selection `(1, 1)`, `(-1, -1)`, or `(11, 11)` right after `"t"`).
     */
    fun resolveEffectiveEditState(
        liveText: String,
        liveStart: Int,
        liveEnd: Int,
        windowId: Int,
        viewIdResourceName: String?,
        session: EditSessionState?,
        nowMs: Long,
        isBrowserInput: Boolean,
        staleCacheWindowMs: Long = 450L,
        autocompleteWindowMs: Long = 3500L,
        nodeSignature: String? = null
    ): Triple<String, Int, Int> {
        if (!sessionMatchesNode(session, windowId, viewIdResourceName, nodeSignature)) {
            return Triple(liveText, liveStart, liveEnd)
        }
        val activeSession = session!!

        val elapsedMs = nowMs - activeSession.updatedAtMs
        if (elapsedMs in 0..staleCacheWindowMs && liveText == activeSession.preText) {
            return Triple(activeSession.committedText, activeSession.caretPos, activeSession.caretPos)
        }

        if (liveText == activeSession.committedText) {
            return if (liveStart < 0 || liveEnd < 0) {
                Triple(liveText, activeSession.caretPos, activeSession.caretPos)
            } else {
                Triple(liveText, liveStart, liveEnd)
            }
        }

        if (elapsedMs in 0..autocompleteWindowMs &&
            activeSession.committedText.isNotEmpty() &&
            activeSession.caretPos == activeSession.committedText.length &&
            liveText.length > activeSession.committedText.length &&
            liveText.startsWith(activeSession.committedText)
        ) {
            if (liveStart < 0 || liveEnd < 0) {
                return Triple(activeSession.committedText, activeSession.caretPos, activeSession.caretPos)
            }
            val (s, e) = normalizeSelection(liveText.length, liveStart, liveEnd)
            val isExplicitAutocompleteTail = (s == activeSession.caretPos && e == liveText.length)
            val isUnselectedAutocompleteSpan = (s == activeSession.caretPos && e == activeSession.caretPos)
            val isBrowserEndMovedSelection = isBrowserInput && (s == liveText.length && e == liveText.length)
            if (isExplicitAutocompleteTail || isUnselectedAutocompleteSpan || isBrowserEndMovedSelection) {
                return Triple(activeSession.committedText, activeSession.caretPos, activeSession.caretPos)
            }
        }

        return Triple(liveText, liveStart, liveEnd)
    }

    /**
     * Avoids firing a redundant `ACTION_SET_SELECTION` after `ACTION_SET_TEXT` when:
     * - the target field (e.g. a browser Omnibox) already mutated/autocompleted the text
     *   during `ACTION_SET_TEXT`, because forcing `ACTION_SET_SELECTION` would collapse
     *   its inline autocomplete selection and corrupt the next keystroke, or
     * - the refreshed selection already matches `(intendedSelStart, intendedSelEnd)`.
     */
    fun shouldSkipPostSetSelection(
        refreshedText: String?,
        intendedText: String,
        intendedSelStart: Int,
        intendedSelEnd: Int,
        refreshedSelStart: Int,
        refreshedSelEnd: Int
    ): Boolean {
        if (refreshedText != null && refreshedText != intendedText) {
            return true
        }
        return refreshedText == intendedText &&
            refreshedSelStart == intendedSelStart &&
            refreshedSelEnd == intendedSelEnd
    }

    class UndoHistory(private val maxEntries: Int = 32) {
        private val stack = ArrayDeque<UndoSnapshot>()

        fun push(snapshot: UndoSnapshot) {
            if (stack.size >= maxEntries) {
                stack.removeFirst()
            }
            stack.addLast(snapshot)
        }

        fun popForWindow(windowId: Int): UndoSnapshot? {
            if (stack.isEmpty()) return null
            val idx = stack.indexOfLast { it.windowId == windowId }
            return if (idx >= 0) stack.removeAt(idx) else stack.removeLastOrNull()
        }

        fun clear() {
            stack.clear()
        }
    }

    fun normalizeSelection(textLength: Int, rawStart: Int, rawEnd: Int): Pair<Int, Int> {
        val len = textLength.coerceAtLeast(0)
        if (rawStart < 0 || rawEnd < 0) {
            return Pair(len, len)
        }
        val s = min(rawStart, rawEnd).coerceIn(0, len)
        val e = max(rawStart, rawEnd).coerceIn(0, len)
        return Pair(s, e)
    }

    fun extractEffectiveEditableText(
        rawText: String?,
        hintText: String?,
        isShowingHint: Boolean,
        selStart: Int,
        selEnd: Int,
        session: EditSessionState? = null,
        windowId: Int = Int.MIN_VALUE,
        viewIdResourceName: String? = null,
        nodeSignature: String? = null,
        isEditable: Boolean = true,
        isFocused: Boolean = true,
        supportsSetSelection: Boolean = true
    ): String {
        if (isShowingHint) return ""
        val txt = rawText ?: ""
        if (txt.isEmpty()) return ""

        val matchesNode = sessionMatchesNode(session, windowId, viewIdResourceName, nodeSignature)
        if (matchesNode && session != null) {
            if (session.committedText.isNotEmpty() && session.committedText == txt) {
                if (selStart > 0 || selEnd > 0 || supportsSetSelection) {
                    return txt
                }
            }
            if (session.committedText.isEmpty() && session.placeholderText != null &&
                (txt == session.placeholderText || txt.trim() == session.placeholderText.trim())
            ) {
                return ""
            }
        }

        if (!hintText.isNullOrEmpty()) {
            val matchesHint = (txt == hintText || txt.trim() == hintText.trim())
            if (matchesHint) {
                val activeSessionMatchesTxt = matchesNode &&
                    session != null &&
                    session.committedText == txt
                if (!activeSessionMatchesTxt || (selStart <= 0 && selEnd <= 0)) {
                    return ""
                }
            }
        }

        // Apps like WhatsApp expose placeholder text (e.g. "Message") in node.text with
        // hintText=null and isShowingHint=false while the underlying Editable is empty.
        // Android's TextView reports selection (-1, -1) and omits ACTION_SET_SELECTION
        // only when the real Editable buffer is empty.
        if (isEditable && isFocused) {
            val noSelection = selStart < 0 && selEnd < 0
            val emptyBufferSignature = !supportsSetSelection && selStart <= 0 && selEnd <= 0
            if (noSelection || emptyBufferSignature) {
                return ""
            }
        }

        return txt
    }

    fun detectPlaceholderText(
        rawText: String?,
        hintText: String?,
        isShowingHint: Boolean,
        selStart: Int,
        selEnd: Int,
        session: EditSessionState? = null,
        windowId: Int = Int.MIN_VALUE,
        viewIdResourceName: String? = null,
        nodeSignature: String? = null,
        isEditable: Boolean = true,
        isFocused: Boolean = true,
        supportsSetSelection: Boolean = true
    ): String? {
        val raw = rawText ?: return null
        if (raw.isEmpty()) return null
        val effective = extractEffectiveEditableText(
            rawText = raw,
            hintText = hintText,
            isShowingHint = isShowingHint,
            selStart = selStart,
            selEnd = selEnd,
            session = session,
            windowId = windowId,
            viewIdResourceName = viewIdResourceName,
            nodeSignature = nodeSignature,
            isEditable = isEditable,
            isFocused = isFocused,
            supportsSetSelection = supportsSetSelection
        )
        return if (effective.isEmpty()) raw else null
    }

    fun extractSelectedText(
        effectiveText: String,
        rawStart: Int,
        rawEnd: Int
    ): String {
        if (effectiveText.isEmpty() || rawStart < 0 || rawEnd < 0) return ""
        val (s, e) = normalizeSelection(effectiveText.length, rawStart, rawEnd)
        return if (e > s) effectiveText.substring(s, e) else ""
    }

    fun insertAtSelection(
        existing: String,
        rawStart: Int,
        rawEnd: Int,
        insertText: String
    ): EditResult {
        val (selStart, selEnd) = normalizeSelection(existing.length, rawStart, rawEnd)
        val newText = buildString(existing.length - (selEnd - selStart) + insertText.length) {
            append(existing, 0, selStart)
            append(insertText)
            append(existing, selEnd, existing.length)
        }
        val newCursor = selStart + insertText.length
        return EditResult(
            newText = newText,
            cursorStart = newCursor,
            cursorEnd = newCursor,
            changed = (newText != existing || selStart != selEnd)
        )
    }

    fun backspaceAtSelection(
        existing: String,
        rawStart: Int,
        rawEnd: Int
    ): EditResult {
        val (selStart, selEnd) = normalizeSelection(existing.length, rawStart, rawEnd)
        if (selStart != selEnd) {
            val newText = existing.substring(0, selStart) + existing.substring(selEnd)
            return EditResult(newText, selStart, selStart, changed = true)
        }
        if (selStart <= 0) {
            return EditResult(existing, 0, 0, changed = false)
        }
        val delStart = if (selStart >= 2 && Character.isSurrogatePair(existing[selStart - 2], existing[selStart - 1])) {
            selStart - 2
        } else {
            selStart - 1
        }
        val newText = existing.substring(0, delStart) + existing.substring(selStart)
        return EditResult(newText, delStart, delStart, changed = true)
    }

    fun deleteForwardAtSelection(
        existing: String,
        rawStart: Int,
        rawEnd: Int
    ): EditResult {
        val (selStart, selEnd) = normalizeSelection(existing.length, rawStart, rawEnd)
        if (selStart != selEnd) {
            val newText = existing.substring(0, selStart) + existing.substring(selEnd)
            return EditResult(newText, selStart, selStart, changed = true)
        }
        if (selEnd >= existing.length) {
            return EditResult(existing, selStart, selEnd, changed = false)
        }
        val delEnd = if (selEnd + 1 < existing.length && Character.isSurrogatePair(existing[selEnd], existing[selEnd + 1])) {
            selEnd + 2
        } else {
            selEnd + 1
        }
        val newText = existing.substring(0, selEnd) + existing.substring(delEnd)
        return EditResult(newText, selEnd, selEnd, changed = true)
    }

    fun computeCaretNavigation(
        text: String,
        rawStart: Int,
        rawEnd: Int,
        action: KeyShortcutMapper.AccessibilityAction,
        shift: Boolean,
        ctrl: Boolean
    ): Pair<Int, Int> {
        val len = text.length
        val (s, e) = normalizeSelection(len, rawStart, rawEnd)
        return when (action) {
            KeyShortcutMapper.AccessibilityAction.NAV_HOME -> {
                if (shift) Pair(0, e) else Pair(0, 0)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_END -> {
                if (shift) Pair(s, len) else Pair(len, len)
            }
            KeyShortcutMapper.AccessibilityAction.NAV_LEFT -> {
                if (!shift && s != e) {
                    Pair(s, s)
                } else {
                    val base = if (shift) s else e
                    val next = if (ctrl) prevWordBoundary(text, base) else (base - 1).coerceAtLeast(0)
                    if (shift) Pair(next, e) else Pair(next, next)
                }
            }
            KeyShortcutMapper.AccessibilityAction.NAV_RIGHT -> {
                if (!shift && s != e) {
                    Pair(e, e)
                } else {
                    val base = e
                    val next = if (ctrl) nextWordBoundary(text, base) else (base + 1).coerceAtMost(len)
                    if (shift) Pair(s, next) else Pair(next, next)
                }
            }
            else -> Pair(s, e)
        }
    }

    private fun prevWordBoundary(text: String, pos: Int): Int {
        var i = pos.coerceIn(0, text.length)
        while (i > 0 && !Character.isLetterOrDigit(text[i - 1])) i--
        while (i > 0 && Character.isLetterOrDigit(text[i - 1])) i--
        return i
    }

    private fun nextWordBoundary(text: String, pos: Int): Int {
        val len = text.length
        var i = pos.coerceIn(0, len)
        while (i < len && Character.isLetterOrDigit(text[i])) i++
        while (i < len && !Character.isLetterOrDigit(text[i])) i++
        return i
    }
}
