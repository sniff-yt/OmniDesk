package com.omnidesk.app.qemu.vnc

/**
 * X11 keysym constants used by the RFB/VNC KeyEvent protocol message.
 */
object X11Keysyms {
    const val BACKSPACE = 0xFF08
    const val TAB = 0xFF09
    const val RETURN = 0xFF0D
    const val PAUSE = 0xFF13
    const val SCROLL_LOCK = 0xFF14
    const val ESCAPE = 0xFF1B
    const val DELETE = 0xFFFF
    const val HOME = 0xFF50
    const val LEFT = 0xFF51
    const val UP = 0xFF52
    const val RIGHT = 0xFF53
    const val DOWN = 0xFF54
    const val PAGE_UP = 0xFF55
    const val PAGE_DOWN = 0xFF56
    const val END = 0xFF57
    const val PRINT_SCREEN = 0xFF61
    const val INSERT = 0xFF63
    const val MENU = 0xFF67
    const val NUM_LOCK = 0xFF7F

    const val F1 = 0xFFBE
    const val F2 = 0xFFBF
    const val F3 = 0xFFC0
    const val F4 = 0xFFC1
    const val F5 = 0xFFC2
    const val F6 = 0xFFC3
    const val F7 = 0xFFC4
    const val F8 = 0xFFC5
    const val F9 = 0xFFC6
    const val F10 = 0xFFC7
    const val F11 = 0xFFC8
    const val F12 = 0xFFC9

    const val SHIFT_L = 0xFFE1
    const val SHIFT_R = 0xFFE2
    const val CONTROL_L = 0xFFE3
    const val CONTROL_R = 0xFFE4
    const val CAPS_LOCK = 0xFFE5
    const val ALT_L = 0xFFE9
    const val ALT_R = 0xFFEA
    const val SUPER_L = 0xFFEB // Left Windows key
    const val SUPER_R = 0xFFEC // Right Windows key

    fun fromChar(ch: Char): Int = when (ch) {
        '\n', '\r' -> RETURN
        '\t' -> TAB
        '\b' -> BACKSPACE
        in ' '..'~' -> ch.code
        else -> 0x01000000 or ch.code // Unicode keysym convention
    }
}
