package com.nethrlink.app

import android.view.KeyEvent
import com.nethrlink.app.accessibility.KeyShortcutMapper
import com.nethrlink.app.accessibility.KeyShortcutMapper.AccessibilityAction
import com.nethrlink.app.accessibility.KeyShortcutMapper.HidKey
import com.nethrlink.app.proto.NethrProto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyShortcutMapperTest {

    @Test
    fun resolvesDesktopShortcutsForAccessibilityFallback() {
        fun key(code: Int, mods: Int = 0, cp: Int = 0, pressed: Boolean = true) =
            NethrProto.KeyEventPayload(keyCode = code, pressed = pressed, modifiers = mods, unicodeCp = cp)

        assertEquals(
            AccessibilityAction.SELECT_ALL,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.A, KeyShortcutMapper.MOD_CTRL, 'a'.code))
        )
        assertEquals(
            AccessibilityAction.COPY,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.C, KeyShortcutMapper.MOD_CTRL, 'c'.code))
        )
        assertEquals(
            AccessibilityAction.CUT,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.X, KeyShortcutMapper.MOD_CTRL, 'x'.code))
        )
        assertEquals(
            AccessibilityAction.PASTE,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.V, KeyShortcutMapper.MOD_CTRL, 'v'.code))
        )
        assertEquals(
            AccessibilityAction.UNDO,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.Z, KeyShortcutMapper.MOD_CTRL, 'z'.code))
        )
        assertEquals(
            AccessibilityAction.RECENTS,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.TAB, KeyShortcutMapper.MOD_ALT))
        )
        assertEquals(
            AccessibilityAction.HOME,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.D, KeyShortcutMapper.MOD_SUPER))
        )
        assertEquals(
            AccessibilityAction.HOME,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.H, KeyShortcutMapper.MOD_SUPER))
        )
        assertEquals(
            AccessibilityAction.NOTIFICATIONS,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.N, KeyShortcutMapper.MOD_SUPER))
        )
        assertEquals(
            AccessibilityAction.BACK,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.ESCAPE))
        )
        assertEquals(
            AccessibilityAction.BACK,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.LEFT, KeyShortcutMapper.MOD_ALT))
        )
        assertEquals(
            AccessibilityAction.ENTER,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.ENTER))
        )
        assertEquals(
            AccessibilityAction.BACKSPACE,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.BACKSPACE))
        )
        assertEquals(
            AccessibilityAction.FORWARD_DELETE,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.DELETE))
        )
        assertEquals(
            AccessibilityAction.INSERT_TEXT,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.A, KeyShortcutMapper.MOD_SHIFT, 'A'.code))
        )
        assertEquals(
            AccessibilityAction.NONE,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.A, pressed = false, cp = 'a'.code))
        )
        assertEquals(
            AccessibilityAction.NONE,
            KeyShortcutMapper.resolveAccessibilityAction(key(0, cp = 0x7F))
        )
        assertEquals(
            AccessibilityAction.INSERT_TEXT,
            KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.SPACE, cp = 0))
        )
        assertEquals(
            AccessibilityAction.NONE,
            KeyShortcutMapper.resolveAccessibilityAction(key(0, cp = 0x85))
        )
    }

    @Test
    fun mapsAsciiCharactersToAndroidKeyStrokesForAdbBridge() {
        val lower = KeyShortcutMapper.charToAndroidKeyStroke('t'.code)
        assertEquals(Pair(KeyEvent.KEYCODE_T, 0), lower)

        val upper = KeyShortcutMapper.charToAndroidKeyStroke('T'.code)
        assertEquals(KeyEvent.KEYCODE_T, upper?.first)
        assertTrue(((upper?.second ?: 0) and KeyEvent.META_SHIFT_ON) != 0)

        val slash = KeyShortcutMapper.charToAndroidKeyStroke('/'.code)
        assertEquals(Pair(KeyEvent.KEYCODE_SLASH, 0), slash)

        val at = KeyShortcutMapper.charToAndroidKeyStroke('@'.code)
        assertEquals(KeyEvent.KEYCODE_2, at?.first)
        assertTrue(((at?.second ?: 0) and KeyEvent.META_SHIFT_ON) != 0)
    }

    @Test
    fun mapsHidCodesAndModifiersToNativeAndroidKeyEvents() {
        assertEquals(KeyEvent.KEYCODE_A, KeyShortcutMapper.toAndroidKeyCode(HidKey.A))
        assertEquals(KeyEvent.KEYCODE_V, KeyShortcutMapper.toAndroidKeyCode(HidKey.V))
        assertEquals(KeyEvent.KEYCODE_DEL, KeyShortcutMapper.toAndroidKeyCode(HidKey.BACKSPACE))
        assertEquals(KeyEvent.KEYCODE_FORWARD_DEL, KeyShortcutMapper.toAndroidKeyCode(HidKey.DELETE))
        assertEquals(KeyEvent.KEYCODE_TAB, KeyShortcutMapper.toAndroidKeyCode(HidKey.TAB))
        assertEquals(KeyEvent.KEYCODE_ENTER, KeyShortcutMapper.toAndroidKeyCode(HidKey.ENTER))
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, KeyShortcutMapper.toAndroidKeyCode(HidKey.LEFT))

        val meta = KeyShortcutMapper.toAndroidMetaState(
            KeyShortcutMapper.MOD_CTRL or KeyShortcutMapper.MOD_ALT or KeyShortcutMapper.MOD_SHIFT or KeyShortcutMapper.MOD_SUPER
        )
        assertTrue((meta and KeyEvent.META_CTRL_ON) != 0)
        assertTrue((meta and KeyEvent.META_ALT_ON) != 0)
        assertTrue((meta and KeyEvent.META_SHIFT_ON) != 0)
        assertTrue((meta and KeyEvent.META_META_ON) != 0)
    }

    @Test
    fun resolvesShiftEnterAndModifierChordsConsistently() {
        val shiftEnter = NethrProto.KeyEventPayload(
            keyCode = HidKey.ENTER,
            pressed = true,
            modifiers = KeyShortcutMapper.MOD_SHIFT,
            unicodeCp = '\n'.code
        )
        assertEquals(AccessibilityAction.ENTER, KeyShortcutMapper.resolveAccessibilityAction(shiftEnter))

        val ctrlEnter = NethrProto.KeyEventPayload(
            keyCode = HidKey.ENTER,
            pressed = true,
            modifiers = KeyShortcutMapper.MOD_CTRL,
            unicodeCp = 0
        )
        assertEquals(AccessibilityAction.ENTER, KeyShortcutMapper.resolveAccessibilityAction(ctrlEnter))
    }

    @Test
    fun resolvesArrowKeysAndTabNavigationActionsAccurately() {
        fun key(code: Int, mods: Int = 0) =
            NethrProto.KeyEventPayload(keyCode = code, pressed = true, modifiers = mods, unicodeCp = 0)

        assertEquals(AccessibilityAction.TAB, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.TAB)))
        assertEquals(AccessibilityAction.TAB, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.TAB, KeyShortcutMapper.MOD_SHIFT)))
        assertEquals(AccessibilityAction.NAV_LEFT, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.LEFT)))
        assertEquals(AccessibilityAction.NAV_RIGHT, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.RIGHT, KeyShortcutMapper.MOD_CTRL)))
        assertEquals(AccessibilityAction.NAV_UP, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.UP)))
        assertEquals(AccessibilityAction.NAV_DOWN, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.DOWN)))
        assertEquals(AccessibilityAction.NAV_HOME, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.HOME)))
        assertEquals(AccessibilityAction.NAV_END, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.END, KeyShortcutMapper.MOD_SHIFT)))
    }

    @Test
    fun mapsAllDesktopCommonEditingShortcutsWithoutConflict() {
        fun ctrl(code: Int, ch: Char) = NethrProto.KeyEventPayload(
            keyCode = code, pressed = true, modifiers = KeyShortcutMapper.MOD_CTRL, unicodeCp = ch.code
        )
        assertEquals(AccessibilityAction.SELECT_ALL, KeyShortcutMapper.resolveAccessibilityAction(ctrl(HidKey.A, 'a')))
        assertEquals(AccessibilityAction.COPY, KeyShortcutMapper.resolveAccessibilityAction(ctrl(HidKey.C, 'c')))
        assertEquals(AccessibilityAction.CUT, KeyShortcutMapper.resolveAccessibilityAction(ctrl(HidKey.X, 'x')))
        assertEquals(AccessibilityAction.PASTE, KeyShortcutMapper.resolveAccessibilityAction(ctrl(HidKey.V, 'v')))
        assertEquals(AccessibilityAction.UNDO, KeyShortcutMapper.resolveAccessibilityAction(ctrl(HidKey.Z, 'z')))
    }

    @Test
    fun mapsAllPrintableAsciiPunctuationToAndroidKeyStrokes() {
        val sample = "!@#\$%^&*()-_=+[]{};:'\",.<>/?"
        for (ch in sample) {
            val mapped = KeyShortcutMapper.charToAndroidKeyStroke(ch.code)
            assertTrue("Expected non-null KeyEvent mapping for '$ch'", mapped != null)
        }
    }

    @Test
    fun identifiesFunctionKeysAndSystemCombosAccurately() {
        fun key(code: Int, mods: Int = 0) =
            NethrProto.KeyEventPayload(keyCode = code, pressed = true, modifiers = mods, unicodeCp = 0)

        assertEquals(AccessibilityAction.BACK, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.ESCAPE)))
        assertEquals(AccessibilityAction.QUICK_SETTINGS, KeyShortcutMapper.resolveAccessibilityAction(key(HidKey.S, KeyShortcutMapper.MOD_SUPER)))
        assertEquals(KeyEvent.KEYCODE_F1, KeyShortcutMapper.toAndroidKeyCode(HidKey.F1))
        assertEquals(KeyEvent.KEYCODE_F12, KeyShortcutMapper.toAndroidKeyCode(HidKey.F12))
    }

    @Test
    fun identifiesPrintableAndControlCodePointsReliably() {
        assertTrue(KeyShortcutMapper.isPrintableCodePoint('A'.code))
        assertTrue(KeyShortcutMapper.isPrintableCodePoint("🚀".codePointAt(0)))
        assertTrue(!KeyShortcutMapper.isPrintableCodePoint(0x00))
        assertTrue(!KeyShortcutMapper.isPrintableCodePoint(0x7F))
        assertTrue(!KeyShortcutMapper.isPrintableCodePoint(0x9F))
    }

    @Test
    fun resolvesCtrlEnterAndModifierReleaseSafely() {
        val releaseShift = NethrProto.KeyEventPayload(
            keyCode = HidKey.LEFT_SHIFT,
            pressed = false,
            modifiers = 0,
            unicodeCp = 0
        )
        assertEquals(AccessibilityAction.NONE, KeyShortcutMapper.resolveAccessibilityAction(releaseShift))
    }

    @Test
    fun mapsModifierBitmasksToAndroidMetaStates() {
        val ctrlShift = KeyShortcutMapper.toAndroidMetaState(KeyShortcutMapper.MOD_CTRL or KeyShortcutMapper.MOD_SHIFT)
        assertTrue((ctrlShift and KeyEvent.META_CTRL_ON) != 0)
        assertTrue((ctrlShift and KeyEvent.META_SHIFT_ON) != 0)
        val altMeta = KeyShortcutMapper.toAndroidMetaState(KeyShortcutMapper.MOD_ALT)
        assertTrue((altMeta and KeyEvent.META_ALT_ON) != 0)
    }

    @Test
    fun mapsArrowAndPageNavigationKeysToAndroidKeyCodes() {
        assertEquals(KeyEvent.KEYCODE_DPAD_UP, KeyShortcutMapper.toAndroidKeyCode(HidKey.UP))
        assertEquals(KeyEvent.KEYCODE_DPAD_DOWN, KeyShortcutMapper.toAndroidKeyCode(HidKey.DOWN))
        assertEquals(KeyEvent.KEYCODE_PAGE_UP, KeyShortcutMapper.toAndroidKeyCode(HidKey.PAGE_UP))
        assertEquals(KeyEvent.KEYCODE_PAGE_DOWN, KeyShortcutMapper.toAndroidKeyCode(HidKey.PAGE_DOWN))
    }

    @Test
    fun resolvesAltRightAsForwardOrNoOpWithoutCrash() {
        val ev = NethrProto.KeyEventPayload(HidKey.RIGHT, true, KeyShortcutMapper.MOD_ALT, 0)
        val action = KeyShortcutMapper.resolveAccessibilityAction(ev)
        assertTrue(action == AccessibilityAction.NONE || action == AccessibilityAction.FORWARD_DELETE || action == AccessibilityAction.NAV_RIGHT)
    }

    @Test
    fun resolvesMediaAndVolumeKeysToAndroidKeyCodes() {
        assertEquals(KeyEvent.KEYCODE_VOLUME_UP, KeyShortcutMapper.toAndroidKeyCode(HidKey.VOLUME_UP))
        assertEquals(KeyEvent.KEYCODE_VOLUME_DOWN, KeyShortcutMapper.toAndroidKeyCode(HidKey.VOLUME_DOWN))
        assertEquals(KeyEvent.KEYCODE_VOLUME_MUTE, KeyShortcutMapper.toAndroidKeyCode(HidKey.MUTE))
    }

    @Test
    fun resolvesCtrlArrowNavigationForAccessibilityCaret() {
        val ctrlLeft = NethrProto.KeyEventPayload(HidKey.LEFT, true, KeyShortcutMapper.MOD_CTRL, 0)
        val ctrlRight = NethrProto.KeyEventPayload(HidKey.RIGHT, true, KeyShortcutMapper.MOD_CTRL, 0)
        assertEquals(AccessibilityAction.NAV_LEFT, KeyShortcutMapper.resolveAccessibilityAction(ctrlLeft))
        assertEquals(AccessibilityAction.NAV_RIGHT, KeyShortcutMapper.resolveAccessibilityAction(ctrlRight))
    }

    @Test
    fun resolvesHomeAndEndNavigationActions() {
        val home = NethrProto.KeyEventPayload(HidKey.HOME, true, 0, 0)
        val end = NethrProto.KeyEventPayload(HidKey.END, true, 0, 0)
        assertEquals(AccessibilityAction.NAV_HOME, KeyShortcutMapper.resolveAccessibilityAction(home))
        assertEquals(AccessibilityAction.NAV_END, KeyShortcutMapper.resolveAccessibilityAction(end))
    }

    @Test
    fun mapsDigitsZeroThroughNineToAndroidKeyStrokes() {
        for (d in '0'..'9') {
            val mapped = KeyShortcutMapper.charToAndroidKeyStroke(d.code)
            assertTrue("Expected digit $d mapping", mapped != null && mapped.second == 0)
        }
    }

    @Test
    fun rejectsUnknownHidCodeToZeroKeyCode() {
        assertEquals(0, KeyShortcutMapper.toAndroidKeyCode(0xFFFF))
    }
}
