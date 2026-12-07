package app.halovyn.visualizer

object BatteryRoomTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        val d = BatteryRoom.DETAILS
        val o = BatteryRoom.OPTIMIZE
        val s = BatteryRoom.SETTINGS
        check(BatteryRoom.order(24, false).contentEquals(intArrayOf(o, d, s)), "Android 7.0 optimizata: lista intai")
        check(BatteryRoom.order(30, false).contentEquals(intArrayOf(o, d, s)), "Android 11 optimizata: lista intai")
        check(BatteryRoom.order(31, false).contentEquals(intArrayOf(d, o, s)), "Android 12: pagina aplicatiei intai")
        check(BatteryRoom.order(37, false).contentEquals(intArrayOf(d, o, s)), "Android 17: pagina aplicatiei intai")
        check(BatteryRoom.order(24, true).contentEquals(intArrayOf(d, s)), "deja scoasa din optimizare (7.0)")
        check(BatteryRoom.order(37, true).contentEquals(intArrayOf(d, s)), "deja scoasa din optimizare (17)")
        // Orice drum se termină cu Setările generale, ca butonul să nu pară stricat pe niciun ROM.
        for (sdk in 24..40) {
            for (ignoring in listOf(false, true)) {
                val way = BatteryRoom.order(sdk, ignoring)
                check(way.isNotEmpty() && way.last() == s, "setarile generale la urma $sdk $ignoring")
                check(way.toSet().size == way.size, "fara pagini repetate $sdk $ignoring")
            }
        }
        if (failures.isNotEmpty()) {
            throw AssertionError("BatteryRoom: " + failures.joinToString(", "))
        }
        System.out.println("baterie ok")
    }
}
