package app.halovyn.visualizer

object PaceContractTest {
    @JvmStatic fun main(args: Array<String>) {
        check(!FramePace.meter(false, true, 0), "sondă oprită")
        check(FramePace.meter(true, true, 1), "sondă la redare")
        check(!FramePace.meter(true, false, 1) && FramePace.meter(true, false, 4), "sondă în pauză")
        check(RamPace.drawMs(true, false, false, 256, 100, true) == 32, "desen la redare")
        check(OemPace.drawMs(32, true, OemPace.MIUI) == 32, "miui redă")
        check(OemPace.drawMs(32, false, OemPace.ONE_UI) == 1000, "pauză samsung")
        check(!GcPace.collect(true, true, 80, 1000, 0, 90, 100), "gc în redare")
        check(BatteryPace.pollMs(true, 80, false) == 45000 && BatteryPace.pollMs(false, 80, true) == 60000, "citire rară")
        check(PlayPace.redrawTime(1500, 3000, "a", 1000, 3000, "a") == false, "timp pe secundă")
        var skin: Long = ProfileMark.millis(100, 20000, { OemPace.skin("Xiaomi", "Redmi") })
        var heap: Long = ProfileMark.millis(100, 20000, { HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20)) })
        var gc: Long = ProfileMark.millis(100, 20000, { 
    measured += if (GcPace.collect(false, true, 15, 100000L, 0L, 80L, 100L)) 1 else 0
})
        var line: Long = ProfileMark.millis(100, 20000, { 
    measured += if (HeapMark.moved(8, 16, 12, 3, 2, 8, 16, 12, 3, 2)) 1 else 0
})
        check(ProfileMark.within(skin, 800) && ProfileMark.within(heap, 800) && ProfileMark.within(gc, 800) && ProfileMark.within(line, 800) && measured >= 0, "profil " + (skin).toString() + "/" + (heap).toString() + "/" + (gc).toString() + "/" + (line).toString())
        check(!HeapMark.moved(8, 16, 12, 3, 2, 8, 16, 12, 3, 2) && HeapMark.moved(9, 16, 12, 3, 2, 8, 16, 12, 3, 2), "linie neschimbată")
        var names: Array<String> = arrayOf("piele", "memorie", "gc", "linie")
        var times: LongArray = longArrayOf(skin, heap, gc, line)
        var slow: Int = ProfileMark.slowest(times)
        check(slow >= 0 && slow < names.size, "cel mai lent")
        check(ProfileMark.slowest(longArrayOf((1).toLong(), (9).toLong(), (3).toLong())) == 1 && ProfileMark.slowest(longArrayOf((4).toLong(), (4).toLong())) == 0 && ProfileMark.slowest(null) == -1, "ordine")
        check(ProfileMark.drift(18, 9) == 9L && "prima măsură".equals(ProfileMark.driftLine(times, null, names)), "prima bază")
        check("8/16 MB · peak 12 · native 3 · freed 2".equals(HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20))), "text memorie")
        var kept: String = HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20))
        check(same(kept, HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20))), "cache")
        HeapMark.forget()
        check(kept.equals(HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20))) && !same(kept, HeapMark.profile((8L shl 20), (16L shl 20), (12L shl 20), (3L shl 20), (2L shl 20))), "uitat")
        check(CacheHold.drop(true, 5) && !CacheHold.drop(false, 5) && CacheHold.drop(false, 15), "golire")
        check("normal, 80 citiri/oră".equals(BatteryPace.load(true, 80, false)) && "mică, 40 citiri/oră".equals(BatteryPace.load(true, 10, false)) && "încărcare, 30 citiri/oră".equals(BatteryPace.load(true, 80, true)), "citiri baterie")
        check("normal, 80 citiri/oră, 120 mA, desen normal".equals(BatteryPace.miui(80, false, 120)) && "mică, 40 citiri/oră, 400 mA, desen rar".equals(BatteryPace.miui(10, false, 400)), "curent miui")
        check(BatteryPace.milliAmpHours(400) == 400 && BatteryPace.milliAmpHours(0) == 0 && "400 mAh/oră, mică, 40 citiri/oră, 400 mA, desen rar".equals(BatteryPace.energy(10, false, 400)), "energie")
        check(BatteryPace.sample(10, false, 400).startsWith("exemplu nemăsurat") && ProfileMark.eachNs(8, 20000) == 400L && ProfileMark.eachNs(0, 20000) == 0L, "exemplu")
        check(!BackPace.wake(false) && BackPace.wake(true) && !BackPace.clock(false) && !BackPace.screen(false), "fundal")
        check(BackPace.wakesPerHour(false, true, false, false, false) == 0 && BackPace.wakesPerHour(true, false, false, false, false) == 1800 && BackPace.wakesPerHour(true, true, false, false, false) == 900, "treziri")
        check(BackPace.lean(false, false) && !BackPace.lean(true, false) && BackPace.lean(true, true), "ceas rar")
        check("pauză și ecran închis: fără ceas, fără desen, fără citire".equals(BackPace.profile(false, false)) && "redare în fundal: serviciu și ceas, 450 treziri/oră, fără desen".equals(BackPace.profile(true, false)), "profil fundal")
        check(PerfPace.delay(8000, 10, false) == 8000 && PerfPace.delay(8000, 50, false) == 16000 && PerfPace.delay(2000, 50, true) == 2000, "întindere")
        var away: Int = 3600000 / PlayPace.stepMs(false, true, false, false, false)
        var home: Int = 3600000 / PlayPace.stepMs(false, false, false, false, false)
        var paused: Int = BackPace.wakesPerHour(false, false, false, false, false)
        check(away == 450 && home == 1800 && paused == 0 && BackPace.within(away, 450) && !BackPace.within(home, 450), "consum")
        check(PlayPace.placeGap(true) == 16000 && PlayPace.placeGap(false) == 8000 && BackPace.perDay(away) == 10800 && BackPace.perDay(0) == 0, "zi")
        check(DozePace.hold(true) && !DozePace.hold(false) && !DozePace.alarm() && DozePace.holdMs() == 12L * 60L * 60L * 1000L, "doze")
        check("pauză: 0 treziri/zi, fără alarmă, fără lacăt".equals(DozePace.day(false, 450)) && "redare continuă: 10800 treziri/zi, lacăt eliberat la pauză, limită 12 h".equals(DozePace.day(true, 450)), "raport zi")
        check(LockPace.kind() == 1 && !LockPace.screen() && !LockPace.gps() && LockPace.gpsMilliAmps() == 0 && LockPace.place().startsWith("fără ACCESS_FINE_LOCATION"), "lacăt")
        check(!BatteryPace.leanCapture(false, 100, false) && BatteryPace.leanCapture(false, 15, false) && BatteryPace.leanCapture(true, 80, true) && !BatteryPace.leanCapture(false, 10, true) && BatteryPace.captureDiv(false) == 2 && BatteryPace.captureDiv(true) == 4, "captură")
        check(!MicPace.open(false, false) && MicPace.open(true, false) && MicPace.open(false, true) && !MicPace.gestureDefault(), "microfon")
        check(NativePace.captureSize(128, 1024) == 128 && NativePace.captureSize(0, 1024) == 1024 && NativePace.captureSize(128, 0) == 128, "nativ")
        check(!RamPace.keepNames(false) && RamPace.keepNames(true) && "ecran închis, lista eliberată".equals(RamPace.note(false)), "ram")
        check("redare 32 ms, pauză 1200 ms, deschidere 80 ms, listă 12".equals(OemPace.watch()), "miui")
        if (!failures.isEmpty()) {
            throw AssertionError(failures.joinToString("; "))
        }
        System.out.println("Profil: piele " + (skin).toString() + " ms, memorie " + (heap).toString() + " ms, gc " + (gc).toString() + " ms, linie " + (line).toString() + " ms")
        System.out.println("Verdict: " + (ProfileMark.verdict(names[slow], times[slow], 800)).toString())
        var before: LongArray = before(args)
        System.out.println("Delta: " + (ProfileMark.driftLine(times, before, names)).toString())
        System.out.println("Baterie: " + (BatteryPace.load(true, 80, false)).toString() + "; " + (BatteryPace.load(true, 10, false)).toString() + "; " + (BatteryPace.load(true, 80, true)).toString())
        System.out.println("MIUI: " + (OemPace.watch()).toString())
        System.out.println("Curent: " + (BatteryPace.sample(80, false, 120)).toString() + "; " + (BatteryPace.sample(10, false, 400)).toString())
        System.out.println("Energie: " + (BatteryPace.sample(80, false, 120)).toString() + "; " + (BatteryPace.sample(10, false, 400)).toString())
        System.out.println("Fundal: " + (BackPace.profile(false, false)).toString() + "; " + (BackPace.profile(true, false)).toString())
        System.out.println("Performanță: " + (ProfileMark.verdict(names[slow], times[slow], 800)).toString() + "; " + (ProfileMark.pace("piele", skin, 20000)).toString() + ", " + (ProfileMark.pace("memorie", heap, 20000)).toString() + ", " + (ProfileMark.pace("gc", gc, 20000)).toString() + ", " + (ProfileMark.pace("linie", line, 20000)).toString())
        System.out.println("Consum: fundal " + ((3600000 / PlayPace.stepMs(false, true, false, false, false))).toString() + " treziri/oră, ecran " + ((3600000 / PlayPace.stepMs(false, false, false, false, false))).toString() + ", pauză 0, buget fundal 450")
        System.out.println("Zi: " + (DozePace.day(true, 3600000 / PlayPace.stepMs(false, true, false, false, false))).toString() + "; " + (DozePace.day(false, 450)).toString())
        System.out.println("Lacăt: " + (LockPace.line()).toString())
        System.out.println("Locație: " + (LockPace.place()).toString())
        System.out.println("Captură: sub 20% și nu încarcă, ritm " + (BatteryPace.captureDiv(true)).toString() + "; normal, ritm " + (BatteryPace.captureDiv(false)).toString() + "; GPS " + (LockPace.gpsMilliAmps()).toString() + " mA")
        System.out.println("Senzor: fără GPS, fără accelerometru; microfon doar la cerere și oprit cu ecranul; sub 20% pauză " + (BatteryPace.micGapMs(false, 10, false, false)).toString() + " ms")
        System.out.println("Microfon: " + (MicPace.line()).toString())
        System.out.println("Heap: " + (NativePace.line()).toString())
        System.out.println("Telefon: orice model, listă " + (OemPace.walkBudget(OemPace.STOCK)).toString() + ", deschidere " + (OemPace.openMs(OemPace.STOCK)).toString() + " ms, redare " + (OemPace.drawMs(32, true, OemPace.STOCK)).toString() + " ms")
        System.out.println("RAM: " + (RamPace.note(false)).toString() + "; " + (RamPace.note(true)).toString())
        System.out.println("Baza: " + (skin).toString() + " " + (heap).toString() + " " + (gc).toString() + " " + (line).toString())
    }
    private var measured: Int = 0
    private val failures = java.util.ArrayList<String>()
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }
    @JvmStatic private fun same(left: Any, right: Any): Boolean {
        return left === right
    }
    @JvmStatic private fun before(args: Array<String>?): LongArray {
        if (args == null || args.size < 4) {
            return LongArray(0)
        }
        var times: LongArray = LongArray(4)
        try {
            for (i in 0 until 4) {
                times[i] = java.lang.Long.parseLong(args[i])
            }
        } catch (ignored: NumberFormatException) {
            return LongArray(0)
        }
        return times
    }
}
