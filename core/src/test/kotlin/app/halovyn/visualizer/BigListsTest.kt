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

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("liste mari in fisiere ok")
    }
}
