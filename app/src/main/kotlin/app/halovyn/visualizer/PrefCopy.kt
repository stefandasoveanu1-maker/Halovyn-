package app.halovyn.visualizer

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ține copia setărilor portabile (PrefCarry, fișierul halovyn_setari.xml, inclus în backup) la zi cu
 * halovyn.xml (scos din backup). La mutarea pe un telefon nou (restaurare Google, Smart Switch, Mi Mover,
 * Clone Phone) setările care lipsesc se readuc din copie la prima pornire, o singură dată.
 *
 * Totul rulează pe fire de fundal: pornirea e chemată de pe firul care citește setările la pornire
 * (HalovynApp.warmPrefs), iar ascultătorul de pe firul principal doar programează o trecere în fundal,
 * comasată (zeci de schimbări la rând, ex. volumul, dau o singură scriere). Scrierea se face cu commit()
 * pe firul de fundal, deci nu lasă lucru în așteptare pentru oprirea activității sau a serviciului.
 * Ascultătorul ține doar contextul aplicației, nu activitatea.
 */
object PrefCopy {
    private val queued: AtomicBoolean = AtomicBoolean(false)
    @Volatile private var started: Boolean = false
    // SharedPreferences ține ascultătorii prin referințe slabe: fără câmpul acesta ar dispărea la primul GC.
    @Volatile private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var worker: ThreadPoolExecutor? = null

    /** Chemat o dată pe proces, de pe un fir de fundal, după ce halovyn.xml a fost citit. */
    @JvmStatic fun start(app: Context, main: SharedPreferences) {
        synchronized(this) {
            if (started) {
                return
            }
            started = true
        }
        try {
            val copy: SharedPreferences = app.getSharedPreferences(PrefCarry.FILE, Context.MODE_PRIVATE)
            if (RestoreMark.prefsWereMissing()) {
                bringBack(main, copy)
            }
            mirror(main, copy)
            val watch = SharedPreferences.OnSharedPreferenceChangeListener { store, key ->
                if (PrefCarry.watch(key)) {
                    later(store, copy)
                }
            }
            listener = watch
            main.registerOnSharedPreferenceChangeListener(watch)
        } catch (ignored: Throwable) {
            // Setările rămân cele de pe telefon; copia se reface la pornirea următoare.
        }
    }

    private fun bringBack(main: SharedPreferences, copy: SharedPreferences) {
        val back: Map<String, Any> = PrefCarry.bringBack(copy.getAll(), main.getAll())
        if (back.isEmpty()) {
            return
        }
        val edit: SharedPreferences.Editor = main.edit()
        for ((key, value) in back) {
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
            }
        }
        // În aceeași scriere: fereastra deschisă vede semnul abia odată cu setările readuse.
        edit.putLong(PrefCarry.RESTORED, System.currentTimeMillis())
        edit.commit()
    }

    private fun mirror(main: SharedPreferences, copy: SharedPreferences) {
        val plan: PrefCarry.Plan = PrefCarry.mirror(main.getAll(), copy.getAll())
        if (plan.isEmpty()) {
            return
        }
        val edit: SharedPreferences.Editor = copy.edit()
        for (key in plan.drop) {
            edit.remove(key)
        }
        for ((key, value) in plan.put) {
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is String -> edit.putString(key, value)
            }
        }
        edit.commit()
    }

    private fun later(main: SharedPreferences, copy: SharedPreferences) {
        if (!queued.compareAndSet(false, true)) {
            return
        }
        try {
            pool().execute {
                queued.set(false)
                try {
                    mirror(main, copy)
                } catch (ignored: Throwable) {
                }
            }
        } catch (ignored: Throwable) {
            // Fără fir (memorie puțină): copia se reface la pornirea următoare.
            queued.set(false)
        }
    }

    // Un singur fir, care se oprește singur după 10 s fără lucru (nu ține memorie degeaba pe telefoanele cu 1 GB RAM).
    private fun pool(): ThreadPoolExecutor {
        synchronized(this) {
            val have: ThreadPoolExecutor? = worker
            if (have != null) {
                return have
            }
            val made = ThreadPoolExecutor(1, 1, 10L, TimeUnit.SECONDS, LinkedBlockingQueue<Runnable>(), { work ->
                val thread = Thread(work, "halovyn-copie-setari")
                thread.isDaemon = true
                thread.priority = Thread.MIN_PRIORITY
                thread
            })
            made.allowCoreThreadTimeOut(true)
            worker = made
            return made
        }
    }
}
