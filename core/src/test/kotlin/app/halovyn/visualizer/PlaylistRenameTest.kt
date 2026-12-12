package app.halovyn.visualizer

object PlaylistRenameTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val names = listOf("Rock", "Seara", "Drum lung")
        check(PlaylistRename.decide(names, "Rock", "Rock vechi") == PlaylistRename.OK, "nume nou liber")
        check(PlaylistRename.decide(names, "Rock", "  Rock nou  ") == PlaylistRename.OK, "spațiile se taie")
        check(PlaylistRename.decide(names, "Rock", "Rock") == PlaylistRename.SAME, "același nume")
        check(PlaylistRename.decide(names, "Rock", " Rock ") == PlaylistRename.SAME, "același nume cu spații")
        check(PlaylistRename.decide(names, "Rock", "rock") == PlaylistRename.OK, "doar literele mari se schimbă")
        check(PlaylistRename.decide(names, "Rock", "Seara") == PlaylistRename.TAKEN, "numele altui playlist")
        check(PlaylistRename.decide(names, "Jazz", "Blues") == PlaylistRename.MISSING, "playlist șters între timp")
        check(PlaylistRename.decide(names, null, "Blues") == PlaylistRename.MISSING, "fără nume vechi")
        check(PlaylistRename.decide(names, "Rock", "") == PlaylistRename.BAD, "nume gol")
        check(PlaylistRename.decide(names, "Rock", "   ") == PlaylistRename.BAD, "doar spații")
        check(PlaylistRename.decide(names, "Rock", "a_b") == PlaylistRename.BAD, "semn nepermis")
        check(PlaylistRename.decide(names, "Rock", "x".repeat(FormCheck.LIST + 1)) == PlaylistRename.BAD, "prea lung")
        check(PlaylistRename.decide(names, "Rock", null) == PlaylistRename.BAD, "null")
        check(PlaylistRename.decide(emptyList(), "Rock", "Pop") == PlaylistRename.MISSING, "fără playlisturi")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("redenumire playlist ok")
    }
}
