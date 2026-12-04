package app.halovyn.visualizer

object MicPace {
    @JvmStatic fun open(live: Boolean, gesture: Boolean): Boolean {
        return live || gesture
    }
    @JvmStatic fun gestureDefault(): Boolean {
        return false
    }
    @JvmStatic fun line(): String {
        return "o permisiune RECORD_AUDIO; la redare hardware oprit; pornit doar la buton sau gest; se oprește cu ecranul"
    }
}
