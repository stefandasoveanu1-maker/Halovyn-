package app.halovyn.visualizer

object PlaylistAddTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val uris = listOf("content://a/1", "content://a/2")
        check(PlaylistAdd.decide(uris, "content://a/3", 10) == PlaylistAdd.OK, "piesă nouă")
        check(PlaylistAdd.decide(uris, "content://a/2", 10) == PlaylistAdd.ALREADY, "piesă deja în playlist")
        check(PlaylistAdd.decide(uris, "content://a/3", 2) == PlaylistAdd.FULL, "playlist plin")
        check(PlaylistAdd.decide(uris, "content://a/2", 2) == PlaylistAdd.ALREADY, "plin, dar piesa e deja acolo")
        check(PlaylistAdd.decide(null, "content://a/3", 10) == PlaylistAdd.MISSING, "playlist șters între timp")
        check(PlaylistAdd.decide(uris, null, 10) == PlaylistAdd.NOTHING, "nicio piesă")
        check(PlaylistAdd.decide(uris, "", 10) == PlaylistAdd.NOTHING, "adresă goală")
        check(PlaylistAdd.decide(emptyList(), "content://a/1", 10) == PlaylistAdd.OK, "playlist gol")
        val codes = setOf(PlaylistAdd.OK, PlaylistAdd.MISSING, PlaylistAdd.ALREADY, PlaylistAdd.FULL, PlaylistAdd.NOTHING, PlaylistCopy.FULL, PlaylistRename.TAKEN, PlaylistRename.BAD, PlaylistRename.SAME, -2)
        check(codes.size == 10, "coduri distincte")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("adăugare în playlist ok")
    }
}
