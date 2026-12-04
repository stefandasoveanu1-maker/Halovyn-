package app.halovyn.visualizer

object WaveHint {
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
