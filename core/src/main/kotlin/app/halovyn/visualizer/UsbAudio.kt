package app.halovyn.visualizer

object UsbAudio {
    @JvmStatic fun output(type: Int): Boolean {
        return type == 11 || type == 22
    }
    @JvmStatic fun pcm16(): Boolean {
        return true
    }
}
