package app.halovyn.visualizer

object OrderStepsTest {
    @JvmStatic fun main(args: Array<String>) {
        val s = OrderSteps<String>(5)
        var list = listOf("c", "a", "b")
        s.keep(list); list = listOf("a", "b", "c"); s.mark(list)
        s.keep(list); list = listOf("c", "b", "a"); s.mark(list)
        s.keep(list); list = listOf("b", "c", "a"); s.mark(list)
        check(s.size() == 3, "trei ordonari tinute")
        check(s.canUndo(list), "ultima se poate anula")
        list = s.undo(list)!!
        check(list == listOf("c", "b", "a"), "primul pas inapoi")
        check(s.canUndo(list), "al doilea pas ramane valabil")
        list = s.undo(list)!!
        check(list == listOf("a", "b", "c"), "al doilea pas inapoi")
        list = s.undo(list)!!
        check(list == listOf("c", "a", "b"), "ordinea de la inceput")
        check(!s.canUndo(list) && s.undo(list) == null, "nu mai e nimic de anulat")

        val t = OrderSteps<String>(5)
        var l = listOf("b", "a")
        t.keep(l); t.mark(l)
        check(t.size() == 0, "lista deja ordonata nu face pas")
        t.keep(l); l = listOf("a", "b"); t.mark(l)
        l = listOf("a", "b", "x")
        check(!t.canUndo(l), "o piesa adaugata opreste anularea")
        t.keep(l); l = listOf("x", "b", "a"); t.mark(l)
        check(t.size() == 1, "pasul vechi, rupt de lant, se arunca")
        check(t.undo(l) == listOf("a", "b", "x"), "se anuleaza doar pasul nou")

        val d = OrderSteps<Int>(3)
        var n = listOf(0, 1, 2, 3)
        for (k in 1..6) {
            d.keep(n); n = n.drop(1) + n.first(); d.mark(n)
        }
        check(d.size() == 3, "cel mult adancimea ceruta")
        check(OrderSteps.depthFor(96) == 3 && OrderSteps.depthFor(256) == 5 && OrderSteps.depthFor(0) == 5, "adancimea dupa memorie")
        d.clear()
        check(!d.canUndo(n), "golirea la memorie putina")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
