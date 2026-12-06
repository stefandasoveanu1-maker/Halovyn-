package app.halovyn.visualizer

// Regulile pentru focusul audio (apeluri, alarme, asistent vocal).
// Valorile sunt cele din AudioManager: 1 = câștig, -1 = pierdere definitivă,
// -2 = pierdere temporară, -3 = pierdere temporară cu volum redus.
object FocusRule {
    const val GAIN: Int = 1
    const val LOSS: Int = -1
    const val LOSS_TRANSIENT: Int = -2
    const val LOSS_DUCK: Int = -3

    // După câștig reluăm doar dacă redarea a fost oprită de întrerupere,
    // utilizatorul n-a cerut „Nu relua după o întrerupere scurtă” și nu cântă deja.
    fun resume(change: Int, wanted: Boolean, noResume: Boolean, playing: Boolean): Boolean {
        return change == GAIN && wanted && !noResume && !playing
    }
}
