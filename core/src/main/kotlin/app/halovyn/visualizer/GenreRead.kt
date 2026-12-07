package app.halovyn.visualizer

object GenreRead {
    private val WORDS = arrayOf("rock", "jazz", "pop", "clasic", "classical", "folk", "metal", "electronic", "electro", "blues", "ambient", "hiphop", "hip-hop")
    @JvmStatic fun word(name: String?): String {
        if (name == null || name.isEmpty()) {
            return ""
        }
        var folded: String = TextFind.fold(name).lowercase(java.util.Locale.ROOT)
        var plain: StringBuilder = StringBuilder(folded.length + 2)
        plain.append(' ')
        for (i in 0 until folded.length) {
            var c: Char = folded[i]
            plain.append(if (c >= 'a' && c <= 'z') c else ' ')
        }
        plain.append(' ')
        var text: String = plain.toString()
        if (text.contains(" hip hop ")) {
            return "hiphop"
        }
        for (item in WORDS) {
            var key: String = item.replace("-", "")
            if (text.contains(" " + key + " ") || text.contains(" " + item + " ")) {
                return shown(item)
            }
        }
        return ""
    }
    @JvmStatic fun fromFlac(head: ByteArray?, length: Int): String {
        if (head == null || length < 8 || head.size < 8) {
            return ""
        }
        var n: Int = Math.min(length, head.size)
        if ((head[0]).toInt() != ('f').code || (head[1]).toInt() != ('L').code || (head[2]).toInt() != ('a').code || (head[3]).toInt() != ('C').code) {
            return ""
        }
        var at: Int = 4
        while (at + 4 <= n) {
            var type: Int = ((head[at]).toInt() and 0x7f)
            var last: Boolean = (((head[at]).toInt() and 0x80)) != 0
            var size: Int = (((((((head[at + 1]).toInt() and 0xff)) shl 16)) or (((((head[at + 2]).toInt() and 0xff)) shl 8))) or (((head[at + 3]).toInt() and 0xff)))
            var body: Int = at + 4
            if (size < 0 || body > n || size > n - body) {
                return ""
            }
            if (type == 4) {
                var genre: String = comment(head!!, body, size)
                if (!genre.isEmpty()) {
                    return genre
                }
            }
            at = body + size
            if (last) {
                break
            }
        }
        return ""
    }
    @JvmStatic private fun comment(head: ByteArray, body: Int, size: Int): String {
        var at: Int = body
        var end: Int = body + size
        if (at + 4 > end) {
            return ""
        }
        var vendor: Int = le(head, at)
        at += 4
        if (vendor < 0 || at > end || vendor > end - at) {
            return ""
        }
        at += vendor
        if (at + 4 > end) {
            return ""
        }
        var count: Int = le(head, at)
        at += 4
        if (count < 0 || count > 64) {
            return ""
        }
        var i: Int = 0
        while (i < count && at + 4 <= end) {
            var len: Int = le(head, at)
            at += 4
            if (len < 0 || at > end || len > end - at) {
                return ""
            }
            var line: String = String(head, at, len, java.nio.charset.StandardCharsets.UTF_8)
            at += len
            i++
            var cut: Int = line.indexOf('=')
            if (cut <= 0) {
                continue
            }
            if (!line.substring(0, cut).equals("GENRE", ignoreCase = true)) {
                continue
            }
            var value: String = line.substring(cut + 1).trim()
            if (value.isEmpty() || value.length > 32 || value.indexOf('\n') >= 0 || value.indexOf('\u0000') >= 0) {
                continue
            }
            return value
        }
        return ""
    }
    @JvmStatic fun fromId3(head: ByteArray, length: Int): String {
        return id3Frame(head, length, "TCON", "TCO", true)
    }
    @JvmStatic fun toolId3(head: ByteArray, length: Int): String {
        var tool: String = id3Frame(head, length, "TSSE", "TSS", false)
        if (!tool.isEmpty()) {
            return tool
        }
        return id3Frame(head, length, "TENC", "TEN", false)
    }
    @JvmStatic fun titleId3(head: ByteArray, length: Int): String {
        return id3Frame(head, length, "TIT2", "TT2", false)
    }
    @JvmStatic fun publisherId3(head: ByteArray, length: Int): String {
        return id3Frame(head, length, "TPUB", "TPB", false)
    }
    @JvmStatic private fun id3Frame(head: ByteArray?, length: Int, four: String, three: String, genre: Boolean): String {
        if (head == null || length < 10 || head.size < 10) {
            return ""
        }
        var n: Int = Math.min(length, head.size)
        if ((head[0]).toInt() != ('I').code || (head[1]).toInt() != ('D').code || (head[2]).toInt() != ('3').code) {
            return ""
        }
        var version: Int = ((head[3]).toInt() and 0xff)
        if (version < 2 || version > 4) {
            return ""
        }
        var end: Int = Math.min(n, 10 + sync(head!!, 6))
        var at: Int = 10
        if ((((head[5]).toInt() and 0x40)) != 0 && at + 4 <= end) {
            var ext: Int = if (version == 4) sync(head!!, at) else be(head!!, at)
            // Comparăm cu „end - at”, nu cu „at + ext”: o mărime de antet coruptă aproape de Int.MAX_VALUE
            // (posibilă doar în ID3v2.3, unde mărimea nu e „sync-safe”) depășea int-ul, trecea verificarea
            // și ducea la un indice negativ: se pierdeau titlul, editorul și genul piesei.
            if (ext < 4 || ext > end - at) {
                return ""
            }
            at += ext
        }
        while (at + 6 <= end && (head[at]).toInt() != 0) {
            if (version == 2) {
                var id: String = mark(head!!, at, 3)
                var frame: Int = be3(head!!, at + 3)
                at += 6
                if (frame < 1 || frame > end - at) {
                    return ""
                }
                if (three.equals(id)) {
                    var text: String = if (genre) text(head!!, at, frame) else plain(head!!, at, frame)
                    if (!text.isEmpty()) {
                        return text
                    }
                }
                at += frame
            } else {
                if (at + 10 > end) {
                    return ""
                }
                var id: String = mark(head!!, at, 4)
                var frame: Int = if (version == 4) sync(head!!, at + 4) else be(head!!, at + 4)
                at += 10
                if (frame < 1 || frame > end - at) {
                    return ""
                }
                if (four.equals(id)) {
                    var text: String = if (genre) text(head!!, at, frame) else plain(head!!, at, frame)
                    if (!text.isEmpty()) {
                        return text
                    }
                }
                at += frame
            }
        }
        return ""
    }
    @JvmStatic fun fromId3v1(tail: ByteArray?, length: Int): String {
        if (tail == null || length < 128 || tail.size < 128) {
            return ""
        }
        if ((tail[0]).toInt() != ('T').code || (tail[1]).toInt() != ('A').code || (tail[2]).toInt() != ('G').code) {
            return ""
        }
        var genre: Int = ((tail[127]).toInt() and 0xff)
        if (genre >= NAMES.size) {
            return ""
        }
        return NAMES[genre]!!
    }
    @JvmStatic fun fromApe(tail: ByteArray?, length: Int): String {
        if (tail == null || length < 32) {
            return ""
        }
        var n: Int = Math.min(length, tail.size)
        var at: Int = markAt(tail!!, n, "APETAGEX")
        if (at < 0 || at + 32 > n) {
            return ""
        }
        var version: Int = le(tail!!, at + 8)
        if (version != 1000 && version != 2000) {
            return ""
        }
        var size: Int = le(tail!!, at + 12)
        var count: Int = le(tail!!, at + 16)
        if (size < 32 || count < 0 || count > 64) {
            return ""
        }
        var start: Int = at - (size - 32)
        if (start < 0) {
            return ""
        }
        var pos: Int = start
        var i: Int = 0
        while (i < count && pos + 8 < at) {
            var vlen: Int = le(tail!!, pos)
            var flags: Int = le(tail!!, pos + 4)
            pos += 8
            var keyEnd: Int = pos
            while (keyEnd < at && (tail[keyEnd]).toInt() != 0) {
                keyEnd++
            }
            if (keyEnd >= at || keyEnd == pos) {
                return ""
            }
            var key: String = String(tail, pos, keyEnd - pos, java.nio.charset.StandardCharsets.ISO_8859_1)
            pos = keyEnd + 1
            if (vlen < 0 || pos > at || vlen > at - pos) {
                return ""
            }
            var kind: Int = (((flags ushr 1)) and 3)
            if (kind == 0 && key.equals("Genre", ignoreCase = true)) {
                var value: String = String(tail, pos, vlen, java.nio.charset.StandardCharsets.UTF_8).trim()
                if (!value.isEmpty() && value.length <= 32 && value.indexOf('\n') < 0 && value.indexOf('\u0000') < 0) {
                    return value
                }
            }
            pos += vlen
            i++
        }
        return ""
    }
    @JvmStatic fun mp4(name: String?): Boolean {
        if (name == null) {
            return false
        }
        var low: String = name.lowercase(java.util.Locale.ROOT)
        return low.endsWith(".m4a") || low.endsWith(".mp4") || low.endsWith(".m4b")
    }
    @JvmStatic fun fromMp4(raw: ByteArray?, length: Int): String {
        if (raw == null || length < 16) {
            return ""
        }
        return atoms(raw!!, 0, Math.min(length, raw.size), 0, genTag(), false)
    }
    @JvmStatic fun toolMp4(raw: ByteArray?, length: Int): String {
        if (raw == null || length < 16) {
            return ""
        }
        return atoms(raw!!, 0, Math.min(length, raw.size), 0, tooTag(), true)
    }
    @JvmStatic private fun atoms(raw: ByteArray, from: Int, to: Int, depth: Int, want: Int, words: Boolean): String {
        if (depth > 6 || from < 0 || to > raw.size || from >= to) {
            return ""
        }
        var at: Int = from
        while (at + 8 <= to) {
            var size: Long = ((be(raw, at)).toLong() and 0xffffffffL)
            var header: Int = 8
            if (size == (1).toLong()) {
                if (at + 16 > to) {
                    return ""
                }
                size = ((((be(raw, at + 8)).toLong() shl 32)) or (((be(raw, at + 12)).toLong() and 0xffffffffL)))
                header = 16
            } else if (size == (0).toLong()) {
    size = (to - at).toLong()
}
            if (size < (header).toLong() || size > (to - at).toLong()) {
                return ""
            }
            var body: Int = at + header
            var end: Int = at + (size).toInt()
            var kind: Int = be(raw, at + 4)
            if (kind == tag("moov") || kind == tag("udta") || kind == tag("ilst")) {
                var found: String = atoms(raw, body, end, depth + 1, want, words)
                if (!found.isEmpty()) {
                    return found
                }
            } else if (kind == tag("meta") && body + 4 <= end) {
    var found: String = atoms(raw, body + 4, end, depth + 1, want, words)
    if (!found.isEmpty()) {
        return found
    }
} else if (kind == want || (!words && kind == tag("gnre"))) {
    var found: String = box(raw, body, end, kind == tag("gnre"), words)
    if (!found.isEmpty()) {
        return found
    }
}
            at = end
        }
        return ""
    }
    @JvmStatic private fun box(raw: ByteArray, from: Int, to: Int, number: Boolean, words: Boolean): String {
        var at: Int = from
        while (at + 16 <= to) {
            var size: Long = ((be(raw, at)).toLong() and 0xffffffffL)
            if (size < (16).toLong() || size > (to - at).toLong()) {
                return ""
            }
            var end: Int = at + (size).toInt()
            if (be(raw, at + 4) == tag("data")) {
                var type: Int = ((raw[at + 11]).toInt() and 0xff)
                var text: Int = at + 16
                if (!words && (number || type == 0)) {
                    if (text + 2 <= end) {
                        var genre: Int = ((((((raw[text]).toInt() and 0xff)) shl 8)) or (((raw[text + 1]).toInt() and 0xff)))
                        if (genre > 0 && genre - 1 < NAMES.size) {
                            return NAMES[genre - 1]!!
                        }
                    }
                } else if (type == 1 && text < end) {
    var value: String = String(raw, text, end - text, java.nio.charset.StandardCharsets.UTF_8).trim()
    if (!value.isEmpty() && value.length <= 32 && value.indexOf('\n') < 0 && value.indexOf('\u0000') < 0) {
        return value
    }
}
            }
            at = end
        }
        return ""
    }
    @JvmStatic private fun genTag(): Int {
        return 0xA967656E.toInt()
    }
    @JvmStatic private fun tooTag(): Int {
        return 0xA9746F6F.toInt()
    }
    @JvmStatic private fun tag(name: String): Int {
        return ((((((name[0]).code shl 24)) or (((name[1]).code shl 16))) or (((name[2]).code shl 8))) or (name[3]).code)
    }
    @JvmStatic private fun markAt(raw: ByteArray, n: Int, mark: String): Int {
        var span: Int = mark.length
        var last: Int = n - span
        for (i in 0..last) {
            var same: Boolean = true
            for (j in 0 until span) {
                if ((raw[i + j]).toInt() != (mark[j]).code) {
                    same = false
                    break
                }
            }
            if (same) {
                return i
            }
        }
        return -1
    }
    @JvmStatic private fun text(head: ByteArray, at: Int, frame: Int): String {
        if (frame < 2) {
            return ""
        }
        var enc: Int = ((head[at]).toInt() and 0xff)
        var start: Int = at + 1
        var len: Int = trim(head, start, frame - 1, enc)
        if (len <= 0) {
            return ""
        }
        var raw: String = decode(head, start, len, enc)
        if (raw.isEmpty() && enc != 0) {
            return ""
        }
        return tcon(raw)
    }
    @JvmStatic private fun plain(head: ByteArray, at: Int, frame: Int): String {
        if (frame < 2) {
            return ""
        }
        var enc: Int = ((head[at]).toInt() and 0xff)
        var start: Int = at + 1
        var len: Int = trim(head, start, frame - 1, enc)
        if (len <= 0) {
            return ""
        }
        var raw: String = decode(head, start, len, enc)
        if (raw.isEmpty()) {
            return ""
        }
        var value: String = raw.trim()
        var nul: Int = value.indexOf('\u0000')
        if (nul >= 0) {
            value = value.substring(0, nul).trim()
        }
        if (value.isEmpty() || value.indexOf('\n') >= 0) {
            return ""
        }
        return clip(value)
    }
    @JvmStatic private fun trim(head: ByteArray, start: Int, lenIn: Int, enc: Int): Int {
        var len = lenIn
        if (enc == 1 || enc == 2) {
            while (len >= 2 && (head[start + len - 1]).toInt() == 0 && (head[start + len - 2]).toInt() == 0) {
                len -= 2
            }
            return len
        }
        while (len > 0 && (head[start + len - 1]).toInt() == 0) {
            len--
        }
        return len
    }
    @JvmStatic private fun decode(head: ByteArray, start: Int, len: Int, enc: Int): String {
        var set: java.nio.charset.Charset = java.nio.charset.StandardCharsets.ISO_8859_1
        if (enc == 1) {
            set = java.nio.charset.StandardCharsets.UTF_16
        } else if (enc == 2) {
    set = java.nio.charset.StandardCharsets.UTF_16BE
} else if (enc == 3) {
    set = java.nio.charset.StandardCharsets.UTF_8
}
        var decoder: java.nio.charset.CharsetDecoder = set.newDecoder()
        decoder.onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        decoder.onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        try {
            return decoder.decode(java.nio.ByteBuffer.wrap(head, start, len)).toString()
        } catch (ignored: java.nio.charset.CharacterCodingException) {
            return ""
        }
    }
    @JvmStatic fun tcon(raw: String?): String {
        var text: String = if (raw == null) "" else raw.trim()
        var nul: Int = text.indexOf('\u0000')
        if (nul >= 0) {
            text = text.substring(0, nul).trim()
        }
        if (text.isEmpty() || text.indexOf('\n') >= 0) {
            return ""
        }
        if (text[0] == '(') {
            var end: Int = text.indexOf(')')
            if (end > 1) {
                var rest: String = text.substring(end + 1).trim()
                if (!rest.isEmpty()) {
                    return clip(rest)
                }
                return named(text.substring(1, end))
            }
        }
        return named(text)
    }
    @JvmStatic private fun named(raw: String): String {
        var text: String = raw.trim()
        if (text.isEmpty()) {
            return ""
        }
        var genre: Int = 0
        var digits: Boolean = true
        for (i in 0 until text.length) {
            var c: Char = text[i]
            if (c < '0' || c > '9') {
                digits = false
                break
            }
            genre = genre * 10 + (c - '0')
            if (genre > 255) {
                return ""
            }
        }
        if (digits && genre < NAMES.size) {
            return NAMES[genre]!!
        }
        return clip(text)
    }
    @JvmStatic private fun clip(text: String): String {
        return if (text.length > 32) text.substring(0, 32) else text
    }
    @JvmStatic private fun mark(head: ByteArray, at: Int, n: Int): String {
        var out: CharArray = CharArray(n)
        for (i in 0 until n) {
            out[i] = ((((head[at + i]).toInt() and 0xff))).toChar()
        }
        return String(out)
    }
    @JvmStatic private fun sync(head: ByteArray, at: Int): Int {
        return ((((((((head[at]).toInt() and 0x7f)) shl 21)) or (((((head[at + 1]).toInt() and 0x7f)) shl 14))) or (((((head[at + 2]).toInt() and 0x7f)) shl 7))) or (((head[at + 3]).toInt() and 0x7f)))
    }
    @JvmStatic private fun be(head: ByteArray, at: Int): Int {
        return ((((((((head[at]).toInt() and 0xff)) shl 24)) or (((((head[at + 1]).toInt() and 0xff)) shl 16))) or (((((head[at + 2]).toInt() and 0xff)) shl 8))) or (((head[at + 3]).toInt() and 0xff)))
    }
    @JvmStatic private fun be3(head: ByteArray, at: Int): Int {
        return (((((((head[at]).toInt() and 0xff)) shl 16)) or (((((head[at + 1]).toInt() and 0xff)) shl 8))) or (((head[at + 2]).toInt() and 0xff)))
    }
    private val NAMES = arrayOf("Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop", "Jazz", "Metal", "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock", "Techno", "Industrial", "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack", "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion", "Trance", "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise", "AlternRock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop", "Instrumental Rock", "Ethnic", "Gothic", "Darkwave", "Techno-Industrial", "Electronic", "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta", "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret", "New Wave", "Psychadelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal", "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock")
    @JvmStatic private fun le(head: ByteArray, at: Int): Int {
        return ((((((head[at]).toInt() and 0xff)) or (((((head[at + 1]).toInt() and 0xff)) shl 8))) or (((((head[at + 2]).toInt() and 0xff)) shl 16))) or (((((head[at + 3]).toInt() and 0xff)) shl 24)))
    }
    @JvmStatic private fun shown(item: String): String {
        if ("classical".equals(item)) {
            return "clasic"
        }
        if ("electro".equals(item) || "electronic".equals(item)) {
            return "electronic"
        }
        if ("hip-hop".equals(item) || "hiphop".equals(item)) {
            return "hiphop"
        }
        return item
    }
}
