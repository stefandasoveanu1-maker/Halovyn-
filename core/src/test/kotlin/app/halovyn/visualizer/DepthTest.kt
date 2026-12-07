package app.halovyn.visualizer

import java.lang.reflect.Method
import java.lang.reflect.Modifier

object DepthTest {
    private val failures = ArrayList<String>()
    private var calls = 0

    @JvmStatic fun main(args: Array<String>) {
        manufacturers()
        levels()
        queue()
        clocks()
        screens()
        reflect()
        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("adancime ok, $calls apeluri")
    }

    private fun manufacturers() {
        val heavy = arrayOf<Array<Any>>(
            arrayOf<Any>("Xiaomi", "Redmi", OemPace.MIUI),
            arrayOf<Any>("POCO", "poco", OemPace.MIUI),
            arrayOf<Any>("BlackShark", "blackshark", OemPace.MIUI),
            arrayOf<Any>("samsung", "Samsung", OemPace.ONE_UI),
            arrayOf<Any>("HUAWEI", "HONOR", OemPace.EMUI),
            arrayOf<Any>("OPPO", "realme", OemPace.COLOR),
            arrayOf<Any>("OnePlus", "oneplus", OemPace.COLOR),
            arrayOf<Any>("vivo", "iQOO", OemPace.FUNTOUCH),
            arrayOf<Any>("INFINIX", "TECNO", OemPace.TRANS),
            arrayOf<Any>("itel", "itel", OemPace.TRANS)
        )
        for (row in heavy) {
            val skin = OemPace.skin(row[0] as String, row[1] as String)
            check(skin == row[2], "piele " + row[0])
            check(OemPace.heavy(skin), "grea " + row[0])
            val paused = OemPace.drawMs(32, false, skin)
            check(paused == if (skin == OemPace.MIUI) 1200 else 1000, "pauză " + row[0] + " " + paused)
            check(OemPace.drawMs(32, true, skin) == 32, "redare " + row[0])
        }
        val stock = arrayOf(
            arrayOf<String?>("Google", "google"),
            arrayOf<String?>("Google", "Pixel"),
            arrayOf<String?>("motorola", "motorola"),
            arrayOf<String?>("Lenovo", "lenovo"),
            arrayOf<String?>("Sony", "Sony"),
            arrayOf<String?>("asus", "ASUS"),
            arrayOf<String?>("Nothing", "nothing"),
            arrayOf<String?>("HMD Global", "Nokia"),
            arrayOf<String?>("Fairphone", "fairphone"),
            arrayOf<String?>("LGE", "lge"),
            arrayOf<String?>("ZTE", "nubia"),
            arrayOf<String?>("Meizu", "meizu"),
            arrayOf<String?>("Sharp", "sharp"),
            arrayOf<String?>(null, null)
        )
        for (row in stock) {
            val skin = OemPace.skin(row[0], row[1])
            check(skin == OemPace.STOCK, "stoc " + row[0])
            check(OemPace.drawMs(32, true, skin) == 32, "stoc redă")
        }
        check(OemPace.earlyTrim(OemPace.MIUI, 5) && !OemPace.earlyTrim(OemPace.STOCK, 5), "curățare miui")
        check(OemPace.earlyTrim(OemPace.ONE_UI, 10) && !OemPace.earlyTrim(OemPace.COLOR, 9), "curățare restul")
    }

    private fun levels() {
        for (sdk in 24..36) {
            check(ApiFloor.atLeast(sdk, ApiFloor.MIN), "min " + sdk)
            check(ApiFloor.vibrateOneShot(sdk) == (sdk >= 26), "vibrație " + sdk)
            check(ApiFloor.notifyChannel(sdk) == (sdk >= 26), "canal " + sdk)
            check(ApiFloor.readAudio(sdk) == (sdk >= 33), "audio " + sdk)
            check(ApiFloor.askNotifications(sdk) == (sdk >= 33), "notificări " + sdk)
            check(ApiFloor.receiverFlag(sdk) == (sdk >= 33), "receptor " + sdk)
            val active = BatteryPace.drawMs(true, false)
            val idle = BatteryPace.drawMs(false, true)
            check(active in 16..100 && idle in 100..2000, "cadre " + sdk)
        }
        check(!ApiFloor.readAudio(32) && ApiFloor.readAudio(33), "granița 33")
        check(!ApiFloor.vibrateOneShot(25) && ApiFloor.vibrateOneShot(26), "granița 26")
    }

    private fun queue() {
        check(QueueStep.after(-1, 3, 1) == -1 && QueueStep.after(0, 0, 1) == -1, "listă goală")
        check(QueueStep.after(5, 3, 1) == -1, "index în afară")
        check(QueueStep.skip(0, 0, 1) == -1 && QueueStep.skip(-4, 1, -1) == 0, "săritură goală")
        for (count in 1..8) {
            for (index in 0 until count) {
                for (repeat in 0..2) {
                    val next = QueueStep.after(index, count, repeat)
                    check(next == -1 || (next >= 0 && next < count), "după $index/$count/$repeat")
                }
                val forward = QueueStep.skip(index, count, 1)
                val back = QueueStep.skip(index, count, -1)
                check(forward in 0 until count && back in 0 until count, "săritură $index/$count")
            }
        }
        val names = Array(64) { "Piesa $it.flac" }
        val fav = BooleanArray(64)
        fav[3] = true
        val rows = QueueFilter.visible(names.size, 3, fav, names, "piesa 1", false, false, true, false, false, false, false, false)
        check(rows.isNotEmpty() && rows.all { it in names.indices }, "filtru")
        val none = QueueFilter.visible(0, -1, BooleanArray(0), arrayOfNulls<String>(0), "", false, false, false, false, false, false, false, false)
        check(none.isEmpty(), "filtru gol")
        val merged = PickList.merge(arrayOf("a", "", "a"), null, arrayOf("b", "a"))
        check(merged.size == 2 && merged[0] == "a" && merged[1] == "b", "alegere")
        check(PickList.merge(null, null, null).isEmpty(), "nimic ales")
    }

    private fun clocks() {
        check(SleepClock.until(0L, 0) == 0L && !SleepClock.due(0L, 1L), "somn oprit")
        check(SleepClock.minutesLeft(0L, 1L) == 0, "fără minute")
        val end = SleepClock.until(1_000L, 60)
        check(end == 1_000L + 60L * 60_000L && SleepClock.minutesLeft(end, 1_000L) == 60, "o oră")
        check(java.lang.Float.compare(SleepClock.gain(end, end, true), 0.15f) == 0, "tăcere la capăt")
        check(LangHold.keep(null, "ro") == "ro" && LangHold.keep("en", "ro") == "en", "limbă")
        check(WaveHint.pick(false, false, "Niciun sunet", "refuz", "scurt") == "Niciun sunet", "ecran gol")
        check(WaveHint.blank(false, false, 0) && WaveHint.blank(false, false, -1), "ecran gol: lista goala sau serviciu nelegat")
        check(!WaveHint.blank(false, false, 3), "lista restaurata: fara textul mare, ca sa nu se suprapuna cu Niciun sunet")
        check(!WaveHint.blank(true, true, 0) && !WaveHint.blank(false, true, 0) && !WaveHint.blank(true, false, 0), "microfon sau redare: fara textul mare")
        check(ScreenSpan.scrolls(360) && ScreenSpan.scrolls(411) && ScreenSpan.scrolls(568) && ScreenSpan.scrolls(600), "telefoane")
        check(!ScreenSpan.scrolls(673) && !ScreenSpan.scrolls(840) && !ScreenSpan.scrolls(1280) && !ScreenSpan.scrolls(0), "tablete")
        check(PipFit.legal(16, 9) && PipFit.width(411) == 16 && PipFit.height(411) == 9, "fereastră telefon")
        check(MotionPace.percent(FloatArray(0)) == MotionPace.percent(MotionPace.LINEAR), "curbă scurtă")
        check(MotionPace.css(null).startsWith("cubic-bezier("), "curbă lipsă")
        check(PipFit.width(840) == 4 && PipFit.height(840) == 3 && !PipFit.legal(0, 1), "fereastră lată")
    }

    private fun screens() {
        val brands = arrayOf("Google", "samsung", "Xiaomi", "OPPO", "vivo", "motorola", "Sony", "Nothing")
        for (brand in brands) {
            val skin = OemPace.skin(brand, brand)
            val base = RamPace.drawMs(false, false, skin == OemPace.MIUI, 256, 80, false)
            val paced = OemPace.drawMs(base, false, skin)
            check(paced in 32..2000, "desen $brand $paced")
            val playing = OemPace.drawMs(RamPace.drawMs(true, false, skin == OemPace.MIUI, 256, 40, false), true, skin)
            check(playing in 16..120, "redare $brand $playing")
        }
    }

    private fun reflect() {
        val root = DepthTest::class.java.classLoader.getResources("app/halovyn/visualizer")
        val names = HashSet<String>()
        while (root.hasMoreElements()) {
            val url = root.nextElement()
            val text = try {
                url.openStream().bufferedReader().readText()
            } catch (ignored: Throwable) {
                ""
            }
            if (!text.contains(".class") && !text.contains(".kt")) {
                continue
            }
            for (line in text.lineSequence()) {
                val name = line.trim()
                if (name.endsWith(".class") && !name.contains("$") && !name.endsWith("Test.class")) {
                    names.add(name.removeSuffix(".class"))
                }
            }
        }
        if (names.isEmpty()) {
            check(false, "nu am găsit clasele")
            return
        }
        for (name in names.sorted()) {
            val type = try {
                Class.forName("app.halovyn.visualizer.$name")
            } catch (ignored: Throwable) {
                continue
            }
            for (method in type.declaredMethods) {
                if (!Modifier.isPublic(method.modifiers) || !Modifier.isStatic(method.modifiers)) {
                    continue
                }
                if (method.name.contains("$") || method.isSynthetic) {
                    continue
                }
                call(type, method, false)
                call(type, method, true)
            }
        }
        check(calls > 400, "prea puține apeluri $calls")
    }

    private fun call(type: Class<*>, method: Method, edge: Boolean) {
        val args = Array<Any?>(method.parameterCount) { index ->
            value(method.parameterTypes[index], edge)
        }
        if (args.any { it === SKIP }) {
            return
        }
        calls++
        try {
            method.isAccessible = true
            method.invoke(null, *args)
        } catch (failed: Throwable) {
            val cause = if (failed.cause != null) failed.cause!! else failed
            when (cause) {
                is NullPointerException, is IllegalArgumentException, is IllegalStateException, is UnsupportedOperationException, is ClassCastException -> return
                else -> failures.add(type.simpleName + "." + method.name + if (edge) " margine: " else ": " + cause.javaClass.simpleName)
            }
        }
    }

    private val SKIP = Any()

    private fun value(type: Class<*>, edge: Boolean): Any? {
        if (type == java.lang.Integer.TYPE || type == Integer::class.java) {
            return if (edge) -1 else 1
        }
        if (type == java.lang.Long.TYPE || type == java.lang.Long::class.java) {
            return if (edge) 0L else 1000L
        }
        if (type == java.lang.Boolean.TYPE || type == java.lang.Boolean::class.java) {
            return edge
        }
        if (type == java.lang.Float.TYPE || type == java.lang.Float::class.java) {
            return if (edge) 0f else 1f
        }
        if (type == java.lang.Double.TYPE || type == java.lang.Double::class.java) {
            return if (edge) 0.0 else 1.0
        }
        if (type == java.lang.Byte.TYPE) {
            return if (edge) 0.toByte() else 1.toByte()
        }
        if (type == java.lang.Short.TYPE) {
            return if (edge) 0.toShort() else 1.toShort()
        }
        if (type == String::class.java) {
            return if (edge) "" else "Album/Piesa.flac"
        }
        if (type == ByteArray::class.java) {
            return if (edge) ByteArray(0) else byteArrayOf(0x52, 0x49, 0x46, 0x46)
        }
        if (type == IntArray::class.java) {
            return if (edge) IntArray(0) else intArrayOf(0, 1, 2)
        }
        if (type == FloatArray::class.java) {
            return if (edge) FloatArray(2) else floatArrayOf(0.2f, 0.8f)
        }
        if (type == ShortArray::class.java) {
            return if (edge) ShortArray(0) else ShortArray(8)
        }
        if (type == LongArray::class.java) {
            return if (edge) LongArray(0) else longArrayOf(0L, 1000L)
        }
        if (type == BooleanArray::class.java) {
            return if (edge) BooleanArray(0) else booleanArrayOf(false, true)
        }
        if (type.isArray && type.componentType == String::class.java) {
            return if (edge) arrayOfNulls<String>(0) else arrayOf("a.mp3", "b.flac")
        }
        if (type == java.util.function.Predicate::class.java) {
            return java.util.function.Predicate<String> { false }
        }
        if (type == java.util.function.IntConsumer::class.java) {
            return java.util.function.IntConsumer { }
        }
        if (type.name == "kotlin.jvm.functions.Function1") {
            return SKIP
        }
        return if (edge) null else SKIP
    }

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }
}
