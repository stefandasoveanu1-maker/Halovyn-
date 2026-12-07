package app.halovyn.visualizer

// Pauza, redarea și căutarea cerute cât timp o piesă încă se deschide: copierea din Google Drive
// sau de pe cardul SD, MediaPlayer.prepareAsync, pornirea decodorului DSD sau AAC. Pe telefoanele
// lente (Android Go, 32 de biți) sau cu surse lente, fereastra asta ține câteva secunde.
object OpenHold {
    // La deschiderea unei piese: pauza cerută rămâne valabilă doar când aplicația reîncearcă singură
    // aceeași piesă sau sare peste una stricată. O piesă aleasă de om pornește întotdeauna.
    fun keep(held: Boolean, fromSkip: Boolean, retry: Boolean): Boolean {
        return held && (fromSkip || retry)
    }

    // „Redă” cât timp MediaPlayer încă se pregătește: nu-l pornim (start() în starea Preparing dă
    // eroarea -38 și piesa bună era reîncărcată sau sărită ca stricată), ci așteptăm pregătirea.
    fun waitPrepare(hasPlayer: Boolean, preparing: Boolean): Boolean {
        return hasPlayer && preparing
    }

    // Poziția de la care începe piesa după pregătire (-1 = de la început). Căutarea cerută în timpul
    // încărcării are întâietate, apoi poziția salvată („Continuă de unde ai rămas”), apoi „Sari peste intro”.
    fun startAt(asked: Int, saved: Int, intro: Int, duration: Int, atStart: Boolean, resume: Boolean): Int {
        if (asked >= 0) {
            return if (duration > 0 && asked > duration) duration else asked
        }
        if (restores(asked, saved, duration, atStart, resume)) {
            return saved
        }
        if (intro > 0 && duration > intro + 3000) {
            return intro
        }
        return -1
    }

    // Piesa continuă din poziția salvată (doar când omul n-a cerut altă poziție în timpul încărcării).
    fun restores(asked: Int, saved: Int, duration: Int, atStart: Boolean, resume: Boolean): Boolean {
        return asked < 0 && !atStart && resume && saved > 4000 && duration > saved + 3000
    }
}
