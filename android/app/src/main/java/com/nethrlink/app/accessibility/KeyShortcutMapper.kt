package com.nethrlink.app.accessibility

import android.view.KeyEvent
import com.nethrlink.app.proto.NethrProto

/**
 * Maps canonical NethrProto HID keycodes and modifier bitmasks into:
 * 1) Native Android [KeyEvent] keycodes + metaState flags (for [AdbInputBridge] injection), and
 * 2) Semantic [AccessibilityAction] commands (for pure AccessibilityService execution).
 */
object KeyShortcutMapper {

    const val MOD_SHIFT = 1 shl 0
    const val MOD_CTRL = 1 shl 1
    const val MOD_ALT = 1 shl 2
    const val MOD_SUPER = 1 shl 3

    object HidKey {
        const val A = 4
        const val C = 6
        const val D = 7
        const val H = 11
        const val N = 17
        const val S = 22
        const val V = 25
        const val X = 27
        const val Z = 29

        const val NUM_1 = 30
        const val NUM_0 = 39
        const val ENTER = 40
        const val ESCAPE = 41
        const val BACKSPACE = 42
        const val TAB = 43
        const val SPACE = 44
        const val MINUS = 45
        const val EQUAL = 46
        const val LEFT_BRACKET = 47
        const val RIGHT_BRACKET = 48
        const val BACKSLASH = 49
        const val SEMICOLON = 51
        const val APOSTROPHE = 52
        const val GRAVE = 53
        const val COMMA = 54
        const val PERIOD = 55
        const val SLASH = 56
        const val CAPS_LOCK = 57
        const val F1 = 58
        const val F12 = 69
        const val PRINT_SCREEN = 70
        const val SCROLL_LOCK = 71
        const val PAUSE = 72
        const val INSERT = 73
        const val HOME = 74
        const val PAGE_UP = 75
        const val DELETE = 76
        const val END = 77
        const val PAGE_DOWN = 78
        const val RIGHT = 79
        const val LEFT = 80
        const val DOWN = 81
        const val UP = 82

        const val LEFT_CTRL = 224
        const val LEFT_SHIFT = 225
        const val LEFT_ALT = 226
        const val LEFT_SUPER = 227
        const val RIGHT_CTRL = 228
        const val RIGHT_SHIFT = 229
        const val RIGHT_ALT = 230
        const val RIGHT_SUPER = 231

        const val VOLUME_UP = 240
        const val VOLUME_DOWN = 241
        const val MUTE = 242
        const val MEDIA_PLAY_PAUSE = 243
        const val BROWSER_BACK = 244
        const val APP_HOME = 245
        const val APP_SWITCH = 246
    }

    enum class AccessibilityAction {
        NONE,
        SELECT_ALL,
        COPY,
        CUT,
        PASTE,
        UNDO,
        RECENTS,
        HOME,
        BACK,
        NOTIFICATIONS,
        QUICK_SETTINGS,
        ENTER,
        BACKSPACE,
        FORWARD_DELETE,
        TAB,
        NAV_LEFT,
        NAV_RIGHT,
        NAV_UP,
        NAV_DOWN,
        NAV_HOME,
        NAV_END,
        INSERT_TEXT
    }

    fun toAndroidKeyCode(hidCode: Int): Int {
        if (hidCode in HidKey.A..29) {
            return KeyEvent.KEYCODE_A + (hidCode - HidKey.A)
        }
        if (hidCode in HidKey.NUM_1..38) {
            return KeyEvent.KEYCODE_1 + (hidCode - HidKey.NUM_1)
        }
        if (hidCode in HidKey.F1..HidKey.F12) {
            return KeyEvent.KEYCODE_F1 + (hidCode - HidKey.F1)
        }
        return when (hidCode) {
            HidKey.NUM_0 -> KeyEvent.KEYCODE_0
            HidKey.ENTER -> KeyEvent.KEYCODE_ENTER
            HidKey.ESCAPE -> KeyEvent.KEYCODE_ESCAPE
            HidKey.BACKSPACE -> KeyEvent.KEYCODE_DEL
            HidKey.TAB -> KeyEvent.KEYCODE_TAB
            HidKey.SPACE -> KeyEvent.KEYCODE_SPACE
            HidKey.MINUS -> KeyEvent.KEYCODE_MINUS
            HidKey.EQUAL -> KeyEvent.KEYCODE_EQUALS
            HidKey.LEFT_BRACKET -> KeyEvent.KEYCODE_LEFT_BRACKET
            HidKey.RIGHT_BRACKET -> KeyEvent.KEYCODE_RIGHT_BRACKET
            HidKey.BACKSLASH -> KeyEvent.KEYCODE_BACKSLASH
            HidKey.SEMICOLON -> KeyEvent.KEYCODE_SEMICOLON
            HidKey.APOSTROPHE -> KeyEvent.KEYCODE_APOSTROPHE
            HidKey.GRAVE -> KeyEvent.KEYCODE_GRAVE
            HidKey.COMMA -> KeyEvent.KEYCODE_COMMA
            HidKey.PERIOD -> KeyEvent.KEYCODE_PERIOD
            HidKey.SLASH -> KeyEvent.KEYCODE_SLASH
            HidKey.CAPS_LOCK -> KeyEvent.KEYCODE_CAPS_LOCK
            HidKey.PRINT_SCREEN -> KeyEvent.KEYCODE_SYSRQ
            HidKey.SCROLL_LOCK -> KeyEvent.KEYCODE_SCROLL_LOCK
            HidKey.PAUSE -> KeyEvent.KEYCODE_BREAK
            HidKey.INSERT -> KeyEvent.KEYCODE_INSERT
            HidKey.HOME -> KeyEvent.KEYCODE_MOVE_HOME
            HidKey.PAGE_UP -> KeyEvent.KEYCODE_PAGE_UP
            HidKey.DELETE -> KeyEvent.KEYCODE_FORWARD_DEL
            HidKey.END -> KeyEvent.KEYCODE_MOVE_END
            HidKey.PAGE_DOWN -> KeyEvent.KEYCODE_PAGE_DOWN
            HidKey.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
            HidKey.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
            HidKey.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
            HidKey.UP -> KeyEvent.KEYCODE_DPAD_UP
            HidKey.LEFT_CTRL -> KeyEvent.KEYCODE_CTRL_LEFT
            HidKey.RIGHT_CTRL -> KeyEvent.KEYCODE_CTRL_RIGHT
            HidKey.LEFT_SHIFT -> KeyEvent.KEYCODE_SHIFT_LEFT
            HidKey.RIGHT_SHIFT -> KeyEvent.KEYCODE_SHIFT_RIGHT
            HidKey.LEFT_ALT -> KeyEvent.KEYCODE_ALT_LEFT
            HidKey.RIGHT_ALT -> KeyEvent.KEYCODE_ALT_RIGHT
            HidKey.LEFT_SUPER -> KeyEvent.KEYCODE_META_LEFT
            HidKey.RIGHT_SUPER -> KeyEvent.KEYCODE_META_RIGHT
            HidKey.VOLUME_UP -> KeyEvent.KEYCODE_VOLUME_UP
            HidKey.VOLUME_DOWN -> KeyEvent.KEYCODE_VOLUME_DOWN
            HidKey.MUTE -> KeyEvent.KEYCODE_VOLUME_MUTE
            HidKey.MEDIA_PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            HidKey.BROWSER_BACK -> KeyEvent.KEYCODE_BACK
            HidKey.APP_HOME -> KeyEvent.KEYCODE_HOME
            HidKey.APP_SWITCH -> KeyEvent.KEYCODE_APP_SWITCH
            else -> KeyEvent.KEYCODE_UNKNOWN
        }
    }

    fun toAndroidMetaState(modifiers: Int): Int {
        var meta = 0
        if ((modifiers and MOD_SHIFT) != 0) {
            meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        }
        if ((modifiers and MOD_CTRL) != 0) {
            meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        }
        if ((modifiers and MOD_ALT) != 0) {
            meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        }
        if ((modifiers and MOD_SUPER) != 0) {
            meta = meta or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        }
        return meta
    }

    fun resolveAccessibilityAction(ev: NethrProto.KeyEventPayload): AccessibilityAction {
        if (!ev.pressed) return AccessibilityAction.NONE

        val ctrl = (ev.modifiers and MOD_CTRL) != 0
        val alt = (ev.modifiers and MOD_ALT) != 0
        val superKey = (ev.modifiers and MOD_SUPER) != 0

        if (ctrl && !alt && !superKey) {
            when (ev.keyCode) {
                HidKey.A -> return AccessibilityAction.SELECT_ALL
                HidKey.C -> return AccessibilityAction.COPY
                HidKey.X -> return AccessibilityAction.CUT
                HidKey.V -> return AccessibilityAction.PASTE
                HidKey.Z -> return AccessibilityAction.UNDO
            }
        }

        if (alt && !ctrl && !superKey) {
            when (ev.keyCode) {
                HidKey.TAB -> return AccessibilityAction.RECENTS
                HidKey.LEFT -> return AccessibilityAction.BACK
            }
        }

        if (superKey && !ctrl && !alt) {
            when (ev.keyCode) {
                HidKey.D, HidKey.H -> return AccessibilityAction.HOME
                HidKey.N -> return AccessibilityAction.NOTIFICATIONS
                HidKey.S -> return AccessibilityAction.QUICK_SETTINGS
            }
        }

        when (ev.keyCode) {
            HidKey.BROWSER_BACK -> return AccessibilityAction.BACK
            HidKey.APP_HOME -> return AccessibilityAction.HOME
            HidKey.APP_SWITCH -> return AccessibilityAction.RECENTS
            HidKey.ESCAPE -> if (!ctrl && !alt && !superKey) return AccessibilityAction.BACK
            HidKey.BACKSPACE -> return AccessibilityAction.BACKSPACE
            HidKey.DELETE -> return AccessibilityAction.FORWARD_DELETE
            HidKey.ENTER -> return AccessibilityAction.ENTER
            HidKey.TAB -> if (!ctrl && !alt && !superKey) return AccessibilityAction.TAB
            HidKey.LEFT -> if (!alt && !superKey) return AccessibilityAction.NAV_LEFT
            HidKey.RIGHT -> if (!alt && !superKey) return AccessibilityAction.NAV_RIGHT
            HidKey.UP -> if (!alt && !superKey) return AccessibilityAction.NAV_UP
            HidKey.DOWN -> if (!alt && !superKey) return AccessibilityAction.NAV_DOWN
            HidKey.HOME -> if (!alt && !superKey) return AccessibilityAction.NAV_HOME
            HidKey.END -> if (!alt && !superKey) return AccessibilityAction.NAV_END
            HidKey.SPACE -> if (!ctrl && !alt && !superKey) return AccessibilityAction.INSERT_TEXT
        }

        if (!ctrl && !alt && !superKey && isPrintableCodePoint(ev.unicodeCp)) {
            return AccessibilityAction.INSERT_TEXT
        }

        return AccessibilityAction.NONE
    }

    /**
     * Maps a printable ASCII code point into an Android (keyCode, metaState) pair so
     * [AdbInputBridge] can inject real key events for unicode/text payloads when active.
     */
    fun charToAndroidKeyStroke(cp: Int): Pair<Int, Int>? {
        val shiftMeta = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        return when (cp) {
            in 'a'.code..'z'.code -> Pair(KeyEvent.KEYCODE_A + (cp - 'a'.code), 0)
            in 'A'.code..'Z'.code -> Pair(KeyEvent.KEYCODE_A + (cp - 'A'.code), shiftMeta)
            in '0'.code..'9'.code -> Pair(KeyEvent.KEYCODE_0 + (cp - '0'.code), 0)
            ' '.code -> Pair(KeyEvent.KEYCODE_SPACE, 0)
            '\n'.code -> Pair(KeyEvent.KEYCODE_ENTER, 0)
            '\t'.code -> Pair(KeyEvent.KEYCODE_TAB, 0)
            '-'.code -> Pair(KeyEvent.KEYCODE_MINUS, 0)
            '_'.code -> Pair(KeyEvent.KEYCODE_MINUS, shiftMeta)
            '='.code -> Pair(KeyEvent.KEYCODE_EQUALS, 0)
            '+'.code -> Pair(KeyEvent.KEYCODE_EQUALS, shiftMeta)
            '['.code -> Pair(KeyEvent.KEYCODE_LEFT_BRACKET, 0)
            '{'.code -> Pair(KeyEvent.KEYCODE_LEFT_BRACKET, shiftMeta)
            ']'.code -> Pair(KeyEvent.KEYCODE_RIGHT_BRACKET, 0)
            '}'.code -> Pair(KeyEvent.KEYCODE_RIGHT_BRACKET, shiftMeta)
            '\\'.code -> Pair(KeyEvent.KEYCODE_BACKSLASH, 0)
            '|'.code -> Pair(KeyEvent.KEYCODE_BACKSLASH, shiftMeta)
            ';'.code -> Pair(KeyEvent.KEYCODE_SEMICOLON, 0)
            ':'.code -> Pair(KeyEvent.KEYCODE_SEMICOLON, shiftMeta)
            '\''.code -> Pair(KeyEvent.KEYCODE_APOSTROPHE, 0)
            '"'.code -> Pair(KeyEvent.KEYCODE_APOSTROPHE, shiftMeta)
            '`'.code -> Pair(KeyEvent.KEYCODE_GRAVE, 0)
            '~'.code -> Pair(KeyEvent.KEYCODE_GRAVE, shiftMeta)
            ','.code -> Pair(KeyEvent.KEYCODE_COMMA, 0)
            '<'.code -> Pair(KeyEvent.KEYCODE_COMMA, shiftMeta)
            '.'.code -> Pair(KeyEvent.KEYCODE_PERIOD, 0)
            '>'.code -> Pair(KeyEvent.KEYCODE_PERIOD, shiftMeta)
            '/'.code -> Pair(KeyEvent.KEYCODE_SLASH, 0)
            '?'.code -> Pair(KeyEvent.KEYCODE_SLASH, shiftMeta)
            '!'.code -> Pair(KeyEvent.KEYCODE_1, shiftMeta)
            '@'.code -> Pair(KeyEvent.KEYCODE_2, shiftMeta)
            '#'.code -> Pair(KeyEvent.KEYCODE_3, shiftMeta)
            '$'.code -> Pair(KeyEvent.KEYCODE_4, shiftMeta)
            '%'.code -> Pair(KeyEvent.KEYCODE_5, shiftMeta)
            '^'.code -> Pair(KeyEvent.KEYCODE_6, shiftMeta)
            '&'.code -> Pair(KeyEvent.KEYCODE_7, shiftMeta)
            '*'.code -> Pair(KeyEvent.KEYCODE_8, shiftMeta)
            '('.code -> Pair(KeyEvent.KEYCODE_9, shiftMeta)
            ')'.code -> Pair(KeyEvent.KEYCODE_0, shiftMeta)
            else -> null
        }
    }

    fun isPrintableCodePoint(cp: Int): Boolean {
        if (cp < 32 || cp == 0x7F || cp in 0x80..0x9F || cp > 0x10FFFF) {
            return false
        }
        if (cp in 0xD800..0xDFFF) {
            return false
        }
        return true
    }
}
