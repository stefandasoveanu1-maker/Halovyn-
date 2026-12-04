package app.halovyn.visualizer

object VolumeSteps {
    @JvmStatic fun of(choice: Int): Float {
        if (choice <= 0) {
            return 0.25f
        }
        if (choice == 1) {
            return 0.5f
        }
        if (choice == 2) {
            return 0.75f
        }
        return 1f
    }
    @JvmStatic fun capSpeaker(volume: Float): Float {
        var safe: Float = Math.max(0f, volume)
        return Math.min(safe, 0.45f)
    }
}
