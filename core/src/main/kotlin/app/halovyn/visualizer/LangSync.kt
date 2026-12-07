package app.halovyn.visualizer

/**
 * Ține de acord limba aleasă în aplicație cu limba aplicației din Setările Android 13+
 * (Setări → Aplicații → Halovyn → Limbă, LocaleManager). Codurile sunt cele din aplicație
 * („ro”, „pt-BR”, „zh-TW”); șirul gol înseamnă „limba telefonului”.
 *
 * [system] e limba aplicației din Setări acum, [saved] cea salvată în aplicație, iar [synced] cea
 * pe care am văzut-o ultima oară în Setări (null dacă nu am sincronizat niciodată, ex. după
 * actualizarea dintr-o versiune veche).
 *
 * - Setările s-au schimbat de la ultima sincronizare → omul a ales acolo: aplicația o preia.
 * - Altfel, dacă în aplicație s-a ales altă limbă → o trimitem în Setări.
 * Pasul e idempotent: după aplicarea lui, următorul apel nu mai face nimic (fără bucle de recreare).
 */
object LangSync {
    class Step(
        /** Limba de salvat în aplicație („” = limba telefonului) sau null dacă rămâne cea salvată. */
        val adopt: String?,
        /** Limba de trimis în Setări („” = limba telefonului) sau null dacă nu trebuie trimis nimic. */
        val push: String?,
        /** Ce notăm ca ultima limbă văzută în Setări, sau null dacă nota rămâne aceeași. */
        val record: String?,
    )

    @JvmStatic fun decide(system: String, saved: String, synced: String?): Step {
        if (synced == null) {
            // Prima sincronizare: o limbă aleasă deja în Setări (sau restaurată de sistem) are întâietate,
            // fiindcă e cea pe care sistemul o arată ca aleasă.
            if (system.isNotEmpty()) {
                return Step(if (system == saved) null else system, null, system)
            }
            return Step(null, if (saved.isEmpty()) null else saved, saved)
        }
        if (system != synced) {
            return Step(if (system == saved) null else system, null, system)
        }
        if (saved != synced) {
            return Step(null, saved, saved)
        }
        return Step(null, null, null)
    }
}
