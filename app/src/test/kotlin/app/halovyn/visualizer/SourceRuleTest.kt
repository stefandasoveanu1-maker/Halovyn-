package app.halovyn.visualizer

import java.io.File

/**
 * Reguli verificate direct în sursele aplicației:
 * - niciun câmp nu ține o referință de funcție („val x = this::f”). Kotlin o păstrează ca KFunction și,
 *   la fiecare trecere spre Runnable / ascultător Java, creează alt obiect. Atunci removeCallbacks,
 *   removeListener sau abandonAudioFocus nu mai găsesc ce s-a adăugat: temporizatorul nu se anula,
 *   ascultătorii se adunau și țineau ferestrele închise în memorie. Se scrie „Runnable { f() }”.
 * - dacă manifestul scoate providerul androidx.startup, HalovynApp scrie singur profilul de pornire
 *   (ProfileInstaller.writeProfile). Altfel profilul nu ajunge pe telefon la instalarea din APK.
 * - permisiunile se cer doar prin askPermit din MainActivity, singurul loc care prinde
 *   ActivityNotFoundException pe telefoanele fără fereastra de permisiuni a sistemului.
 * - un fir nou se pornește prin FireStart sau într-un try care prinde Throwable: Thread.start()
 *   aruncă OutOfMemoryError („pthread_create failed”) pe telefoanele pe 32 de biți cu memorie
 *   puțină, iar pe firul principal închidea aplicația.
 * - în layout-urile de rânduri pentru liste (numele conține „row” sau „item”), căsuțele, comutatoarele
 *   și butoanele au android:focusable="false". Un copil focalizabil face ca ListView să ignore atingerea
 *   rândului (AbsListView.onTouchUp verifică hasExplicitFocusable), deci setOnItemClickListener nu mai
 *   pornea piesa atinsă din Coadă.
 */
object SourceRuleTest {
    private val HELD_REF: Regex = Regex("""^\s*(private\s+|internal\s+|protected\s+)?(val|var)\s+\w+\s*(:[^=]+)?=\s*(this(@\w+)?)?::\w+\s*$""")

    @JvmStatic fun main(args: Array<String>) {
        val sources: File = File("src/main/kotlin")
        check(sources.isDirectory, "lipsește folderul de surse: " + sources.absolutePath)
        val bad: ArrayList<String> = ArrayList<String>()
        sources.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (HELD_REF.matches(line)) {
                    bad.add(file.name + ":" + (index + 1) + ": " + line.trim())
                }
            }
        }
        check(bad.isEmpty(), "câmpuri care țin o referință de funcție (folosește Runnable { f() }):\n" + bad.joinToString("\n"))

        val manifest: String = File("src/main/AndroidManifest.xml").readText()
        if (manifest.contains("androidx.startup.InitializationProvider") && manifest.contains("tools:node=\"remove\"")) {
            val app: String = File(sources, "app/halovyn/visualizer/HalovynApp.kt").readText()
            check(app.contains("ProfileInstaller.writeProfile("), "providerul androidx.startup e scos, dar HalovynApp nu scrie profilul de pornire")
        }
        val asks: ArrayList<String> = ArrayList<String>()
        sources.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.forEach { file ->
            file.readLines().forEachIndexed { index, line ->
                if (line.contains("requestPermissions(") && !line.trim().startsWith("//") && !line.contains("fun onRequestPermissionsResult")) {
                    asks.add(file.name + ":" + (index + 1) + ": " + line.trim())
                }
            }
        }
        check(asks.size == 1 && asks[0].startsWith("MainActivity.kt:"), "permisiunile se cer doar prin askPermit (prinde ActivityNotFoundException):\n" + asks.joinToString("\n"))
        val loose: ArrayList<String> = ArrayList<String>()
        sources.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.forEach { file ->
            val lines: List<String> = file.readLines()
            lines.forEachIndexed { index, line ->
                val start: Regex = Regex("""\b(\w+)(!!)?\.start\(\)""")
                val found: MatchResult = start.find(line) ?: return@forEachIndexed
                val name: String = found.groupValues[1]
                // Doar variabilele care țin un Thread creat în același fișier.
                val isThread: Boolean = lines.any { Regex("""\b""" + name + """\b[^=]*=\s*(object\s*:\s*)?Thread\(""").containsMatchIn(it) }
                if (!isThread) {
                    return@forEachIndexed
                }
                // Protejat dacă pornirea e într-un try al cărui catch (…: Throwable) urmează înainte de
                // următoarea funcție.
                var guarded = false
                for (j in index until Math.min(lines.size, index + 40)) {
                    if (Regex("""catch\s*\(\s*\w+\s*:\s*Throwable\s*\)""").containsMatchIn(lines[j])) {
                        guarded = true
                        break
                    }
                    if (lines[j].contains(" fun ")) {
                        break
                    }
                }
                if (!guarded) {
                    loose.add(file.name + ":" + (index + 1) + ": " + line.trim())
                }
            }
        }
        check(loose.isEmpty(), "fire pornite fără protecție (folosește FireStart.go / FireStart.spawn):\n" + loose.joinToString("\n"))
        val grabby: ArrayList<String> = ArrayList<String>()
        val widget: Regex = Regex("""<(CheckBox|Switch|ToggleButton|RadioButton|Button|ImageButton)\b[^>]*>""")
        File("src/main/res").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".xml") && it.parentFile.name.startsWith("layout") && (it.name.contains("row") || it.name.contains("item")) }
            .forEach { file ->
                widget.findAll(file.readText()).forEach { tag ->
                    if (!tag.value.contains("android:focusable=\"false\"")) {
                        grabby.add(file.name + ": " + tag.groupValues[1])
                    }
                }
            }
        check(grabby.isEmpty(), "rânduri de listă cu elemente focalizabile (ListView ignoră atingerea rândului; pune android:focusable=\"false\"):\n" + grabby.joinToString("\n"))
        println("SourceRuleTest: OK")
    }

    private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw AssertionError(what)
        }
    }
}
