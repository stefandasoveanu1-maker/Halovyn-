package app.halovyn.visualizer

/**
 * Când o permisiune (muzică, microfon) e refuzată definitiv, sistemul nu mai arată fereastra
 * de întrebare: requestPermissions întoarce imediat „refuzat”. Fără o cale spre setări,
 * butonul Bibliotecă sau Microfon părea stricat. Aici hotărâm când refuzul e definitiv.
 *
 * - Android 7.0–10 (API 24–29): după un refuz, fereastra e definitivă doar dacă omul a bifat
 *   „Nu mai întreba”, adică sistemul nu mai cere explicație (rationale = false).
 * - Android 11+ (API 30+): al doilea refuz e definitiv. Și închiderea ferestrei cu atingere în afară
 *   dă „refuzat” fără explicație, de aceea cerem și un refuz anterior, ca să nu trimitem omul
 *   în setări după prima întrebare.
 */
object PermitGate {
    /** Vechile ferestre (până la Android 10) nu se închid cu atingere în afară. */
    private const val DISMISSABLE_FROM = 30

    /**
     * @param answered sistemul a dat un răspuns (lista nu e goală; goală = cerere anulată, ex. la rotire)
     * @param granted permisiunea a fost acordată
     * @param rationale shouldShowRequestPermissionRationale după răspuns
     * @param deniedBefore permisiunea a mai fost refuzată înainte (ținut minte în setări)
     */
    @JvmStatic fun blocked(sdk: Int, answered: Boolean, granted: Boolean, rationale: Boolean, deniedBefore: Boolean): Boolean {
        if (!answered || granted || rationale) {
            return false
        }
        return sdk < DISMISSABLE_FROM || deniedBefore
    }

    /**
     * O permisiune se cere doar la o acțiune a omului (a pornit opțiunea, a apăsat butonul), niciodată
     * singură la deschiderea aplicației: Android 11+ retrage permisiunile aplicațiilor nefolosite,
     * iar o fereastră care apare la fiecare pornire (sau mesajul „mergi în Setări” după un refuz
     * definitiv) e o capcană la prima deschidere după actualizare.
     */
    @JvmStatic fun askNow(fromUser: Boolean, granted: Boolean): Boolean {
        return fromUser && !granted
    }

    /** Lista de răspunsuri goală înseamnă cerere anulată de sistem, nu refuz. */
    @JvmStatic fun cancelled(answers: Int): Boolean {
        return answers <= 0
    }

    /** Cheia din setări pentru „a mai fost refuzată”, fără caractere ciudate (ex. „android.permission.X”). */
    @JvmStatic fun key(permission: String?): String {
        val name: String = permission ?: ""
        val dot: Int = name.lastIndexOf('.')
        return "denied_" + (if (dot >= 0) name.substring(dot + 1) else name)
    }

    /** Valoarea PackageManager.PERMISSION_DENIED (fixă din Android 1.0). */
    const val DENIED: Int = -1

    /**
     * Răspunsul folosit când telefonul nu are fereastra de permisiuni (ActivityNotFoundException):
     * fiecare permisiune e refuzată, iar lista nu e goală, ca să nu fie luată drept cerere anulată.
     */
    @JvmStatic fun unreachable(count: Int): IntArray {
        return IntArray(Math.max(1, count)) { DENIED }
    }
}
