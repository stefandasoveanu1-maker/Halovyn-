package app.halovyn.visualizer

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.channels.Channels

// Antetele pieselor se citesc întregi și din surse care dau câte puțin (țevi, Google Drive).
object HeadFillTest {
    @JvmStatic fun main(args: Array<String>) {
        val data = ByteArray(300) { (it % 200).toByte() }

        // Sursă care dă câte 3 octeți: înainte, un singur read() vedea doar 3 din 128.
        val buf = ByteArray(128)
        check(HeadFill.fill(Drip(data, 3), buf) == 128, "umple tot din bucati")
        check(buf.contentEquals(data.copyOf(128)), "continut corect din bucati")

        // Fișier mai scurt decât bufferul: întoarce cât a găsit, nu -1.
        val short = ByteArray(10)
        check(HeadFill.fill(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)), short) == 4, "fisier scurt")
        check(HeadFill.fill(ByteArrayInputStream(ByteArray(0)), short) == 0, "fisier gol da 0")

        // Limita cerută e respectată.
        check(HeadFill.fill(Drip(data, 7), ByteArray(64), 20) == 20, "limita max")

        // Sursa care dă doar 0 nu blochează firul.
        check(HeadFill.fill(Zero(), ByteArray(16)) == 0, "fara bucla infinita")

        // Un 0 urmat de date nu taie antetul.
        val mixed = ByteArray(4)
        check(HeadFill.fill(Drip(byteArrayOf(9, 8, 7, 6), 1, zeroEvery = true), mixed) == 4, "zero apoi date")
        check(mixed.contentEquals(byteArrayOf(9, 8, 7, 6)), "zero apoi date continut")

        // Canalele (FileChannel pe țeavă) la fel.
        val ch = ByteArray(12)
        check(HeadFill.fill(Channels.newChannel(Drip(data, 5)), ch) == 12, "canal din bucati")
        check(HeadFill.exact(Channels.newChannel(Drip(data, 1)), ByteArray(4)), "canal exact")
        check(!HeadFill.exact(Channels.newChannel(ByteArrayInputStream(byteArrayOf(1, 2))), ByteArray(4)), "canal scurt")
        var thrown = false
        try {
            HeadFill.need(Channels.newChannel(ByteArrayInputStream(byteArrayOf(1))), ByteArray(4))
        } catch (e: java.io.IOException) {
            thrown = true
        }
        check(thrown, "need arunca la bloc taiat")
        System.out.println("antete ok")
    }

    @JvmStatic private fun check(ok: Boolean, what: String) {
        if (!ok) {
            throw IllegalStateException(what)
        }
    }

    private class Drip(val data: ByteArray, val step: Int, val zeroEvery: Boolean = false) : InputStream() {
        var at = 0
        var flip = false
        override fun read(): Int = if (at < data.size) (data[at++].toInt() and 255) else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (at >= data.size) return -1
            if (zeroEvery) {
                flip = !flip
                if (flip) return 0
            }
            val n = Math.min(Math.min(step, len), data.size - at)
            System.arraycopy(data, at, b, off, n)
            at += n
            return n
        }
    }

    private class Zero : InputStream() {
        override fun read(): Int = 0
        override fun read(b: ByteArray, off: Int, len: Int): Int = 0
    }
}
