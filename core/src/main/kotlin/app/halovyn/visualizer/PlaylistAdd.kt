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
}
