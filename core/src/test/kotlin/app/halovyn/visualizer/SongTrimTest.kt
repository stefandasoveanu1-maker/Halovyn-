package app.halovyn.visualizer

object SongTrimTest {
    @JvmStatic fun main(args: Array<String>) {
        val mb = SongTrim.MB
        check(SongTrim.budget(0L, 0L) == SongTrim.MIN_BUDGET, "buget minim cand nu e loc")
        check(SongTrim.budget(100000L * mb, 0L) == SongTrim.MAX_BUDGET, "buget maxim pe telefoane mari")
        check(SongTrim.budget(4000L * mb, 1000L * mb) == 1000L * mb, "o cincime din spatiu")
        check(SongTrim.budget(-5L, -5L) == SongTrim.MIN_BUDGET, "valori negative")
        check(!SongTrim.roomFor(0L, 10L * mb), "fara loc nu se copiaza")
        check(!SongTrim.roomFor(SongTrim.RESERVE + 5L * mb, 10L * mb), "pastreaza rezerva")
        check(SongTrim.roomFor(SongTrim.RESERVE + 20L * mb, 10L * mb), "e loc")
        check(SongTrim.roomFor(SongTrim.RESERVE, -1L), "marime necunoscuta")

        val now = 10L * 60L * 60L * 1000L
        val names = arrayOf<String?>("a.mp3", "b.flac", "c.mp3", "d.mp3.part", "e.mp3.part", null)
        val sizes = longArrayOf(100L, 100L, 100L, 50L, 50L, 999L)
        val times = longArrayOf(3000L, 1000L, 2000L, 0L, now - 1000L, 0L)
        // În buget: se șterge doar restul „.part” vechi; cel recent poate fi o copiere în curs.
        val calm = SongTrim.victims(names, sizes, times, null, 100000L, now)
        check(calm.size == 1 && calm[0] == 3, "doar part vechi")
        // Peste buget: cele mai vechi întâi, fără piesa curentă.
        val tight = SongTrim.victims(names, sizes, times, "b.flac", 1250L, now)
        check(tight.toList() == listOf(3, 2), "lru fara piesa curenta: " + tight.toList())
        val all = SongTrim.victims(names, sizes, times, "a.mp3", 0L, now)
        check(all.toList() == listOf(3, 1, 2), "pastreaza mereu piesa curenta: " + all.toList())
        check(SongTrim.victims(arrayOf(), LongArray(0), LongArray(0), null, 0L, now).isEmpty(), "director gol")
        check(SongTrim.victims(names, LongArray(2), times, null, 0L, now).size <= 2, "tablouri inegale")

        val p1 = SongTrim.partName("a.mp3", 42, 1L)
        val p2 = SongTrim.partName("a.mp3", 42, 2L)
        check(p1 != p2, "copieri diferite, fisiere diferite")
        check(p1.endsWith(".part") && p1.startsWith("a.mp3."), "nume part: " + p1)
        check(SongTrim.partName("a.mp3", -1, -1L).endsWith(".part"), "valori negative la part")
        // O copiere în curs (recentă) nu se șterge, chiar cu nume unic.
        val live = SongTrim.victims(arrayOf<String?>(p1, "b.mp3"), longArrayOf(500L, 100L), longArrayOf(now - 1000L, 0L), "c.mp3", 0L, now)
        check(live.toList() == listOf(1), "part in curs pastrat: " + live.toList())
        check(SongName.file("content://a") != SongName.file("content://b"), "nume diferite")
        check(SongName.file("content://a") == SongName.file("content://a"), "nume stabil")
        // Aceste două șiruri au același hashCode() pe 32 de biți.
        check("Aa".hashCode() == "BB".hashCode(), "premisa coliziunii")
        check(SongName.file("Aa") != SongName.file("BB"), "fara coliziune pe 32 de biti")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
