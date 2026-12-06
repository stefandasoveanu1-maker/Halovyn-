package app.halovyn.visualizer

object RestoreGuardTest {
    @JvmStatic fun main(args: Array<String>) {
        val crash = "Halovyn 1.9.0 cod 89\nData: 2026-12-01 10:00:00\nTelefon: Xiaomi 23124RA7EO, Android 15 (API 35)\nFir: main\n\njava.lang.X"
        val hang = "Halovyn 1.9.0 cod 89\nData: 2026-12-01 10:00:00\nTelefon: Xiaomi 23124RA7EO (sapphiren), Android 15 (API 35)\nBlocat"
        check(RestoreGuard.sameDevice(crash, "Xiaomi", "23124RA7EO"), "caderea de pe acelasi telefon ramane")
        check(RestoreGuard.sameDevice(hang, "Xiaomi", "23124RA7EO"), "blocarea de pe acelasi telefon ramane")
        check(!RestoreGuard.sameDevice(crash, "samsung", "SM-A155F"), "caderea altui telefon se ignora")
        check(!RestoreGuard.sameDevice(hang, "Xiaomi", "23124RA7E"), "model cu prefix comun nu se confunda")
        check(!RestoreGuard.sameDevice(crash, "Xiaomi", "23124RA7EO Pro"), "model mai lung nu se confunda")
        check(RestoreGuard.sameDevice("raport fara telefon", "a", "b"), "raport fara rand Telefon ramane")
        check(RestoreGuard.sameDevice("", "a", "b"), "raport gol")
        check(RestoreGuard.sameDevice(null, null, null), "raport null")
        check(RestoreGuard.sameDevice("Telefon:  , Android 7.0", null, null), "producator si model necunoscute")

        check(RestoreGuard.fromBackup(false, true, false), "lista fara setari si fara marcaj vine din backup")
        check(!RestoreGuard.fromBackup(false, true, true), "actualizare: setarile exista")
        check(!RestoreGuard.fromBackup(true, true, false), "marcajul local exista")
        check(!RestoreGuard.fromBackup(false, false, false), "fara lista nimic de facut")

        val keys = listOf("content://media/external/audio/media/12", "file:///sdcard/Music/a.mp3", "content://x/y", "file:///sdcard/Music/b.flac")
        val local: (String) -> Boolean = { it.startsWith("file:") }
        var plan = RestoreGuard.keepLocal(keys, 3, local)
        check(plan.keep.contentEquals(intArrayOf(1, 3)) && plan.index == 1, "piesa aleasa pastrata")
        plan = RestoreGuard.keepLocal(keys, 0, local)
        check(plan.keep.contentEquals(intArrayOf(1, 3)) && plan.index == 0, "piesa aleasa pierduta, prima pastrata")
        plan = RestoreGuard.keepLocal(keys, 2, { false })
        check(plan.keep.isEmpty() && plan.index == -1, "nimic pastrat")
        plan = RestoreGuard.keepLocal(keys, 1, { if (it.startsWith("content")) throw SecurityException("x") else true })
        check(plan.keep.contentEquals(intArrayOf(1, 3)) && plan.index == 0, "SecurityException la verificare nu inchide")
        plan = RestoreGuard.keepLocal(emptyList(), -1, local)
        check(plan.keep.isEmpty() && plan.index == -1, "lista goala")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
