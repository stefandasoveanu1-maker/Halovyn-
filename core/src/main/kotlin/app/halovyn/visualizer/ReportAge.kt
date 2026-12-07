package app.halovyn.visualizer

/**
 * Dacă un raport de cădere sau blocare e din versiunea instalată acum.
 *
 * După o actualizare (Google Play, APK, restaurare), Android păstrează ultimul ANR al versiunii
 * vechi, iar aplicația îl arăta la prima deschidere ca pe unul nou, cu numărul versiunii noi.
 * Rapoartele mai vechi decât instalarea sau actualizarea curentă nu se mai arată: problema lor
 * ține de versiunea înlocuită. Dacă ora instalării nu se cunoaște (0), raportul se arată.
 */
object ReportAge {
    @JvmStatic fun fresh(eventMs: Long, installedMs: Long): Boolean {
        if (installedMs <= 0L || eventMs <= 0L) {
            return true
        }
        return eventMs >= installedMs
    }
}
