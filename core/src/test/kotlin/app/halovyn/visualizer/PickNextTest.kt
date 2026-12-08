package app.halovyn.visualizer

// „Redă după piesa curentă” se termină mereu și pune piesele bifate imediat după cea curentă.
object PickNextTest {
    @JvmStatic fun main(args: Array<String>) {
        val keys = listOf("a", "b", "c", "d", "e", "f")
        // Piesa curentă e „b”; bifate: „e” și „d” (și „b”, care rămâne pe loc).
        val plan = PickNext.plan(keys, setOf("e", "d", "b"), 1)!!
        check(apply(keys, plan.order) == listOf("a", "b", "d", "e", "c", "f"), "bifatele vin dupa cea curenta, in ordinea din lista")
        check(plan.index == 1, "piesa curenta ramane pe loc")
        // Bifate înaintea piesei curente: piesa curentă urcă.
        val before = PickNext.plan(keys, setOf("a", "f"), 3)!!
        check(apply(keys, before.order) == listOf("b", "c", "d", "a", "f", "e"), "bifate si inainte si dupa")
        check(before.index == 2, "piesa curenta urca un loc")
        check(apply(keys, before.order)[before.index] == "d", "indexul arata tot piesa curenta")
        // Deja la locul lor sau nimic de mutat: nicio schimbare (fără salvări inutile).
        check(PickNext.plan(keys, setOf("c", "d"), 1) == null, "deja dupa piesa curenta")
        check(PickNext.plan(keys, setOf("b"), 1) == null, "doar piesa curenta bifata")
        check(PickNext.plan(keys, emptySet(), 1) == null, "nimic bifat")
        check(PickNext.plan(keys, setOf("x"), 1) == null, "cheie care nu e in lista")
        check(PickNext.plan(keys, setOf("a"), -1) == null, "nicio piesa curenta")
        check(PickNext.plan(keys, setOf("a"), 6) == null, "index in afara listei")
        check(PickNext.plan(emptyList(), setOf("a"), 0) == null, "lista goala")
        // Ultima piesă e cea curentă: bifatele ajung la sfârșit.
        val last = PickNext.plan(keys, setOf("a", "c"), 5)!!
        check(apply(keys, last.order) == listOf("b", "d", "e", "f", "a", "c"), "dupa ultima piesa")
        check(last.index == 3, "ultima piesa curenta")
        // O listă mare cu toate piesele bifate: se termină și e o permutare.
        val big = (0 until 5000).map { "p" + it }
        val all = PickNext.plan(big, HashSet(big), 2500)!!
        check(all.order.toSet().size == big.size, "permutare completa")
        check(all.index == 0, "piesa curenta ajunge prima")
        // Piesa pregătită în fundal se găsește după cheie, chiar dacă lista s-a schimbat.
        check(PickNext.locate(keys, 2, "c") == 2, "locul stiut")
        check(PickNext.locate(keys, 0, "c") == 2, "lista s-a mutat")
        check(PickNext.locate(keys, 9, "f") == 5, "indicele vechi e in afara listei")
        check(PickNext.locate(keys, 2, "z") == -1, "piesa scoasa din lista")
        check(PickNext.locate(keys, 2, null) == -1, "fara cheie")
    }

    @JvmStatic private fun apply(keys: List<String>, order: IntArray): List<String> {
        return order.map { keys[it] }
    }

    @JvmStatic private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw IllegalStateException(what)
        }
    }
}
