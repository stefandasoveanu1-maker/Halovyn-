package app.halovyn.visualizer

object QueueRestoreTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        var a = QueueRestore.plan(listOf("a", "b", "c"), 1, emptyList(), -1)
        check(a.extra.isEmpty() && a.index == 1, "doar lista salvata")
        var b = QueueRestore.plan(listOf("a", "b"), 5, emptyList(), -1)
        check(b.index == 1, "index salvat prea mare")
        var c = QueueRestore.plan(emptyList(), -1, emptyList(), -1)
        check(c.extra.isEmpty() && c.index == -1, "nimic salvat")
        var d = QueueRestore.plan(listOf("a", "b"), 0, listOf("x"), 0)
        check(d.extra.contentEquals(intArrayOf(0)) && d.index == 2, "piesa deschisa intre timp ramane aleasa")
        var e = QueueRestore.plan(listOf("a", "b"), 0, listOf("b", "x", "x"), 0)
        check(e.extra.contentEquals(intArrayOf(1)) && e.index == 1, "fara dubluri, piesa aleasa era deja salvata")
        var f = QueueRestore.plan(listOf("a"), 0, listOf("x", "y"), 1)
        check(f.extra.contentEquals(intArrayOf(0, 1)) && f.index == 2, "pozitia in piesele noi")
        var g = QueueRestore.plan(emptyList(), -1, listOf("x"), 0)
        check(g.extra.contentEquals(intArrayOf(0)) && g.index == 0, "fara lista salvata")
        var h = QueueRestore.plan(listOf("a", "a", "b"), 2, emptyList(), -1)
        check(h.index == 2, "dubluri vechi pastrate ca atare")
        var i = QueueRestore.plan(listOf("a"), -7, emptyList(), -1)
        check(i.index == -1, "index negativ")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("restaurare lista ok")
    }
}
