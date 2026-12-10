package app.halovyn.visualizer

object ListStoreTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(ListStore.FILE == "halovyn_lists", "numele fisierului (exclus din backup)")
        check(ListStore.KEYS.toSet() == setOf("favs", "kept", "keptNames", "lists"), "cheile mutate")

        // Prima pornire după actualizare: totul e în fișierul vechi.
        val old = setOf("favs", "kept", "keptNames", "lists", "mode", "color")
        check(ListStore.toCopy({ old.contains(it) }, { false }) == listOf("favs", "kept", "keptNames", "lists"), "copiaza tot")
        check(ListStore.toDrop({ old.contains(it) }, { true }) == listOf("favs", "kept", "keptNames", "lists"), "sterge doar cheile mutate")
        // Copiate acum, dar încă neconfirmate pe disc: nu se șterg din fișierul vechi.
        check(ListStore.toDrop({ old.contains(it) }, { false }).isEmpty(), "nu sterge inainte de confirmarea pe disc")

        // Migrare întreruptă după copiere: nimic de copiat, rămâne doar ștergerea din cel vechi.
        check(ListStore.toCopy({ old.contains(it) }, { true }).isEmpty(), "nu suprascrie fisierul nou")
        check(ListStore.toDrop({ old.contains(it) }, { true }).size == 4, "termina stergerea")
        // Scrierea „favs” în fișierul nou a eșuat (memorie plină): rămâne în cel vechi, restul se șterge.
        check(ListStore.toDrop({ old.contains(it) }, { it != "favs" }) == listOf("kept", "keptNames", "lists"), "pastreaza cheia nescrisa")

        // Favorit schimbat între timp (scris deja în fișierul nou): nu e înlocuit cu valoarea veche.
        val fresh = setOf("favs")
        check(ListStore.toCopy({ old.contains(it) }, { fresh.contains(it) }) == listOf("kept", "keptNames", "lists"), "pastreaza valoarea noua")

        // Instalare nouă sau migrare încheiată: nimic de făcut.
        check(ListStore.toCopy({ false }, { false }).isEmpty() && ListStore.toDrop({ false }, { true }).isEmpty(), "nimic de mutat")

        // Citirea: fișierul nou are întâietate.
        check(ListStore.pick(true, { "nou" }, { "vechi" }) == "nou", "citeste din nou")
        check(ListStore.pick(false, { "nou" }, { "vechi" }) == "vechi", "citeste din vechi pana la migrare")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("liste separate ok")
    }
}
