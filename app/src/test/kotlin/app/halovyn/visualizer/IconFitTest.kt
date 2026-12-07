package app.halovyn.visualizer

import java.io.File

/**
 * Verifică iconițele aplicației direct din fișierele de resurse:
 * - barele din iconița adaptivă (și din stratul monocrom) stau în zona sigură de 66dp, adică la cel mult
 *   33dp de centrul pânzei de 108dp, ca nicio mască de lansator (cerc, picătură, squircle) să nu le taie;
 * - iconița adaptivă are stratul monocrom pentru pictogramele tematice de pe Android 13+;
 * - iconița mică din notificare încape în pânza de 24dp, cu margine.
 */
object IconFitTest {
    private val BAR: Regex = Regex("M([0-9.]+),([0-9.]+)h([0-9.]+)v-([0-9.]+)h-([0-9.]+)z")

    @JvmStatic fun main(args: Array<String>) {
        val res: File = File("src/main/res")
        check(res.isDirectory, "lipsește folderul de resurse: " + res.absolutePath)
        for (name in arrayOf("ic_launcher_fg", "ic_launcher_mono")) {
            val bars: List<FloatArray> = bars(File(res, "drawable/" + name + ".xml"))
            check(bars.size == 4, name + ": patru bare, nu " + bars.size)
            for (bar in bars) {
                for (corner in corners(bar)) {
                    val far: Double = Math.hypot((corner[0] - 54f).toDouble(), (corner[1] - 54f).toDouble())
                    check(far <= 33.0, name + ": colțul (" + corner[0] + ", " + corner[1] + ") iese din zona sigură (" + far + "dp)")
                }
            }
        }
        val adaptive: String = File(res, "mipmap-anydpi-v26/ic_launcher.xml").readText()
        check(adaptive.contains("<monochrome") && adaptive.contains("@drawable/ic_launcher_mono"), "iconița adaptivă are strat monocrom")
        val note: List<FloatArray> = bars(File(res, "drawable/ic_note.xml"))
        check(note.size == 4, "iconița notificării: patru bare")
        for (bar in note) {
            for (corner in corners(bar)) {
                check(corner[0] >= 2f && corner[0] <= 22f && corner[1] >= 2f && corner[1] <= 22f, "iconița notificării iese din marginea de 2dp")
            }
        }
        println("IconFitTest: OK")
    }

    private fun bars(file: File): List<FloatArray> {
        check(file.isFile, "lipsește " + file.path)
        val out: ArrayList<FloatArray> = ArrayList<FloatArray>()
        for (match in BAR.findAll(file.readText())) {
            val g: List<String> = match.groupValues
            check(g[3] == g[5], file.name + ": bara se închide cu aceeași lățime")
            out.add(floatArrayOf(g[1].toFloat(), g[2].toFloat(), g[3].toFloat(), g[4].toFloat()))
        }
        return out
    }

    // bar = x stânga, y jos, lățime, înălțime
    private fun corners(bar: FloatArray): Array<FloatArray> {
        val left: Float = bar[0]
        val bottom: Float = bar[1]
        val right: Float = left + bar[2]
        val top: Float = bottom - bar[3]
        return arrayOf(floatArrayOf(left, top), floatArrayOf(right, top), floatArrayOf(left, bottom), floatArrayOf(right, bottom))
    }

    private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw AssertionError(what)
        }
    }
}
