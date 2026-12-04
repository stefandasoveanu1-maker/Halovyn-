package app.halovyn.visualizer

object PerfPace {
    @JvmStatic fun stretch(spentMs: Long, stepMs: Int): Boolean {
        return spentMs > 40L && stepMs > 0 && stepMs < 16000
    }
    @JvmStatic fun delay(stepMs: Int, spentMs: Long, urgent: Boolean): Int {
        if (urgent || !stretch(spentMs, stepMs)) {
            return stepMs
        }
        var next: Int = stepMs * 2
        return if (next > 16000) 16000 else next
    }
}
