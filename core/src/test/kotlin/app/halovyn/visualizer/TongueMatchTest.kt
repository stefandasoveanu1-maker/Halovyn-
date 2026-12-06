package app.halovyn.visualizer

object TongueMatchTest {
    @JvmStatic fun main(args: Array<String>) {
        val codes = arrayOf("en", "fil", "he", "id", "nb", "pt", "pt-BR", "ro", "sr", "zh-CN", "zh-TW", "de")
        check(TongueMatch.pick("pt-BR", codes) == "pt-BR", "portugheza din Brazilia nu mai alege pt")
        check(TongueMatch.pick("pt-PT", codes) == "pt", "portugheza europeana")
        check(TongueMatch.pick("zh-Hans-CN", codes) == "zh-CN", "chineza simplificata cu scriere")
        check(TongueMatch.pick("zh-Hant-TW", codes) == "zh-TW", "chineza traditionala cu scriere")
        check(TongueMatch.pick("zh-HK", codes) == "zh-TW", "Hong Kong")
        check(TongueMatch.pick("zh", codes) == "zh-CN", "chineza fara regiune")
        check(TongueMatch.pick("sr-Latn-RS", codes) == "sr", "sarba cu scriere latina")
        check(TongueMatch.pick("iw-IL", codes) == "he", "ebraica, cod vechi")
        check(TongueMatch.pick("in_ID", codes) == "id", "indoneziana, cod vechi cu _")
        check(TongueMatch.pick("no-NO", codes) == "nb", "norvegiana")
        check(TongueMatch.pick("tl-PH", codes) == "fil", "filipineza")
        check(TongueMatch.pick("de-DE-u-nu-latn", codes) == "de", "extensii in eticheta")
        check(TongueMatch.pick("en-US", codes) == "en", "engleza")
        check(TongueMatch.pick("ro-RO", codes) == "ro", "romana")
        check(TongueMatch.pick("ko-KR", codes) == "ro", "limba lipsa da romana")
        check(TongueMatch.pick(null, codes) == "ro", "fara eticheta")
        check(TongueMatch.pick("", codes) == "ro", "eticheta goala")
        check(TongueMatch.pick("und", codes) == "ro", "limba nedefinita")
        check(TongueMatch.pick("--", codes) == "ro", "eticheta stricata")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
