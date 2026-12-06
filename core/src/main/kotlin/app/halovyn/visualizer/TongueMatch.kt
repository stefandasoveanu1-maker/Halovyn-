package app.halovyn.visualizer

/**
 * Alege limba aplicației cea mai apropiată de limba telefonului, pentru prima deschidere.
 * Nu aruncă niciodată: o etichetă lipsă sau ciudată (unele ROM-uri) dă „ro”.
 */
object TongueMatch {
    const val FALLBACK = "ro"

    /** [tag] e eticheta BCP 47 a telefonului (ex. „pt-BR”, „zh-Hans-CN”), [codes] codurile limbilor din aplicație. */
    fun pick(tag: String?, codes: Array<String>): String {
        if (tag == null) {
            return FALLBACK
        }
        val parts = tag.trim().replace('_', '-').split('-').filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            return FALLBACK
        }
        val lang = old(parts[0].lowercase())
        var script = ""
        var region = ""
        for (i in 1 until parts.size) {
            val part = parts[i]
            if (part.length == 4 && script.isEmpty() && region.isEmpty()) {
                script = part.lowercase()
            } else if ((part.length == 2 || (part.length == 3 && part.all { it.isDigit() })) && region.isEmpty()) {
                region = part.uppercase()
            }
        }
        if (lang == "zh") {
            // Chineza tradițională: scrierea Hant sau regiunile Taiwan, Hong Kong, Macao.
            val wanted = if (script == "hant" || (script.isEmpty() && (region == "TW" || region == "HK" || region == "MO"))) "zh-TW" else "zh-CN"
            return find(wanted, codes) ?: FALLBACK
        }
        // Întâi limba cu regiunea exactă (ex. „pt-BR”), apoi doar limba (ex. „pt”).
        if (region.isNotEmpty()) {
            val exact = find("$lang-$region", codes)
            if (exact != null) {
                return exact
            }
        }
        return find(lang, codes) ?: FALLBACK
    }

    private fun old(lang: String): String {
        return when (lang) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            "no", "nn" -> "nb"
            "tl" -> "fil"
            "mo" -> "ro"
            else -> lang
        }
    }

    private fun find(code: String, codes: Array<String>): String? {
        for (one in codes) {
            if (one.equals(code, ignoreCase = true)) {
                return one
            }
        }
        return null
    }
}
