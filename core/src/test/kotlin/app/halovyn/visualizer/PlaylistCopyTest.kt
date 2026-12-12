package app.halovyn.visualizer

object PlaylistCopyTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val names = listOf("Rock", "Seara", "Drum lung", "Rock 2")
        check(PlaylistCopy.decide(names, "Rock", "Rock nou") == PlaylistCopy.OK, "nume nou liber")
        check(PlaylistCopy.decide(names, "Rock", "  Rock nou  ") == PlaylistCopy.OK, "spațiile se taie")
        check(PlaylistCopy.decide(names, "Rock", "Rock") == PlaylistCopy.TAKEN, "numele originalului")
        check(PlaylistCopy.decide(names, "Rock", " Seara ") == PlaylistCopy.TAKEN, "numele altui playlist")
        check(PlaylistCopy.decide(names, "Jazz", "Blues") == PlaylistCopy.MISSING, "original șters între timp")
        check(PlaylistCopy.decide(names, null, "Blues") == PlaylistCopy.MISSING, "fără original")
        check(PlaylistCopy.decide(names, "Rock", "") == PlaylistCopy.BAD, "nume gol")
        check(PlaylistCopy.decide(names, "Rock", "a_b") == PlaylistCopy.BAD, "semn nepermis")
        check(PlaylistCopy.decide(names, "Rock", null) == PlaylistCopy.BAD, "null")
        check(PlaylistCopy.decide(names, "Rock", "x".repeat(FormCheck.LIST + 1)) == PlaylistCopy.BAD, "prea lung")
        val full = (1..PlaylistCopy.MAX).map { "Lista " + it }
        check(PlaylistCopy.decide(full, "Lista 1", "Altă listă") == PlaylistCopy.FULL, "limita de playlisturi")
        check(PlaylistCopy.decide(full.dropLast(1), "Lista 1", "Altă listă") == PlaylistCopy.OK, "sub limită")
        check(PlaylistCopy.suggest(names, "Seara") == "Seara 2", "prima copie")
        check(PlaylistCopy.suggest(names, "Rock") == "Rock 3", "sare peste numele luat")
        check(PlaylistCopy.suggest(names, "Rock 2") == "Rock 3", "copia unei copii")
        val long = "a".repeat(FormCheck.LIST)
        val longCopy = PlaylistCopy.suggest(listOf(long), long)
        check(longCopy.length <= FormCheck.LIST && longCopy.endsWith(" 2"), "nume lung tăiat")
        check(PlaylistCopy.decide(listOf(long), long, longCopy) == PlaylistCopy.OK, "propunerea e validă")
        check(PlaylistCopy.suggest(listOf("a_b"), "a_b") == "a_b", "nume vechi nevalid rămâne")
        for (name in names) {
            val proposed = PlaylistCopy.suggest(names, name)
            check(PlaylistCopy.decide(names, name, proposed) == PlaylistCopy.OK, "propunere liberă: " + name)
        }
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("duplicare playlist ok")
    }
}
