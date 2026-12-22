package app.halovyn.visualizer

/**
 * Importul unui fișier .m3u / .m3u8 ca playlist salvat, fără Android, ca să poată fi testat pe JVM.
 * Numele playlistului vine din numele fișierului („Drum spre mare.m3u8” → „Drum spre mare”): extensia
 * se scoate, liniuțele de jos și semnele nepermise de FormCheck.LIST devin spații, iar numele se taie la
 * FormCheck.LIST caractere. Dacă un playlist cu acest nume există deja, se alege primul nume liber
 * („Drum spre mare 2”), ca la duplicare: importul nu scrie niciodată peste un playlist salvat.
 */
object PlaylistImport {
    const val OK = 0
    const val FULL = PlaylistCopy.FULL
    const val EMPTY = 6
    const val NO_NAME = 7
    /** Numele folosit când fișierul nu are nume (furnizori care nu-l spun) sau nu rămâne nimic din el. */
    const val FALLBACK = "Playlist"
    private val ALLOWED = Regex("[^\\p{L}\\p{N} .,'’\\-+&()/!?]")
    private val SPACES = Regex("\\s+")

    /** Numele de bază din numele fișierului ales; niciodată gol și întotdeauna valid pentru FormCheck.list. */
    @JvmStatic fun baseName(fileName: String?): String {
        var name: String = (fileName ?: "").trim()
        var slash: Int = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'))
        if (slash >= 0) {
            name = name.substring(slash + 1)
        }
        var dot: Int = name.lastIndexOf('.')
        if (dot >= 0) {
            var ext: String = name.substring(dot + 1).lowercase()
            if (ext == "m3u" || ext == "m3u8" || ext == "txt") {
                name = name.substring(0, dot)
            }
        }
        name = name.replace('_', ' ')
        name = ALLOWED.replace(name, " ")
        name = SPACES.replace(name, " ").trim()
        if (name.length > FormCheck.LIST) {
            name = name.substring(0, FormCheck.LIST).trim()
        }
        if (name.isEmpty() || FormCheck.list(name) != name) {
            return FALLBACK
        }
        return name
    }

    /**
     * Numele sub care se salvează: baza, dacă e liberă, altfel primul nume liber („<bază> 2”…). null dacă nu
     * se găsește niciunul (toate de la 2 la 99 ocupate, practic imposibil cu cel mult 12 playlisturi).
     */
    @JvmStatic fun pickName(existing: Collection<String>, base: String): String? {
        if (!existing.contains(base)) {
            return base
        }
        var other: String = PlaylistCopy.suggest(existing, base)
        return if (other == base || existing.contains(other)) null else other
    }

    /** Hotărârea înainte de scriere: OK, FULL (deja PlaylistCopy.MAX playlisturi) sau EMPTY (nicio piesă găsită). */
    @JvmStatic fun decide(count: Int, found: Int): Int {
        if (found <= 0) {
            return EMPTY
        }
        if (count >= PlaylistCopy.MAX) {
            return FULL
        }
        return OK
    }
}
