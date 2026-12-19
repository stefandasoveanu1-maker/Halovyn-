package app.halovyn.visualizer

object TrackFactsTest {
    private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw AssertionError("informațiile pieselor: " + what)
        }
    }
    @JvmStatic fun main(args: Array<String>) {
        check(TrackFacts.number("3") == 3 && TrackFacts.number(" 03/12 ") == 3 && TrackFacts.number("x") == 0 && TrackFacts.number(null) == 0 && TrackFacts.number("0") == 0, "numărul piesei")
        val map = LinkedHashMap<String, TrackFacts.Facts>()
        map["content://m/1"] = TrackFacts.Facts(185000L, 2, "Albă\tNeagră")
        map["content://m/2"] = TrackFacts.Facts(0L, 0, "")
        val back = TrackFacts.parse(TrackFacts.write(map))
        check(back.size == 2 && back["content://m/1"]!!.album == "Albă Neagră" && back["content://m/1"]!!.number == 2 && back["content://m/1"]!!.durationMs == 185000L, "citește ce scrie")
        check(back["content://m/2"]!!.durationMs == 0L && back["content://m/2"]!!.album.isEmpty(), "piesele ilizibile rămân în cache, fără informații")
        val bad = TrackFacts.parse("x\t1\tA\tk\n5\t1\tA\t\n7\t1\tA\tk\n9\t2\tB\tk\nrând\n")
        check(bad.size == 1 && bad["k"]!!.durationMs == 9L && bad["k"]!!.album == "B", "rândurile stricate se sar, ultimul rând câștigă")
        check(TrackFacts.parse(null).isEmpty() && TrackFacts.parse("").isEmpty(), "gol")
        val big = LinkedHashMap<String, TrackFacts.Facts>()
        for (i in 0 until TrackFacts.CAP + 5) big["k" + i] = TrackFacts.Facts(1L, 0, "")
        TrackFacts.trim(big)
        check(big.size == TrackFacts.CAP && !big.containsKey("k0") && big.containsKey("k" + (TrackFacts.CAP + 4)), "limita scoate cele mai vechi")

        val keys = listOf("a", "b", "c", "d", "e")
        val names = listOf("Zeta", "Alfa", "Beta", "Gama", "Delta")
        val facts = HashMap<String, TrackFacts.Facts>()
        facts["a"] = TrackFacts.Facts(300L, 2, "Vara")
        facts["b"] = TrackFacts.Facts(100L, 0, "vara")
        facts["c"] = TrackFacts.Facts(100L, 1, "Vara")
        facts["d"] = TrackFacts.Facts(0L, 0, "")
        // "e" lipsește: adăugată după citire.
        val byTime = TrackFacts.order(keys, names, facts, TrackFacts.BY_DURATION)
        check(byTime.toList() == listOf(1, 2, 0, 3, 4), "după durată, egalitatea după nume, necunoscutele la sfârșit: " + byTime.toList())
        val byAlbum = TrackFacts.order(keys, names, facts, TrackFacts.BY_ALBUM)
        check(byAlbum.toList() == listOf(2, 0, 1, 3, 4), "după album și număr, fără număr după cele numerotate: " + byAlbum.toList())
        facts["d"] = TrackFacts.Facts(50L, 1, "Iarna")
        check(TrackFacts.order(keys, names, facts, TrackFacts.BY_ALBUM).toList() == listOf(3, 2, 0, 1, 4), "albumele în ordine alfabetică")
        check(TrackFacts.order(emptyList(), emptyList(), facts, TrackFacts.BY_ALBUM).isEmpty(), "lista goală")
        // Aceeași piesă de două ori în Listă: ambele locuri rămân, una după alta.
        val twice = TrackFacts.order(listOf("a", "b", "a"), listOf("Zeta", "Alfa", "Zeta"), facts, TrackFacts.BY_DURATION)
        check(twice.toList() == listOf(1, 0, 2), "piesele repetate: " + twice.toList())

        // Data: rândurile vechi (codul 99, fără dată) se citesc cu data necitită; cele noi o păstrează.
        val old = TrackFacts.parse("185000\t2\tVara\tcontent://m/1\n")
        check(old["content://m/1"]!!.dateMs == TrackFacts.DATE_UNREAD && old["content://m/1"]!!.album == "Vara", "rândul vechi fără dată")
        val dated = LinkedHashMap<String, TrackFacts.Facts>()
        dated["x"] = TrackFacts.Facts(1L, 0, "", 1700000000000L)
        dated["y"] = TrackFacts.Facts(1L, 0, "", 0L)
        dated["z"] = TrackFacts.Facts(1L, 0, "")
        val again = TrackFacts.parse(TrackFacts.write(dated))
        check(again["x"]!!.dateMs == 1700000000000L && again["y"]!!.dateMs == 0L && again["z"]!!.dateMs == TrackFacts.DATE_UNREAD, "data se scrie și se citește")
        check(TrackFacts.parse("1\t0\tA\tk\tstricat\n")["k"]!!.dateMs == TrackFacts.DATE_UNREAD, "data stricată rămâne de citit")
        check(TrackFacts.parse("1\t0\tA\tk\t-7\n")["k"]!!.dateMs == TrackFacts.DATE_UNREAD, "data negativă rămâne de citit")
        val when_ = HashMap<String, TrackFacts.Facts>()
        when_["a"] = TrackFacts.Facts(0L, 0, "", 100L)
        when_["b"] = TrackFacts.Facts(0L, 0, "", 300L)
        when_["c"] = TrackFacts.Facts(0L, 0, "", 300L)
        when_["d"] = TrackFacts.Facts(0L, 0, "", 0L)
        // "e" lipsește.
        val byDate = TrackFacts.order(keys, names, when_, TrackFacts.BY_DATE)
        check(byDate.toList() == listOf(1, 2, 0, 3, 4), "după dată, cele mai noi întâi, egalitatea după nume, necunoscutele la sfârșit: " + byDate.toList())
        check(!TrackFacts.has(null, TrackFacts.BY_DATE) && !TrackFacts.has(TrackFacts.Facts(5L, 1, "A"), TrackFacts.BY_DATE) && TrackFacts.has(TrackFacts.Facts(0L, 0, "", 1L), TrackFacts.BY_DATE), "has după dată")
    }
}
