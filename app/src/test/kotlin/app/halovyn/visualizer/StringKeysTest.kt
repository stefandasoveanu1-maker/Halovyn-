package app.halovyn.visualizer

import java.io.File

/**
 * Verifică textele traduse direct din fișierele de resurse:
 * - fiecare cheie din values/strings.xml (româna, limba de bază) există în fiecare values-XX/strings.xml,
 *   ca un telefon în altă limbă să nu vadă texte în română în mijlocul interfeței traduse;
 * - formatele (%1$d, %1$s, %2$d...) sunt aceleași ca în română, altfel getString(..., n) cade;
 * - niciun text nu conține un rând nou real (Android îl afișează ca spațiu și ascunde greșeli de traducere,
 *   cum era cuvântul în plus de la începutul textelor în amharică, gujarati și punjabi).
 * - numele Halovyn rămâne scris cu litere latine (nu „Галовин” sau „हेलोविन”, care se citesc „Halloween”).
 * Numele aplicației (app_name) e același în toate limbile și rămâne doar în values/.
 * values-ro e o copie parțială a limbii de bază și cade oricum pe values/.
 */
object StringKeysTest {
    private val ENTRY: Regex = Regex("<string name=\"([^\"]+)\"([^>]*)>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
    private val FORMAT: Regex = Regex("%[0-9]+\\$[a-z]")

    @JvmStatic fun main(args: Array<String>) {
        val res: File = File("src/main/res")
        check(res.isDirectory, "lipsește folderul de resurse: " + res.absolutePath)
        val base: Map<String, String> = read(File(res, "values/strings.xml"))
        check(base.size > 100, "prea puține texte în values/strings.xml: " + base.size)
        val dirs: List<File> = res.listFiles()!!.filter { it.isDirectory && it.name.startsWith("values-") && File(it, "strings.xml").isFile }
        check(dirs.size > 50, "prea puține limbi: " + dirs.size)
        val faults: ArrayList<String> = ArrayList()
        for (dir in dirs.sortedBy { it.name }) {
            val lang: Map<String, String> = read(File(dir, "strings.xml"))
            for ((key, text) in lang) {
                if (text.contains('\n')) {
                    faults.add(dir.name + "/" + key + ": rând nou în text")
                }
                if (text.contains("<string")) {
                    faults.add(dir.name + "/" + key + ": alt text încuibat în el")
                }
                val wanted: String? = base[key]
                if (wanted != null && wanted.contains("Halovyn") && !text.contains("Halovyn")) {
                    faults.add(dir.name + "/" + key + ": numele Halovyn e tradus sau transliterat")
                }
                if (wanted != null && formats(wanted) != formats(text)) {
                    faults.add(dir.name + "/" + key + ": formate " + formats(text) + " în loc de " + formats(wanted))
                }
            }
            if (dir.name == "values-ro") {
                continue
            }
            for (key in base.keys) {
                if (key == "app_name") {
                    continue
                }
                if (!lang.containsKey(key)) {
                    faults.add(dir.name + ": lipsește „" + key + "”")
                }
            }
        }
        for ((key, text) in base) {
            if (text.contains('\n')) {
                faults.add("values/" + key + ": rând nou în text")
            }
        }
        check(faults.isEmpty(), faults.size.toString() + " probleme în traduceri:\n" + faults.take(40).joinToString("\n"))
        println("traduceri ok: " + dirs.size + " limbi, " + base.size + " texte")
    }

    private fun read(file: File): Map<String, String> {
        val out: LinkedHashMap<String, String> = LinkedHashMap()
        for (match in ENTRY.findAll(file.readText())) {
            if (match.groupValues[2].contains("translatable=\"false\"")) {
                continue
            }
            out[match.groupValues[1]] = match.groupValues[3]
        }
        return out
    }

    private fun formats(text: String): List<String> {
        return FORMAT.findAll(text).map { it.value }.toList().sorted()
    }

    private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw AssertionError(what)
        }
    }
}
