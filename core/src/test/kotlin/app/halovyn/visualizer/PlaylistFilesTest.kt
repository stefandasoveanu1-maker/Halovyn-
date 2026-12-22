package app.halovyn.visualizer

object PlaylistFilesTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(PlaylistFiles.base("Rock vechi") == "Rock vechi", "nume obișnuit neschimbat")
        check(PlaylistFiles.base("AC/DC: cele mai bune?") == "AC_DC_ cele mai bune_", "caractere interzise pe FAT")
        check(PlaylistFiles.base("a\\b*c\"d<e>f|g") == "a_b_c_d_e_f_g", "toate caracterele interzise")
        check(PlaylistFiles.base("tab\tnou\n") == "tab_nou_", "caractere de control")
        check(PlaylistFiles.base("  ..  ") == "Halovyn", "doar puncte și spații")
        check(PlaylistFiles.base(".ascuns.") == "ascuns", "puncte la capete")
        check(PlaylistFiles.base("") == "Halovyn" && PlaylistFiles.base(null) == "Halovyn", "nume gol")
        check(PlaylistFiles.base("Ă".repeat(100)).length == PlaylistFiles.MAX, "nume prea lung tăiat")
        check(PlaylistFiles.base("ș, ț și 音楽") == "ș, ț și 音楽", "diacritice și alte alfabete păstrate")
        check(PlaylistFiles.names(listOf("Seara", "a/b", "a?b", "SEARA", "a_b")) == listOf("Seara.m3u", "a_b.m3u", "a_b (2).m3u", "SEARA (2).m3u", "a_b (3).m3u"), "nume duble numerotate, fără majuscule")
        check(PlaylistFiles.names(emptyList()).isEmpty(), "fără playlisturi")
        check(PlaylistFiles.names(listOf("x (2)", "x", "x")) == listOf("x (2).m3u", "x.m3u", "x (3).m3u"), "numărul ales nu se ciocnește cu un nume existent")
        if (failures.isNotEmpty()) {
            throw AssertionError("PlaylistFilesTest: " + failures.joinToString(", "))
        }
        println("PlaylistFilesTest: OK")
    }
}
