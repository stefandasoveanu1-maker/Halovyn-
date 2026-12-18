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
 * - [ / ]: viteza mai mică / mai mare cu o treaptă (0,05×); ținută apăsată, o treaptă la 4 repetări
 *   (cam 8 pe secundă), ca redarea să nu primească zeci de schimbări de viteză pe secundă.
 * - \: viteza normală (1×), o singură dată la o apăsare.
 * - T: temporizatorul de oprire trece prin 15 / 30 / 60 de minute și oprit (o singură dată la o
 *   apăsare; ținută apăsată nu sare prin toate treptele).
 *   Contează tasta fizică, nu litera: pe tastatura românească aceleași taste scriu „ă”, „î” și „â”.
 * - M: pune sau scoate steluța (favorita) piesei curente (o singură dată la o apăsare; ținută
 *   apăsată nu o pune și o scoate de zeci de ori pe secundă).
 * - Shift+M: sare la următoarea piesă cu steluță din Listă (o singură dată la o apăsare).
 * - Ctrl+/ sau „?” (Shift+/): deschide foaia cu toate scurtăturile (o singură dată la o apăsare).
 * - Ctrl+L: deschide Lista; Ctrl+F: deschide Lista cu cursorul în căutare (o singură dată la o apăsare;
 *   Ctrl+Shift, Alt și Meta cu aceleași taste rămân ale sistemului).
 * - Ctrl+P: deschide meniul „Playlisturi”; Ctrl+, (virgulă): deschide Setările (o singură dată la o
 *   apăsare; Ctrl+Shift, Alt și Meta cu aceleași taste rămân ale sistemului).
 * - Ctrl+R: trece prin modurile de repetare (oprit → lista → piesa); Ctrl+S: pornește sau oprește
 *   amestecarea (o singură dată la o apăsare; ținute apăsate nu comută în buclă).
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
    const val SLOWER: Int = 7
    const val FASTER: Int = 8
    const val NORMAL: Int = 9
    const val SLEEP: Int = 10
    const val FAVORITE: Int = 11
    const val NEXT_FAVORITE: Int = 12
    const val HELP: Int = 13
    const val LIST: Int = 14
    const val FIND: Int = 15
    const val PLAYLISTS: Int = 16
    const val SETTINGS: Int = 17
    const val REPEAT: Int = 18
    const val SHUFFLE: Int = 19

    const val SPACE: Int = 62
    const val LEFT: Int = 21
    const val RIGHT: Int = 22
    const val Z: Int = 54
    const val LEFT_BRACKET: Int = 71
    const val RIGHT_BRACKET: Int = 72
    const val BACKSLASH: Int = 73
    const val T: Int = 48
    const val M: Int = 41
    const val SLASH: Int = 76
    const val L: Int = 40
    const val F: Int = 34
    const val P: Int = 44
    const val COMMA: Int = 55
    const val R: Int = 46
    const val S: Int = 47

    /** Treptele temporizatorului prin care trece tasta T, în minute. */
    private val SLEEP_STEPS: IntArray = intArrayOf(15, 30, 60)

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
        if (code == LEFT_BRACKET || code == RIGHT_BRACKET) {
            // Doar fără modificatori: Shift+[ scrie „{”, iar Ctrl/Alt+[ rămân ale sistemului.
            if (held != 0 || repeat % 4 != 0) {
                return NONE
            }
            return if (code == LEFT_BRACKET) SLOWER else FASTER
        }
        if (code == BACKSLASH) {
            return if (held == 0 && repeat == 0) NORMAL else NONE
        }
        if (code == L || code == F) {
            // Doar Ctrl simplu, o singură dată la o apăsare (ținută apăsată nu redeschide pagina în buclă).
            if (held != META_CTRL_ON || repeat != 0) {
                return NONE
            }
            return if (code == L) LIST else FIND
        }
        if (code == P || code == COMMA) {
            // La fel: doar Ctrl simplu, o singură dată la o apăsare.
            if (held != META_CTRL_ON || repeat != 0) {
                return NONE
            }
            return if (code == P) PLAYLISTS else SETTINGS
        }
        if (code == R || code == S) {
            if (held != META_CTRL_ON || repeat != 0) {
                return NONE
            }
            return if (code == R) REPEAT else SHUFFLE
        }
        if (code == T) {
            // Doar fără modificatori: Shift+T, Ctrl+T sau Alt+T rămân ale sistemului și ale altor aplicații.
            return if (held == 0 && repeat == 0) SLEEP else NONE
        }
        if (code == M) {
            // Fără modificatori: steluța; cu Shift: următoarea favorită. Ctrl+M, Alt+M și celelalte
            // combinații rămân ale sistemului și ale altor aplicații.
            if (repeat != 0) {
                return NONE
            }
            return when (held) {
                0 -> FAVORITE
                META_SHIFT_ON -> NEXT_FAVORITE
                else -> NONE
            }
        }
        if (code == SLASH) {
            // Ctrl+/ sau „?” (Shift+/); „/” simplu, Alt+/ și Meta+/ (lista de sistem) rămân libere.
            return if (repeat == 0 && (held == META_CTRL_ON || held == META_SHIFT_ON)) HELP else NONE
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

    /**
     * Următoarea treaptă a temporizatorului după cea pornită acum (0 = oprit): oprit → 15 → 30 → 60 → oprit.
     * O valoare aleasă din Setări între trepte (de exemplu 45) trece la treapta mai mare următoare.
     */
    @JvmStatic fun nextSleep(running: Int): Int {
        for (step in SLEEP_STEPS) {
            if (step > running) {
                return step
            }
        }
        return 0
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

    /**
     * Săgeata care face acțiunea „înainte” (forward = true) sau „înapoi”, după direcția ecranului:
     * pe ecranele de la dreapta la stânga săgețile se inversează (vezi [mirror]).
     */
    @JvmStatic fun arrow(forward: Boolean, rtl: Boolean): Int {
        return if (forward != rtl) RIGHT else LEFT
    }

    /**
     * Numele combinației de taste pentru foaia de ajutor, de exemplu „Ctrl+→” sau „Shift+M”.
     * [space] e numele tastei Spațiu în limba aleasă. Textul se izolează ca text de la stânga la
     * dreapta (U+2066 … U+2069), ca „Ctrl+→” să nu se întoarcă pe ecranele în arabă sau ebraică.
     * Un cod necunoscut dă textul gol.
     */
    @JvmStatic fun label(code: Int, meta: Int, space: String): String {
        val key: String = when (code) {
            SPACE -> space
            LEFT -> "\u2190"
            RIGHT -> "\u2192"
            Z -> "Z"
            LEFT_BRACKET -> "["
            RIGHT_BRACKET -> "]"
            BACKSLASH -> "\\"
            T -> "T"
            M -> "M"
            SLASH -> "/"
            L -> "L"
            F -> "F"
            P -> "P"
            COMMA -> ","
            R -> "R"
            S -> "S"
            else -> return ""
        }
        val out = StringBuilder("\u2066")
        if ((meta and META_CTRL_ON) != 0) {
            out.append("Ctrl+")
        }
        if ((meta and META_SHIFT_ON) != 0) {
            out.append("Shift+")
        }
        return out.append(key).append("\u2069").toString()
    }
}
