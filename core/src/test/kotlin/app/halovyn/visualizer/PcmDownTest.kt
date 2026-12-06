package app.halovyn.visualizer

object PcmDownTest {
    @JvmStatic fun main(args: Array<String>) {
        check(PcmDown.outChannels(1) == 1 && PcmDown.outChannels(2) == 2 && PcmDown.outChannels(6) == 2 && PcmDown.outChannels(0) == 2, "canale ieșire")
        check(!PcmDown.needed(2) && PcmDown.needed(6), "amestec necesar")
        check(PcmDown.toStereo(null, 6, 6, ShortArray(2)) == 0 && PcmDown.toStereo(ShortArray(6), 6, 6, null) == 0, "date nule")
        check(PcmDown.toStereo(ShortArray(6), 6, 0, ShortArray(2)) == 0, "zero canale")
        check(PcmDown.toStereo(ShortArray(5), 5, 6, ShortArray(2)) == 0, "cadru incomplet")
        // 5.1: doar stânga față are semnal -> rămâne doar în stânga.
        var out: ShortArray = ShortArray(4)
        var src: ShortArray = shortArrayOf(10000, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)
        check(PcmDown.toStereo(src, 12, 6, out) == 4, "două cadre 5.1")
        check(out[0] > 0 && out[1].toInt() == 0 && out[2].toInt() == 0 && out[3].toInt() == 0, "stânga separată")
        // Centrul ajunge egal în ambele părți, iar LFE este ignorat.
        PcmDown.toStereo(shortArrayOf(0, 0, 10000, 32767, 0, 0), 6, 6, out)
        check(out[0] > 0 && out[0] == out[1], "centru egal")
        PcmDown.toStereo(shortArrayOf(0, 0, 0, 32767, 0, 0), 6, 6, out)
        check(out[0].toInt() == 0 && out[1].toInt() == 0, "fără LFE")
        // Toate canalele la maxim nu depășesc limita pe 16 biți.
        var loud: ShortArray = ShortArray(8) { 32767 }
        PcmDown.toStereo(loud, 8, 8, out)
        check(out[0] >= 32700 && out[1] >= 32700, "fără tăiere 7.1")
        var low: ShortArray = ShortArray(6) { -32768 }
        PcmDown.toStereo(low, 6, 6, out)
        check(out[0] <= -32700 && out[1] <= -32700, "negativ 5.1")
        // Ieșire prea mică: scrie doar cât încape.
        check(PcmDown.toStereo(ShortArray(12), 12, 6, ShortArray(3)) == 2, "ieșire mică")
        // Canale neobișnuite (4, 5) nu cad.
        check(PcmDown.toStereo(ShortArray(8), 8, 4, out) == 4 && PcmDown.toStereo(ShortArray(10), 10, 5, out) == 4, "4 și 5 canale")
        check(PcmDown.weights(-1).size == 0, "ponderi negative")
        System.out.println("amestec ok")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
