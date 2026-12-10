package app.halovyn.visualizer

object QueueFileTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(QueueFile.before(false, 0L) == QueueFile.MISSING, "fisier lipsa")
        check(QueueFile.before(false, 500L) == QueueFile.MISSING, "nu e fisier")
        check(QueueFile.before(true, 0L) == QueueFile.MISSING, "fisier gol")
        check(QueueFile.before(true, 120L) == QueueFile.READ, "fisier mic se citeste")
        check(QueueFile.before(true, QueueFile.MAX_BYTES) == QueueFile.READ, "la limita se citeste")
        check(QueueFile.before(true, QueueFile.MAX_BYTES + 1L) == QueueFile.TOO_BIG, "peste limita se pune deoparte")
        check(QueueFile.fits(10), "lista mica se scrie")
        check(QueueFile.fits(QueueFile.MAX_BYTES.toInt()), "la limita se scrie")
        check(!QueueFile.fits(QueueFile.MAX_BYTES.toInt() + 1), "peste limita nu se scrie")
        check(!QueueFile.fits(0), "nimic de scris")
        // Orice listă scrisă trebuie să poată fi citită înapoi.
        check(QueueFile.before(true, QueueFile.MAX_BYTES) == QueueFile.READ && QueueFile.fits(QueueFile.MAX_BYTES.toInt()), "scris = citit")
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("fisierul listei ok")
    }
}
