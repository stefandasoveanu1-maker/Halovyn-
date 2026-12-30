package app.halovyn.visualizer

/**
 * Hotărârea pentru adăugarea piesei care cântă într-un playlist salvat, fără Android, ca să poată fi
 * testată pe JVM. Piesa se pune la capătul playlistului doar dacă playlistul există, piesa are o adresă,
 * nu e deja în el (aceeași adresă) și playlistul nu a atins limita de piese. Codurile comune au aceleași
 * valori ca în PlaylistRename.
 */
object PlaylistAdd {
    const val OK = PlaylistRename.OK
    const val MISSING = PlaylistRename.MISSING
    const val ALREADY = 6
    const val FULL = 7
    const val NOTHING = 8

    @JvmStatic fun decide(uris: Collection<String>?, uri: String?, max: Int): Int {
        if (uri == null || uri.isEmpty()) {
            return NOTHING
        }
        if (uris == null) {
            return MISSING
        }
        if (uris.contains(uri)) {
            return ALREADY
        }
        if (uris.size >= max) {
            return FULL
        }
        return OK
    }
    /**
     * Planul pentru adăugarea mai multor piese bifate odată: [take] sunt pozițiile din lista dorită care se
     * pun la capătul playlistului, în ordinea lor; [already] câte erau deja în playlist, [full] câte nu mai
     * încap sub limită. O adresă care apare de două ori în lista dorită se pune o singură dată.
     */
    class Many(@JvmField val code: Int, @JvmField val take: IntArray, @JvmField val already: Int, @JvmField val full: Int)

    @JvmStatic fun planMany(uris: Collection<String>?, wanted: List<String?>, max: Int): Many {
        var any = false
        for (uri in wanted) {
            if (uri != null && uri.isNotEmpty()) {
                any = true
                break
            }
        }
        if (!any) {
            return Many(NOTHING, IntArray(0), 0, 0)
        }
        if (uris == null) {
            return Many(MISSING, IntArray(0), 0, 0)
        }
        // HashSet, nu căutare în listă: un playlist de 2000 de piese și 2000 de piese bifate rămân O(n).
        val had = HashSet<String>(uris)
        val seen = HashSet<String>(had)
        var room = max - uris.size
        val take = ArrayList<Int>()
        var already = 0
        var full = 0
        for (i in wanted.indices) {
            val uri = wanted[i]
            if (uri == null || uri.isEmpty()) {
                continue
            }
            if (had.contains(uri)) {
                already++
                continue
            }
            if (!seen.add(uri)) {
                continue
            }
            if (room <= 0) {
                full++
                continue
            }
            take.add(i)
            room--
        }
        val code = if (take.isNotEmpty()) OK else if (full > 0) FULL else ALREADY
        return Many(code, take.toIntArray(), already, full)
    }
}
