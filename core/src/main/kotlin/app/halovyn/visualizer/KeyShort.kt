package app.halovyn.visualizer

/**
 * Scurtăturile de tastatură pentru redare (tablete cu husă-tastatură, telefoane cu tastatură
 * Bluetooth sau USB). Se aplică doar tastelor pe care niciun element de pe ecran nu le-a folosit:
 * un câmp de text își păstrează Spațiul și Ctrl/Shift+săgeți, bara de derulare își păstrează săgețile.
 *
 * - Spațiu: redare / pauză (fără repetare cât timp tasta e ținută apăsată).
 * - Ctrl+→ / Ctrl+←: piesa următoare / anterioară (o singură dată la o apăsare).
 * - Shift+→ / Shift+←: salt înainte / înapoi cu pasul ales în setări (se repetă cât e ținută).
 * - Ctrl+Z: anulează ultima ordonare a Listei (o singură dată la o apăsare).
 *
 * Săgețile simple rămân pentru mutarea între butoane. Valorile sunt cele din android.view.KeyEvent.
 */
object KeyShort {
    const val NONE: Int = 0
    const val TOGGLE: Int = 1
    const val NEXT: Int = 2
    const val PREV: Int = 3
    const val FORWARD: Int = 4
    const val BACK: Int = 5
    const val UNDO: Int = 6

    const val SPACE: Int = 62
    const val LEFT: Int = 21
    const val RIGHT: Int = 22
    const val Z: Int = 54

    const val META_SHIFT_ON: Int = 0x1
    const val META_ALT_ON: Int = 0x2
    const val META_SYM_ON: Int = 0x4
    const val META_FUNCTION_ON: Int = 0x8
    const val META_CTRL_ON: Int = 0x1000
    const val META_META_ON: Int = 0x10000

    // Modificatorii care contează; Caps Lock, Num Lock și Scroll Lock nu schimbă nimic.
    private const val HELD: Int = META_SHIFT_ON or META_ALT_ON or META_SYM_ON or META_FUNCTION_ON or META_CTRL_ON or META_META_ON

    @JvmStatic fun action(code: Int, meta: Int, repeat: Int): Int {
        val held: Int = meta and HELD
        if (code == SPACE) {
            return if (held == 0 && repeat == 0) TOGGLE else NONE
        }
        if (code == Z) {
            return if (held == META_CTRL_ON && repeat == 0) UNDO else NONE
        }
        if (code != LEFT && code != RIGHT) {
            return NONE
        }
        val forward: Boolean = code == RIGHT
        if (held == META_CTRL_ON) {
            if (repeat != 0) {
                return NONE
            }
            return if (forward) NEXT else PREV
        }
        if (held == META_SHIFT_ON) {
            return if (forward) FORWARD else BACK
        }
        return NONE
    }

    /** Pe ecranele de la dreapta la stânga (arabă, ebraică, persană, urdu) săgețile se inversează. */
    @JvmStatic fun mirror(action: Int, rtl: Boolean): Int {
        if (!rtl) {
            return action
        }
        return when (action) {
            NEXT -> PREV
            PREV -> NEXT
            FORWARD -> BACK
            BACK -> FORWARD
            else -> action
        }
    }
}
