package app.halovyn.visualizer

import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

object SerialDropTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Fără nimic de eliberat, settle nu așteaptă.
        val idle = SerialDrop("test-gol")
        check(idle.settle(0L), "gol")

        // Eliberările rulează în ordine, pe alt fir decât apelantul.
        val drop = SerialDrop("test-ordine")
        val order = Collections.synchronizedList(ArrayList<Int>())
        val caller = Thread.currentThread()
        val elsewhere = AtomicInteger(0)
        for (i in 0 until 5) {
            drop.later(Runnable {
                if (Thread.currentThread() !== caller) {
                    elsewhere.incrementAndGet()
                }
                Thread.sleep(5L)
                order.add(i)
            })
        }
        check(drop.settle(5000L), "settle termina")
        check(order == listOf(0, 1, 2, 3, 4), "ordine " + order)
        check(elsewhere.get() == 5, "pe alt fir")
        check(drop.pending() == 0, "nimic in asteptare")

        // O eliberare care aruncă nu le oprește pe celelalte.
        val after = AtomicInteger(0)
        drop.later(Runnable { throw IllegalStateException("release") })
        drop.later(Runnable { after.incrementAndGet() })
        check(drop.settle(5000L), "dupa exceptie")
        check(after.get() == 1, "continua dupa exceptie")

        // O eliberare blocată nu ține apelantul mai mult decât limita.
        val slow = SerialDrop("test-lent")
        slow.later(Runnable { Thread.sleep(600L) })
        val start = System.nanoTime()
        val ok = slow.settle(50L)
        val waited = (System.nanoTime() - start) / 1_000_000L
        check(!ok, "limita depasita")
        check(waited < 500L, "nu asteapta peste limita: " + waited)
        check(slow.settle(5000L), "se termina pana la urma")

        if (failures.isNotEmpty()) {
            throw AssertionError("SerialDropTest: " + failures)
        }
        println("SerialDropTest: ok")
    }
}
