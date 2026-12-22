package app.halovyn.visualizer

object PlaylistImportTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(PlaylistImport.baseName("Drum spre mare.m3u8") == "Drum spre mare", "extensia .m3u8 se scoate")
        check(PlaylistImport.baseName("Rock.M3U") == "Rock", "extensia cu majuscule")
        check(PlaylistImport.baseName("/sdcard/Music/cele_mai_bune.m3u") == "cele mai bune", "calea și liniuțele de jos")
        check(PlaylistImport.baseName("v1.2") == "v1.2", "alt punct rămâne")
        check(PlaylistImport.baseName("a#*b.m3u") == "a b", "semnele nepermise devin un spațiu")
        check(PlaylistImport.baseName("  Ploaie  .m3u") == "Ploaie", "spațiile se taie")
        check(PlaylistImport.baseName(null) == PlaylistImport.FALLBACK, "fără nume")
        check(PlaylistImport.baseName("") == PlaylistImport.FALLBACK, "nume gol")
        check(PlaylistImport.baseName("###.m3u") == PlaylistImport.FALLBACK, "doar semne nepermise")
        check(PlaylistImport.baseName(".m3u") == PlaylistImport.FALLBACK, "doar extensia")
        val long = PlaylistImport.baseName("x".repeat(80) + ".m3u")
        check(long.length == FormCheck.LIST && FormCheck.list(long) == long, "numele lung se taie și rămâne valid")
        for (raw in listOf("Été 2026.m3u", "Ночь.m3u8", "夜の曲.m3u", "a\tb\nc.m3u", "\u0000x.m3u")) {
            val name = PlaylistImport.baseName(raw)
            check(name.isNotEmpty() && FormCheck.list(name) == name, "nume valid din: " + raw)
        }
        check(PlaylistImport.pickName(listOf("Pop"), "Rock") == "Rock", "numele liber se păstrează")
        check(PlaylistImport.pickName(listOf("Rock"), "Rock") == "Rock 2", "numele luat primește 2")
        check(PlaylistImport.pickName(listOf("Rock", "Rock 2"), "Rock") == "Rock 3", "sare peste numerele luate")
        val all = arrayListOf("Rock")
        for (n in 2..99) {
            all.add("Rock " + n)
        }
        check(PlaylistImport.pickName(all, "Rock") == null, "fără nume liber")
        check(PlaylistImport.decide(0, 3) == PlaylistImport.OK, "se poate salva")
        check(PlaylistImport.decide(0, 0) == PlaylistImport.EMPTY, "nicio piesă găsită")
        check(PlaylistImport.decide(PlaylistCopy.MAX, 3) == PlaylistImport.FULL, "limita de playlisturi")
        check(PlaylistImport.decide(PlaylistCopy.MAX - 1, 3) == PlaylistImport.OK, "sub limită")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("import playlist salvat ok")
    }
}
