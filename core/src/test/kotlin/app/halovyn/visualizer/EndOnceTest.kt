package app.halovyn.visualizer

object EndOnceTest {
    @JvmStatic fun main(args: Array<String>) {
        // Ultima piesă cu oprire la capăt: pauza și starea „terminat” vin una după alta.
        var end: EndOnce = EndOnce()
        check(end.pausedAtEnd(), "pauza de la capat anunta sfarsitul")
        check(!end.stateEnded(), "starea terminat dupa pauza nu se mai anunta")
        // Fără oprire la capăt: doar starea „terminat”, care se anunță.
        end = EndOnce()
        check(end.stateEnded(), "fara pauza, starea terminat se anunta")
        check(end.stateEnded(), "fiecare stare terminat fara pauza se anunta")
        // Pauză la capăt în mijlocul listei, apoi „Redă”: piesa următoare se termină normal.
        end = EndOnce()
        check(end.pausedAtEnd(), "pauza in mijlocul listei se anunta")
        end.reset()
        check(end.stateEnded(), "dupa reluare, sfarsitul urmator se anunta")
        // Două piese la rând oprite la capăt: fiecare pauză se anunță.
        end = EndOnce()
        check(end.pausedAtEnd(), "prima pauza")
        end.reset()
        check(end.pausedAtEnd(), "a doua pauza")
        check(!end.stateEnded(), "starea terminat a ultimei piese nu se dubleaza")
        check(end.stateEnded(), "o stare terminat noua, fara pauza, se anunta")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
