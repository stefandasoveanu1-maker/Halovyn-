package app.halovyn.visualizer

object TongueWordsTest {
    @JvmStatic fun main(args: Array<String>) {
        val cache = TongueWords(2)
        val wanted = intArrayOf(1, 2)
        val load = { code: String, res: IntArray -> Array<String?>(res.size) { i -> code + res[i] } }
        check(cache.line("de", 1, wanted, load) == "de1", "prima citire")
        check(cache.line("de", 2, wanted, load) == "de2" && cache.loads() == 1, "al doilea text vine din aceeasi citire")
        check(cache.line("de", 1, wanted, load) == "de1" && cache.loads() == 1, "fara recitire")
        check(cache.line("en", 1, wanted, load) == "en1" && cache.loads() == 2, "alta limba")
        // „de” e folosită din nou, deci la a treia limbă iese „en” (cea mai veche folosită).
        cache.line("de", 2, wanted, load)
        check(cache.line("fr", 1, wanted, load) == "fr1" && cache.size() == 2, "limita de limbi")
        check(cache.line("de", 1, wanted, load) == "de1" && cache.loads() == 3, "de ramane")
        check(cache.line("en", 1, wanted, load) == "en1" && cache.loads() == 4, "en a iesit si se citeste iar")
        // Un text cerut în afara listei se citește împreună cu ea.
        check(cache.line("it", 9, wanted, load) == "it9" && cache.line("it", 2, wanted, load) == "it2" && cache.loads() == 5, "text in plus")
        // Erori la citire: nu cade, întoarce null și încearcă din nou data viitoare.
        val broken = { code: String, res: IntArray -> throw IllegalStateException("resurse") }
        check(cache.line("ja", 1, wanted, broken) == null, "eroare la citire")
        check(cache.line("ja", 1, wanted, { c: String, r: IntArray -> null }) == null, "citire goala")
        check(cache.line("ja", 1, wanted, { c: String, r: IntArray -> arrayOf<String?>("x") }) == null, "citire incompleta")
        check(cache.line("ja", 1, wanted, load) == "ja1", "reincercare reusita")
        cache.clear()
        check(cache.size() == 0 && cache.line("de", 1, wanted, load) == "de1", "golire")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
