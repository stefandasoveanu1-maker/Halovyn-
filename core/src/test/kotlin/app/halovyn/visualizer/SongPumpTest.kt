package app.halovyn.visualizer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

// Copierea pieselor în cache se oprește imediat după o săritură la altă piesă.
object SongPumpTest {
    @JvmStatic fun main(args: Array<String>) {
        val data = ByteArray(SongPump.CHUNK * 3 + 17) { (it % 251).toByte() }
        val full = ByteArrayOutputStream()
        check(SongPump.copy(ByteArrayInputStream(data), full) { false } == data.size.toLong(), "copiaza tot")
        check(full.toByteArray().contentEquals(data), "continut identic")

        // Oprire după a doua citire: nu se mai citește restul piesei.
        val big = Counting(ByteArray(SongPump.CHUNK * 10))
        val part = ByteArrayOutputStream()
        check(stops { SongPump.copy(big, part) { big.reads >= 2 } }, "oprire la saritura")
        check(big.reads == 2, "fara citiri dupa saritura: " + big.reads)
        check(part.size() <= SongPump.CHUNK * 2, "copie partiala mica")

        // Piesa e deja veche: nu se citește nimic.
        val none = ByteArrayOutputStream()
        check(stops { SongPump.copy(ByteArrayInputStream(ByteArray(10)), none) { true } }, "deja veche")
        check(none.size() == 0, "nimic scris")

        // Sursă goală: eroare obișnuită, nu oprire.
        var empty = false
        try {
            SongPump.copy(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream()) { false }
        } catch (e: SongPump.Stale) {
        } catch (e: IOException) {
            empty = true
        }
        check(empty, "sursa goala")

        // O citire de 0 octeți (unii furnizori) nu mai taie piesa la jumătate.
        val lazy = Counting(byteArrayOf(1, 2, 3), zeroFirst = true)
        val out = ByteArrayOutputStream()
        check(SongPump.copy(lazy, out) { false } == 3L, "citire de zero octeti")
        check(out.toByteArray().contentEquals(byteArrayOf(1, 2, 3)), "piesa intreaga dupa citire zero")
    }

    private class Counting(data: ByteArray, val zeroFirst: Boolean = false) : InputStream() {
        val inner = ByteArrayInputStream(data)
        var reads = 0
        override fun read(): Int = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            reads++
            return if (zeroFirst && reads == 1) 0 else inner.read(b, off, len)
        }
    }

    private fun stops(block: () -> Unit): Boolean {
        try {
            block()
        } catch (e: SongPump.Stale) {
            return true
        }
        return false
    }

    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
