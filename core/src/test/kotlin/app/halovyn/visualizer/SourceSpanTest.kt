package app.halovyn.visualizer

object SourceSpanTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(SourceSpan.length(4096L) == 4096L, "lungime cunoscuta")
        check(SourceSpan.length(-1L) == SourceSpan.WHOLE, "lungime necunoscuta")
        check(SourceSpan.length(0L) == SourceSpan.WHOLE, "lungime zero")
        check(SourceSpan.offset(512L) == 512L, "inceput in arhiva")
        check(SourceSpan.offset(-3L) == 0L, "inceput negativ")
        // Adresele content:// nu se mai deschid pe firul principal.
        check(!SourceSpan.mainMayOpen("content", false), "content pe firul principal")
        check(!SourceSpan.mainMayOpen("CONTENT", false), "content cu majuscule")
        check(SourceSpan.mainMayOpen("file", false), "fisier local")
        check(SourceSpan.mainMayOpen(null, false), "fara schema")
        check(SourceSpan.mainMayOpen("content", true), "dsd ramane ca inainte")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("sursa piesei ok")
    }
}
