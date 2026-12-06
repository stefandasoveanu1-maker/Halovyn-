package app.halovyn.visualizer

object SongName {
    @JvmStatic fun file(uri: String?): String {
        if (uri == null || uri.isEmpty()) {
            return "empty"
        }
        // Hash FNV-1a pe 64 de biți: cu hashCode() pe 32 de biți, două piese diferite puteau primi
        // același fișier, iar aplicația reda piesa greșită.
        var hash: Long = -0x340d631b7bdddcdbL
        for (c in uri) {
            hash = (hash xor c.code.toLong()) * 0x100000001b3L
        }
        return java.lang.Long.toHexString(hash)
    }
    @JvmStatic fun ext(name: String?): String {
        if (name == null) {
            return ""
        }
        var dot: Int = name.lastIndexOf('.')
        if (dot < 0 || name.length - dot > 6 || dot >= name.length - 1) {
            return ""
        }
        var tail: String = name.substring(dot).lowercase(java.util.Locale.US)
        for (i in 1 until tail.length) {
            var c: Char = tail[i]
            var ok: Boolean = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
            if (!ok) {
                return ""
            }
        }
        return tail
    }
}
