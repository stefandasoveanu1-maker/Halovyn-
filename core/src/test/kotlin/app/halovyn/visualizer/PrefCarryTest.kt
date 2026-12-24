package app.halovyn.visualizer

object PrefCarryTest {
    @JvmStatic fun main(args: Array<String>) {
        check(PrefCarry.carry("darkMode", true), "comutatorul trece")
        check(PrefCarry.carry("volume", 0.5f), "volumul trece")
        check(PrefCarry.carry("speed", 3), "numerele trec")
        check(PrefCarry.carry("lang", "pt-BR"), "limba trece")
        check(PrefCarry.carry("bands", "0,1,2,-3,4"), "egalizatorul trece")
        check(!PrefCarry.carry("wizardDone", true), "ghidul se reia pe telefonul nou")
        check(!PrefCarry.carry("langSystem", "ro"), "limba vazuta in Setari se citeste din nou")
        check(!PrefCarry.carry("captureNo", true), "raspunsul la microfon se cere din nou")
        check(!PrefCarry.carry("heard", 10), "contoarele raman pe telefon")
        check(!PrefCarry.carry("pos:content://media/external/audio/media/12", 1000L), "pozitia piesei ramane pe telefon")
        check(!PrefCarry.carry("mark:file:///sdcard/a.mp3", 5), "marcajul piesei ramane pe telefon")
        check(!PrefCarry.carry("loopA:x", 5), "bucla A")
        check(!PrefCarry.carry("loopB:x", 5), "bucla B")
        check(!PrefCarry.carry(PermitGate.key("android.permission.RECORD_AUDIO"), true), "refuzul microfonului se cere din nou")
        check(!PrefCarry.carry(PermitGate.key("android.permission.READ_MEDIA_AUDIO"), true), "refuzul muzicii se cere din nou")
        check(!PrefCarry.carry("haltOnce", true), "oprirea dupa piesa curenta e de moment")
        check(!PrefCarry.carry("favOnly", true), "filtrul favoritelor nu trece fara favorite")
        check(!PrefCarry.watch("searchHistory") && !PrefCarry.carry("searchHistory", "abc"), "istoricul cautarilor ramane pe telefon")
        check(PrefCarry.carry("favNext", true), "favoritele intai trec (fara favorite merge in ordine)")
        check(!PrefCarry.carry("color", "content://media/external/images/1"), "adresele nu trec")
        check(!PrefCarry.carry("color", "file:///sdcard/a"), "fisierele nu trec")
        check(!PrefCarry.carry("color", "/storage/emulated/0/a"), "caile nu trec")
        check(!PrefCarry.carry("lista", "x".repeat(PrefCarry.MAX_TEXT + 1)), "textele lungi nu trec")
        check(PrefCarry.carry("lista", "x".repeat(PrefCarry.MAX_TEXT)), "textul la limita trece")
        check(!PrefCarry.carry("set", hashSetOf("a")), "multimile nu trec")
        check(!PrefCarry.carry("x", null), "valoarea lipsa")
        check(!PrefCarry.carry(null, true), "cheia lipsa")
        check(!PrefCarry.carry("", true), "cheia goala")
        check(!PrefCarry.carry(PrefCarry.RESTORED, 1L), "semnul restaurarii ramane pe telefon")
        check(!PrefCarry.watch(PrefCarry.RESTORED), "semnul restaurarii nu trezeste copia")
        check(PrefCarry.bringBack(mapOf(PrefCarry.RESTORED to 5L), emptyMap<String, Any?>()).isEmpty(), "semnul restaurarii nu se readuce")
        check(PrefCarry.watch(null), "stergerea tuturor setarilor reface copia")
        check(!PrefCarry.watch("heard"), "contorul nu trezeste copia")

        // Copia se tine la zi: chei noi, schimbate si sterse; restul nu se rescrie.
        val source: HashMap<String, Any?> = hashMapOf("darkMode" to true, "volume" to 0.7f, "heard" to 9, "pos:a" to 5L, "lang" to "en")
        val copy: HashMap<String, Any?> = hashMapOf("darkMode" to true, "volume" to 0.5f, "speed" to 2, "heard" to 3)
        var plan: PrefCarry.Plan = PrefCarry.mirror(source, copy)
        check(plan.put == mapOf("volume" to 0.7f, "lang" to "en"), "se scriu doar cele schimbate: " + plan.put)
        check(plan.drop.toSet() == setOf("speed", "heard"), "se sterg cele disparute si cele legate de telefon: " + plan.drop)
        val after: HashMap<String, Any?> = HashMap(copy)
        for (key in plan.drop) {
            after.remove(key)
        }
        after.putAll(plan.put)
        check(PrefCarry.mirror(source, after).isEmpty(), "a doua trecere nu mai scrie nimic")
        check(PrefCarry.mirror(HashMap<String, Any?>(), HashMap<String, Any?>()).isEmpty(), "totul gol")

        // Pe telefonul nou se readuc doar setarile care lipsesc.
        val backup: HashMap<String, Any?> = hashMapOf("darkMode" to true, "lang" to "de", "volume" to 0.4f, "wizardDone" to true)
        val now: HashMap<String, Any?> = hashMapOf("lang" to "ro")
        val back: Map<String, Any> = PrefCarry.bringBack(backup, now)
        check(back == mapOf("darkMode" to true, "volume" to 0.4f), "limba aleasa acum ramane, ghidul nu se sare: " + back)
        check(PrefCarry.bringBack(HashMap<String, Any?>(), now).isEmpty(), "fara copie nu se readuce nimic")
    }

    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
