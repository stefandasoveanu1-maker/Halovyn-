package app.halovyn.visualizer

/**
 * Favoritele stau într-un fișier de setări separat (halovyn_lists.xml), nu în halovyn.xml. Playlisturile
 * și lista păstrată („Păstrează lista”) stăteau și ele aici; acum sunt în fișiere JSON proprii (BigLists).
 *
 * halovyn.xml e citit întreg pe firul principal la fiecare deschidere (limba din attachBaseContext,
 * setările din onCreate), iar fiecare setare mică schimbată (culoare, mod, volum) îl rescrie întreg.
 * Cu mii de adrese de piese în el (lista păstrată nu are limită), fișierul ajungea la câțiva MB:
 * pornire lentă și „Aplicația nu răspunde” la onPause/onStop, unde Android așteaptă scrierea,
 * mai ales pe telefoanele lente pe 32 de biți, cu 1–2 GB RAM și memorie eMMC.
 */
object ListStore {
    const val FILE = "halovyn_lists"

    /**
     * Cheile mutate din halovyn.xml în halovyn_lists.xml: doar favoritele. Lista păstrată („kept”,
     * „keptNames”) și playlisturile („lists”) se mută direct în fișiere JSON proprii (vezi BigLists),
     * fără să mai treacă prin halovyn_lists.xml.
     */
    @JvmField val KEYS: Array<String> = arrayOf("favs")

    /**
     * Ce se copiază din fișierul vechi în cel nou: doar cheile care sunt în cel vechi și lipsesc
     * din cel nou. O valoare scrisă deja în fișierul nou (după o migrare întreruptă sau o schimbare
     * făcută între timp) nu e niciodată înlocuită cu cea veche.
     */
    @JvmStatic fun toCopy(inOld: (String) -> Boolean, inNew: (String) -> Boolean): List<String> {
        val out = ArrayList<String>()
        for (key in KEYS) {
            if (inOld(key) && !inNew(key)) {
                out.add(key)
            }
        }
        return out
    }

    /**
     * Ce se șterge din fișierul vechi: doar cheile mutate găsite acolo care sunt deja pe disc în fișierul
     * nou, adică citite din el la pornirea procesului, nu doar scrise acum. apply() nu spune dacă scrierea
     * a reușit (memorie internă plină, des pe telefoanele cu 16–32 GB și Android Go), deci o cheie copiată
     * acum se șterge din fișierul vechi abia la pornirea următoare, după ce a fost citită de pe disc. Așa
     * favoritele, playlisturile și lista păstrată nu se pot pierde din ambele fișiere.
     */
    @JvmStatic fun toDrop(inOld: (String) -> Boolean, onDisk: (String) -> Boolean): List<String> {
        val out = ArrayList<String>()
        for (key in KEYS) {
            if (inOld(key) && onDisk(key)) {
                out.add(key)
            }
        }
        return out
    }

    /** Citirea unei chei: fișierul nou are întâietate; până la migrare valoarea vine din cel vechi. */
    @JvmStatic fun <T> pick(inNew: Boolean, fromNew: () -> T, fromOld: () -> T): T {
        return if (inNew) fromNew() else fromOld()
    }
}
