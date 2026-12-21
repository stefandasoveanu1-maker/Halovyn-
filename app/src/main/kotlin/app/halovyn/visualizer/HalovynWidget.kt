package app.halovyn.visualizer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.widget.RemoteViews
import java.util.Locale

/**
 * Widgetul de pe ecranul de pornire: piesa curentă, Înapoi, Redare/Pauză, Înainte.
 *
 * - Nu se actualizează singur (updatePeriodMillis = 0): îl actualizează doar serviciul de redare, prin [push],
 *   și numai când se schimbă titlul, starea redării sau limba. Fără actualizări în buclă către lansator
 *   (HyperOS/MIUI, One UI, ColorOS), fără trezirea telefonului și fără lucru pe telefoanele cu 1-2 GB RAM.
 * - Butoanele trimit comanda direct serviciului. Pe Android 8+ cu startForegroundService: apăsarea pe widget
 *   e o scutire de la limitele pornirii din fundal (Android 12+), iar serviciul se pune imediat în prim-plan
 *   (PlaybackService.widgetPin), deci nu există căderea „startForeground nu a fost apelat la timp”.
 * - Atingerea titlului deschide aplicația.
 * - Ține minte doar texte și o valoare booleană (nicio referință la Context, Activity sau View).
 */
class HalovynWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Widget pus acum pe ecran, aplicație actualizată sau lansator repornit: arătăm ultima stare cunoscută.
        // Limba aleasă se citește din preferințe pe un fir de fundal (goAsync): imediat după instalare sau
        // actualizare fișierul poate fi încă necitit, iar firul principal nu trebuie să aștepte discul (ANR).
        val app: Context = context.applicationContext ?: context
        var pending: PendingResult? = null
        try {
            pending = goAsync()
        } catch (ignored: Throwable) {
        }
        val done: PendingResult? = pending
        val work = Runnable {
            try {
                val words: Resources = tongue(app)
                val title: String = lastTitle ?: words.getString(R.string.load)
                manager.updateAppWidget(ids, views(app, words, title, lastPlaying))
            } catch (ignored: Throwable) {
            } finally {
                try {
                    done?.finish()
                } catch (ignored: Throwable) {
                }
            }
        }
        try {
            val thread = Thread(work, "halovyn-widget")
            thread.isDaemon = true
            thread.start()
        } catch (ignored: Throwable) {
            work.run()
        }
    }

    companion object {
        const val EXTRA_WIDGET = "app.halovyn.visualizer.widget"

        @Volatile private var lastTitle: String? = null
        @Volatile private var lastPlaying: Boolean = false
        @Volatile private var lastTongue: String = ""
        private var lastKey: String = ""

        /** Ultima stare trimisă de serviciu, pentru placa rapidă (HalovynTile); fără disc, doar din memorie. */
        @JvmStatic fun playingNow(): Boolean = lastPlaying
        @JvmStatic fun titleNow(): String? = lastTitle
        @JvmStatic fun tongueNow(): String = lastTongue

        /**
         * Apelat de serviciu la fiecare emit(): trimite lansatorului noua stare doar dacă s-a schimbat ceva.
         * [words] sunt resursele în limba aleasă în aplicație (ale serviciului).
         */
        @JvmStatic
        fun push(service: Context, words: Resources, tongue: String, title: String, playing: Boolean) {
            val key: String = title + "\u0000" + playing + "\u0000" + tongue
            synchronized(this) {
                if (key == lastKey) {
                    return
                }
                lastKey = key
                lastTitle = title
                lastPlaying = playing
                lastTongue = tongue
            }
            // Placa rapidă se redesenează doar la schimbări, chiar dacă nu e niciun widget pe ecran.
            HalovynTile.refresh(service)
            try {
                val manager: AppWidgetManager = AppWidgetManager.getInstance(service) ?: return
                val ids: IntArray = manager.getAppWidgetIds(ComponentName(service, HalovynWidget::class.java)) ?: return
                if (ids.isEmpty()) {
                    return
                }
                manager.updateAppWidget(ids, views(service, words, title, playing))
            } catch (ignored: Throwable) {
                // Lansatoare fără widgeturi (Android Go cu lansator simplificat) sau sistem ocupat:
                // încercăm din nou la următoarea schimbare.
                synchronized(this) {
                    lastKey = ""
                }
            }
        }

        /** Serviciul se oprește: widgetul arată „Redare”, ca butonul să pornească din nou muzica. */
        @JvmStatic
        fun stopped(service: Context, words: Resources, tongue: String, title: String) {
            push(service, words, tongue, title, false)
        }

        private fun tongue(context: Context): Resources {
            return try {
                val code: String = Langs.current(context.getSharedPreferences("halovyn", 0).getString("lang", ""))
                context.createConfigurationContext(TongueConfig.of(Locale.forLanguageTag(code), false)).resources
            } catch (ignored: Throwable) {
                context.resources
            }
        }

        private fun views(context: Context, words: Resources, title: String, playing: Boolean): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_player)
            views.setTextViewText(R.id.widget_title, title)
            views.setContentDescription(R.id.widget_title, words.getString(R.string.app_name) + ": " + title)
            views.setImageViewResource(R.id.widget_toggle, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            views.setContentDescription(R.id.widget_toggle, words.getString(if (playing) R.string.pause else R.string.play))
            views.setContentDescription(R.id.widget_prev, words.getString(R.string.prev))
            views.setContentDescription(R.id.widget_next, words.getString(R.string.next))
            views.setOnClickPendingIntent(R.id.widget_prev, command(context, 22, PlaybackService.ACTION_PREV))
            views.setOnClickPendingIntent(R.id.widget_toggle, command(context, if (playing) 21 else 24, if (playing) PlaybackService.ACTION_PAUSE else PlaybackService.ACTION_PLAY))
            views.setOnClickPendingIntent(R.id.widget_next, command(context, 23, PlaybackService.ACTION_NEXT))
            val open = Intent(context, MainActivity::class.java)
            open.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            views.setOnClickPendingIntent(R.id.widget_title, PendingIntent.getActivity(context, 20, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            return views
        }

        private fun command(context: Context, code: Int, action: String): PendingIntent {
            val intent = Intent(context, PlaybackService::class.java)
            intent.action = action
            intent.putExtra(EXTRA_WIDGET, true)
            val flags: Int = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return if (Build.VERSION.SDK_INT >= 26) {
                PendingIntent.getForegroundService(context, code, intent, flags)
            } else {
                PendingIntent.getService(context, code, intent, flags)
            }
        }
    }
}
