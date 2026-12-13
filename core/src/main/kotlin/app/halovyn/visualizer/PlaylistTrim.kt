package app.halovyn.visualizer

/**
 * Scoaterea unei piese dintr-un playlist salvat, fără Android, ca să poată fi testată pe JVM. Piesa se
 * caută după adresă, întâi pe poziția arătată pe ecran, apoi la cea mai apropiată (aceeași piesă poate
 * apărea de mai multe ori, iar o scoatere de dinainte poate muta pozițiile). Codurile comune au aceleași
 * valori ca în PlaylistRename și PlaylistAdd.
 */
object PlaylistTrim {
    const val OK = PlaylistRename.OK
    const val MISSING = PlaylistRename.MISSING
    const val GONE = 9

    /** Poziția piesei de scos, sau -1 dacă nu mai e în playlist. */
    @JvmStatic fun at(uris: List<String>?, uri: String?, hint: Int): Int {
        if (uris == null) {
            return -1
        }
        return KeyNear.find(uri, hint, uris.size, { i -> if (i >= 0 && i < uris.size) uris[i] else "" })
    }

    /**
     * Numele pieselor după scoaterea celei de pe poziția `at`. Numele pot fi mai puține decât adresele
     * (playlisturi scrise de versiuni vechi): se completează cu goluri, ca fiecare nume să rămână în
     * dreptul adresei lui.
     */
    @JvmStatic fun labelsWithout(labels: List<String>, count: Int, at: Int): ArrayList<String> {
        val out = ArrayList<String>(Math.max(0, count - 1))
        for (i in 0 until count) {
            if (i != at) {
                out.add(if (i < labels.size) labels[i] else "")
            }
        }
        return out
    }
}
