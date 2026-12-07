package app.halovyn.visualizer

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.ReadableByteChannel

// Citirea completă a antetului unei piese. Un singur read() poate întoarce mai puțini octeți decât
// s-au cerut când sursa e o țeavă (Google Drive, unele managere de fișiere, aplicații de mesaje,
// furnizori care decriptează din mers) sau un card SD/stick USB lent. Atunci antetul era tăiat:
// piesele DSD nu erau recunoscute, genul, titlul și editorul nu se găseau, iar rata Hi-Res lipsea.
// Aici se citește până se umple bufferul sau până la sfârșitul fișierului.
object HeadFill {
    // Întoarce câți octeți s-au citit (0 dacă fișierul e gol), niciodată -1.
    @JvmStatic fun fill(source: InputStream, buf: ByteArray, max: Int = buf.size): Int {
        val want = Math.max(0, Math.min(max, buf.size))
        var off = 0
        var idle = 0
        while (off < want) {
            val n = source.read(buf, off, want - off)
            if (n < 0) {
                break
            }
            if (n == 0) {
                // Unele surse întorc 0 fără să fie la sfârșit; nu rămânem blocați în buclă.
                if (++idle >= IDLE_MAX) {
                    break
                }
                continue
            }
            idle = 0
            off += n
        }
        return off
    }

    @JvmStatic fun fill(channel: ReadableByteChannel, buf: ByteArray): Int {
        val buffer = ByteBuffer.wrap(buf)
        var idle = 0
        while (buffer.hasRemaining()) {
            val n = channel.read(buffer)
            if (n < 0) {
                break
            }
            if (n == 0) {
                if (++idle >= IDLE_MAX) {
                    break
                }
                continue
            }
            idle = 0
        }
        return buffer.position()
    }

    // Spune dacă blocul s-a citit întreg.
    @JvmStatic fun exact(channel: ReadableByteChannel, buf: ByteArray): Boolean {
        return fill(channel, buf) == buf.size
    }

    // Ca exact, dar aruncă dacă blocul e tăiat (pentru blocurile care trebuie să fie întregi).
    @JvmStatic fun need(channel: ReadableByteChannel, buf: ByteArray) {
        if (!exact(channel, buf)) {
            throw IOException("short")
        }
    }

    const val IDLE_MAX: Int = 8
}
