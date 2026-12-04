package app.halovyn.visualizer

import java.util.Locale

object Hear {
    const val NONE = 0
    const val PAUSE = 1
    const val PLAY = 2
    const val NEXT = 3
    const val PREV = 4
    @JvmStatic fun silenceMs(): Int {
        return 450
    }
    @JvmStatic fun possibleMs(): Int {
        return 320
    }
    @JvmStatic fun minSpeechMs(): Int {
        return 200
    }
    @JvmStatic fun guesses(): Int {
        return 3
    }
    @JvmStatic fun fold(text: String?): String {
        if (text == null) {
            return ""
        }
        var lower: String = text.lowercase(Locale.ROOT)
        var out: StringBuilder = StringBuilder(lower.length)
        for (i in 0 until lower.length) {
            var c: Char = lower[i]
            if (c == 'ă' || c == 'â') {
                c = 'a'
            } else if (c == 'î') {
    c = 'i'
} else if (c == 'ș' || c == 'ş') {
    c = 's'
} else if (c == 'ț' || c == 'ţ') {
    c = 't'
}
            out.append(c)
        }
        return out.toString().trim()
    }
    @JvmStatic fun sure(score: Float): Boolean {
        return score <= 0f || score >= 0.35f
    }
    @JvmStatic fun act(heard: String, pause: String, play: String, next: String, prev: String): Int {
        var text: String = fold(heard)
        if (text.isEmpty()) {
            return NONE
        }
        if (owns(text, next, "inainte", "next", "urmat", "下一", "次へ", "다음", "ถัดไป")) {
            return NEXT
        }
        if (owns(text, prev, "inapoi", "prev", "anter", "上一", "前へ", "이전", "ก่อนหน้า")) {
            return PREV
        }
        if (owns(text, pause, "pauz", "pause", "stop", "暂停", "一時停止", "일시정지", "หยุด")) {
            return PAUSE
        }
        if (owns(text, play, "reda", "play", "porne", "播放", "再生", "재생", "เล่น")) {
            return PLAY
        }
        return NONE
    }
    @JvmStatic fun error(code: Int): String {
        if (code == 6 || code == 7) {
            return "timeout"
        }
        if (code == 8 || code == 4) {
            return "busy"
        }
        if (code == 9) {
            return "permission"
        }
        return "miss"
    }
    @JvmStatic private fun owns(text: String, custom: String?, vararg builtin: String): Boolean {
        if (custom != null) {
            var parts: Array<String> = (custom.split(",".toRegex())).toTypedArray()
            for (part in parts) {
                var word: String = fold(part)
                if (word.length >= 2 && text.contains(word)) {
                    return true
                }
            }
        }
        for (word in builtin) {
            if (text.contains(word)) {
                return true
            }
        }
        return false
    }
}
