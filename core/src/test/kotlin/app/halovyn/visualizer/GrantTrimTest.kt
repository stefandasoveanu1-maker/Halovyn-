package app.halovyn.visualizer

object GrantTrimTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    private fun uris(n: Int): List<String> = (0 until n).map { "content://x/$it" }

    @JvmStatic fun main(args: Array<String>) {
        check(GrantTrim.cap(24) == 128 && GrantTrim.cap(29) == 128, "limita Android 7-10")
        check(GrantTrim.cap(30) == 512 && GrantTrim.cap(37) == 512, "limita Android 11+")

        // Loc destul: nu se eliberează nimic.
        val few = uris(10)
        check(GrantTrim.release(few, few.map { 0L }, emptySet(), 5, 128).isEmpty(), "loc destul")
        check(GrantTrim.release(emptyList(), emptyList(), emptySet(), 500, 128).isEmpty(), "nimic tinut")

        // Plin: se eliberează cele mai vechi nefolosite, niciodată cele din listă.
        val full = uris(128)
        val ages = (0 until 128).map { (1000 - it).toLong() } // ultima e cea mai veche
        val keep = HashSet(full.subList(100, 128))
        val out = GrantTrim.release(full, ages, keep, 1, 128)
        check(out.isNotEmpty(), "plin elibereaza")
        check(out.none { keep.contains(it) }, "nu elibereaza ce e folosit")
        check(out.first() == "content://x/99", "cele mai vechi intai")
        check(out.size == 1 + 128 + GrantTrim.SPARE - 128 + GrantTrim.SPARE, "cat trebuie plus rezerva")
        check(full.size - out.size + 1 <= 128 - GrantTrim.SPARE, "dupa eliberare incap cele noi")

        // Totul e folosit: nu se eliberează nimic (sistemul decide singur).
        check(GrantTrim.release(full, ages, HashSet(full), 50, 128).isEmpty(), "totul folosit")

        // Mai puține nefolosite decât trebuie: le eliberăm doar pe acelea.
        val keepMost = HashSet(full.subList(3, 128))
        check(GrantTrim.release(full, ages, keepMost, 40, 128).size == 3, "doar cele nefolosite")

        // Date ciudate: vârste lipsă, număr negativ, limită zero.
        check(GrantTrim.release(full, emptyList(), emptySet(), -5, 128).size == GrantTrim.SPARE * 2, "varste lipsa")
        check(GrantTrim.release(full, ages, emptySet(), 1, 0).isEmpty(), "limita zero")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("permisiuni ok")
    }
}
