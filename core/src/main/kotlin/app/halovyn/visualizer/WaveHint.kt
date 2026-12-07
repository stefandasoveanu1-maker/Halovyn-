package app.halovyn.visualizer

object WaveHint {
    // Un singur loc decide ecranul gol: textul mare „Pornește microfonul sau încarcă o piesă”
    // apare doar când nu cântă nimic, microfonul e oprit și lista e goală (count < 0: serviciul încă
    // nelegat). Atunci vizualizatorul nu-și mai desenează textul („Niciun sunet”), ca cele două
    // să nu se suprapună în mijlocul ecranului.
    @JvmStatic fun blank(active: Boolean, micOn: Boolean, count: Int): Boolean {
        return !active && !micOn && count <= 0
    }
    @JvmStatic fun pick(playing: Boolean, denied: Boolean, idle: String?, blocked: String?, continues: String?): String {
        if (denied && playing) {
            return if (continues == null) "" else continues
        }
        if (denied) {
            return if (blocked == null) "" else blocked
        }
        if (!playing) {
            return if (idle == null) "" else idle
        }
        return ""
    }
}
