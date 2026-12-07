package app.halovyn.visualizer

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

// Rulează eliberările lente (ex. MediaPlayer.reset/release, care pe unele telefoane MediaTek,
// Unisoc și pe cele vechi pe 32 de biți durează sute de milisecunde) pe un singur fir de fundal,
// în ordinea în care au fost cerute. Firul principal doar le predă, deci nu mai poate apărea
// „Aplicația nu răspunde” la schimbarea piesei. Înainte de a deschide un player nou, firul de
// deschidere (tot în fundal) poate aștepta cu settle() ca playerele vechi să fie eliberate,
// ca telefoanele cu puține decodoare să nu rămână fără ele.
class SerialDrop(private val name: String) {
    private val jobs = LinkedBlockingQueue<Runnable>()
    private val lock = Object()
    private var queued: Long = 0L
    private var done: Long = 0L
    private var worker: Thread? = null

    fun later(job: Runnable) {
        synchronized(lock) {
            queued++
            jobs.add(job)
            startWorker()
        }
    }

    // Așteaptă (cel mult maxMs) până se termină tot ce a fost cerut până acum.
    // Întoarce true dacă totul s-a terminat. Nu se apelează de pe firul principal.
    fun settle(maxMs: Long): Boolean {
        val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(maxOf(0L, maxMs))
        synchronized(lock) {
            val target = queued
            while (done < target) {
                val left = end - System.nanoTime()
                if (left <= 0L) {
                    return false
                }
                try {
                    TimeUnit.NANOSECONDS.timedWait(lock, left)
                } catch (stop: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return done >= target
                }
            }
            return true
        }
    }

    fun pending(): Int {
        synchronized(lock) {
            return (queued - done).toInt()
        }
    }

    private fun startWorker() {
        if (worker != null) {
            return
        }
        val thread = Thread({ loop() }, name)
        thread.isDaemon = true
        worker = thread
        try {
            thread.start()
        } catch (failed: Throwable) {
            // Fără fir nou (memorie puțină): rulăm aici, ca să nu rămână nimic neeliberat.
            worker = null
            drainHere()
        }
    }

    private fun drainHere() {
        while (true) {
            val job = jobs.poll() ?: return
            runOne(job)
        }
    }

    private fun loop() {
        while (true) {
            val job: Runnable?
            try {
                job = jobs.poll(30L, TimeUnit.SECONDS)
            } catch (stop: InterruptedException) {
                synchronized(lock) {
                    worker = null
                }
                drainHere()
                return
            }
            if (job == null) {
                // Fără lucru 30 de secunde: firul se oprește și pornește din nou la nevoie.
                synchronized(lock) {
                    if (jobs.isEmpty()) {
                        worker = null
                        return
                    }
                }
                continue
            }
            runOne(job)
        }
    }

    private fun runOne(job: Runnable) {
        try {
            job.run()
        } catch (ignored: Throwable) {
        } finally {
            synchronized(lock) {
                done++
                lock.notifyAll()
            }
        }
    }
}
