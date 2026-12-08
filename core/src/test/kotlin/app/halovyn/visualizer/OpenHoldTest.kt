package app.halovyn.visualizer

object OpenHoldTest {
    @JvmStatic fun main(args: Array<String>) {
        // Pauză apăsată (sau căști scoase) cât piesa se încarcă.
        check(!OpenHold.keep(false, true, true), "fara pauza ceruta nu se tine nimic")
        check(!OpenHold.keep(true, false, false), "piesa aleasa de om porneste chiar dupa pauza")
        check(OpenHold.keep(true, false, true), "reincercarea aceleiasi piese pastreaza pauza")
        check(OpenHold.keep(true, true, false), "saltul peste o piesa stricata pastreaza pauza")
        // Piesa încă se deschide (Google Drive, card SD): „Redă” continuă deschiderea, nu o reia de la zero.
        check(OpenHold.openPending(false, 3, 7, 7), "deschiderea generatiei curente e in curs")
        check(!OpenHold.openPending(true, 3, 7, 7), "cu player creat nu mai e deschidere in curs")
        check(!OpenHold.openPending(false, -1, 7, 7), "fara piesa curenta nu e deschidere")
        check(!OpenHold.openPending(false, 3, 6, 7), "deschiderea veche, anulata de o piesa noua, nu conteaza")
        check(!OpenHold.openPending(false, 0, Int.MIN_VALUE, 0), "nicio deschidere pornita")
        // Apel (LOSS_TRANSIENT) cât MediaPlayer se pregătește.
        check(OpenHold.stillPreparing(false, true, true), "pregatire ceruta sa porneasca: se tine pe pauza la apel")
        check(!OpenHold.stillPreparing(true, true, true), "pauza deja tinuta: nimic de facut")
        check(!OpenHold.stillPreparing(false, true, false), "playerul pregatit e tratat de isPlaying")
        check(!OpenHold.stillPreparing(false, false, false), "fara player nimic")
        // „Redă” în timpul pregătirii.
        check(OpenHold.waitPrepare(true, true), "playerul inca se pregateste: asteptam")
        check(!OpenHold.waitPrepare(true, false), "playerul pregatit porneste imediat")
        check(!OpenHold.waitPrepare(false, true), "fara player nu asteptam")
        // Poziția de start după pregătire.
        check(OpenHold.startAt(-1, 0, 0, 200000, false, true) == -1, "fara nimic: de la inceput")
        check(OpenHold.startAt(-1, 60000, 0, 200000, false, true) == 60000, "pozitia salvata")
        check(OpenHold.restores(-1, 60000, 200000, false, true), "pozitia salvata se marcheaza ca reluata")
        check(OpenHold.startAt(-1, 60000, 0, 200000, true, true) == -1, "piesa ceruta de la zero ignora pozitia salvata")
        check(OpenHold.startAt(-1, 60000, 0, 200000, false, false) == -1, "fara „Continua” ignora pozitia salvata")
        check(OpenHold.startAt(-1, 3000, 0, 200000, false, true) == -1, "sub 4 s nu se reia")
        check(OpenHold.startAt(-1, 198000, 0, 200000, false, true) == -1, "aproape de final nu se reia")
        check(OpenHold.startAt(-1, 0, 15000, 200000, false, true) == 15000, "sari peste intro")
        check(OpenHold.startAt(-1, 0, 15000, 16000, false, true) == -1, "intro mai lung decat piesa: de la inceput")
        check(OpenHold.startAt(90000, 60000, 15000, 200000, false, true) == 90000, "cautarea ceruta la incarcare are intaietate")
        check(!OpenHold.restores(90000, 60000, 200000, false, true), "cautarea ceruta nu e o reluare")
        check(OpenHold.startAt(0, 60000, 15000, 200000, false, true) == 0, "cautare la 0 ceruta la incarcare")
        check(OpenHold.startAt(500000, 0, 0, 200000, false, true) == 200000, "cautarea dincolo de final se limiteaza")
        check(OpenHold.startAt(500000, 0, 0, -1, false, true) == 500000, "durata necunoscuta: pozitia ramane")
        // Motorul principal: poziția se alege înainte să se știe durata, apoi se verifică.
        val none = OpenHold.NO_DURATION
        check(OpenHold.startAt(-1, 60000, 0, none, false, true) == 60000, "fara durata: pozitia salvata se reia")
        check(OpenHold.startAt(-1, 0, 15000, none, false, true) == 15000, "fara durata: sari peste intro")
        check(OpenHold.startAt(-1, 60000, 0, none, true, true) == -1, "fara durata: piesa de la zero")
        check(OpenHold.startAt(-1, 3000, 0, none, false, true) == -1, "fara durata: sub 4 s nu se reia")
        check(OpenHold.fits(60000, 200000), "pozitia incape in piesa")
        check(!OpenHold.fits(198000, 200000), "pozitia prea aproape de final")
        check(!OpenHold.fits(15000, 16000), "intro mai lung decat piesa")
        check(OpenHold.fits(60000, 0) && OpenHold.fits(-1, 100), "durata necunoscuta sau fara pozitie")
        check(!OpenHold.fits(Int.MAX_VALUE, Int.MAX_VALUE), "fara depasire la valori mari")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
