package app.halovyn.visualizer

/**
 * Tastele cu care omul chiar se mută între butoane (săgeți, Tab, Page Up/Down, Home/End).
 *
 * Inelul de focus apare doar după una dintre ele. Android poate scoate fereastra din „modul
 * tactil” și fără tastatură (la pornire, după unele butoane fizice sau gesturi ale producătorilor),
 * iar atunci inelul verde apărea pe telefoanele folosite doar cu degetul.
 * Valorile sunt cele din android.view.KeyEvent.
 */
object KeyNav {
    @JvmStatic fun moves(code: Int): Boolean {
        return when (code) {
            19, 20, 21, 22 -> true // DPAD_UP, DPAD_DOWN, DPAD_LEFT, DPAD_RIGHT (și săgețile)
            61 -> true // TAB
            92, 93 -> true // PAGE_UP, PAGE_DOWN
            122, 123 -> true // MOVE_HOME, MOVE_END
            268, 269, 270, 271 -> true // diagonalele D-pad
            else -> false
        }
    }
}
