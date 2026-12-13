package app.halovyn.visualizer

object PlaylistTrimTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val uris = listOf("content://a/1", "content://a/2", "content://a/3", "content://a/2")
        check(PlaylistTrim.at(uris, "content://a/3", 2) == 2, "piesa pe poziția arătată")
        check(PlaylistTrim.at(uris, "content://a/3", 3) == 2, "piesa mutată după o scoatere de dinainte")
        check(PlaylistTrim.at(uris, "content://a/2", 3) == 3, "aceeași piesă de două ori: cea atinsă")
        check(PlaylistTrim.at(uris, "content://a/2", 0) == 1, "aceeași piesă de două ori: cea mai apropiată")
        check(PlaylistTrim.at(uris, "content://a/9", 1) == -1, "piesa scoasă deja")
        check(PlaylistTrim.at(uris, "", 1) == -1, "adresă goală")
        check(PlaylistTrim.at(uris, null, 1) == -1, "fără adresă")
        check(PlaylistTrim.at(null, "content://a/1", 0) == -1, "playlist șters între timp")
        check(PlaylistTrim.at(emptyList(), "content://a/1", 0) == -1, "playlist gol")
        check(PlaylistTrim.at(uris, "content://a/1", 99) == 0, "poziție dincolo de capăt")
        check(PlaylistTrim.labelsWithout(listOf("A", "B", "C"), 3, 1) == listOf("A", "C"), "nume fără piesa scoasă")
        check(PlaylistTrim.labelsWithout(listOf("A"), 3, 0) == listOf("", ""), "nume lipsă completate")
        check(PlaylistTrim.labelsWithout(emptyList(), 1, 0).isEmpty(), "ultima piesă scoasă")
        val codes = setOf(PlaylistTrim.OK, PlaylistTrim.MISSING, PlaylistTrim.GONE, PlaylistAdd.ALREADY, PlaylistAdd.FULL, PlaylistAdd.NOTHING, PlaylistCopy.FULL, PlaylistRename.TAKEN, PlaylistRename.BAD, PlaylistRename.SAME, -2)
        check(codes.size == 11, "coduri distincte")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("scoatere din playlist ok")
    }
}
