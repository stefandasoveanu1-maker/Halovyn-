package app.halovyn.visualizer

object SearchHistoryTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        check(SearchHistory.list(null).isEmpty() && SearchHistory.list("").isEmpty(), "istoric gol")
        check(SearchHistory.add(null, "  ") == "", "căutarea goală nu intră")
        check(SearchHistory.add("a\nb", null) == "a\nb", "null lasă istoricul neschimbat")

        var raw: String = ""
        for (q in arrayOf("unu", "doi", "trei", "patru", "cinci", "șase")) {
            raw = SearchHistory.add(raw, q)
        }
        check(SearchHistory.list(raw) == listOf("șase", "cinci", "patru", "trei", "doi"), "cele mai noi 5, cea nouă prima")

        raw = SearchHistory.add(raw, "  TREI ")
        check(SearchHistory.list(raw) == listOf("TREI", "șase", "cinci", "patru", "doi"), "repetata urcă în față, fără dublură")

        check(SearchHistory.list("a\nA\n\n b \nc") == listOf("a", "b", "c"), "rânduri goale și dubluri stricate se curăță")
        check(SearchHistory.list("1\n2\n3\n4\n5\n6\n7").size == SearchHistory.MAX, "un istoric prea lung se taie la citire")

        check(SearchHistory.add("", "rând\nnou") == "rând nou", "fără rânduri noi în căutare")
        val long: String = "x".repeat(200)
        check(SearchHistory.tidy(long).length == SearchHistory.LONGEST, "textul lung se taie")
        val emoji: String = "a".repeat(SearchHistory.LONGEST - 1) + "\uD83C\uDFB5" + "b"
        val cut: String = SearchHistory.tidy(emoji)
        check(cut.length == SearchHistory.LONGEST - 1 && !Character.isHighSurrogate(cut[cut.length - 1]), "emoji netăiat în două")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("istoricul căutărilor ok")
    }
}
