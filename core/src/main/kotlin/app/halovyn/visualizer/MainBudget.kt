package app.halovyn.visualizer

object MainBudget {
    const val CLICK_NS = 8000000L
    @JvmStatic fun click(nanos: Long): Boolean {
        return nanos >= (0).toLong() && nanos < CLICK_NS
    }
}
