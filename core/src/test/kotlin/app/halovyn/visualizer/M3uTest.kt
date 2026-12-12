package app.halovyn.visualizer

object M3uTest {
    private val failures = ArrayList<String>()
    private var name: String = ""

    private fun assertEquals(want: Any?, got: Any?) {
        if (want != got) {
            failures.add(name + ": asteptat <" + want + ">, primit <" + got + ">")
        }
    }
    private fun assertTrue(ok: Boolean) {
        if (!ok) {
            failures.add(name + ": fals")
        }
    }
    private fun assertFalse(ok: Boolean) {
        assertTrue(!ok)
    }
    private fun assertNull(got: Any?) {
        assertEquals(null, got)
    }

    @JvmStatic fun main(args: Array<String>) {
        for (test in listOf<Pair<String, () -> Unit>>(
            "scrie" to ::scrieNumeleSiAdresele, "citeste" to ::citesteCeaCeScrie, "windows" to ::citesteFisiereDeWindowsCuBom,
            "limita" to ::seOpresteLaLimita, "internet" to ::adreseleDeInternetNuSeFolosesc, "relativ" to ::caleaRelativaFataDeDosar,
            "cheie" to ::cheiaUnificaMemoriaInterna, "documente" to ::documenteleDinFisiere, "coduri" to ::codurileStricateRaman)) {
            name = test.first
            test.second()
        }
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("playlisturi m3u ok")
    }

    private fun scrieNumeleSiAdresele() {
        val text = M3u.write(listOf("/storage/emulated/0/Muzică/a.mp3", "content://x/2", ""), listOf("Piesa\nunu", ""))
        assertEquals("#EXTM3U\n#EXTINF:-1,Piesa unu\n/storage/emulated/0/Muzică/a.mp3\ncontent://x/2\n", text)
    }

    private fun citesteCeaCeScrie() {
        val read = M3u.parse(M3u.write(listOf("/a/b.flac", "/c.mp3"), listOf("B", "C")))
        assertEquals(2, read.size)
        assertEquals("/a/b.flac", read[0].place)
        assertEquals("B", read[0].label)
        assertEquals("C", read[1].label)
    }

    private fun citesteFisiereDeWindowsCuBom() {
        val read = M3u.parse("\uFEFF#EXTM3U\r\n#EXTINF:215,Artist - Titlu\r\nMuzică\\Album\\01.mp3\r\n\r\n# comentariu\r\nfile:///sdcard/Music/b%20c.mp3\r\n")
        assertEquals(2, read.size)
        assertEquals("Artist - Titlu", read[0].label)
        assertEquals("Muzică/Album/01.mp3", M3u.path(read[0].place))
        assertEquals("", read[1].label)
        assertEquals("/sdcard/Music/b c.mp3", M3u.path(read[1].place))
    }

    private fun seOpresteLaLimita() {
        val many = StringBuilder()
        for (i in 0 until M3u.MAX_ENTRIES + 50) {
            many.append("/m/").append(i).append(".mp3\n")
        }
        assertEquals(M3u.MAX_ENTRIES, M3u.parse(many.toString()).size)
    }

    private fun adreseleDeInternetNuSeFolosesc() {
        assertTrue(M3u.remote("http://radio/stream"))
        assertTrue(M3u.remote("HTTPS://radio/stream"))
        assertFalse(M3u.remote("file:///a.mp3"))
        assertFalse(M3u.remote("content://media/external/audio/media/3"))
        assertFalse(M3u.remote("/a.mp3"))
        assertNull(M3u.path("http://radio/stream"))
        assertNull(M3u.path("content://media/external/audio/media/3"))
    }

    private fun caleaRelativaFataDeDosar() {
        assertEquals("/storage/emulated/0/Music/Album/01.mp3", M3u.absolute("Album/01.mp3", "/storage/emulated/0/Music"))
        assertEquals("/storage/emulated/0/Album/01.mp3", M3u.absolute("../Album/./01.mp3", "/storage/emulated/0/Music/"))
        assertEquals("/a/b.mp3", M3u.absolute("//a//b.mp3", null))
        assertNull(M3u.absolute("C:/Users/x/a.mp3", "/storage/emulated/0"))
        assertNull(M3u.absolute("a.mp3", null))
    }

    private fun cheiaUnificaMemoriaInterna() {
        assertEquals("/storage/emulated/0/music/a.mp3", M3u.key("/sdcard/Music/A.mp3"))
        assertEquals("/storage/emulated/0/music/a.mp3", M3u.key("/storage/self/primary/Music/a.mp3"))
        assertEquals("/storage/emulated/0", M3u.key("/mnt/sdcard"))
        assertEquals("/sdcardx/a.mp3", M3u.key("/sdcardX/a.mp3"))
    }

    private fun documenteleDinFisiere() {
        assertEquals("/storage/emulated/0/Music/a.mp3", M3u.docPath("com.android.externalstorage.documents", "primary:Music/a.mp3"))
        assertEquals("/storage/1A2B-3C4D/a.mp3", M3u.docPath("com.android.externalstorage.documents", "1A2B-3C4D:a.mp3"))
        assertNull(M3u.docPath("com.google.android.apps.docs.storage", "primary:a.mp3"))
        assertNull(M3u.docPath("com.android.externalstorage.documents", "fara"))
        assertEquals("/storage/emulated/0/Music", M3u.folder("/storage/emulated/0/Music/lista.m3u"))
        assertNull(M3u.folder("lista.m3u"))
        assertEquals("a.mp3", M3u.fileName("/x/y/a.mp3"))
    }

    private fun codurileStricateRaman() {
        assertEquals("/a%zz/ă😀.mp3", M3u.path("file:///a%zz/%C4%83😀.mp3"))
        assertEquals("/a%2", M3u.path("file:///a%2"))
    }
}
