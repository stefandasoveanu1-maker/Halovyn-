package app.halovyn.visualizer

class AacPace {
    private val input = PaceMark()
    private val output = PaceMark()
    fun beginIn(watch: Boolean) {
        input.begin(watch)
    }
    fun endIn(watch: Boolean) {
        input.end(watch)
    }
    fun beginOut(watch: Boolean) {
        output.begin(watch)
    }
    fun endOut(watch: Boolean) {
        output.end(watch)
    }
    fun inputs(): Int {
        return input.count()
    }
    fun outputs(): Int {
        return output.count()
    }
    fun label(): String {
        if (input.count() == 0 && output.count() == 0) {
            return ""
        }
        return "in " + (input.avgMs()).toString() + " / out " + (output.avgMs()).toString() + " ms"
    }
}
