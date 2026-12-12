package app.halovyn.visualizer

object OrderUndoTest {
    @JvmStatic fun main(args: Array<String>) {
        val before = listOf("a", "b", "c", "b")
        val sorted = listOf("a", "b", "b", "c")
        val back = OrderUndo.map(before, sorted)
        check(back != null && back.toList() == listOf(0, 1, 3, 2), "ordinea veche se reface, cu piesele repetate o singura data")
        check(OrderUndo.map(before, listOf("a", "b", "c")) == null, "o piesa stearsa opreste anularea")
        check(OrderUndo.map(before, listOf("a", "b", "c", "d")) == null, "o piesa schimbata opreste anularea")
        check(OrderUndo.map(before, listOf("a", "c", "c", "b")) == null, "repetarile trebuie sa se potriveasca")
        check(OrderUndo.map(emptyList<String>(), emptyList<String>()) == null, "lista goala nu are ce anula")
        val same = OrderUndo.map(listOf("x", "y"), listOf("y", "x"))
        check(same != null && same.toList() == listOf(1, 0), "inversarea se anuleaza")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
