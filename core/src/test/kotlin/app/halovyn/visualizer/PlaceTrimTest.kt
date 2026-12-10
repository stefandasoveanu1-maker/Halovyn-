package app.halovyn.visualizer

object PlaceTrimTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        var few = listOf("pos:a", "pos:b", "theme", "mark:c")
        check(PlaceTrim.drop(few, emptySet(), 3).isEmpty(), "sub limita nu se sterge nimic")
        var many = listOf("pos:a", "pos:b", "pos:c", "pos:d", "theme", "mark:x", "bands")
        var out = PlaceTrim.drop(many, setOf("a", "c"), 3)
        check(out.size == 2 && out.contains("pos:b") && out.contains("pos:d"), "se sterg doar piesele scoase din lista")
        check(!out.contains("theme") && !out.contains("mark:x") && !out.contains("bands"), "alte setari raman")
        var all = PlaceTrim.drop(many, setOf("a", "b", "c", "d"), 3)
        check(all.isEmpty(), "piesele din lista isi pastreaza pozitia")
        var big = ArrayList<String>()
        for (i in 0 until PlaceTrim.MAX + 1) {
            big.add("pos:t" + i)
        }
        check(PlaceTrim.drop(big, emptySet()).size == PlaceTrim.MAX + 1, "peste limita implicita")
        check(PlaceTrim.drop(big.subList(0, PlaceTrim.MAX), emptySet()).isEmpty(), "la limita implicita")
        var marks = listOf("mark:a", "mark:b", "mark:c", "mark:d", "loopA:b", "loopB:b", "pos:b")
        var cut = PlaceTrim.drop(marks, setOf("a"), 3)
        check(cut.size == 3 && cut.contains("mark:b") && cut.contains("mark:d") && !cut.contains("mark:a"), "semnele au limita lor")
        check(!cut.contains("loopA:b") && !cut.contains("loopB:b") && !cut.contains("pos:b"), "felurile sub limita raman")
        var stale = PlaceTrim.stale(listOf("pos:a", "pos:b", "mark:b", "loopA:b", "loopB:a", "theme", "bands"), setOf("a"))
        check(stale.size == 3 && stale.containsAll(listOf("pos:b", "mark:b", "loopA:b")), "curatarea manuala ia toate felurile")
        check(!stale.contains("theme") && !stale.contains("loopB:a"), "curatarea manuala pastreaza restul")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("pozitii salvate ok")
    }
}
