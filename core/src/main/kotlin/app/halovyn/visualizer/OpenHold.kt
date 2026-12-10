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

    // Motorul principal (ExoPlayer, pentru MP3/FLAC/M4A/OGG/WAV) află durata abia după pregătire, dar
    // poziția de start i se dă de la deschidere: o alegem cu durata necunoscută (NO_DURATION) și o
    // verificăm cu `fits` imediat ce durata e cunoscută (fișierul s-ar fi putut scurta între timp).
    const val NO_DURATION: Int = Int.MAX_VALUE

    fun fits(at: Int, duration: Int): Boolean {
        return at <= 0 || duration <= 0 || at.toLong() + 3000L < duration.toLong()
    }

    // Piesa continuă din poziția salvată (doar când omul n-a cerut altă poziție în timpul încărcării).
    fun restores(asked: Int, saved: Int, duration: Int, atStart: Boolean, resume: Boolean): Boolean {
        return asked < 0 && !atStart && resume && saved > 4000 && duration > saved + 3000
    }

    // Piesa curentă încă se copiază sau se deschide pe firul „halovyn-open”: niciun player încă, dar
    // deschiderea în curs aparține generației curente (o piesă nouă aleasă între timp o anulează).
    fun openPending(hasPlayer: Boolean, index: Int, opening: Int, generation: Int): Boolean {
        return !hasPlayer && index >= 0 && opening == generation
    }

    // MediaPlayer încă în prepareAsync și cerut să pornească (fără pauză ținută): la pierderea
    // sunetului (apel, LOSS_TRANSIENT) trebuie pus pe pauză, altfel pregătirea îl pornește peste apel.
    fun stillPreparing(held: Boolean, hasPlayer: Boolean, isPreparing: Boolean): Boolean {
        return !held && hasPlayer && isPreparing
    }
}
