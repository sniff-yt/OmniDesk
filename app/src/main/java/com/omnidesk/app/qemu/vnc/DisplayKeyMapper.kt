package com.omnidesk.app.qemu.vnc

/**
 * Pure-Kotlin helper mapping Android/hardware key codes and Unicode characters
 * to X11 keysyms for RFB/VNC injection into QEMU (PS/2 i8042 & USB HID).
 */
object DisplayKeyMapper {

    // Android KeyEvent constants (duplicated as ints so this helper is pure JVM unit-testable)
    private const val KEYCODE_ENTER = 66
    private const val KEYCODE_NUMPAD_ENTER = 160
    private const val KEYCODE_DEL = 67
    private const val KEYCODE_FORWARD_DEL = 112
    private const val KEYCODE_TAB = 61
    private const val KEYCODE_ESCAPE = 111
    private const val KEYCODE_SPACE = 62
    private const val KEYCODE_DPAD_UP = 19
    private const val KEYCODE_DPAD_DOWN = 20
    private const val KEYCODE_DPAD_LEFT = 21
    private const val KEYCODE_DPAD_RIGHT = 22
    private const val KEYCODE_MOVE_HOME = 122
    private const val KEYCODE_MOVE_END = 123
    private const val KEYCODE_PAGE_UP = 92
    private const val KEYCODE_PAGE_DOWN = 93
    private const val KEYCODE_INSERT = 124
    private const val KEYCODE_F1 = 131
    private const val KEYCODE_F12 = 142

    /**
     * Converts a key press to an X11 keysym, or `null` if the key should not be forwarded.
     * Prefer explicit special keys first, then fall back to the printable [unicodeChar].
     */
    fun toX11Keysym(androidKeyCode: Int, unicodeChar: Int): Int? {
        return when (androidKeyCode) {
            KEYCODE_ENTER, KEYCODE_NUMPAD_ENTER -> X11Keysyms.RETURN
            KEYCODE_DEL -> X11Keysyms.BACKSPACE
            KEYCODE_FORWARD_DEL -> X11Keysyms.DELETE
            KEYCODE_TAB -> X11Keysyms.TAB
            KEYCODE_ESCAPE -> X11Keysyms.ESCAPE
            KEYCODE_SPACE -> ' '.code
            KEYCODE_DPAD_UP -> X11Keysyms.UP
            KEYCODE_DPAD_DOWN -> X11Keysyms.DOWN
            KEYCODE_DPAD_LEFT -> X11Keysyms.LEFT
            KEYCODE_DPAD_RIGHT -> X11Keysyms.RIGHT
            KEYCODE_MOVE_HOME -> X11Keysyms.HOME
            KEYCODE_MOVE_END -> X11Keysyms.END
            KEYCODE_PAGE_UP -> X11Keysyms.PAGE_UP
            KEYCODE_PAGE_DOWN -> X11Keysyms.PAGE_DOWN
            KEYCODE_INSERT -> X11Keysyms.INSERT
            in KEYCODE_F1..KEYCODE_F12 -> X11Keysyms.F1 + (androidKeyCode - KEYCODE_F1)
            else -> if (unicodeChar in 32..126) {
                unicodeChar
            } else if (unicodeChar == '\n'.code || unicodeChar == '\r'.code) {
                X11Keysyms.RETURN
            } else if (unicodeChar == '\t'.code) {
                X11Keysyms.TAB
            } else if (unicodeChar > 126) {
                0x01000000 or unicodeChar
            } else {
                null
            }
        }
    }

    /**
     * Returns true for printable symbols that require Left Shift held when typing on a US QWERTY layout.
     */
    fun needsShift(ch: Char): Boolean = ch.isUpperCase() || ch in "!@#$%^&*()_+{}|:\"<>?~"
}
