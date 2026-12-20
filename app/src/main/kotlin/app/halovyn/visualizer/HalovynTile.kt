package app.halovyn.visualizer

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.util.Locale

/**
 * Placa rapidă (Quick Settings, Android 7.0+): Redare/Pauză din panoul de notificări, fără să deschizi aplicația.
 *
 * - Starea (piesa și dacă se aude) o ia din ultima stare trimisă de serviciu widgetului ([HalovynWidget.push]),
 *   ținută în memorie: fără citiri de pe disc pe firul principal, fără legarea serviciului și fără lucru în fundal.
 *   Serviciul cere actualizarea plăcii (requestListeningState) doar când se schimbă piesa, starea sau limba.
 * - Apăsarea trimite comanda serviciului pe același drum ca butoanele widgetului (startForegroundService cu
 *   [HalovynWidget.EXTRA_WIDGET]): serviciul se pune imediat în prim-plan, deci nu există căderea
 *   „startForeground nu a fost apelat la timp”. Dacă sistemul nu permite pornirea serviciului din fundal
 *   (Android 12+, ForegroundServiceStartNotAllowedException; restricțiile HyperOS/MIUI, ColorOS, One UI),
 *   placa deschide aplicația cu scurtătura „Redare”, care pornește muzica din aplicația deschisă.
 * - Cât panoul e deschis (între onStartListening și onStopListening), placa ascultătoare e ținută într-o
 *   referință statică ștearsă la onStopListening/onDestroy, ca schimbările serviciului să se vadă pe loc.
 *   Nu se ține nicio activitate sau View.
 */
class HalovynTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        listening = this
        paint(HalovynWidget.playingNow())
    }

    override fun onStopListening() {
        if (listening === this) {
            listening = null
        }
        super.onStopListening()
    }

    override fun onDestroy() {
        if (listening === this) {
            listening = null
        }
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val playing: Boolean = HalovynWidget.playingNow()
        if (send(if (playing) PlaybackService.ACTION_PAUSE else PlaybackService.ACTION_PLAY)) {
            // Arătăm pe loc noua stare; serviciul o confirmă (sau o corectează) prin requestListeningState.
            paint(!playing)
            return
        }
        if (playing) {
            // Pauza nu se poate trimite (serviciul nu mai rulează): placa arată din nou starea adevărată.
            paint(false)
            return
        }
        try {
            if (isLocked()) {
                unlockAndRun { openApp() }
            } else {
                openApp()
            }
        } catch (ignored: Throwable) {
        }
    }

    /** Trimite comanda serviciului; false dacă sistemul a refuzat pornirea lui. */
    private fun send(action: String): Boolean {
        return try {
            val intent = Intent(this, PlaybackService::class.java)
            intent.action = action
            intent.putExtra(HalovynWidget.EXTRA_WIDGET, true)
            if (Build.VERSION.SDK_INT >= 26) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            true
        } catch (refused: Throwable) {
            // IllegalStateException / ForegroundServiceStartNotAllowedException (26+/31+) sau SecurityException.
            false
        }
    }

    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
        intent.action = MainActivity.TILE_PLAY
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14+: varianta cu Intent e refuzată (UnsupportedOperationException) pentru targetSdk 34+.
            startActivityAndCollapse(PendingIntent.getActivity(this, 30, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun paint(playing: Boolean) {
        try {
            val tile: Tile = qsTile ?: return
            val words: Resources = words(this, HalovynWidget.tongueNow())
            val state: String = words.getString(if (playing) R.string.pause else R.string.play)
            tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            tile.label = words.getString(R.string.app_name)
            tile.icon = Icon.createWithResource(this, R.drawable.ic_note)
            val title: String? = HalovynWidget.titleNow()
            if (Build.VERSION.SDK_INT >= 29) {
                tile.subtitle = if (title.isNullOrEmpty()) state else title
            }
            if (Build.VERSION.SDK_INT >= 30) {
                tile.stateDescription = state
            }
            tile.contentDescription = words.getString(R.string.app_name) + ": " + (if (title.isNullOrEmpty()) "" else "$title, ") + state
            tile.updateTile()
        } catch (ignored: Throwable) {
            // Interfața de sistem ocupată sau placa scoasă între timp: încercăm la următoarea schimbare.
        }
    }

    companion object {
        @Volatile private var listening: HalovynTile? = null
        private val main: Handler by lazy { Handler(Looper.getMainLooper()) }

        /** Cere interfeței de sistem să redeseneze placa (doar dacă e pusă în panou; altfel nu face nimic). */
        @JvmStatic
        fun refresh(context: Context) {
            val open: HalovynTile? = listening
            if (open != null) {
                // Panoul e deschis: redesenăm direct, pe firul principal (requestListeningState nu mai face nimic).
                try {
                    main.post { if (listening === open) open.paint(HalovynWidget.playingNow()) }
                } catch (ignored: Throwable) {
                }
                return
            }
            try {
                requestListeningState(context, ComponentName(context, HalovynTile::class.java))
            } catch (ignored: Throwable) {
                // IllegalArgumentException / SecurityException pe unele interfețe de sistem: placa rămâne cum era.
            }
        }

        /** Resursele în limba aleasă în aplicație, fără citiri de pe disc (limba vine de la serviciu). */
        private fun words(context: Context, tongue: String): Resources {
            if (tongue.isEmpty()) {
                return context.resources
            }
            return try {
                context.createConfigurationContext(TongueConfig.of(Locale.forLanguageTag(tongue), false)).resources
            } catch (ignored: Throwable) {
                context.resources
            }
        }
    }
}
