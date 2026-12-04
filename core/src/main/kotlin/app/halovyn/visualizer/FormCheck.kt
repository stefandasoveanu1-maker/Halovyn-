package app.halovyn.visualizer

import java.util.regex.Pattern

object FormCheck {
    const val PHRASE = 40
    const val LIST = 48
    const val OK = 0
    const val EMPTY = 1
    const val LONG = 2
    const val MARK = 3
    private val TEXT = Pattern.compile("[\\p{L}\\p{N} .,'’\\-+&()/!?]*")
    @JvmStatic fun phrase(raw: String?): String? {
        return clean(raw, PHRASE)
    }
    @JvmStatic fun list(raw: String?): String? {
        return clean(raw, LIST)
    }
    @JvmStatic fun clean(raw: String?, max: Int): String? {
        if (raw == null || why(raw, max, true) != OK) {
            return null
        }
        return raw.trim()
    }
    @JvmStatic fun why(raw: String?, max: Int, allowEmpty: Boolean): Int {
        if (raw == null || max < 0) {
            return MARK
        }
        var text: String = raw.trim()
        if (text.length > max) {
            return LONG
        }
        if (!TEXT.matcher(text).matches()) {
            return MARK
        }
        if (!allowEmpty && text.isEmpty()) {
            return EMPTY
        }
        return OK
    }
}
