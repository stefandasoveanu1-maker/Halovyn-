package app.halovyn.visualizer

import java.util.Locale

object OpenKind {
    @JvmStatic fun dsd(name: String): Boolean {
        var tail: String = tail(name)
        return tail.endsWith(".dsf") || tail.endsWith(".dff")
    }
    @JvmStatic fun mqa(name: String): Boolean {
        var tail: String = tail(name)
        return tail.endsWith(".flac") || tail.endsWith(".wav") || tail.endsWith(".wave")
    }
    @JvmStatic private fun tail(name: String?): String {
        if (name == null) {
            return ""
        }
        var text: String = name.lowercase(Locale.US)
        var cut: Int = Math.max(text.lastIndexOf('/'), text.lastIndexOf('\\'))
        if (cut >= 0 && cut + 1 < text.length) {
            text = text.substring(cut + 1)
        }
        return text
    }
}
