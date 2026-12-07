package app.halovyn.visualizer

object RestoreAskTest {
    @JvmStatic fun main(args: Array<String>) {
        // „Redă” din notificarea rămasă după oprirea procesului: pornește după citirea listei.
        check(RestoreAsk.merge(RestoreAsk.NONE, RestoreAsk.PLAY) == RestoreAsk.PLAY, "reda")
        // Apăsat de două ori nu se anulează.
        check(RestoreAsk.merge(RestoreAsk.PLAY, RestoreAsk.PLAY) == RestoreAsk.PLAY, "reda de doua ori")
        // Pauza anulează.
        check(RestoreAsk.merge(RestoreAsk.PLAY, RestoreAsk.PAUSE) == RestoreAsk.NONE, "pauza anuleaza")
        check(RestoreAsk.merge(RestoreAsk.NEXT, RestoreAsk.PAUSE) == RestoreAsk.NONE, "pauza anuleaza saltul")
        // Saltul rămâne și după „Redă”; ultimul salt câștigă.
        check(RestoreAsk.merge(RestoreAsk.NEXT, RestoreAsk.PLAY) == RestoreAsk.NEXT, "salt apoi reda")
        check(RestoreAsk.merge(RestoreAsk.PLAY, RestoreAsk.PREV) == RestoreAsk.PREV, "reda apoi inapoi")
        check(RestoreAsk.merge(RestoreAsk.NEXT, RestoreAsk.PREV) == RestoreAsk.PREV, "ultimul salt")
        // Valori necunoscute nu schimbă nimic.
        check(RestoreAsk.merge(RestoreAsk.PLAY, 99) == RestoreAsk.PLAY, "necunoscut")
        // Piesa de pornit.
        check(RestoreAsk.playAt(3, 10) == 3, "piesa salvata")
        check(RestoreAsk.playAt(-1, 10) == 0, "nicio piesa aleasa")
        check(RestoreAsk.playAt(12, 10) == 0, "index peste lista")
        check(RestoreAsk.playAt(0, 0) == -1, "lista goala")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
