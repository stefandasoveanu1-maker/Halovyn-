package app.halovyn.visualizer

object LangSyncTest {
    @JvmStatic fun main(args: Array<String>) {
        // Actualizare dintr-o versiune veche: limba aleasă în aplicație ajunge și în Setări.
        var step = LangSync.decide("", "de", null)
        check(step.adopt == null && step.push == "de" && step.record == "de", "prima sincronizare trimite limba din aplicatie")
        // Prima deschidere, nimic ales nicăieri: nu trimitem nimic, doar notăm.
        step = LangSync.decide("", "", null)
        check(step.adopt == null && step.push == null && step.record == "", "nimic ales nicaieri")
        // Limba aleasă în Setări înainte de actualizare (sau restaurată din backup) e preluată.
        step = LangSync.decide("fr", "de", null)
        check(step.adopt == "fr" && step.push == null && step.record == "fr", "prima sincronizare preia limba din Setari")
        step = LangSync.decide("fr", "fr", null)
        check(step.adopt == null && step.push == null && step.record == "fr", "aceeasi limba peste tot")
        // Omul schimbă limba în Setări → aplicația o preia.
        step = LangSync.decide("it", "de", "de")
        check(step.adopt == "it" && step.push == null && step.record == "it", "schimbare din Setari")
        // Omul alege „Limba sistemului” în Setări → aplicația urmează limba telefonului.
        step = LangSync.decide("", "de", "de")
        check(step.adopt == "" && step.push == null && step.record == "", "limba sistemului din Setari")
        // Omul schimbă limba în aplicație → o trimitem în Setări.
        step = LangSync.decide("de", "es", "de")
        check(step.adopt == null && step.push == "es" && step.record == "es", "schimbare din aplicatie")
        // Totul de acord: niciun pas (fără bucle de recreare).
        step = LangSync.decide("es", "es", "es")
        check(step.adopt == null && step.push == null && step.record == null, "totul de acord")
        // După fiecare pas aplicat, următorul apel nu mai face nimic.
        val cases = arrayOf(arrayOf("", "de", null), arrayOf("fr", "de", null), arrayOf("it", "de", "de"), arrayOf("", "de", "de"), arrayOf("de", "es", "de"), arrayOf("", "", null))
        for (one in cases) {
            var system = one[0]!!
            var saved = one[1]!!
            var synced = one[2]
            val first = LangSync.decide(system, saved, synced)
            if (first.adopt != null) saved = first.adopt
            if (first.push != null) system = first.push
            if (first.record != null) synced = first.record
            val second = LangSync.decide(system, saved, synced)
            check(second.adopt == null && second.push == null && second.record == null, "pasul nu e idempotent pentru " + one.joinToString(","))
        }
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
