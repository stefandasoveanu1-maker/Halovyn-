package app.halovyn.visualizer

object TextFind {
    @JvmStatic fun has(name: String, needle: String): Boolean {
        return hit(name, needle, false, false, false)
    }
    @JvmStatic fun hit(name: String?, needle: String?, fromStart: Boolean, exact: Boolean, matchCase: Boolean): Boolean {
        if (needle == null || needle.isEmpty()) {
            return true
        }
        if (name == null || name.isEmpty()) {
            return false
        }
        var span: Int = needle.length
        var ignore: Boolean = !matchCase
        if (exact) {
            return name.length == span && name.regionMatches(0, needle, 0, span, ignoreCase = ignore)
        }
        if (fromStart) {
            return name.length >= span && name.regionMatches(0, needle, 0, span, ignoreCase = ignore)
        }
        var last: Int = name.length - span
        for (i in 0..last) {
            if (name.regionMatches(i, needle, 0, span, ignoreCase = ignore)) {
                return true
            }
        }
        return false
    }
    @JvmStatic fun fold(raw: String?): String {
        if (raw == null || raw.isEmpty()) {
            return if (raw == null) "" else raw
        }
        for (i in 0 until raw.length) {
            if (base(raw[i]) != raw[i]) {
                return rewrite(raw!!)
            }
        }
        return raw!!
    }
    @JvmStatic private fun rewrite(raw: String): String {
        var out: StringBuilder = StringBuilder(raw.length)
        for (i in 0 until raw.length) {
            out.append(base(raw[i]))
        }
        return out.toString()
    }
    @JvmStatic private fun base(c: Char): Char {
        when (c) {
            'ă', 'â' -> {
                return 'a'
            }
            'Ă', 'Â' -> {
                return 'A'
            }
            'î' -> {
                return 'i'
            }
            'Î' -> {
                return 'I'
            }
            'ș', 'ş' -> {
                return 's'
            }
            'Ș', 'Ş' -> {
                return 'S'
            }
            'ț', 'ţ' -> {
                return 't'
            }
            'Ț', 'Ţ' -> {
                return 'T'
            }
            else -> {
                return c
            }
        }
    }
}
