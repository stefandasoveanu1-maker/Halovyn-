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

        // Ștergerile și mutările de mână, în aceeași stivă cu ordonările.
        val e = OrderSteps<String>(5)
        var q = listOf("c", "a", "b", "d")
        var names = listOf("C", "A", "B", "D")
        e.keep(q); q = listOf("a", "b", "c", "d"); names = listOf("A", "B", "C", "D"); e.mark(q)
        e.keepEdit(q, names); q = listOf("a", "c", "d"); names = listOf("A", "C", "D"); e.mark(q)
        check(e.size() == 2 && e.topIsEdit(), "stergerea de mana intra peste ordonare")
        e.keepEdit(q, names); q = listOf("d", "a", "c"); names = listOf("D", "A", "C"); e.mark(q)
        check(e.size() == 3 && e.canUndo(q), "mutarea de mana se poate anula")
        val m = e.undoStep(q)!!
        check(m.before == listOf("a", "c", "d") && m.labels == listOf("A", "C", "D"), "mutarea anulata")
        q = m.before
        val r = e.undoStep(q)!!
        check(r.before == listOf("a", "b", "c", "d"), "piesa stearsa revine la locul ei")
        val renamed = OrderSteps.labelsFor(r.before, r.labels!!, q, listOf("A2", "C", "D"))!!
        check(renamed == listOf("A2", "B", "C", "D"), "numele de acum raman, cel sters vine din pas")
        q = r.before
        check(!e.topIsEdit() && e.undo(q) == listOf("c", "a", "b", "d"), "apoi ordonarea de dinainte")
        check(e.size() == 0, "stiva golita")

        val f = OrderSteps<String>(5)
        var w = listOf("x", "y")
        f.keepEdit(w, listOf("X")); w = listOf("y"); f.mark(w)
        check(f.size() == 0, "numele nepotrivite nu fac pas")
        f.keepEdit(w, listOf("Y")); f.mark(w)
        check(f.size() == 0, "nicio schimbare, niciun pas")
        f.keepEdit(w, listOf("Y")); w = emptyList(); f.mark(w)
        check(f.canUndo(w) && f.undo(w) == listOf("y"), "lista golita de stergere revine")
        val dup = OrderSteps.labelsFor(listOf("a", "a", "b"), listOf("1", "2", "3"), listOf("a"), listOf("N"))!!
        check(dup == listOf("N", "2", "3"), "piesele repetate se iau in ordine")
        check(OrderSteps.labelsFor(listOf("a"), emptyList(), listOf("a"), listOf("A")) == null, "nume lipsa")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
