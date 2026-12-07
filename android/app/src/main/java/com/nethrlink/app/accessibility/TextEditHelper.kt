package com.nethrlink.app.accessibility

import kotlin.math.max
import kotlin.math.min

/**
 * Pure caret- and selection-aware text editing helpers for AccessibilityNodeInfo fields.
 * Handles inline autocomplete selections (e.g. Chrome / Samsung Internet URL bars) by
 * replacing the active [selStart, selEnd) range instead of appending onto autocompleted tails.
 */
object TextEditHelper {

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
        selEnd: Int
    ): String {
        if (isShowingHint) return ""
        val txt = rawText ?: ""
        if (txt.isEmpty()) return ""
        if (!hintText.isNullOrEmpty() && txt == hintText && selStart <= 0 && selEnd <= 0) {
            return ""
        }
        return txt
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
