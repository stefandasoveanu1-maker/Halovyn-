package app.halovyn.visualizer

object SessionPaceTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val play = 3
        val pause = 2
        val acts = 0x3FFL
        // Prima trimitere pleacă mereu.
        check(SessionPace.resend(play, acts, 1f, 0L, 1000L, 0, 0L, 0f, 0L, -1L, false), "prima trimitere")
        // Redare normală: la ticurile de 2 s și 8 s poziția e cea calculată de sistem, deci nu retrimitem.
        check(!SessionPace.resend(play, acts, 1f, 12000L, 12000L, play, acts, 1f, 10000L, 10000L, true), "tic de 2 s fara trimitere")
        check(!SessionPace.resend(play, acts, 1f, 18000L, 18000L, play, acts, 1f, 10000L, 10000L, true), "tic de 8 s fara trimitere")
        // Sacadare mică a decodorului: tot fără trimitere.
        check(!SessionPace.resend(play, acts, 1f, 11600L, 12000L, play, acts, 1f, 10000L, 10000L, true), "abatere mica")
        // Derulare, piesă nouă sau decodor rămas în urmă: trimitem.
        check(SessionPace.resend(play, acts, 1f, 60000L, 12000L, play, acts, 1f, 10000L, 10000L, true), "derulare inainte")
        check(SessionPace.resend(play, acts, 1f, 0L, 12000L, play, acts, 1f, 10000L, 10000L, true), "piesa noua de la zero")
        check(SessionPace.resend(play, acts, 1f, 10000L, 14000L, play, acts, 1f, 10000L, 10000L, true), "redare blocata")
        // Viteza aleasă contează la calcul.
        check(!SessionPace.resend(play, acts, 1.5f, 13000L, 12000L, play, acts, 1.5f, 10000L, 10000L, true), "viteza 1,5")
        check(SessionPace.resend(play, acts, 1.5f, 12000L, 14000L, play, acts, 1.5f, 10000L, 10000L, true), "viteza 1,5 in urma")
        // Schimbarea stării, a acțiunilor sau a vitezei: trimitem imediat.
        check(SessionPace.resend(pause, acts, 0f, 12000L, 12000L, play, acts, 1f, 10000L, 10000L, true), "pauza")
        check(SessionPace.resend(play, acts or 0x400L, 1f, 12000L, 12000L, play, acts, 1f, 10000L, 10000L, true), "actiuni noi")
        check(SessionPace.resend(play, acts, 2f, 12000L, 12000L, play, acts, 1f, 10000L, 10000L, true), "viteza noua")
        // În pauză poziția stă pe loc: fără trimitere, oricât trece; derularea în pauză se trimite.
        check(!SessionPace.resend(pause, acts, 0f, 5000L, 900000L, pause, acts, 0f, 5000L, 1000L, false), "pauza lunga")
        check(SessionPace.resend(pause, acts, 0f, 90000L, 2000L, pause, acts, 0f, 5000L, 1000L, false), "derulare in pauza")
        // Ceasul dat înapoi (nu ar trebui, dar nu ne bazăm pe asta): trimitem.
        check(SessionPace.resend(play, acts, 1f, 10000L, 500L, play, acts, 1f, 10000L, 1000L, true), "ceas inapoi")
        check(SessionPace.expected(1000L, 0L, 1f, 3000L, true) == 4000L, "pozitie calculata")
        check(SessionPace.expected(1000L, 0L, 1f, 3000L, false) == 1000L, "pozitie in pauza")
        check(SessionPace.expected(1000L, 0L, 0f, 3000L, true) == 1000L, "viteza zero")
        // Ore mari (telefon pornit de luni de zile) fără depășire.
        val big = 9_000_000_000L
        check(!SessionPace.resend(play, acts, 1f, 2000L, big + 2000L, play, acts, 1f, 0L, big, true), "ore mari")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("sesiune media ok")
    }
}
