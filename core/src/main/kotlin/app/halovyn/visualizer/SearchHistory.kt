package app.halovyn.visualizer

// Istoricul căutărilor din Coadă: ultimele căutări, cea mai nouă prima, ținute doar pe telefon (în
// preferințe, un rând pe căutare). Aceeași căutare scrisă altfel (litere mari/mici, spații la capete)
// nu apare de două ori: urcă doar în capul listei. Textele foarte lungi se taie, ca un text lipit din
// greșeală să nu umfle preferințele citite la pornire.
object SearchHistory {
    const val MAX: Int = 5
    const val LONGEST: Int = 80

    @JvmStatic fun list(raw: String?): List<String> {
        val out = ArrayList<String>()
        if (raw == null || raw.isEmpty()) {
            return out
        }
        for (part in raw.split('\n')) {
            val clean: String = tidy(part)
            if (clean.isEmpty() || out.any { same(it, clean) }) {
                continue
            }
            out.add(clean)
            if (out.size >= MAX) {
                break
            }
        }
        return out
    }

    // Întoarce istoricul împachetat cu căutarea nouă în față; o căutare goală lasă istoricul neschimbat.
    @JvmStatic fun add(raw: String?, query: String?): String {
        val old: List<String> = list(raw)
        val clean: String = tidy(query)
        if (clean.isEmpty()) {
            return old.joinToString("\n")
        }
        val next = ArrayList<String>()
        next.add(clean)
        for (item in old) {
            if (next.size >= MAX) {
                break
            }
            if (!same(item, clean)) {
                next.add(item)
            }
        }
        return next.joinToString("\n")
    }

    @JvmStatic fun tidy(text: String?): String {
        if (text == null) {
            return ""
        }
        var clean: String = text.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').trim()
        if (clean.length > LONGEST) {
            var end: Int = LONGEST
            // Nu tăiem un emoji sau o literă în două (perechea de surogate).
            if (Character.isHighSurrogate(clean[end - 1])) {
                end--
            }
            clean = clean.substring(0, end).trim()
        }
        return clean
    }

    private fun same(a: String, b: String): Boolean {
        return a.equals(b, ignoreCase = true)
    }
}
