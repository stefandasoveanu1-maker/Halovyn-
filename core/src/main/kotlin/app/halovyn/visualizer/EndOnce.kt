package app.halovyn.visualizer

// Sfârșitul unei piese pe motorul principal (ExoPlayer) se anunță serviciului o singură dată.
// Cu oprirea la capătul piesei pornită („Oprește după piesa curentă”, temporizatorul care termină
// piesa, „O secundă între piese”), la ultima piesă din listă ExoPlayer trimite în aceeași trecere
// și pauza de la capăt, și starea „terminat”. Serviciul primea două sfârșituri: al doilea găsea
// oprirea deja consumată și mergea mai departe (de exemplu „La final reia lista” pornea muzica
// din nou, deși ceruseși oprirea), iar ascultarea se număra de două ori.
class EndOnce {
    private var paused: Boolean = false

    // Playerul s-a oprit singur la capătul piesei: sfârșitul se anunță acum.
    fun pausedAtEnd(): Boolean {
        this.paused = true
        return true
    }

    // Starea „terminat”: se anunță doar dacă pauza de la capăt n-a anunțat-o deja.
    fun stateEnded(): Boolean {
        if (this.paused) {
            this.paused = false
            return false
        }
        return true
    }

    // Redarea a pornit din nou, s-a trecut la altă piesă sau lista s-a schimbat: următorul
    // sfârșit e unul nou.
    fun reset() {
        this.paused = false
    }
}
