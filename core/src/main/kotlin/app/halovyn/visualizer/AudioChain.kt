package app.halovyn.visualizer

object AudioChain {
    @JvmStatic fun millibels(choice: Int): Int {
        if (choice <= 0) {
            return 0
        }
        if (choice == 1) {
            return 200
        }
        if (choice == 2) {
            return 400
        }
        return 700
    }
    @JvmStatic fun chain(equalizer: Boolean, loudness: Boolean): String {
        var line: StringBuilder = StringBuilder("player")
        if (equalizer) {
            line.append(" → equalizer")
        }
        if (loudness) {
            line.append(" → loudness")
        }
        line.append(" → output")
        return line.toString()
    }
}
