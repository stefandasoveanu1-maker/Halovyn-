package app.halovyn.visualizer

object NameEnd {
    @JvmStatic fun ext(name: String?): String {
        if (name == null) {
            return ""
        }
        var slash: Int = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'))
        var dot: Int = name.lastIndexOf('.')
        if (dot < slash + 1 || dot >= name.length - 1) {
            return ""
        }
        var end: String = name.substring(dot + 1).lowercase(java.util.Locale.ROOT)
        if (end.length < 2 || end.length > 4) {
            return ""
        }
        for (i in 0 until end.length) {
            var c: Char = end[i]
            if (c < 'a' || c > 'z') {
                return ""
            }
        }
        return end
    }
    @JvmStatic fun show(titleIn: String?, ext: String?, on: Boolean): String {
        var title = titleIn
        if (title == null) {
            title = ""
        }
        if (!on || ext == null || ext.isEmpty()) {
            return title!!
        }
        var low: String = title.lowercase(java.util.Locale.ROOT)
        if (low.endsWith("." + ext) || low.endsWith(" · " + ext)) {
            return title!!
        }
        return title + " · " + ext
    }
}
