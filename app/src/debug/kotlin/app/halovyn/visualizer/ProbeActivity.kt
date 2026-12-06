package app.halovyn.visualizer

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.util.Log

// Există doar în APK-ul de depanare. Testul de pe emulator o pornește prin adb ca să pună
// în coadă piesele din biblioteca telefonului; PlaybackService pornește singur redarea.
class ProbeActivity : Activity() {
    private var bound: Boolean = false
    private val connection: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            val local = binder as? PlaybackService.Local
            if (local == null) {
                Log.e(TAG, "serviciu indisponibil")
                close()
                return
            }
            local.service().addLibrary { added ->
                Log.i(TAG, "piese adăugate: " + added)
                close()
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) {
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent(this, PlaybackService::class.java)
        try {
            startService(intent)
        } catch (ignored: RuntimeException) {
        }
        bound = bindService(intent, connection, Context.BIND_AUTO_CREATE)
        if (!bound) {
            Log.e(TAG, "legare eșuată")
            finish()
        }
    }

    private fun close() {
        if (bound) {
            bound = false
            try {
                unbindService(connection)
            } catch (ignored: RuntimeException) {
            }
        }
        finish()
    }

    override fun onDestroy() {
        close()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "HalovynProbe"
    }
}
