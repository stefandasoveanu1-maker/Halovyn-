package app.halovyn.visualizer

object PlaylistOrderTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val names = listOf("rock", "Zi", "acasă", "Bune")
        val saved = listOf(5L, 1L, 9L, 3L)
        check(PlaylistOrder.sort(names, saved, PlaylistOrder.BY_NAME) == listOf("acasă", "Bune", "rock", "Zi"), "după nume, fără majuscule")
        check(PlaylistOrder.sort(names, saved, PlaylistOrder.NEWEST) == listOf("acasă", "rock", "Bune", "Zi"), "cele mai noi întâi")
        // „vechi1” și „vechi2” sunt din versiunile fără oră; „vechi2” e scris mai târziu în fișier, deci mai nou.
        check(PlaylistOrder.sort(listOf("vechi1", "vechi2", "nou"), listOf(0L, 0L, 7L), PlaylistOrder.NEWEST) == listOf("nou", "vechi2", "vechi1"), "cele fără oră vin după, cele mai noi din fișier întâi")
        check(PlaylistOrder.sort(listOf("a", "b", "c"), listOf(-4L), PlaylistOrder.NEWEST) == listOf("c", "b", "a"), "ore lipsă sau negative")
        check(PlaylistOrder.sort(emptyList(), emptyList(), PlaylistOrder.NEWEST).isEmpty(), "fără playlisturi")
        check(PlaylistOrder.sort(listOf("B", "a"), listOf(2L, 1L), 99) == listOf("a", "B"), "ordine stricată în setări = după nume")
        check(PlaylistOrder.valid(7) == PlaylistOrder.BY_NAME && PlaylistOrder.valid(-1) == PlaylistOrder.BY_NAME, "valori invalide")
        check(PlaylistOrder.next(PlaylistOrder.BY_NAME) == PlaylistOrder.NEWEST && PlaylistOrder.next(PlaylistOrder.NEWEST) == PlaylistOrder.BY_NAME, "comutare")
        check(PlaylistOrder.next(42) == PlaylistOrder.NEWEST, "din valoare stricată, comutarea pornește de la după nume")
        check(PlaylistOrder.sortedTimes(names, saved, PlaylistOrder.BY_NAME).toList() == listOf(9L, 3L, 5L, 1L), "orele urmează ordinea după nume")
        check(PlaylistOrder.sortedTimes(names, saved, PlaylistOrder.NEWEST).toList() == listOf(9L, 5L, 3L, 1L), "orele urmează cele mai noi întâi")
        check(PlaylistOrder.sortedTimes(listOf("a", "b"), listOf(-3L), PlaylistOrder.BY_NAME).toList() == listOf(0L, 0L), "ore lipsă sau negative = necunoscute")
        check(PlaylistOrder.sortedCounts(names, saved, listOf(4, 0, 7, 2), PlaylistOrder.BY_NAME).toList() == listOf(7, 2, 4, 0), "numărul de piese urmează ordinea după nume")
        check(PlaylistOrder.sortedCounts(names, saved, listOf(4, 0, 7, 2), PlaylistOrder.NEWEST).toList() == listOf(7, 4, 2, 0), "numărul de piese urmează cele mai noi întâi")
        check(PlaylistOrder.sortedCounts(listOf("a", "b"), listOf(1L, 2L), listOf(-5), PlaylistOrder.BY_NAME).toList() == listOf(0, 0), "numere lipsă sau negative = 0")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("ordinea playlisturilor ok")
    }
}
