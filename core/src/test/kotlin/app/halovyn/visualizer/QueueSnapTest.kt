package app.halovyn.visualizer

object QueueSnapTest {
    @JvmStatic fun main(args: Array<String>) {
        val empty = QueueSnap(emptyList(), emptyList(), -1, 1)
        check(empty.json() == "{\"u\":[],\"n\":[],\"i\":-1}", "lista goala")

        val snap = QueueSnap(
            listOf("content://media/external/audio/media/12", "file:///sdcard/Muzică/a\"b\\c.flac"),
            listOf("Piesă unu", "linie\nnouă\ttab\u0001"),
            1,
            2,
        )
        check(
            snap.json() == "{\"u\":[\"content://media/external/audio/media/12\",\"file:///sdcard/Muzică/a\\\"b\\\\c.flac\"]," +
                "\"n\":[\"Piesă unu\",\"linie\\nnouă\\ttab\\u0001\"],\"i\":1}",
            "ghilimele, bara inversa si caractere de control escapate",
        )

        // Nume lipsă: se scriu goale, ca la citire să fie luate din adresă.
        val short = QueueSnap(listOf("a", "b"), listOf("A"), 0, 3)
        check(short.json() == "{\"u\":[\"a\",\"b\"],\"n\":[\"A\",\"\"],\"i\":0}", "nume lipsa")

        // Separatorii de linie Unicode nu rămân bruți în fișier.
        val sep = StringBuilder()
        QueueSnap.quote(sep, "x y")
        check(sep.toString() == "\"x\\u2028y\"", "separator de linie")

        check(snap.sameAs(QueueSnap(ArrayList(snap.keys), ArrayList(snap.names), 1, 9)), "acelasi continut")
        check(!snap.sameAs(QueueSnap(snap.keys, snap.names, 0, 9)), "alt indice")

        // Lista citită din fișier, neschimbată: nu se mai rescrie la pornire.
        val disk = QueueSnap.onDisk(listOf("a", "b"), listOf("A", "B"), 1)
        check(QueueSnap(listOf("a", "b"), listOf("A", "B"), 1, 4).sameAs(disk), "lista citita neschimbata")
        check(disk.seq == 0L, "fisierul citit e mai vechi decat orice copie noua")
        // Nume lipsă în fișier, completate la citire: se scrie o dată, ca data viitoare să nu mai fie căutate.
        val missing = QueueSnap.onDisk(listOf("a", "b"), listOf("A"), 0)
        check(missing.json() == short.json(), "acelasi text ca fisierul")
        check(!QueueSnap(listOf("a", "b"), listOf("A", "b.mp3"), 0, 5).sameAs(missing), "nume completate se scriu")
        // Nume în plus în fișier (fără adresă) nu contează: json() nu le scrie.
        check(QueueSnap(listOf("a"), listOf("A"), 0, 6).sameAs(QueueSnap.onDisk(listOf("a"), listOf("A", "X"), 0)), "nume in plus")
        // Piese adăugate sau alt indice față de fișier: se scrie.
        check(!QueueSnap(listOf("a", "b", "c"), listOf("A", "B", "C"), 1, 7).sameAs(disk), "piesa noua")
        check(!QueueSnap(listOf("a", "b"), listOf("A", "B"), 0, 8).sameAs(disk), "alt indice fata de fisier")
        check(!snap.sameAs(QueueSnap(snap.keys.reversed(), snap.names, 1, 9)), "alta ordine")
        check(!snap.sameAs(QueueSnap(snap.keys, listOf("x", "y"), 1, 9)), "alte nume")
        check(!snap.sameAs(null), "nimic scris inca")

        // O listă mare se construiește repede și cu un singur șir.
        val keys = ArrayList<String>()
        val names = ArrayList<String>()
        for (i in 0 until 20000) {
            keys.add("content://media/external/audio/media/$i")
            names.add("Piesa $i")
        }
        val big = QueueSnap(keys, names, 19999, 4).json()
        check(big.startsWith("{\"u\":[\"content://media/external/audio/media/0\"") && big.endsWith("\"Piesa 19999\"],\"i\":19999}"), "lista mare")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
