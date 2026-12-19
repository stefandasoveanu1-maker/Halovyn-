package app.halovyn.visualizer

object PlayTallyTest {
    private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw AssertionError("statistici: " + what)
        }
    }
    @JvmStatic fun main(args: Array<String>) {
        var list = PlayTally.bump(ArrayList(), "content://m/1", "Unu.mp3")
        list = PlayTally.bump(list, "content://m/2", "Doi.flac")
        list = PlayTally.bump(list, "content://m/1", "")
        check(list.size == 2 && list[1].key == "content://m/1" && list[1].count == 2 && list[1].name == "Unu.mp3", "numără și păstrează numele")
        val back = PlayTally.parse(PlayTally.write(list))
        check(back.size == 2 && back[0].key == "content://m/2" && back[1].count == 2 && back[1].name == "Unu.mp3", "citește ce scrie")
        val tabs = PlayTally.bump(ArrayList(), "a\tb", "x\ty\nz")
        check(PlayTally.parse(PlayTally.write(tabs))[0].name == "x y z" && tabs[0].key == "a b", "fără TAB și rând nou")
        check(PlayTally.bump(ArrayList(), "  ", "x").isEmpty() && PlayTally.bump(ArrayList(), null, "x").isEmpty(), "fără adresă nu se numără")
        val bad = PlayTally.parse("x\ty\tz\n3\t\tn\n-1\tk\tn\n2\tk\tNume\n5\tk\tdublură\nrând\n")
        check(bad.size == 1 && bad[0].count == 2 && bad[0].name == "Nume", "rândurile stricate se sar")
        check(PlayTally.parse(null).isEmpty() && PlayTally.parse("").isEmpty(), "gol")
        var capped = ArrayList<PlayTally.Entry>()
        capped = PlayTally.bump(capped, "a", "A", 3)
        capped = PlayTally.bump(capped, "a", "A", 3)
        capped = PlayTally.bump(capped, "b", "B", 3)
        capped = PlayTally.bump(capped, "c", "C", 3)
        capped = PlayTally.bump(capped, "d", "D", 3)
        check(capped.size == 3 && capped.none { it.key == "b" } && capped.last().key == "d", "limita scoate cea mai puțin ascultată, cea mai veche")
        val top = PlayTally.top(PlayTally.parse("1\tx\tX\n4\ty\tY\n1\tz\tZ\n2\tw\tW\n"), 3)
        check(top.map { it.key } == listOf("y", "w", "z"), "ordinea: număr, apoi cea mai recentă: " + top.map { it.key })
        check(PlayTally.top(top, 0).isEmpty(), "zero")
        val max = PlayTally.bump(PlayTally.parse("" + Int.MAX_VALUE + "\tm\tM\n"), "m", "M")
        check(max[0].count == Int.MAX_VALUE, "fără depășire")
        System.out.println("statistici ok")
    }
}
