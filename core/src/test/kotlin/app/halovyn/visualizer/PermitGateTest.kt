package app.halovyn.visualizer

object PermitGateTest {
    @JvmStatic fun main(args: Array<String>) {
        check(!PermitGate.blocked(35, false, false, false, true), "cerere anulata nu e refuz")
        check(!PermitGate.blocked(35, true, true, false, true), "acordata")
        check(!PermitGate.blocked(35, true, false, true, true), "se mai poate intreba")
        check(!PermitGate.blocked(35, true, false, false, false), "Android 11+: primul raspuns sau fereastra inchisa")
        check(PermitGate.blocked(35, true, false, false, true), "Android 11+: al doilea refuz")
        check(PermitGate.blocked(30, true, false, false, true), "Android 11 exact")
        check(!PermitGate.blocked(30, true, false, false, false), "Android 11 fereastra inchisa")
        check(PermitGate.blocked(24, true, false, false, false), "Android 7.0: Nu mai intreba bifat")
        check(PermitGate.blocked(29, true, false, false, false), "Android 10: Nu mai intreba bifat")
        check(!PermitGate.blocked(24, true, false, true, false), "Android 7.0: primul refuz")
        check(PermitGate.blocked(37, true, false, false, true), "Android 17")
        check(PermitGate.key("android.permission.RECORD_AUDIO") == "denied_RECORD_AUDIO", "cheie microfon")
        check(PermitGate.key("android.permission.READ_MEDIA_AUDIO") == "denied_READ_MEDIA_AUDIO", "cheie muzica")
        check(PermitGate.key(null) == "denied_", "cheie null")
        check(PermitGate.key("X") == "denied_X", "cheie fara punct")
        check(!PermitGate.askNow(false, false), "la deschidere nu se cere singura")
        check(PermitGate.askNow(true, false), "omul a pornit optiunea: se cere")
        check(!PermitGate.askNow(true, true), "deja acordata: nu se cere")
        check(!PermitGate.askNow(false, true), "deja acordata la deschidere")
        check(PermitGate.cancelled(0), "raspuns gol = anulata")
        check(PermitGate.unreachable(1).size == 1 && PermitGate.unreachable(1)[0] == PermitGate.DENIED, "fara fereastra = refuz")
        check(!PermitGate.cancelled(PermitGate.unreachable(0).size), "fara fereastra nu e anulare")
        check(PermitGate.unreachable(2).all { it == PermitGate.DENIED }, "toate refuzate")
        check(PermitGate.cancelled(-1), "numar negativ = anulata")
        check(!PermitGate.cancelled(1), "un raspuns = nu e anulata")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
