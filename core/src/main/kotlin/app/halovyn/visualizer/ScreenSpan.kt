package app.halovyn.visualizer

object ScreenSpan {
    const val PLAYER_DP = 520
    const val WAVE_MIN_DP = 96
    @JvmStatic fun scrolls(heightDp: Int): Boolean {
        return heightDp > 0 && heightDp < PLAYER_DP + WAVE_MIN_DP
    }
}
