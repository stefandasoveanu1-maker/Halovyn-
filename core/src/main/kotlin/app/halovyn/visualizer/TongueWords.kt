package app.halovyn.visualizer

/**
 * Textele ghidului de început (ex. „Alege” / „Continuă”) arătate în limba aleasă, înainte ca aplicația
 * să treacă pe acea limbă. Fiecare limbă cere un context de configurare nou, iar pe Android 7.0–8.1
 * asta înseamnă un AssetManager nou care citește din nou toate resursele APK-ului (peste 90 de limbi):
 * zeci de milisecunde pe firul principal la fiecare atingere pe telefoanele lente pe 32 de biți.
 * Aici ținem minte textele deja citite, ca fiecare limbă să fie încărcată o singură dată.
 */
class TongueWords(private val max: Int = 8) {
    private val words = LinkedHashMap<String, IntArray>(16, 0.75f, true)
    private val texts = HashMap<String, String>()
    private var loads: Int = 0

    /** Textul cu cheia [res] în limba [code]; [load] citește toate textele cerute ([wanted]) într-o singură trecere. */
    fun line(code: String, res: Int, wanted: IntArray, load: (String, IntArray) -> Array<String?>?): String? {
        val key = code + "/" + res
        val kept = texts[key]
        if (kept != null) {
            words[code]
            return kept
        }
        val asked = if (wanted.contains(res)) wanted else wanted + res
        val got = try {
            load(code, asked)
        } catch (failed: RuntimeException) {
            null
        }
        loads++
        if (got == null || got.size != asked.size) {
            return null
        }
        for (i in asked.indices) {
            val text = got[i]
            if (text != null) {
                texts[code + "/" + asked[i]] = text
            }
        }
        words[code] = asked
        while (words.size > Math.max(1, max)) {
            val oldest = words.entries.iterator().next()
            for (r in oldest.value) {
                texts.remove(oldest.key + "/" + r)
            }
            words.remove(oldest.key)
        }
        return texts[key]
    }

    /** De câte ori s-a cerut încărcarea unei limbi (pentru teste). */
    fun loads(): Int = loads

    fun size(): Int = words.size

    fun clear() {
        words.clear()
        texts.clear()
    }
}
