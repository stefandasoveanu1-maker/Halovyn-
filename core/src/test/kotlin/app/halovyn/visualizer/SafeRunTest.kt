package app.halovyn.visualizer

object SafeRunTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        var ran = false
        var seen: Throwable? = null
        check(SafeRun.run(Runnable { ran = true }, { seen = it }), "sarcina normala")
        check(ran && seen == null, "sarcina normala ruleaza fara eroare")

        check(!SafeRun.run(Runnable { listOf<Int>().get(3) }, { seen = it }), "indice gresit nu scapa")
        check(seen is IndexOutOfBoundsException, "eroarea ajunge la jurnal")

        seen = null
        check(!SafeRun.run(Runnable { throw IllegalStateException("player eliberat") }, { seen = it }), "IllegalStateException nu scapa")
        check(seen is IllegalStateException, "IllegalStateException notata")

        check(!SafeRun.run(Runnable { throw SecurityException("fara drept") }, { throw RuntimeException("jurnal stricat") }), "jurnalul stricat nu scapa")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("sarcini pe firul principal ok")
    }
}
