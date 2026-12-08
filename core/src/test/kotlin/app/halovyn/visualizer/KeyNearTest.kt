package app.halovyn.visualizer

object KeyNearTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    private fun near(list: List<String>, key: String?, hint: Int): Int {
        return KeyNear.find(key, hint, list.size) { at -> if (at >= 0 && at < list.size) list[at] else "" }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(near(listOf("a", "b", "c"), "b", 1) == 1, "piesa la locul asteptat")
        check(near(listOf("b", "a", "c"), "a", 0) == 1, "piesa mutata in sus")
        check(near(listOf("a", "c", "b"), "b", 1) == 2, "piesa mutata in jos")
        check(near(listOf("a", "c"), "b", 1) == -1, "piesa stearsa")
        check(near(listOf("x", "b", "y", "y", "b"), "b", 3) == 4, "dublura cea mai apropiata")
        check(near(listOf("a", "b"), "a", -1) == 0, "loc asteptat sub inceputul listei")
        check(near(listOf("a", "b"), "b", 9) == 1, "loc asteptat dupa sfarsitul listei")
        check(near(emptyList(), "a", 0) == -1, "lista goala")
        check(near(listOf("a"), "", 0) == -1, "cheie goala")
        check(near(listOf("a"), null, 0) == -1, "fara cheie")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("cautare piesa dupa cheie ok")
    }
}
