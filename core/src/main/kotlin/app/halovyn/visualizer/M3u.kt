package app.halovyn.visualizer

/**
 * Fișierele de playlist .m3u / .m3u8: scrierea listei de redare (export) și citirea unui fișier ales
 * (import). Fără Android aici: serviciul de redare transformă adresele în căi și caută piesele în
 * biblioteca telefonului, pe un fir de fundal.
 *
 * Exportul scrie UTF-8, cu „#EXTM3U” și câte un „#EXTINF:-1,nume” înaintea fiecărei piese,
 * ca playerele de pe calculator și de pe alte telefoane să arate numele, nu doar calea.
 * Importul acceptă și fișiere scrise pe Windows (\r\n, căi cu „\”), cu BOM la început, cu căi
 * relative la dosarul playlistului sau cu adrese „file://”.
 */
object M3u {
    /** Câte piese se citesc dintr-un fișier: destul pentru o bibliotecă mare, fără să umple memoria. */
    const val MAX_ENTRIES: Int = 10000
    /** Cât se citește dintr-un fișier ales (un .m3u cu 10.000 de piese are cam 1-2 MB). */
    const val MAX_BYTES: Int = 4 * 1024 * 1024

    class Entry(@JvmField val place: String, @JvmField val label: String)

    @JvmStatic fun write(places: List<String>, labels: List<String>): String {
        val out = StringBuilder(64 + places.size * 96)
        out.append("#EXTM3U\n")
        for (i in places.indices) {
            val place: String = oneLine(places[i])
            if (place.isEmpty()) {
                continue
            }
            val label: String = if (i < labels.size) oneLine(labels[i]) else ""
            if (label.isNotEmpty()) {
                out.append("#EXTINF:-1,").append(label).append('\n')
            }
            out.append(place).append('\n')
        }
        return out.toString()
    }

    @JvmStatic fun parse(text: String): ArrayList<Entry> {
        val found = ArrayList<Entry>()
        var label: String? = null
        var start = if (text.startsWith("\uFEFF")) 1 else 0
        val end: Int = text.length
        while (start < end && found.size < MAX_ENTRIES) {
            var stop: Int = start
            while (stop < end && text[stop] != '\n' && text[stop] != '\r') {
                ++stop
            }
            val line: String = text.substring(start, stop).trim()
            start = stop + 1
            if (line.isEmpty()) {
                continue
            }
            if (line.startsWith("#")) {
                if (line.regionMatches(0, "#EXTINF:", 0, 8, ignoreCase = true)) {
                    val comma: Int = line.indexOf(',')
                    label = if (comma < 0) null else line.substring(comma + 1).trim()
                }
                continue
            }
            found.add(Entry(line, label ?: ""))
            label = null
        }
        return found
    }

    /** Adrese de internet: nu se adaugă (aplicația nu pornește conexiuni noi). */
    @JvmStatic fun remote(place: String): Boolean {
        val colon: Int = place.indexOf("://")
        if (colon <= 0) {
            return false
        }
        val scheme: String = place.substring(0, colon).lowercase()
        return scheme != "file" && scheme != "content"
    }

    /** O cale de fișier („/…”, „C:\…”, „Muzică\a.mp3”, „file:///…”) cu „/”; null pentru content:// și internet. */
    @JvmStatic fun path(place: String): String? {
        if (place.startsWith("content://", ignoreCase = true) || remote(place)) {
            return null
        }
        var raw: String = place
        if (raw.regionMatches(0, "file://", 0, 7, ignoreCase = true)) {
            raw = decode(raw.substring(7))
            // „file://localhost/cale” sau „file:///cale”.
            if (raw.startsWith("localhost/", ignoreCase = true)) {
                raw = raw.substring(9)
            }
        }
        return raw.replace('\\', '/')
    }

    /** Calea absolută a unei intrări, față de dosarul playlistului când e relativă; null dacă nu se poate afla. */
    @JvmStatic fun absolute(path: String, folder: String?): String? {
        if (path.startsWith("/")) {
            return tidy(path)
        }
        // „C:/Users/…” (Windows): nu există pe telefon, rămâne doar căutarea după nume.
        if (path.length >= 2 && path[1] == ':') {
            return null
        }
        if (folder == null || folder.isEmpty()) {
            return null
        }
        return tidy(folder.trimEnd('/') + "/" + path)
    }

    /** Numele fișierului de la capătul căii („a.mp3”), pentru căutarea în bibliotecă. */
    @JvmStatic fun fileName(path: String): String {
        val cut: Int = path.lastIndexOf('/')
        return if (cut < 0) path else path.substring(cut + 1)
    }

    /**
     * Cheia de comparare a unei căi: fără diferențe de litere mari și cu aliasurile memoriei interne
     * („/sdcard”, „/mnt/sdcard”, „/storage/self/primary”) aduse la „/storage/emulated/0”.
     */
    @JvmStatic fun key(path: String): String {
        var tidy: String = tidy(path).lowercase()
        for (alias in ALIASES) {
            if (tidy == alias || tidy.startsWith("$alias/")) {
                tidy = PRIMARY + tidy.substring(alias.length)
                break
            }
        }
        return tidy
    }

    /**
     * Calea unui document din „Fișiere” (com.android.externalstorage.documents): „primary:Muzică/a.mp3”
     * → „/storage/emulated/0/Muzică/a.mp3”, „1A2B-3C4D:a.mp3” (card SD) → „/storage/1A2B-3C4D/a.mp3”.
     */
    @JvmStatic fun docPath(authority: String?, docId: String?): String? {
        if (authority != "com.android.externalstorage.documents" || docId == null) {
            return null
        }
        val colon: Int = docId.indexOf(':')
        if (colon <= 0) {
            return null
        }
        val volume: String = docId.substring(0, colon)
        val rest: String = docId.substring(colon + 1)
        val root: String = if (volume.equals("primary", ignoreCase = true)) PRIMARY else "/storage/$volume"
        return if (rest.isEmpty()) root else "$root/$rest"
    }

    /** Dosarul care conține o cale („/a/b/c.m3u” → „/a/b”); null fără dosar. */
    @JvmStatic fun folder(path: String?): String? {
        if (path == null) {
            return null
        }
        val cut: Int = path.lastIndexOf('/')
        return if (cut <= 0) null else path.substring(0, cut)
    }

    private const val PRIMARY: String = "/storage/emulated/0"
    private val ALIASES: Array<String> = arrayOf("/sdcard", "/mnt/sdcard", "/storage/self/primary", "/mnt/user/0/primary")

    private fun oneLine(text: String): String {
        return text.replace('\r', ' ').replace('\n', ' ').trim()
    }

    // Scoate „./”, „//” și urcă la „../”, fără să iasă mai sus de rădăcină.
    private fun tidy(path: String): String {
        val parts = ArrayList<String>()
        for (part in path.split('/')) {
            if (part.isEmpty() || part == ".") {
                continue
            }
            if (part == "..") {
                if (parts.isNotEmpty()) {
                    parts.removeAt(parts.size - 1)
                }
                continue
            }
            parts.add(part)
        }
        return "/" + parts.joinToString("/")
    }

    // %20 și celelalte coduri din adresele „file://”, cu UTF-8; un cod stricat rămâne așa cum e.
    private fun decode(text: String): String {
        if (text.indexOf('%') < 0) {
            return text
        }
        val bytes = java.io.ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            if (text[i] == '%' && i + 2 < text.length) {
                val high: Int = Character.digit(text[i + 1], 16)
                val low: Int = Character.digit(text[i + 2], 16)
                if (high >= 0 && low >= 0) {
                    bytes.write(high * 16 + low)
                    i += 3
                    continue
                }
            }
            // Câte un caracter întreg (și emoji / litere din afara BMP, din două unități UTF-16).
            val point: Int = text.codePointAt(i)
            val piece: ByteArray = String(Character.toChars(point)).toByteArray(Charsets.UTF_8)
            bytes.write(piece, 0, piece.size)
            i += Character.charCount(point)
        }
        return String(bytes.toByteArray(), Charsets.UTF_8)
    }
}
