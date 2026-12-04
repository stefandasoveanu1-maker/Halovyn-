package app.halovyn.visualizer

object LangHold {
    @JvmStatic fun keep(saved: String?, fallback: String?): String {
        if (saved == null || saved.isEmpty()) {
            return if (fallback == null) "" else fallback
        }
        return saved!!
    }
}
