package app.halovyn.visualizer

import java.util.Locale

// Numele fișierelor .m3u la exportul tuturor playlisturilor salvate într-un dosar ales.
// Numele unui playlist poate avea „/”, „?” sau „:” (FormCheck le primește, iar importul ia numele
// fișierului), dar pe un card SD sau un stick USB formatat FAT/exFAT și în furnizorii de documente
// acestea sunt interzise sau ar face un subdosar. Se înlocuiesc cu „_”, iar două nume care ajung la
// fel (fără să conteze literele mari, ca pe FAT) primesc „ (2)”, „ (3)” ca să nu se scrie unul peste altul.
object PlaylistFiles {
    const val EXT = ".m3u"
    // Destul pentru numele unui playlist (FormCheck.LIST = 48) plus numărul, sub limitele sistemelor de fișiere.
    const val MAX = 64
    private const val FALLBACK = "Halovyn"

    @JvmStatic fun base(name: String?): String {
        var out: StringBuilder = StringBuilder()
        for (c in (name ?: "")) {
            out.append(if (c < ' ' || c == '\u007f' || "/\\:*?\"<>|".indexOf(c) >= 0) '_' else c)
        }
        // Punctele și spațiile de la capete sunt tăiate de FAT și de unii furnizori (un nume „.” sau „..” ar
        // însemna alt dosar).
        var text: String = out.toString().trim({ it == ' ' || it == '.' })
        if (text.length > MAX) {
            text = text.substring(0, MAX).trim({ it == ' ' || it == '.' })
        }
        return if (text.isEmpty()) FALLBACK else text
    }

    // Câte un nume de fișier pentru fiecare playlist, în aceeași ordine, fără două la fel.
    @JvmStatic fun names(playlists: List<String>): List<String> {
        var taken: HashSet<String> = HashSet<String>()
        var out: ArrayList<String> = ArrayList<String>(playlists.size)
        for (one in playlists) {
            var stem: String = base(one)
            var pick: String = stem
            var n: Int = 2
            while (!taken.add(pick.lowercase(Locale.ROOT))) {
                pick = stem + " (" + n + ")"
                n++
            }
            out.add(pick + EXT)
        }
        return out
    }
}
