package app.halovyn.visualizer

import java.util.Locale

// „Despre piesă” (din codul 106): partea pură, fără Android, ca să poată fi testată pe JVM.
// Transformă ce citește aplicația (antet, MediaExtractor, coloanele furnizorului) în texte scurte:
// formatul, frecvența în kHz, debitul în kbps și dosarul în care stă fișierul.
object TrackAbout {
    // Formatul afișat: extensia fișierului (FLAC, MP3, DSF…), iar dacă lipsește, tipul MIME al pistei audio.
    @JvmStatic fun format(ext: String?, mime: String?): String {
        var end: String = if (ext == null) "" else ext.trim().trimStart('.').lowercase(Locale.ROOT)
        if (end.length in 2..5 && end.all { c -> (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') } && end.any { c -> c >= 'a' && c <= 'z' }) {
            return end.uppercase(Locale.ROOT)
        }
        if (mime == null) {
            return ""
        }
        var slash: Int = mime.indexOf('/')
        var kind: String = (if (slash >= 0) mime.substring(slash + 1) else mime).trim().lowercase(Locale.ROOT)
        if (kind.startsWith("x-")) {
            kind = kind.substring(2)
        }
        if (kind == "mpeg" || kind == "mpeg-l3" || kind == "mp3") {
            return "MP3"
        }
        if (kind == "mp4a-latm" || kind == "aac" || kind == "mp4") {
            return "AAC"
        }
        if (kind.isEmpty() || kind.length > 12) {
            return ""
        }
        return kind.uppercase(Locale.ROOT)
    }
    // 44100 → „44,1” în română, „44.1” în engleză; 48000 → „48”. Sub 1 Hz nu se arată nimic.
    @JvmStatic fun khz(rate: Int, locale: Locale?): String {
        if (rate <= 0) {
            return ""
        }
        var tenths: Long = Math.round(rate.toDouble() / 100.0)
        var whole: Long = tenths / 10
        var part: Long = tenths % 10
        if (part == 0L) {
            return whole.toString()
        }
        var sep: Char = java.text.DecimalFormatSymbols.getInstance(locale ?: Locale.ROOT).getDecimalSeparator()
        return whole.toString() + sep + part.toString()
    }
    // Debitul în kbps, rotunjit; valorile ciudate (negative, peste 100 Mbps) nu se arată.
    @JvmStatic fun kbps(bitsPerSecond: Long): Int {
        if (bitsPerSecond <= 0L || bitsPerSecond > 100_000_000L) {
            return 0
        }
        return Math.max(1L, Math.round(bitsPerSecond.toDouble() / 1000.0)).toInt()
    }
    // Biții pe eșantion au sens doar între 8 și 64 (PCM, FLAC, WAV, AIFF); altfel nu se arată.
    @JvmStatic fun bits(bits: Int): Int {
        return if (bits in 8..64) bits else 0
    }
    // Canalele: 1–32; restul (0 sau valori stricate) nu se arată.
    @JvmStatic fun channels(count: Int): Int {
        return if (count in 1..32) count else 0
    }
    // Dosarul unei căi întregi („/storage/emulated/0/Music/Album/a.flac” → „Music/Album”),
    // fără începutul memoriei interne sau al cardului SD, ca textul să fie scurt și pe ecranele mici.
    @JvmStatic fun folder(path: String?): String {
        if (path == null) {
            return ""
        }
        var p: String = path.trim().replace('\\', '/')
        if (p.isEmpty()) {
            return ""
        }
        // RELATIVE_PATH (Android 10+) e deja un dosar: „Music/Album/”.
        if (!p.startsWith("/")) {
            return trimSlashes(p)
        }
        var cut: Int = p.lastIndexOf('/')
        var dir: String = if (cut > 0) p.substring(0, cut) else ""
        for (root in arrayOf("/storage/emulated/0", "/sdcard", "/mnt/sdcard", "/storage/self/primary")) {
            if (dir == root) {
                return ""
            }
            if (dir.startsWith(root + "/")) {
                return trimSlashes(dir.substring(root.length))
            }
        }
        // Card SD sau stick USB: „/storage/1234-ABCD/Music” → „1234-ABCD/Music”.
        if (dir.startsWith("/storage/")) {
            return trimSlashes(dir.substring("/storage/".length))
        }
        return trimSlashes(dir)
    }
    // Documentele alese cu „Încarcă o piesă” sau din dosar: id-ul „primary:Music/Album/a.flac”
    // dă „Music/Album”; pe cardul SD „1234-ABCD:Music/a.flac” dă „1234-ABCD/Music”.
    @JvmStatic fun docFolder(docId: String?): String {
        if (docId == null) {
            return ""
        }
        var colon: Int = docId.indexOf(':')
        if (colon <= 0 || colon >= docId.length - 1) {
            return ""
        }
        var volume: String = docId.substring(0, colon)
        var rest: String = docId.substring(colon + 1).replace('\\', '/')
        if (rest.startsWith("/")) {
            return folder(rest)
        }
        var cut: Int = rest.lastIndexOf('/')
        var dir: String = if (cut > 0) rest.substring(0, cut) else ""
        if (volume == "primary" || volume == "home") {
            return trimSlashes(dir)
        }
        if (volume == "raw" || volume == "msf" || volume == "audio" || volume.length > 24) {
            return ""
        }
        return trimSlashes(if (dir.isEmpty()) volume else volume + "/" + dir)
    }
    // Antetul DSF: blocul „DSD ” (28 de octeți), apoi „fmt ” cu numărul de canale la 52 și frecvența
    // la 56 (little-endian). Întoarce {frecvență, canale} sau {0, 0} pentru alt format ori antet stricat.
    @JvmStatic fun dsf(head: ByteArray?, length: Int): IntArray {
        var none: IntArray = intArrayOf(0, 0)
        if (head == null || length < 60 || head.size < 60) {
            return none
        }
        if (!tag(head, 0, "DSD ") || !tag(head, 28, "fmt ")) {
            return none
        }
        var channels: Int = le(head, 52)
        var rate: Int = le(head, 56)
        if (rate <= 0 || channels <= 0 || channels > 32) {
            return none
        }
        return intArrayOf(rate, channels)
    }
    // Extensiile pe care decodorul telefonului nu le cunoaște (DSD); Halovyn le citește singur.
    @JvmStatic fun ownFormat(ext: String?): Boolean {
        var end: String = if (ext == null) "" else ext.trim().trimStart('.').lowercase(Locale.ROOT)
        return end == "dsf" || end == "dff"
    }
    @JvmStatic private fun tag(head: ByteArray, at: Int, name: String): Boolean {
        for (i in 0 until 4) {
            if ((head[at + i]).toInt() != (name[i]).code) {
                return false
            }
        }
        return true
    }
    @JvmStatic private fun le(head: ByteArray, at: Int): Int {
        return ((head[at]).toInt() and 0xff) or (((head[at + 1]).toInt() and 0xff) shl 8) or (((head[at + 2]).toInt() and 0xff) shl 16) or (((head[at + 3]).toInt() and 0xff) shl 24)
    }
    @JvmStatic private fun trimSlashes(text: String): String {
        var start: Int = 0
        var end: Int = text.length
        while (start < end && text[start] == '/') {
            start++
        }
        while (end > start && text[end - 1] == '/') {
            end--
        }
        return text.substring(start, end)
    }
}
