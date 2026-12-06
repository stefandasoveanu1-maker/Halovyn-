package app.halovyn.visualizer

object FaultLogTest {
    @JvmStatic fun main(args: Array<String>) {
        // Fișierul fault.log se termină mereu cu „\n”, deci are un ultim rând gol.
        // Cu 1-3 erori salvate, citirea se bloca la nesfârșit (ANR la pornirea serviciului).
        for (count in 1..4) {
            val log = FaultLog()
            for (i in 0 until count) {
                log.add("open", "piesa" + i, "detaliu " + i)
            }
            val again = FaultLog()
            val reader = Thread { again.load(log.pack() + "\n") }
            reader.isDaemon = true
            reader.start()
            reader.join(2000)
            check(!reader.isAlive, "citirea cu " + count + " erori nu se blocheaza")
            check(again.items().size == count, "se pastreaza " + count + " erori")
            check(again.items().get(0).name == "piesa" + (count - 1), "ordinea erorilor " + count)
        }
        val broken = FaultLog()
        val reader = Thread { broken.load("\n\nfara-tab\ncod\t\n\tnume\tdetaliu\n\n") }
        reader.isDaemon = true
        reader.start()
        reader.join(2000)
        check(!reader.isAlive, "fisier stricat nu blocheaza")
        check(broken.items().size == 1 && broken.items().get(0).name == "nume" && broken.items().get(0).code == "read", "rand valid din fisier stricat")
        val empty = FaultLog()
        empty.load("")
        empty.load(null)
        check(empty.items().isEmpty(), "fisier gol")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
