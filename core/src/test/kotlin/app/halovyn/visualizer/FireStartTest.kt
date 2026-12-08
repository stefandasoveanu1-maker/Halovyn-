package app.halovyn.visualizer

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object FireStartTest {
    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError("FireStartTest: " + name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Firul pornește, e de fundal și își rulează corpul.
        val ran = CountDownLatch(1)
        val thread = FireStart.spawn("halovyn-test", Runnable { ran.countDown() })
        check(thread != null && thread.isDaemon, "firul pornit e de fundal")
        check(ran.await(5, TimeUnit.SECONDS), "corpul firului rulează")

        // Un fir care nu poate porni (aici: pornit a doua oară) nu mai aruncă, ci întoarce false.
        val twice = Thread(Runnable { })
        check(FireStart.go(twice), "prima pornire")
        check(!FireStart.go(twice), "a doua pornire nu aruncă")

        // Simulăm refuzul sistemului (OutOfMemoryError din pthread_create): nu ajunge la apelant.
        val refused = object : Thread("halovyn-refuzat") {
            override fun start() {
                throw OutOfMemoryError("pthread_create (1040KB stack) failed: Try again")
            }
        }
        check(!FireStart.go(refused), "OutOfMemoryError la pornire e prinsă")
        println("FireStartTest: OK")
    }
}
