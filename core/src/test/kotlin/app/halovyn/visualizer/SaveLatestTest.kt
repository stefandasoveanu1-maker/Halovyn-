package app.halovyn.visualizer

object SaveLatestTest {
    @JvmStatic fun main(args: Array<String>) {
        val box = SaveLatest<String>()
        check(box.take() == null && !box.waiting(), "gol la inceput")
        check(box.offer("a"), "prima predare programeaza scrierea")
        check(!box.offer("b") && !box.offer("c"), "predarile urmatoare nu mai programeaza")
        check(box.waiting(), "are ceva de scris")
        check(box.take() == "c", "se scrie doar ultima versiune")
        check(box.take() == null && !box.waiting(), "nimic dupa scriere")
        check(box.offer("d"), "dupa scriere se programeaza din nou")
        // O predare venita în timpul scrierii programează încă o scriere, deci nu se pierde.
        check(box.take() == "d", "a doua scriere")
        check(box.offer("e"), "predare in timpul scrierii")
        check(box.take() == "e", "ultima versiune nu se pierde")
        // Programarea scrierii a eșuat (firul nu a pornit): următoarea predare o reprogramează.
        check(box.offer("f"), "predare inainte de esec")
        box.unqueue()
        check(box.waiting(), "versiunea ramane de scris dupa esec")
        check(box.offer("g"), "dupa esec se programeaza din nou")
        check(box.take() == "g", "se scrie ultima versiune dupa esec")
        // Mai multe fire care predau în paralel: la final rămâne ultima valoare scrisă de cineva.
        val many = SaveLatest<Int>()
        var scheduled = 0
        val lock = Any()
        val threads = (1..8).map { t ->
            Thread {
                for (i in 0 until 1000) {
                    if (many.offer(t * 10000 + i)) {
                        synchronized(lock) { scheduled++ }
                    }
                }
            }
        }
        threads.forEach { it.start() }
        threads.forEach { it.join() }
        check(scheduled == 1, "o singura scriere programata fara preluare")
        check(many.take() != null && many.take() == null, "preluare dupa fire")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
