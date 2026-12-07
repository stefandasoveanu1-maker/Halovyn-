package app.halovyn.visualizer

/**
 * Rulează o sarcină pusă la coadă pe firul principal fără ca o excepție din ea să închidă aplicația.
 *
 * Pe Android, o excepție aruncată de un Runnable trimis cu Handler.post ajunge direct la
 * firul principal și închide tot procesul: muzica se oprește, iar omul vede raportul de cădere.
 * Sarcinile serviciului de redare (sfârșitul piesei DSD/AAC, trecerea lină, deschiderea fișierului)
 * și clicurile amânate din interfață trec prin aici: eroarea se notează, iar aplicația merge mai departe.
 */
object SafeRun {
    @JvmStatic fun run(task: Runnable, failed: (Throwable) -> Unit): Boolean {
        try {
            task.run()
            return true
        } catch (error: Throwable) {
            try {
                failed(error)
            } catch (ignored: Throwable) {
            }
            return false
        }
    }
}
