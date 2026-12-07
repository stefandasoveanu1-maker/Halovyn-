package app.halovyn.visualizer

object ReportAgeTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val update = 1_796_600_000_000L
        // ANR-ul de pe codul 88 (Redmi, 6 decembrie), văzut după actualizarea la 89: nu se arată.
        check(!ReportAge.fresh(update - 13L * 3600_000L, update), "raport din versiunea veche")
        check(ReportAge.fresh(update + 60_000L, update), "raport dupa actualizare")
        check(ReportAge.fresh(update, update), "chiar la actualizare")
        check(ReportAge.fresh(update - 1000L, 0L), "ora instalarii necunoscuta")
        check(ReportAge.fresh(0L, update), "ora raportului necunoscuta")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("varsta raportului ok")
    }
}
