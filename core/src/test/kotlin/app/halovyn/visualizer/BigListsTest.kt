package app.halovyn.visualizer

object BigListsTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(BigLists.DIR == "lists", "dosarul (exclus din backup)")
        check(BigLists.KEPT_KEYS.toList() == listOf("kept", "keptNames"), "cheile listei pastrate")

        // Prima pornire după actualizare: lista e doar în setări, se copiază în fișier.
        check(BigLists.step(false, true) == BigLists.COPY, "copiaza in fisier")
        // Copiată la pornirea anterioară, dar ștergerea din setări nu a ajuns pe disc: doar se șterge.
        check(BigLists.step(true, true) == BigLists.DROP, "nu suprascrie fisierul")
        // Instalare nouă sau migrare încheiată.
        check(BigLists.step(false, false) == BigLists.NONE, "nimic de mutat")
        check(BigLists.step(true, false) == BigLists.NONE, "migrare incheiata")

        // Citirea: fișierul are întâietate; setările doar cât timp fișierul lipsește.
        check(BigLists.pick("nou", { "vechi" }) == "nou", "citeste din fisier")
        check(BigLists.pick<String>(null, { "vechi" }) == "vechi", "citeste din setari pana la migrare")
        check(BigLists.pick<String>(null, { null }) == null, "nicio lista")

        // JSON stricat: fișierul se pune deoparte înainte de scriere; setările vechi rămân neatinse.
        check(BigLists.setAside(true), "fisier stricat pus deoparte")
        check(!BigLists.setAside(false), "setarile vechi nu se redenumesc")
        check(BigLists.PLAYLISTS + BigLists.BAD == "playlists.json.bad", "numele copiei stricate")

        // Adresele se găsesc și în JSON întreg (cu „\\/” cum îl scrie org.json), și în unul tăiat.
        val whole = "{\"Rock\":{\"u\":[\"content:\\/\\/media\\/1\",\"file:\\/\\/\\/sdcard\\/\\u0219.mp3\"],\"n\":[\"Unu\",\"Doi \\\"2\\\"\"]}}"
        val found = LinkedHashSet<String>()
        BigLists.salvage(whole, found)
        check(found.toList() == listOf("content://media/1", "file:///sdcard/\u0219.mp3"), "adrese din json intreg: " + found)
        val cut = LinkedHashSet<String>()
        BigLists.salvage("{\"u\":[\"content://a/1\",\"content://a/2\",\"conte", cut)
        check(cut.toList() == listOf("content://a/1", "content://a/2"), "adrese din json taiat: " + cut)
        val none = ArrayList<String>()
        BigLists.salvage(null, none)
        BigLists.salvage("", none)
        BigLists.salvage("\"", none)
        BigLists.salvage("\"\\", none)
        BigLists.salvage("\"\\u12\"", none)
        BigLists.salvage("[\"://x\",\"fara adresa\"]", none)
        check(none.isEmpty(), "fara adrese: " + none)
        check(BigLists.KEPT + BigLists.BAD == "kept.json.bad", "copia stricata a listei pastrate")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("liste mari in fisiere ok")
    }
}
