package app.halovyn.visualizer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.content.SharedPreferences
import android.database.Cursor
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.audiofx.AudioEffect
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.media.audiofx.Visualizer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.provider.MediaStore
import app.halovyn.visualizer.AacPlayback
import app.halovyn.visualizer.AacProbe
import app.halovyn.visualizer.AudioChain
import app.halovyn.visualizer.DsdPlayback
import app.halovyn.visualizer.DsdProbe
import app.halovyn.visualizer.MainActivity
import app.halovyn.visualizer.MqaProbe
import app.halovyn.visualizer.R
import app.halovyn.visualizer.SoundMath
import app.halovyn.visualizer.VolumeSteps
import java.util.ArrayList
import java.util.Arrays
import java.io.FileInputStream
import java.util.Collections
import java.util.HashSet
import java.util.Iterator
import java.util.List
import java.util.Locale
import java.security.SecureRandom
import java.util.Set
import java.util.function.Consumer
import java.util.function.IntConsumer
import org.json.JSONArray
import org.json.JSONObject

class PlaybackService : Service() {
    private val scratch = SoundMath.Scratch()
    private val binder = Local()
    private val tracks = ArrayList<android.net.Uri>()
    private val names = ArrayList<String>()
    private val history = ArrayList<Int>()
    private val bands = FloatArray(48)
    private val handler: Handler = SafeHandler("redare")
    private val addWork: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor({ r ->
        val t = Thread(r, "halovyn-add")
        t.setDaemon(true)
        t
    })
    // Lista de redare se scrie pe disc pe un fir separat: la mii de piese, scrierea sincronă
    // la fiecare trecere între piese bloca firul principal pe telefoanele lente.
    private val saveWork: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor({ r ->
        val t = Thread(r, "halovyn-save")
        t.setDaemon(true)
        t
    })
    // Durata, albumul și numărul pieselor (ordonarea Listei după album sau durată) se citesc pe un fir
    // propriu: MediaMetadataRetriever poate sta zeci de ms pe piesă pe telefoanele lente, iar o listă mare
    // nu trebuie să țină nici ecranul, nici salvarea listei (saveWork), nici adăugarea pieselor (addWork).
    private val metaWork: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor({ r ->
        val t = Thread(r, "halovyn-meta")
        t.setDaemon(true)
        t.setPriority(Thread.MIN_PRIORITY)
        t
    })
    // Doar pe firul principal: o singură citire odată; o a doua cerere primește „încă se citește”.
    private var metaBusy: Boolean = false
    private val queueSave = SaveLatest<QueueDraft>()
    // Numărul ultimei copii a listei; cea scrisă pe disc nu e niciodată înlocuită de una mai veche.
    private var queueSeq: Long = 0L
    // Ultima listă scrisă pe disc; se citește și se schimbă doar sub queueLock.
    private var writtenQueue: QueueSnap? = null
    private val queueLock = Any()
    // Favoritele stau în fișierul separat halovyn_lists.xml (vezi ListStore); playlisturile și lista păstrată
    // stau în fișiere JSON proprii din files/lists/ (vezi BigLists și readBig/writeBig).
    // ca halovyn.xml, citit pe firul principal la fiecare deschidere, să rămână mic. Fișierul nou se deschide
    // întâi pe firul saveWork (moveLists), deci citirea lui de pe disc nu se face pe firul principal.
    @Volatile private var listPrefs: SharedPreferences? = null
    // Migrarea și scrierile țin lacătul doar pentru schimbarea din memorie (apply), nu pentru disc.
    private val listLock = Any()
    private fun lists(): SharedPreferences {
        var have: SharedPreferences? = this.listPrefs
        if (have == null) {
            have = this.getSharedPreferences(ListStore.FILE, 0)
            this.listPrefs = have
        }
        return have!!
    }
    private fun listString(key: String): String? {
        var store: SharedPreferences = this.lists()
        return ListStore.pick(store.contains(key), { store.getString(key, null) }, { this.prefs?.getString(key, null) })
    }
    private fun listSet(key: String): kotlin.collections.Set<String>? {
        var store: SharedPreferences = this.lists()
        return ListStore.pick(store.contains(key), { store.getStringSet(key, null) }, { this.prefs?.getStringSet(key, null) })
    }
    // Cheile scrise în halovyn_lists.xml de acest proces (sub listLock). Pentru ele nu știm încă dacă
    // scrierea a ajuns pe disc, deci nu se șterg din halovyn.xml până la pornirea următoare (vezi ListStore.toDrop).
    private val listsHere = HashSet<String>()
    private fun putLists(keys: kotlin.collections.List<String>, fill: (SharedPreferences.Editor) -> Unit) {
        synchronized(this.listLock) {
            var edit: SharedPreferences.Editor = this.lists().edit()
            fill(edit)
            edit.apply()
            this.listsHere.addAll(keys)
        }
    }
    private fun putFavs(favs: kotlin.collections.Set<String>) {
        this.putLists(listOf("favs"), { edit -> edit.putStringSet("favs", HashSet<String>(favs)) })
    }
    // Scoate din halovyn.xml cheile mutate care sunt deja pe disc în fișierul nou (vezi moveLists).
    private fun dropOldLists(keys: kotlin.collections.List<String>) {
        var old: SharedPreferences = this.prefs ?: return
        var edit: SharedPreferences.Editor? = null
        for (key in keys) {
            if (old.contains(key)) {
                if (edit == null) {
                    edit = old.edit()
                }
                edit!!.remove(key)
            }
        }
        if (edit != null) {
            edit.apply()
        }
    }
    // Rulează pe firul saveWork la pornire: după actualizare mută cheile din halovyn.xml. Sigură dacă e
    // întreruptă sau dacă scrierea eșuează: copiază doar ce lipsește din fișierul nou, iar din cel vechi
    // șterge abia la pornirea următoare, după ce fișierul nou a fost citit de pe disc cu acele chei.
    private fun moveLists() {
        try {
            var store: SharedPreferences = this.lists()
            var old: SharedPreferences = this.prefs ?: return
            synchronized(this.listLock) {
                // Ce se șterge din halovyn.xml se alege înaintea copierii: doar cheile citite de pe disc din
                // fișierul nou, nu cele copiate sau schimbate acum (apply() nu spune dacă scrierea a reușit).
                var drop: kotlin.collections.List<String> = ListStore.toDrop({ key -> old.contains(key) }, { key -> store.contains(key) && !this.listsHere.contains(key) })
                var copy: kotlin.collections.List<String> = ListStore.toCopy({ key -> old.contains(key) }, { key -> store.contains(key) })
                if (!copy.isEmpty()) {
                    var edit: SharedPreferences.Editor = store.edit()
                    for (key in copy) {
                        if (key == "favs") {
                            var favs: kotlin.collections.Set<String>? = old.getStringSet(key, null)
                            if (favs != null) {
                                edit.putStringSet(key, HashSet<String>(favs))
                            }
                        } else {
                            var raw: String? = old.getString(key, null)
                            if (raw != null) {
                                edit.putString(key, raw)
                            }
                        }
                    }
                    edit.apply()
                    this.listsHere.addAll(copy)
                }
                this.dropOldLists(drop)
            }
        } catch (ignored: RuntimeException) {
            // Valoare de alt tip sau fișier ilizibil: rămâne în halovyn.xml și se citește de acolo.
        }
    }
    private fun bigFile(name: String): java.io.File {
        return java.io.File(java.io.File(this.getFilesDir(), BigLists.DIR), name)
    }
    // Citește un fișier din files/lists/ (doar pe fire de fundal). null dacă fișierul lipsește; aruncă
    // IOException dacă există, dar nu poate fi citit, ca o salvare să nu scrie peste el o listă goală.
    private fun readBig(name: String): String? {
        var file: java.io.File = this.bigFile(name)
        if (!file.isFile()) {
            return null
        }
        return String(file.readBytes(), java.nio.charset.StandardCharsets.UTF_8)
    }
    private val bigLock = Any()
    // Scrie un fișier din files/lists/ doar pe firul saveWork: întâi în .tmp, cu fsync, apoi redenumit,
    // ca la o oprire bruscă (baterie descărcată, f2fs pe Samsung, Xiaomi, OPPO, vivo) să rămână lista
    // veche sau cea nouă, niciodată un fișier gol. Întoarce false dacă scrierea a eșuat (memorie plină).
    private fun writeBig(name: String, payload: String): Boolean {
        synchronized(this.bigLock) {
            var dir: java.io.File = java.io.File(this.getFilesDir(), BigLists.DIR)
            var tmp: java.io.File = java.io.File(dir, name + ".tmp")
            var file: java.io.File = java.io.File(dir, name)
            try {
                if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
                    return false
                }
                var raw: ByteArray = payload.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                java.io.FileOutputStream(tmp, false).use { out ->
                        out.write(raw)
                        syncQuiet(out)
                }
                if (!tmp.renameTo(file)) {
                    java.io.FileOutputStream(file, false).use { out ->
                            out.write(raw)
                            syncQuiet(out)
                    }
                    if (tmp.exists() && !tmp.delete()) {
                        tmp.deleteOnExit()
                    }
                }
                return true
            } catch (ignored: Exception) {
                if (tmp.exists() && !tmp.delete()) {
                    tmp.deleteOnExit()
                }
                return false
            } catch (ignored: OutOfMemoryError) {
                return false
            }
        }
    }
    private fun keptJson(uris: JSONArray, labels: JSONArray): String {
        var one: JSONObject = JSONObject()
        one.put("u", uris as Any)
        one.put("n", labels as Any)
        return one.toString()
    }
    // Scoate cheile din ambele fișiere de setări, după ce lista e pe disc în fișierul ei.
    private fun dropFromPrefs(keys: kotlin.collections.List<String>) {
        synchronized(this.listLock) {
            var store: SharedPreferences = this.lists()
            var edit: SharedPreferences.Editor? = null
            for (key in keys) {
                if (store.contains(key)) {
                    if (edit == null) {
                        edit = store.edit()
                    }
                    edit!!.remove(key)
                }
            }
            if (edit != null) {
                edit.apply()
            }
            this.dropOldLists(keys)
        }
    }
    private fun inPrefs(keys: kotlin.collections.List<String>): Boolean {
        var store: SharedPreferences = this.lists()
        var old: SharedPreferences? = this.prefs
        for (key in keys) {
            if (store.contains(key) || (old != null && old.contains(key))) {
                return true
            }
        }
        return false
    }
    // Rulează pe firul saveWork la pornire, după citirea listei de redare: playlisturile și lista păstrată trec din setări
    // (halovyn_lists.xml sau, la versiunile mai vechi, halovyn.xml) în fișierele lor, o singură dată.
    // Sigură dacă e întreruptă: din setări se șterg abia după ce fișierul e scris și redenumit pe disc.
    // Mutarea în fișiere a fost pusă deja în coada saveWork în acest proces (doar pe firul principal).
    private var bigMoved: Boolean = false
    private fun moveBig() {
        try {
            var listKeys: kotlin.collections.List<String> = listOf(BigLists.LISTS_KEY)
            var step: Int = BigLists.step(this.bigFile(BigLists.PLAYLISTS).isFile(), this.inPrefs(listKeys))
            if (step == BigLists.DROP) {
                this.dropFromPrefs(listKeys)
            } else if (step == BigLists.COPY) {
                var raw: String? = this.listString(BigLists.LISTS_KEY)
                if (raw != null && this.writeBig(BigLists.PLAYLISTS, raw)) {
                    this.dropFromPrefs(listKeys)
                }
            }
        } catch (ignored: Exception) {
            // Valoare de alt tip sau disc ilizibil: lista rămâne în setări și se citește de acolo.
        }
        try {
            var keptKeys: kotlin.collections.List<String> = BigLists.KEPT_KEYS.toList()
            var step: Int = BigLists.step(this.bigFile(BigLists.KEPT).isFile(), this.inPrefs(keptKeys))
            if (step == BigLists.DROP) {
                this.dropFromPrefs(keptKeys)
            } else if (step == BigLists.COPY) {
                // JSON ilizibil: aruncă, iar lista rămâne în setări, ca până acum.
                var uris: JSONArray = JSONArray(this.listString("kept") ?: "[]")
                var labels: JSONArray = JSONArray(this.listString("keptNames") ?: "[]")
                if (this.writeBig(BigLists.KEPT, this.keptJson(uris, labels))) {
                    this.dropFromPrefs(keptKeys)
                }
            }
        } catch (ignored: Exception) {
        } catch (ignored: OutOfMemoryError) {
        }
    }
    // Lista salvată se citește în fundal la pornire; până atunci nu scriem peste ea o listă goală.
    @Volatile
    private var queueReady: Boolean = false
    // Comanda (Redă / Următoarea / Anterioara) sosită înainte de citirea listei; vezi RestoreAsk.
    private var restoreAsk: Int = RestoreAsk.NONE
    // Câte încercări de a porni citirea listei salvate au eșuat (fir refuzat, memorie puțină).
    private var restoreTries: Int = 0
    // Lista salvată n-a putut fi citită deloc: lista din memorie e incompletă, deci nu scriem peste
    // queue.json și nu eliberăm permisiunile pieselor din ea (vezi saveQueue și makeRoomForGrants).
    @Volatile
    private var restoreFailed: Boolean = false
    // O citire a listei salvate e deja în lucru (pornire sau reîncercare): nu pornim încă una.
    private var restoreBusy: Boolean = false
    // Câte citiri ale lui queue.json au eșuat în acest proces (vezi QueueFile.MAX_RETRIES).
    private var unreadTries: Int = 0
    private var sessionMeta: String? = null
    // Ultima stare a sesiunii media trimisă sistemului (vezi pulseSession și SessionPace).
    private var sentState: Int = -1
    private var sentActions: Long = 0L
    private var sentRate: Float = 0f
    private var sentPos: Long = 0L
    private var sentAt: Long = -1L
    @Volatile
    private var gone: Boolean = false
    private val random = SecureRandom()
    private var albumRaw: Map<String, ArrayList<String>>? = null
    private var player: MediaPlayer? = null
    private var line: LinePlay? = null
    private var visualizer: Visualizer? = null
    private var equalizer: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var session: MediaSession? = null
    private var wake: PowerManager.WakeLock? = null
    private var focusRequest: Any? = null
    // Ascultător păstrat ca obiect unic: o referință „this::onFocus” ar fi creat un ascultător nou la fiecare
    // apel, iar pe Android 7.x abandonAudioFocus nu l-ar fi găsit pe cel cerut (focusul nu se elibera).
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change -> onFocus(change) }
    private var prefs: SharedPreferences? = null
    private val listeners = java.util.ArrayList<Runnable>()
    private var index = -1
    private var shuffle: Boolean = false
    private var repeat: Int = 0
    private var speed = 1.0f
    private var volume = 1.0f
    private val mp3Pace = PaceMark()
    private val flacPace = PaceMark()
    private var timingFlac: Boolean = false
    private var lastPace = ""
    private var flacStage = ""
    private var cpuAt: Long = 0L
    private var wallAt: Long = 0L
    private var cpuPct = -1
    private var batPct = -1
    private var batCharge: Boolean = false
    private var batFilter: IntentFilter? = null
    private val mixEars = FloatArray(2)
    private var balance: Int = 0
    private var duck = 1.0f
    private var sensitivity = 1.15f
    private var outroSent: Boolean = false
    private var restored: Boolean = false
    // Motorul principal (LinePlay) a anunțat sfârșitul piesei prin serviciu (finished a numărat-o deja):
    // trecerea automată care urmează la „Redă” nu o mai numără o dată.
    private var lineEndSeen: Boolean = false
    // Poziția de start dată motorului principal, verificată când i se află durata (-1 = nimic de verificat).
    private var lineCheckAt: Int = -1
    private var problem = ""
    private var faultName = ""
    private var faultCode = ""
    private var faultKey = ""
    private var pendingCode = "read"
    private var pendingDetail = ""
    private var faultDetail = ""
    private val faults = FaultLog()
    // Devine true când utilizatorul golește lista de erori sau apare una nouă înainte de citirea de pe disc.
    private var faultsTouched = false
    // Numărul ultimei salvări cerute (doar pe firul principal) și al celei scrise pe disc (sub faultLock).
    private var faultSeq: Long = 0L
    private var faultWritten: Long = 0L
    private val faultLock = Any()
    private var shownTitle = ""
    private var shownPlaying: Boolean = false
    private var channelReady: Boolean = false
    private var openPi: PendingIntent? = null
    private var pausePi: PendingIntent? = null
    private var playPi: PendingIntent? = null
    private var prevPi: PendingIntent? = null
    private var nextPi: PendingIntent? = null
    private var loopA = -1
    private var loopB = -1
    private var heard: Int = 0
    private var heardAnchor: Long = 0L
    private var heardCarry: Long = 0L
    // Secundele ascultate din piesa curentă, încă nescrise în files/plays-top.txt („Cele mai ascultate”).
    private var listenKey: String? = null
    private var listenName: String = ""
    private var listenSec: Int = 0
    private var showVisuals: Boolean = false
    private var lowCapture: Boolean = false
    private var probeDb = -100
    private var probeHz: Int = 0
    private var probeLow: Int = 0
    private var probeMid: Int = 0
    private var probeHigh: Int = 0
    private var probeCenter: Int = 0
    private var probeOn: Boolean = false
    private var spectrumOn: Boolean = false
    private var resumeAfterFocus: Boolean = false
    // Cât e true, notificarea se construiește ca „în redare”, deși sunetul pornește abia după ea (vezi pinBeforeSound).
    private var pinAhead: Boolean = false
    private var eqOn: Boolean = false
    private var eqMissing: Boolean = false
    private var presetId = "flat"
    private var bassLevel: Int = 0
    private var spaceLevel: Int = 0
    private var reverbPreset = 0
    private var sleepMinutes: Int = 0
    private var sleepUntil: Long = 0L
    private var sleepAfterTrack: Boolean = false
    private var sleepGain = 1.0f
    private val unplug = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (this@PlaybackService.prefs == null || !this@PlaybackService.prefs!!.getBoolean("unplug", false)) {
            return
        }
        if ("android.media.AUDIO_BECOMING_NOISY".equals(intent.getAction())) {
            this@PlaybackService.pause()
        }
    }
}
    // Sarcină păstrată ca un singur Runnable: cu „this::sleepFired”, fiecare removeCallbacks / postDelayed
    // primea alt obiect, deci oprirea temporizatorului sau alegerea altui timp nu scotea sarcina veche, iar
    // muzica se oprea singură la vechiul termen. Dacă între timp temporizatorul a fost oprit, nu face nimic.
    private val sleepTask = Runnable {
        if (sleepUntil > 0L) {
            sleepFired()
        }
    }
    // Stingerea lină la pauză și aprinderea la reluare (Setări > Ritm, PauseFade în :core). fadeGain
    // înmulțește volumul pe drumul comun al tuturor motoarelor (ears), deci merge la fel pe LinePlay,
    // AAC, DSD și MediaPlayer. Totul se face pe firul principal al serviciului, fără disc și fără alocări:
    // un singur Runnable reprogramat la 30 ms, cel mult 2 s. Oprirea pe loc (căști scoase, apel, altă
    // aplicație, temporizator, piesa următoare) trece prin halt(), care oprește stingerea și pune câștigul la 1.
    private var fadeGain = 1.0f
    private var fadeRunning = false
    private var fadeRise = false
    private var fadeBase = 1.0f
    private var fadeFrom = 0L
    private var fadeMs = 0
    // Pauza a fost cerută de om: reluarea următoare a aceleiași piese se aprinde lin.
    private var fadeInNext = false
    private val fadeTask = Runnable {
        fadeStep()
    }
    private val tick = object : Runnable {
    override fun run() {
        var began: Long = android.os.SystemClock.elapsedRealtime()
        this@PlaybackService.remember(false)
        var playing: Boolean = this@PlaybackService.isPlaying()
        if (playing) {
            this@PlaybackService.loopIfNeeded()
        }
        if (playing && this@PlaybackService.wake != null && !this@PlaybackService.wake!!.isHeld() && DozePace.hold(true)) {
            this@PlaybackService.wake!!.acquire(DozePace.holdMs())
        }
        var outroOn: Boolean = this@PlaybackService.prefs!!.getInt("outro", 0) > 0
        var mixOn: Boolean = this@PlaybackService.prefs!!.getBoolean("mix", true)
        var now: Long = android.os.SystemClock.elapsedRealtime()
        var quiet: Boolean = this@PlaybackService.prefs!!.getBoolean("sleepQuiet", false)
        var pulse: NativeCore.Pulse = NativeCore.pulse(this@PlaybackService.heard, this@PlaybackService.heardCarry, this@PlaybackService.heardAnchor, now, playing, this@PlaybackService.sleepUntil, quiet)
        var beforeHeard: Int = this@PlaybackService.heard
        this@PlaybackService.heard = pulse.mark.heard
        this@PlaybackService.heardCarry = pulse.mark.carry
        this@PlaybackService.heardAnchor = pulse.mark.anchor
        if (beforeHeard / 30 != this@PlaybackService.heard / 30 && this@PlaybackService.prefs != null) {
            this@PlaybackService.prefs!!.edit().putInt("heard", this@PlaybackService.heard).apply()
        }
        this@PlaybackService.noteListen(this@PlaybackService.heard - beforeHeard)
        var fading: Boolean = pulse.fading
        var visible: Boolean = this@PlaybackService.showVisuals || this@PlaybackService.hearProbe()
        var lean: Boolean = BackPace.lean(visible, this@PlaybackService.prefs!!.getBoolean("leanTick", false))
        var step: Int = PlayPace.stepMs(lean && visible, !visible, outroOn, mixOn, fading)
        if (playing) {
            this@PlaybackService.advanceIfEnded()
        } else {
            this@PlaybackService.lastPos = -1
        }
        if (PlayPace.needClock(outroOn, mixOn)) {
            var outro: Int = this@PlaybackService.prefs!!.getInt("outro", 0)
            var pos: Int = this@PlaybackService.position()
            var duration: Int = this@PlaybackService.duration()
            if (!this@PlaybackService.outroSent && outroOn && playing && duration > outro + 8000 && duration - pos <= outro) {
                this@PlaybackService.outroSent = true
                this@PlaybackService.next()
            }
            if (mixOn) {
                this@PlaybackService.maybeMix()
            }
        }
        if (playing) {
            this@PlaybackService.pulseSession()
        }
        if (pulse.gain != this@PlaybackService.sleepGain) {
            this@PlaybackService.sleepGain = pulse.gain
            this@PlaybackService.pushVolume()
        }
        if (pulse.due) {
            this@PlaybackService.handler.removeCallbacks(this@PlaybackService.sleepTask)
            this@PlaybackService.sleepFired()
            if (!this@PlaybackService.isPlaying()) {
                return
            }
        }
        var delay: Int = PerfPace.delay(step, android.os.SystemClock.elapsedRealtime() - began, outroOn || mixOn || fading)
        // Și cât piesa încă pornește sau își umple tamponul: altfel un prim tic venit înainte de pornire
        // (sursă lentă, telefon lent) oprea ceasul de tot, cu trecerea lină, „Sari peste final”,
        // estomparea temporizatorului și salvarea poziției, până la o nouă apăsare pe Redă.
        if (BackPace.clock(playing || this@PlaybackService.starting())) {
            this@PlaybackService.handler.postDelayed(this as Runnable, (delay).toLong())
        }
    }
}
    private var loading: Boolean = false
    // Jetonul deschiderii pe firul „halovyn-open” încă neterminate (Int.MIN_VALUE: nicio deschidere în curs).
    private var opening: Int = Int.MIN_VALUE
    // Adevărat după ce notificarea de redare a fost afișată o dată (rămâne și după pauză, desprinsă).
    private var noteUp: Boolean = false
    private var sourceFd: ParcelFileDescriptor? = null
    private var broken: Int = 0
    private var startMiss: Int = 0
    @Volatile
    private var playGeneration: Int = 0
    private var endConsumed: Boolean = false
    private var fromZero: Boolean = false
    private var lastPos = -1
    private var aacTried: Boolean = false
    private var sourceMiss: Int = 0
    private var fromSkip: Boolean = false
    // MediaPlayer-ul pe care s-a chemat prepareAsync și care încă nu e pregătit (null după pregătire sau eroare).
    private var preparing: MediaPlayer? = null
    // Pauză cerută (buton, notificare, căști Bluetooth, căști scoase) cât piesa încă se deschide:
    // după pregătire piesa rămâne pe pauză, nu pornește singură pe difuzor.
    private var holdOpen: Boolean = false
    // Poziția cerută (bara de timp, salt, semn) cât MediaPlayer încă se pregătește; -1 = nimic cerut.
    private var askedSeek: Int = -1
    // Reîncercare automată a aceleiași piese: păstrează pauza cerută (vezi OpenHold.keep).
    private var retryOpen: Boolean = false
    private var aac: AacPlayback? = null
    private var dsd: DsdPlayback? = null
    private var startedAt: Long = 0L
    private var gapTicket: Int = 0
    private var codecNote = ""
    private var hiresRate: Int = 0
    private var hiresBits: Int = 0
    private var favCache: HashSet<String>? = null
    private val undoTracks = ArrayList<android.net.Uri>()
    // Doar pe firul addWork: fișierele adăugate în această sesiune (pot fi încă în drum spre listă).
    private val grantedHere = HashSet<String>()
    private val undoNames = ArrayList<String>()
    private var mixPlayer: MediaPlayer? = null
    private var mixFd: ParcelFileDescriptor? = null
    private var mixing: Boolean = false
    private var finishWaiting: Boolean = false
    private var mixHandoff: Boolean = false
    private var mixToken: Int = 0
    // Piesa pregătită pentru trecerea lină, ca s-o găsim din nou dacă lista se schimbă între timp.
    private var mixKey: String? = null
    private var remembered = -1
    private var rememberedAt = -1
    private var rememberedKey = ""
    private var sessionQueue = ""
    private var routes: AudioDeviceCallback? = null
    private var route = ""
    private var routeRank: Int = 0
    private var routeType = 2
    // Limba textelor din serviciu (difuzor/căști, „Se încarcă”, notificarea, coada din ecranul de blocare).
    // Serviciul pornește adesea înaintea alegerii limbii (la prima deschidere, încă în română), iar alegerea
    // recreează doar ecranul, nu și serviciul: urmărim setarea „lang” și schimbăm textele pe loc.
    private var tongue = ""
    private var words: android.content.res.Resources? = null
    private val langWatch = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if ("lang".equals(key)) {
            this.handler.post({ this.syncTongue() })
        } else if ("gap".equals(key) || "haltOnce".equals(key) || "favNext".equals(key)) {
            // Setări schimbate din ecran: motorul principal trebuie să știe dacă se oprește la capătul piesei.
            this.handler.post({ this.syncLineEnd() })
        }
    }
    override fun getResources(): android.content.res.Resources {
        return this.words ?: super.getResources()
    }
    private fun syncTongue() {
        if (this.gone || this.prefs == null) {
            return
        }
        try {
            var code: String = Langs.current(this.prefs!!.getString("lang", ""))
            if (code.equals(this.tongue)) {
                return
            }
            // Doar limba (vezi TongueConfig): densitatea și restul urmează telefonul, și după schimbări.
            this.words = this.createConfigurationContext(TongueConfig.of(Locale.forLanguageTag(code), false)).getResources()
            this.tongue = code
        } catch (ignored: Throwable) {
            return
        }
        try {
            this.channelReady = false
            this.sessionQueue = ""
            this.publishQueue()
            if (!this.route.isEmpty()) {
                this.route = this.routeName(this.routeType)
            }
            if (this.noteUp) {
                this.shownTitle = ""
                this.show(this.title())
            }
            this.emit()
        } catch (ignored: Throwable) {
        }
    }
    override fun attachBaseContext(newBase: Context) {
        try {
            var saved: SharedPreferences = newBase.getSharedPreferences("halovyn", 0)
            var code: String = Langs.current(saved.getString("lang", ""))
            this.tongue = code
            super.attachBaseContext(newBase.createConfigurationContext(TongueConfig.of(Locale.forLanguageTag(code), false)))
        } catch (ignored: Throwable) {
            super.attachBaseContext(newBase)
        }
    }
    override fun onCreate() {
        super.onCreate()
        this.prefs = this.getSharedPreferences("halovyn", 0)
        try {
            this.prefs!!.registerOnSharedPreferenceChangeListener(this.langWatch)
        } catch (ignored: RuntimeException) {
        }
        try {
            this.volume = this.prefs!!.getFloat("volume", 1.0f)
            this.balance = this.prefs!!.getInt("balance", 0)
            this.speed = SpeedSteps.safe(this.prefs!!.getFloat("speed", 1.0f))
            this.sensitivity = this.prefs!!.getFloat("sens", 1.15f)
            this.shuffle = this.prefs!!.getBoolean("shuffle", false)
            this.repeat = this.prefs!!.getInt("repeat", 0)
            this.eqOn = this.prefs!!.getBoolean("eq", false)
            this.presetId = this.prefs!!.getString("preset", "flat") ?: "flat"
            this.bassLevel = this.prefs!!.getInt("bass", 0)
            this.spaceLevel = this.prefs!!.getInt("space", 0)
            this.reverbPreset = this.prefs!!.getInt("reverb", 0)
            this.heard = this.prefs!!.getInt("heard", 0)
            this.refreshProbeFlags()
        } catch (ignored: RuntimeException) {
            this.tracks.clear()
            this.names.clear()
            this.index = -1
        }
        var pm: PowerManager? = this.getSystemService("power") as? PowerManager
        try {
            if (pm != null) {
                this.wake = pm.newWakeLock(LockPace.kind(), "halovyn:playback")
                this.wake!!.setReferenceCounted(false)
            }
            this.session = MediaSession(this as Context, "Halovyn")
            this.session!!.setCallback(object : MediaSession.Callback() {
    override fun onPlay() {
        // „Play” cât muzica se stinge spre pauză: se întoarce lin, nu se oprește.
        if (this@PlaybackService.keepPlaying()) {
            return
        }
        // Și piesa DSD/AAC care încă se deschide (pe pauză): se reia, nu se redeschide de la zero.
        val dsdNow: DsdPlayback? = this@PlaybackService.dsd
        if (dsdNow != null && (dsdNow.active() || dsdNow.pending())) {
            if (!dsdNow.playing() && !dsdNow.starting()) {
                this@PlaybackService.resumeDsd()
            }
            return
        }
        val aacNow: AacPlayback? = this@PlaybackService.aac
        if (aacNow != null && (aacNow.active() || aacNow.pending())) {
            if (!aacNow.playing() && !aacNow.starting()) {
                this@PlaybackService.resumeAac()
            }
            return
        }
        if (this@PlaybackService.line != null && this@PlaybackService.line!!.active()) {
            if (!this@PlaybackService.isPlaying()) {
                this@PlaybackService.startPlayer()
            }
            return
        }
        if (this@PlaybackService.openPending()) {
            if (this@PlaybackService.holdOpen) {
                this@PlaybackService.resumeOpen()
            }
            return
        }
        // Piesa e pe MediaPlayer (decodorul telefonului): „Play” din căști, mașină sau asistent cât ea deja
        // cântă nu trebuie s-o redeschidă (playIndex o lua de la poziția salvată, după o nouă încărcare).
        if (this@PlaybackService.player != null) {
            if (!this@PlaybackService.isPlaying()) {
                this@PlaybackService.startPlayer()
            }
            return
        }
        if (this@PlaybackService.index >= 0) {
    this@PlaybackService.playIndex(this@PlaybackService.index, false)
} else {
    // „Play” din căști / ecranul de blocare înainte să se fi citit lista: pornim după citire.
    this@PlaybackService.askEarly(RestoreAsk.PLAY)
}
    }
    override fun onPause() {
        this@PlaybackService.askEarly(RestoreAsk.PAUSE)
        this@PlaybackService.softPause()
    }
    override fun onSkipToNext() {
        if (!this@PlaybackService.askEarly(RestoreAsk.NEXT)) {
            this@PlaybackService.next()
        }
    }
    override fun onSkipToPrevious() {
        if (!this@PlaybackService.askEarly(RestoreAsk.PREV)) {
            this@PlaybackService.previous()
        }
    }
    override fun onSeekTo(pos: Long) {
        // Și cât piesa DSD/AAC încă se deschide: decodorul ține minte locul și pornește de acolo.
        if (this@PlaybackService.dsd != null && (this@PlaybackService.dsd!!.active() || this@PlaybackService.dsd!!.pending())) {
            this@PlaybackService.dsd!!.seek((pos).toInt())
        } else if (this@PlaybackService.aac != null && (this@PlaybackService.aac!!.active() || this@PlaybackService.aac!!.pending())) {
    this@PlaybackService.aac!!.seek((pos).toInt())
} else if (this@PlaybackService.line != null && this@PlaybackService.line!!.active()) {
    this@PlaybackService.line!!.seekTo(pos)
    this@PlaybackService.emit()
} else if (this@PlaybackService.player != null) {
    this@PlaybackService.seekPlayer(pos.toInt())
}
    }
    override fun onSkipToQueueItem(id: Long) {
        var at: Int = (id).toInt()
        if (at >= 0 && at < this@PlaybackService.tracks.size) {
            this@PlaybackService.playIndex(at, true)
        }
    }
})
            this.session!!.setFlags(3)
            this.session!!.setPlaybackToLocal(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
            this.session!!.setActive(true)
        } catch (ignored: Throwable) {
        }
        // Nu mai punem serviciul în prim-plan la simpla deschidere a aplicației: notificarea media
        // (și cardul din centrul de control pe HyperOS/MIUI și One UI) apare doar când pornește muzica,
        // din show(). Serviciul e pornit cu startService, deci nu are termenul de 5 s al startForegroundService.
        this.handler.post({ 
    // Pași separați: dacă citirea listei salvate cade pe un telefon, oprirea la scoaterea căștilor
    // și urmărirea ieșirii audio (Bluetooth, USB) trebuie să se pornească oricum.
    try {
        this.restoreLater()
    } catch (ignored: Throwable) {
    }
    try {
        var noisy: IntentFilter = IntentFilter("android.media.AUDIO_BECOMING_NOISY")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            this.registerReceiver(this.unplug, noisy, Context.RECEIVER_NOT_EXPORTED)
        } else {
            this.registerReceiver(this.unplug, noisy)
        }
    } catch (ignored: Throwable) {
    }
    try {
        this.watchRoute()
    } catch (ignored: Throwable) {
    }
})
    }
    /**
     * Dacă lista salvată încă se citește și nu e nimic de redat, păstrează comanda [asked] pentru
     * după citire (vezi applyRestored) și întoarce true. Altfel comanda se face imediat.
     * Rulează pe firul principal, ca și applyRestored, deci fără sincronizare.
     */
    private fun askEarly(asked: Int): Boolean {
        if (this.queueReady || !this.tracks.isEmpty()) {
            return false
        }
        this.restoreAsk = RestoreAsk.merge(this.restoreAsk, asked)
        return asked != RestoreAsk.PAUSE
    }
    override fun onBind(intent: Intent): IBinder {
        return this.binder
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Fără notificare în prim-plan aici: MainActivity pornește serviciul la fiecare deschidere,
        // iar show() îl pornește la fiecare piesă; prim-planul îl cere doar redarea, din show().
        this.retryRestore()
        // Butoanele widgetului pornesc serviciul cu startForegroundService (Android 8+): prim-planul se cere
        // imediat, înaintea oricărei comenzi, ca să nu existe căderea „startForeground nu a fost apelat la timp”.
        try {
            if (intent != null && intent.getBooleanExtra(HalovynWidget.EXTRA_WIDGET, false)) {
                this.widgetPin()
            }
        } catch (ignored: Throwable) {
        }
        try {
            val action = if (intent == null) null else intent.action
            if (ACTION_PAUSE.equals(action)) {
                this.askEarly(RestoreAsk.PAUSE)
                this.softPause()
                return 2
            }
            // Butoanele din notificarea rămasă după ce sistemul a oprit procesul (sau din fereastra PiP)
            // repornesc serviciul înainte de citirea listei: comanda se păstrează și se face după citire.
            if (ACTION_PLAY.equals(action)) {
                if (this.askEarly(RestoreAsk.PLAY)) {
                    return 2
                }
                if (this.keepPlaying()) {
                    return 2
                }
                this.show(this.title())
                // „Redă” din notificare sau din fereastra PiP cât piesa încă se deschide sau își umple tamponul
                // (Google Drive, card SD, telefon lent): notificarea arată încă „Redă”, dar piesa e deja cerută.
                // toggle() ar pune-o pe pauză; „Redă” nu trebuie să oprească niciodată muzica.
                if (!this.isPlaying() && !this.starting()) {
                    this.toggle()
                }
                return 2
            }
            if (ACTION_NEXT.equals(action)) {
                if (!this.askEarly(RestoreAsk.NEXT)) {
                    this.next()
                }
                return 2
            }
            if (ACTION_PREV.equals(action)) {
                if (!this.askEarly(RestoreAsk.PREV)) {
                    this.previous()
                }
                return 2
            }
        } catch (ignored: Throwable) {
        }
        return 2
    }
    // Notificare simplă, fără MediaStyle, pentru ROM-urile pe care Notification.Builder / MediaStyle aruncă:
    // redarea rămâne în prim-plan și nu e oprită de sistem în fundal.
    private fun plainNote(): Notification? {
        var note: Notification? = null
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
                if (manager != null && !this.channelReady) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL, this.getString(R.string.play) as CharSequence, 2))
                    this.channelReady = true
                }
            }
            var plain: Notification.Builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this as Context, CHANNEL) else Notification.Builder(this as Context)
            note = plain.setSmallIcon(R.drawable.ic_note).setContentTitle("Halovyn" as CharSequence).setOngoing(true).build()
        } catch (ignored: RuntimeException) {
        }
        return note
    }
    fun addListener(listener: Runnable?) {
        if (listener == null) {
            return
        }
        this.listeners.remove(listener!!)
        this.listeners.add(listener!!)
    }
    fun removeListener(listener: Runnable) {
        this.listeners.remove(listener)
    }
    fun setListener(listener: Runnable?) {
        this.listeners.clear()
        if (listener != null) {
            this.listeners.add(listener!!)
        }
    }
    fun phase(): Int {
        if (this.dsd != null && this.dsd!!.active() && this.dsd!!.playing()) {
            return 5
        }
        if (this.aac != null && this.aac!!.active() && this.aac!!.playing()) {
            return 4
        }
        if (this.isPlaying()) {
            return 2
        }
        if (this.loading) {
            return 1
        }
        if (this.index >= 0 || this.player != null || this.aac != null && this.aac!!.active() || this.dsd != null && this.dsd!!.active()) {
            return 3
        }
        return 0
    }
    fun isPlaying(): Boolean {
        if (this.dsd != null && this.dsd!!.playing()) {
            return true
        }
        if (this.aac != null && this.aac!!.playing()) {
            return true
        }
        if (this.line != null && this.line!!.playing()) {
            return true
        }
        return this.player != null && this.player!!.isPlaying()
    }
    // O piesă cerută să cânte care încă se deschide sau își umple tamponul (pe pauză nu contează).
    private fun starting(): Boolean {
        if (this.holdOpen) {
            return false
        }
        // Piesa DSD sau MediaPlayer încă se copiază/se deschide pe firul „halovyn-open” sau se pregătește:
        // altfel „Pauză”, un apel sau altă aplicație care ia sunetul nu ajungeau la ea și pornea după deschidere.
        if (this.loading) {
            return true
        }
        if (this.dsd != null && this.dsd!!.starting()) {
            return true
        }
        if (this.aac != null && this.aac!!.starting()) {
            return true
        }
        return this.line != null && this.line!!.starting()
    }
    fun index(): Int {
        return this.index
    }
    fun count(): Int {
        return this.tracks.size
    }
    fun title(): String {
        if (this.index < 0 || this.index >= this.names.size) {
            return this.getString(R.string.load)
        }
        var name: String = this.names.get(this.index)
        var count: Int = this.tracks.size
        if (count > 1 && this.index >= 0) {
            return ((this.index + 1)).toString() + "/" + (count).toString() + " · " + name
        }
        return name
    }
    // „Despre piesă” (din codul 106): adresa și numele piesei curente, din memorie, fără disc.
    fun nowTrack(): android.net.Uri? {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return null
        }
        return this.tracks.get(this.index)
    }
    fun nowName(): String {
        if (this.index < 0 || this.index >= this.names.size) {
            return ""
        }
        return this.names.get(this.index)
    }
    fun fileEnd(): String {
        var fromName: String = NameEnd.ext(this.title())
        if (!fromName.isEmpty()) {
            return fromName
        }
        if (this.index < 0 || this.index >= this.tracks.size) {
            return ""
        }
        var uri: android.net.Uri = this.tracks.get(this.index)
        return NameEnd.ext(uri.getLastPathSegment() ?: "")
    }
    fun position(): Int {
        if (this.dsd != null && this.dsd!!.active()) {
            return this.dsd!!.position()
        }
        if (this.aac != null && this.aac!!.active()) {
            return this.aac!!.position()
        }
        if (this.line != null && this.line!!.active()) {
            return this.line!!.position()
        }
        if (this.player == null) {
            return 0
        }
        if (this.player === this.preparing) {
            return if (this.askedSeek >= 0) this.askedSeek else 0
        }
        try {
            return this.player!!.getCurrentPosition()
        } catch (ignored: IllegalStateException) {
            return 0
        }
    }
    fun duration(): Int {
        if (this.dsd != null && this.dsd!!.active()) {
            return this.dsd!!.duration()
        }
        if (this.aac != null && this.aac!!.active()) {
            return this.aac!!.duration()
        }
        if (this.line != null && this.line!!.active()) {
            return this.line!!.duration()
        }
        if (this.player == null || this.player === this.preparing) {
            return 0
        }
        try {
            return this.player!!.getDuration()
        } catch (ignored: IllegalStateException) {
            return 0
        }
    }
    fun shuffle(): Boolean {
        return this.shuffle
    }
    fun repeatMode(): Int {
        return this.repeat
    }
    fun volume(): Float {
        return this.volume
    }
    fun balance(): Int {
        return this.balance
    }
    fun setBalance(value: Int) {
        this.balance = Math.max(-100, Math.min(100, value))
        this.prefs!!.edit().putInt("balance", this.balance).apply()
        this.pushVolume()
    }
    fun problem(): String {
        return if (this.problem == null) "" else this.problem
    }
    fun faultName(): String {
        return if (this.faultName == null) "" else this.faultName
    }
    fun faultCode(): String {
        return if (this.faultCode == null || this.faultCode.isEmpty()) "read" else this.faultCode
    }
    fun faultDetail(): String {
        return if (this.faultDetail == null) "" else this.faultDetail
    }
    fun faultIndex(): Int {
        if (this.faultKey == null || this.faultKey.isEmpty()) {
            return -1
        }
        for (i in 0 until this.tracks.size) {
            if (!this.faultKey.equals(this.tracks.get(i).toString())) {
                continue
            }
            return i
        }
        return -1
    }
    fun clearFault() {
        this.faultName = ""
        this.faultCode = ""
        this.faultKey = ""
        this.problem = ""
        this.faultDetail = ""
        this.emit()
    }
    fun dropFault() {
        var at: Int = this.faultIndex()
        this.clearFault()
        if (at >= 0) {
            this.removeAt(at)
        }
    }
    fun faultLines(): Array<String> {
        val items = this.faults.items()
        return Array(items.size) { i -> items.get(i).line() ?: "" }
    }
    fun clearFaultLog() {
        this.faultsTouched = true
        this.faults.clear()
        this.saveFaultFile()
        this.clearFault()
    }
    // Se cheamă pe firul de fundal saveWork: discul nu se citește pe firul principal la pornire.
    private fun readFaultFile(): String {
        var file: java.io.File = java.io.File(this.getFilesDir(), "fault.log")
        if (!file.isFile()) {
            return ""
        }
        try {
        java.io.BufferedReader(java.io.InputStreamReader(java.io.FileInputStream(file), java.nio.charset.StandardCharsets.UTF_8))?.use { reader ->
                var text: StringBuilder = StringBuilder()
                var line: String? = null
                var rows: Int = 0
                while ((run { line = reader.readLine(); line }) != null && rows < 4) {
                    text.append(line).append('\n')
                    ++rows
                }
                return text.toString()
        }
        } catch (ignored: Exception) {
        }
        return ""
    }
    private fun applyFaultText(text: String) {
        // O eroare nouă apărută înainte de citire are întâietate față de cele vechi de pe disc.
        if (text.isEmpty() || this.faultsTouched || !this.faults.items().isEmpty()) {
            return
        }
        try {
            this.faults.load(text)
        } catch (ignored: RuntimeException) {
        }
    }
    // Jurnalul de erori se schimbă doar pe firul principal, dar se scrie pe firul saveWork: o serie de piese
    // ilizibile sărite una după alta (card SD scos, fișiere din Google Drive fără rețea) dădea câte o scriere
    // pe disc pe firul principal pentru fiecare piesă, iar pe eMMC lent (telefoane pe 32 de biți, Android Go)
    // asta sacada interfața. Pe același fir rulează și citirea jurnalului la pornire, deci scrierea vine
    // mereu după ea și nu se mai citește un fișier scris pe jumătate.
    private fun saveFaultFile() {
        val packed: String = this.faults.pack()
        val seq: Long = ++this.faultSeq
        try {
            this.saveWork.execute({ this.writeFaultFile(seq, packed) })
        } catch (ignored: Throwable) {
            // Serviciul se închide (RejectedExecutionException) sau firul n-a putut porni (memorie puțină):
            // jurnalul are cel mult 4 rânduri, deci scrierea aici e scurtă.
            this.writeFaultFile(seq, packed)
        }
    }
    // Întâi în fault.log.tmp, apoi redenumit: la o oprire bruscă rămâne jurnalul vechi sau cel nou.
    // Numărul de ordine oprește o copie mai veche, rămasă în coada firului, să scrie peste una mai nouă.
    private fun writeFaultFile(seq: Long, packed: String) {
        synchronized(this.faultLock) {
            if (seq <= this.faultWritten) {
                return
            }
            this.faultWritten = seq
            var dir: java.io.File = this.getFilesDir()
            var tmp: java.io.File = java.io.File(dir, "fault.log.tmp")
            var file: java.io.File = java.io.File(dir, "fault.log")
            try {
                var raw: ByteArray = packed.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                java.io.FileOutputStream(tmp, false).use { out ->
                        out.write(raw)
                        syncQuiet(out)
                }
                if (!tmp.renameTo(file)) {
                    // Ca la lista de redare: și scrierea de rezervă ajunge pe disc înainte de ștergerea copiei.
                    java.io.FileOutputStream(file, false).use { out ->
                            out.write(raw)
                            syncQuiet(out)
                    }
                    if (tmp.exists() && !tmp.delete()) {
                        tmp.deleteOnExit()
                    }
                }
            } catch (ignored: Exception) {
                try {
                    tmp.delete()
                } catch (alsoIgnored: RuntimeException) {
                }
            } catch (ignored: OutOfMemoryError) {
            }
        }
    }
    private fun rememberFault() {
        this.faultCode = if (this.pendingCode == null || this.pendingCode.isEmpty()) "read" else this.pendingCode
        this.faultName = this.title()
        this.faultKey = if (this.index >= 0 && this.index < this.tracks.size) this.tracks.get(this.index).toString() else ""
        this.problem = this.faultName
        this.faultDetail = if (this.pendingDetail == null) "" else this.pendingDetail
        this.faultsTouched = true
        this.faults.add(this.faultCode, this.faultName, this.faultDetail)
        this.saveFaultFile()
        this.pendingCode = "read"
        this.pendingDetail = ""
    }
    private fun clearFaultIfCurrent() {
        if (this.faultKey == null || this.faultKey.isEmpty() || this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        if (!this.faultKey.equals(this.tracks.get(this.index).toString())) {
            return
        }
        this.faultName = ""
        this.faultCode = ""
        this.faultKey = ""
        this.problem = ""
        this.faultDetail = ""
    }
    // O piesă e încărcată pe unul dintre motoare: DSD, AAC, motorul principal (LinePlay) sau MediaPlayer.
    // Motorul principal redă MP3/FLAC/M4A/OGG/WAV, adică majoritatea pieselor: fără el aici, locul la
    // care ai rămas și marcajele nu se salvau pentru aceste piese.
    private fun engineLoaded(): Boolean {
        return this.player != null || this.line != null && this.line!!.active() || this.aac != null && this.aac!!.active() || this.dsd != null && this.dsd!!.active()
    }
    // O piesă a pornit: ascultarea se numără acum, pe orice motor, dacă nu e aleasă numărarea la capăt.
    private fun countStart() {
        if (!this.prefs!!.getBoolean("countDone", false)) {
            this.prefs!!.edit().putInt("plays", this.prefs!!.getInt("plays", 0) + 1).apply()
            this.tallyCurrent()
        }
    }
    // „Cele mai ascultate” (Setări): piesa curentă se numără în files/plays-top.txt pe firul saveWork,
    // fără disc pe firul principal. Adresa și numele se iau acum, pe firul principal, unde se schimbă lista.
    private fun tallyCurrent() {
        try {
            if (this.index < 0 || this.index >= this.tracks.size) {
                return
            }
            val key: String = this.tracks.get(this.index).toString()
            val name: String = if (this.index < this.names.size) this.names.get(this.index) else ""
            val app: Context = this.getApplicationContext()
            this.saveWork.execute({ PlayTop.count(app, key, name) })
        } catch (ignored: RuntimeException) {
        }
    }
    // Piesa curentă s-a terminat singură (nu a fost sărită).
    private fun trackDone() {
        if (this.prefs!!.getBoolean("countDone", false)) {
            this.prefs!!.edit().putInt("plays", this.prefs!!.getInt("plays", 0) + 1).apply()
            this.tallyCurrent()
        }
        if (this.prefs!!.getBoolean("favDone", false)) {
            this.rememberFavorite()
        }
    }
    // Motorul principal trebuie să se oprească la capătul piesei, ca serviciul să poată opri redarea
    // sau să lase o secundă de liniște; altfel trece singur, fără pauză, la piesa următoare.
    // Cu „Amestecă” sau „Treci doar la favorite” motorul principal nu știe singur care piesă urmează
    // (își trece lista în ordine): se oprește la capăt și serviciul alege piesa (vezi finished()).
    private fun lineEndNeeded(): Boolean {
        return this.sleepAfterTrack || this.prefs!!.getBoolean("haltOnce", false) || this.prefs!!.getBoolean("gap", false) || this.picksNext()
    }
    // Adevărat când piesa următoare nu e pur și simplu cea de după: „Amestecă” sau „Treci doar la favorite”.
    private fun picksNext(): Boolean {
        return this.shuffle || (this.prefs != null && this.prefs!!.getBoolean("favNext", false))
    }
    private fun syncLineEnd() {
        if (this.gone || this.prefs == null || this.line == null) {
            return
        }
        try {
            this.line!!.stopAtEnd(this.lineEndNeeded())
        } catch (ignored: RuntimeException) {
        }
    }
    // Poziția de start pe motorul principal: locul la care ai rămas („Continuă de unde ai rămas”) sau
    // „Sari peste intro”, ca pe celelalte motoare. 0 = de la început sau de unde e deja piesa.
    private fun lineStart(): Int {
        this.lineCheckAt = -1
        if (this.index < 0 || this.index >= this.tracks.size || this.line == null) {
            return 0
        }
        var key: String = this.tracks.get(this.index).toString()
        var atStart: Boolean = this.fromZero
        var asked: Int = this.askedSeek
        this.askedSeek = -1
        if (asked < 0 && !atStart && key.equals(this.line!!.currentKey())) {
            // Aceeași piesă e deja încărcată (lista s-a schimbat, reîncercare): rămâne unde e.
            return 0
        }
        var saved: Int = this.prefs!!.getInt("pos:" + key, 0)
        var resumeOn: Boolean = this.prefs!!.getBoolean("resume", true)
        var at: Int = OpenHold.startAt(asked, saved, this.prefs!!.getInt("intro", 0), OpenHold.NO_DURATION, atStart, resumeOn)
        this.restored = OpenHold.restores(asked, saved, OpenHold.NO_DURATION, atStart, resumeOn)
        if (at <= 0) {
            return 0
        }
        this.lineCheckAt = at
        return at
    }
    // Durata se află abia după pregătire: dacă poziția de start nu mai încape (fișier scurtat,
    // intro mai lung decât piesa), piesa pornește de la început.
    private fun checkLineStart() {
        if (this.lineCheckAt <= 0 || this.line == null || !this.line!!.active()) {
            return
        }
        var duration: Int = this.line!!.duration()
        if (duration <= 0) {
            return
        }
        var at: Int = this.lineCheckAt
        this.lineCheckAt = -1
        if (!OpenHold.fits(at, duration)) {
            this.restored = false
            this.line!!.seekTo(0L)
        }
    }
    fun holdMark() {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        if (!this.engineLoaded()) {
            return
        }
        var pos: Int = this.position()
        if (pos < 1000) {
            return
        }
        this.prefs!!.edit().putInt("mark:" + (this.tracks.get(this.index)).toString(), pos).apply()
    }
    fun goToMark(): Boolean {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return false
        }
        var pos: Int = this.prefs!!.getInt("mark:" + (this.tracks.get(this.index)).toString(), -1)
        if (pos < 1000) {
            return false
        }
        if (this.dsd != null && (this.dsd!!.active() || this.dsd!!.pending())) {
            this.dsd!!.seek(pos)
        } else if (this.aac != null && (this.aac!!.active() || this.aac!!.pending())) {
    this.aac!!.seek(pos)
} else if (this.line != null && this.line!!.active()) {
    this.line!!.seekTo((pos).toLong())
} else if (this.player != null) {
    if (!this.seekPlayer(pos)) {
        return false
    }
} else {
    return false
}
        this.emit()
        return true
    }
    fun clearMark() {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        this.prefs!!.edit().remove("mark:" + (this.tracks.get(this.index)).toString()).apply()
    }
    fun markAt(): Int {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return -1
        }
        return this.prefs!!.getInt("mark:" + (this.tracks.get(this.index)).toString(), -1)
    }
    private fun addHeard(playing: Boolean) {
        var mark: HeardClock.Mark = NativeCore.heard(this.heard, this.heardCarry, this.heardAnchor, android.os.SystemClock.elapsedRealtime(), playing)
        var before: Int = this.heard
        this.heard = mark.heard
        this.heardCarry = mark.carry
        this.heardAnchor = mark.anchor
        if (before / 30 != this.heard / 30 && this.prefs != null) {
            this.prefs!!.edit().putInt("heard", this.heard).apply()
        }
        this.noteListen(this.heard - before)
        if (!playing) {
            // Pauză: secundele strânse se scriu acum, ca o oprire a procesului de către producător
            // (HyperOS/MIUI, One UI, ColorOS, telefoanele cu 1-2 GB RAM) să nu le piardă.
            this.flushListen()
        }
    }
    // Secundele ascultate în plus se adună în memorie pentru piesa care cântă; la schimbarea piesei,
    // la pauză, la oprirea serviciului sau la fiecare 2 minute se scriu pe firul saveWork (fără disc pe
    // firul principal, câțiva KB pe scriere, deci fără uzura memoriei pe telefoanele ieftine).
    private fun noteListen(delta: Int) {
        if (delta <= 0) {
            return
        }
        try {
            if (this.index < 0 || this.index >= this.tracks.size) {
                return
            }
            val key: String = this.tracks.get(this.index).toString()
            if (key != this.listenKey) {
                this.flushListen()
                this.listenKey = key
            }
            this.listenName = if (this.index < this.names.size) this.names.get(this.index) else ""
            this.listenSec += delta
            if (this.listenSec >= 120) {
                this.flushListen()
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun flushListen() {
        val key: String? = this.listenKey
        val name: String = this.listenName
        val seconds: Int = this.listenSec
        this.listenSec = 0
        if (key == null || seconds <= 0) {
            return
        }
        try {
            val app: Context = this.getApplicationContext()
            this.saveWork.execute({ PlayTop.listen(app, key, name, seconds) })
        } catch (ignored: RuntimeException) {
            // Firul de scriere e deja oprit (serviciul se închide): secundele se pierd, fără cădere.
        }
    }
    fun heard(): Int {
        return this.heard
    }
    private fun loadLoop() {
        this.loopA = -1
        this.loopB = -1
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        var key: String = this.tracks.get(this.index).toString()
        this.loopA = this.prefs!!.getInt("loopA:" + key, -1)
        this.loopB = this.prefs!!.getInt("loopB:" + key, -1)
    }
    // Marcajele A-B merg pe orice motor (MP3/FLAC/M4A/OGG/WAV redate de motorul principal, AAC, DSD,
    // MediaPlayer). Înainte cereau MediaPlayer, care e gol pentru majoritatea pieselor: apăsarea pe A/B
    // arăta „buclă setată”, dar bucla nu se făcea și nu se salva.
    fun markA() {
        if (!this.engineLoaded() || this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        this.loopA = this.position()
        this.prefs!!.edit().putInt("loopA:" + (this.tracks.get(this.index)).toString(), this.loopA).apply()
    }
    fun markB() {
        if (!this.engineLoaded() || this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        this.loopB = this.position()
        this.prefs!!.edit().putInt("loopB:" + (this.tracks.get(this.index)).toString(), this.loopB).apply()
    }
    fun clearLoop() {
        this.loopA = -1
        this.loopB = -1
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        var key: String = this.tracks.get(this.index).toString()
        this.prefs!!.edit().remove("loopA:" + key).remove("loopB:" + key).apply()
    }
    fun loopIfNeeded() {
        if (this.dsd != null && this.dsd!!.active()) {
            if (this.loopA < 0 || this.loopB < this.loopA + 800) {
                return
            }
            if (this.dsd!!.position() >= this.loopB) {
                this.dsd!!.seek(this.loopA)
            }
            return
        }
        if (this.aac != null && this.aac!!.active()) {
            if (this.loopA < 0 || this.loopB < this.loopA + 800) {
                return
            }
            if (this.aac!!.position() >= this.loopB) {
                this.aac!!.seek(this.loopA)
            }
            return
        }
        if (this.line != null && this.line!!.active()) {
            if (this.loopA < 0 || this.loopB < this.loopA + 800) {
                return
            }
            if (this.line!!.position() >= this.loopB) {
                try {
                    this.line!!.seekTo((this.loopA).toLong())
                } catch (ignored: RuntimeException) {
                }
            }
            return
        }
        if (this.loopA < 0 || this.loopB < this.loopA + 800 || this.player == null || !this.isPlaying()) {
            return
        }
        if (this.position() < this.loopB) {
            return
        }
        try {
            this.player!!.seekTo(this.loopA)
        } catch (illegalStateException: IllegalStateException) {
        }
    }
    fun shuffleOrder() {
        var i: Int = 0
        var total: Int = this.tracks.size
        if (total < 2) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < total) this.tracks.get(this.index) else null
        this.keepOrder()
        i = total - 1
        while (i > 0) {
            var swap: Int = this.random.nextInt(i + 1)
            var uri: Uri = this.tracks.get(i)
            this.tracks.set(i, this.tracks.get(swap))
            this.tracks.set(swap, uri)
            var name: String = this.names.get(i)
            this.names.set(i, this.names.get(swap))
            this.names.set(swap, name)
            --i
        }
        if (current != null) {
            for (at in this.tracks.indices) {
                if (this.tracks.get(at).equals(current)) {
                    this.index = at
                    break
                }
            }
        }
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    // „Reia de la început” pe orice motor: înainte cerea MediaPlayer și nu făcea nimic pe MP3/FLAC/M4A.
    fun restart() {
        if (this.dsd != null && this.dsd!!.active()) {
            this.dsd!!.seek(0)
        } else if (this.aac != null && this.aac!!.active()) {
            this.aac!!.seek(0)
        } else if (this.line != null && this.line!!.active()) {
            try {
                this.line!!.seekTo(0L)
            } catch (ignored: RuntimeException) {
            }
        } else if (this.player != null) {
            this.seekPlayer(0)
        } else {
            return
        }
        this.emit()
    }
    fun speed(): Float {
        return this.speed
    }
    fun restored(): Boolean {
        return this.restored
    }
    fun names(): kotlin.collections.List<String> {
        return this.names
    }
    fun trackKey(at: Int): String {
        if (at < 0 || at >= this.tracks.size) {
            return ""
        }
        return this.tracks.get(at).toString()
    }
    fun removeKeys(keys: kotlin.collections.Collection<String>?) {
        if (keys == null || keys.isEmpty() || this.tracks.isEmpty()) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < this.tracks.size) this.tracks.get(this.index) else null
        var currentGone: Boolean = current != null && keys.contains(current.toString())
        var oldIndex: Int = this.index
        var nextTracks: ArrayList<Uri> = ArrayList<Uri>()
        var nextNames: ArrayList<String> = ArrayList<String>()
        var nextIndex: Int = -1
        for (i in 0 until this.tracks.size) {
            if (keys.contains(this.tracks.get(i).toString())) {
                continue
            }
            if (current != null && this.tracks.get(i).equals(current as Any)) {
                nextIndex = nextTracks.size
            }
            nextTracks.add(this.tracks.get(i))
            nextNames.add(this.names.get(i))
        }
        if (nextTracks.size == this.tracks.size) {
            return
        }
        this.keepEdit()
        this.tracks.clear()
        this.tracks.addAll(nextTracks)
        this.names.clear()
        this.names.addAll(nextNames)
        this.markOrder()
        if (this.tracks.isEmpty()) {
            this.index = -1
            // Deschiderea în curs vede jetonul schimbat și nu mai pornește o piesă scoasă din listă.
            ++this.playGeneration
            this.pause()
            this.releasePlayer()
            this.saveQueue()
            this.emit()
            return
        }
        if (currentGone) {
            this.openAfterRemove(Math.min(Math.max(oldIndex, 0), this.tracks.size - 1))
            return
        }
        this.index = nextIndex
        this.saveQueue()
        this.emit()
    }
    fun placeKeys(keys: kotlin.collections.Collection<String>?, top: Boolean) {
        var i: Int = 0
        if (keys == null || keys.isEmpty() || this.tracks.size < 2) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < this.tracks.size) this.tracks.get(this.index) else null
        var chosenTracks: ArrayList<Uri> = ArrayList<Uri>()
        var chosenNames: ArrayList<String> = ArrayList<String>()
        var otherTracks: ArrayList<Uri> = ArrayList<Uri>()
        var otherNames: ArrayList<String> = ArrayList<String>()
        for (at in this.tracks.indices) {
            if (keys.contains(this.tracks.get(at).toString())) {
                chosenTracks.add(this.tracks.get(at))
                chosenNames.add(this.names.get(at))
            } else {
                otherTracks.add(this.tracks.get(at))
                otherNames.add(this.names.get(at))
            }
        }
        if (chosenTracks.isEmpty() || otherTracks.isEmpty()) {
            return
        }
        this.keepEdit()
        this.tracks.clear()
        this.names.clear()
        if (top) {
            this.tracks.addAll(chosenTracks)
            this.names.addAll(chosenNames)
            this.tracks.addAll(otherTracks)
            this.names.addAll(otherNames)
        } else {
            this.tracks.addAll(otherTracks)
            this.names.addAll(otherNames)
            this.tracks.addAll(chosenTracks)
            this.names.addAll(chosenNames)
        }
        if (current != null) {
            for (at in this.tracks.indices) {
                if (this.tracks.get(at).equals(current)) {
                    this.index = at
                    break
                }
            }
        }
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun favoriteKeys(keys: kotlin.collections.Collection<String>?) {
        if (keys == null || keys.isEmpty()) {
            return
        }
        var favs: HashSet<String> = HashSet<String>(this.favorites())
        for (i in 0 until this.tracks.size) {
            if (!keys.contains(this.tracks.get(i).toString())) {
                continue
            }
            favs.add(this.tracks.get(i).toString())
            if (i < this.names.size) {
                favs.remove(this.names.get(i))
            }
        }
        this.putFavs(favs)
        this.favCache = favs
        this.emit()
    }
    fun dropFavoriteKeys(keys: kotlin.collections.Collection<String>?) {
        if (keys == null || keys.isEmpty()) {
            return
        }
        var favs: HashSet<String> = HashSet<String>(this.favorites())
        for (i in 0 until this.tracks.size) {
            if (!keys.contains(this.tracks.get(i).toString())) {
                continue
            }
            favs.remove(this.tracks.get(i).toString())
            if (i < this.names.size) {
                favs.remove(this.names.get(i))
            }
        }
        this.putFavs(favs)
        this.favCache = favs
        this.emit()
    }
    fun rememberFavorite() {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        var favs: HashSet<String> = HashSet<String>(this.favorites())
        var id: String = this.tracks.get(this.index).toString()
        if (favs.add(id)) {
            if (this.index < this.names.size) {
                favs.remove(this.names.get(this.index))
            }
            this.putFavs(favs)
            this.favCache = favs
        }
    }
    // Întoarce false dacă în Listă nu e nicio piesă cu steluță (fereastra spune atunci asta).
    fun nextFavorite(): Boolean {
        var total: Int = this.tracks.size
        if (total == 0) {
            return false
        }
        var start: Int = if (this.index < 0) 0 else this.index + 1
        for (step in 0 until total) {
            var at: Int = (start + step) % total
            if (!this.isFavoriteAt(at)) {
                continue
            }
            this.playIndex(at, true)
            return true
        }
        return false
    }
    fun favorite(): Boolean {
        return this.isFavoriteAt(this.index)
    }
    fun bands(): FloatArray {
        return this.bands
    }
    fun toggleFavorite() {
        this.toggleFavoriteAt(this.index)
    }
    fun isFavoriteAt(at: Int): Boolean {
        if (at < 0 || at >= this.tracks.size) {
            return false
        }
        var id: String = this.tracks.get(at).toString()
        var favs: HashSet<String> = this.favorites()
        if (favs.contains(id)) {
            return true
        }
        if (at >= this.names.size) {
            return false
        }
        var name: String? = this.names.get(at)
        if (name == null || name.isEmpty() || !favs.contains(name)) {
            return false
        }
        var same: Int = 0
        for (i in 0 until this.names.size) {
            if (name.equals(this.names.get(i))) {
                same++
            }
        }
        if (same != 1) {
            return false
        }
        favs.remove(name)
        favs.add(id)
        this.putFavs(favs)
        this.favCache = favs
        return true
    }
    fun toggleFavoriteAt(at: Int) {
        if (at < 0 || at >= this.tracks.size) {
            return
        }
        var id: String = this.tracks.get(at).toString()
        var favs: HashSet<String> = HashSet<String>(this.favorites())
        if (at < this.names.size) {
            favs.remove(this.names.get(at))
        }
        if (!favs.add(id)) {
            favs.remove(id)
        }
        this.putFavs(favs)
        this.favCache = favs
        this.emit()
    }
    fun isFavorite(name: String?): Boolean {
        if (name == null || name.isEmpty()) {
            return false
        }
        for (i in 0 until this.names.size) {
            if (name.equals(this.names.get(i)) && this.isFavoriteAt(i)) {
                return true
            }
        }
        return false
    }
    private fun favorites(): HashSet<String> {
        val cached = this.favCache
        if (cached != null) {
            return cached
        }
        val saved: kotlin.collections.Set<String>? = this.listSet("favs")
        val next = HashSet<String>()
        if (saved != null) {
            next.addAll(saved)
        }
        this.favCache = next
        return next
    }
    fun toggleFavorite(name: String?) {
        if (name == null) {
            return
        }
        var found: Int = -1
        var same: Int = 0
        for (i in 0 until this.names.size) {
            if (!name.equals(this.names.get(i))) {
                continue
            }
            same++
            found = i
        }
        if (same == 1) {
            this.toggleFavoriteAt(found)
        }
    }
    fun add(uris: kotlin.collections.Collection<Uri>) {
        // Citirea numelui fiecărui fișier și preluarea permisiunii sunt apeluri către alt proces
        // (Google Drive, card SD, MTP); cu sute de fișiere alese blocau firul principal (ANR).
        // Le facem pe un fir de fundal unic, care păstrează ordinea adăugărilor, și modificăm
        // coada tot pe firul principal.
        val picked: ArrayList<Uri> = ArrayList<Uri>()
        for (uri in uris) {
            if (uri != null) {
                picked.add(uri)
            }
        }
        if (picked.isEmpty()) {
            return
        }
        // Adresele folosite acum de listă (și de „Anulează”), copiate pe firul principal:
        // permisiunile lor nu se eliberează niciodată.
        val inUse: ArrayList<Uri> = ArrayList<Uri>(this.tracks.size + this.undoTracks.size)
        inUse.addAll(this.tracks)
        inUse.addAll(this.undoTracks)
        // Cât timp lista salvată încă se citește, lista din memorie e incompletă: nu eliberăm nimic.
        val known: Boolean = this.queueReady && !this.restoreFailed
        try {
            this.addWork.execute({
    this.makeRoomForGrants(picked, inUse, known)
    val labels: ArrayList<String> = ArrayList<String>()
    for (uri in picked) {
        try {
            this.getContentResolver().takePersistableUriPermission(uri, 1)
        } catch (ignored: RuntimeException) {
        }
        labels.add(this.displayName(uri))
    }
    this.handler.post({
        if (!this.gone) {
            this.addNamed(picked, labels)
        }
    })
})
        } catch (rejected: Throwable) {
            // RejectedExecutionException sau OutOfMemoryError la pornirea firului: piesele nu se adaugă,
            // dar aplicația nu se închide.
        }
    }
    /**
     * Rulează pe firul addWork. Android ține doar 128 (7.0–10) sau 512 (11+) permisiuni persistente;
     * peste limită le șterge singur pe cele mai vechi, chiar dacă piesele sunt încă în listă, iar după
     * repornire nu se mai pot reda. Înainte să luăm permisiuni noi, eliberăm doar permisiunile vechi
     * pe care nu le mai folosește nimic: lista, „Anulează”, favoritele, playlisturile, lista păstrată
     * și fișierele adăugate deja în această sesiune.
     */
    private fun makeRoomForGrants(picked: ArrayList<Uri>, inUse: ArrayList<Uri>, known: Boolean) {
        try {
            val resolver: ContentResolver = this.getContentResolver()
            val held: ArrayList<String> = ArrayList<String>()
            val ages: ArrayList<Long> = ArrayList<Long>()
            for (grant in resolver.getPersistedUriPermissions()) {
                val uri: Uri? = grant?.getUri()
                if (uri != null && grant.isReadPermission()) {
                    held.add(uri.toString())
                    ages.add(grant.getPersistedTime())
                }
            }
            val heldSet: HashSet<String> = HashSet<String>(held)
            var incoming: Int = 0
            for (uri in picked) {
                val key: String = uri.toString()
                this.grantedHere.add(key)
                if (!heldSet.contains(key)) {
                    incoming++
                }
            }
            if (!known || held.size + incoming <= GrantTrim.cap(Build.VERSION.SDK_INT) - GrantTrim.SPARE) {
                return
            }
            val keep: HashSet<String> = HashSet<String>(this.grantedHere)
            for (uri in inUse) {
                keep.add(uri.toString())
            }
            val saved: SharedPreferences? = this.prefs
            if (saved != null) {
                val favs: kotlin.collections.Set<String>? = this.listSet("favs")
                if (favs != null) {
                    keep.addAll(favs)
                }
                // Firul addWork poate citi în timp ce saveWork mută listele în fișiere: citim întâi setările,
                // apoi fișierele, și le păstrăm pe amândouă. Din setări se șterge doar după ce fișierul e pe
                // disc, deci o listă găsită lipsă în setări e sigur în fișier. Adresele se scot cu
                // BigLists.salvage, care merge și pe un JSON stricat: înainte, un kept.json sau playlists.json
                // stricat oprea de tot eliberarea, iar pe Android 7.0–10 sistemul ștergea singur permisiunile
                // cele mai vechi, chiar ale pieselor din listă. Fișierele puse deoparte (.bad) se păstrează și ele.
                try {
                    for (raw in arrayOf(this.listString(BigLists.LISTS_KEY), this.listString("kept"))) {
                        BigLists.salvage(raw, keep)
                    }
                    for (name in arrayOf(BigLists.PLAYLISTS, BigLists.KEPT, BigLists.PLAYLISTS + BigLists.BAD, BigLists.KEPT + BigLists.BAD)) {
                        BigLists.salvage(this.readBig(name), keep)
                    }
                } catch (broken: Exception) {
                    // Un fișier care există, dar nu se poate citi deloc (IOException, valoare de alt tip în
                    // setări): nu riscăm să eliberăm ceva ce ar putea fi în el.
                    return
                }
            }
            for (raw in GrantTrim.release(held, ages, keep, incoming, GrantTrim.cap(Build.VERSION.SDK_INT))) {
                try {
                    resolver.releasePersistableUriPermission(Uri.parse(raw), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (ignored: RuntimeException) {
                }
            }
        } catch (ignored: RuntimeException) {
        } catch (ignored: OutOfMemoryError) {
        }
    }
    private fun addNamed(picked: ArrayList<Uri>, labels: ArrayList<String>) {
        var from: Int = this.tracks.size
        var unique: Boolean = this.prefs!!.getBoolean("uniqueAdd", false)
        var have: HashSet<String> = HashSet<String>()
        if (unique) {
            for (uri in this.tracks) {
                have.add(uri.toString())
            }
        }
        for (i in 0 until picked.size) {
            var uri: Uri = picked.get(i)
            if (unique && !have.add(uri.toString())) {
                continue
            }
            this.tracks.add(uri)
            this.names.add(labels.get(i))
        }
        var added: Int = this.tracks.size - from
        this.saveQueue()
        if (added > 0 && !this.isPlaying()) {
            this.fromZero = true
            this.endConsumed = false
            this.playIndex(from, false)
        } else if (added > 0 && this.line != null && this.line!!.active()) {
    this.line!!.sync(this.tracks, this.index, true, false)
    this.emit()
} else {
    this.emit()
}
    }
    private fun openLine(): Boolean {
        try {
            if (this.aac != null) {
                this.aac!!.stop()
            }
            if (this.dsd != null) {
                this.dsd!!.stop()
            }
            this.loading = false
            this.handler.removeCallbacks(this.loadWatch)
            if (this.line == null) {
                this.line = LinePlay(this, object : LinePlay.Sink {
    override fun moved(index: Int, auto: Boolean) {
        this@PlaybackService.handler.post({ this@PlaybackService.onLineMove(index, auto) })
    }
    override fun ended() {
        this@PlaybackService.handler.post({ 
    this@PlaybackService.endConsumed = false
    this@PlaybackService.lineEndSeen = true
    this@PlaybackService.finished()
})
    }
    override fun ready() {
        this@PlaybackService.handler.post({ 
    this@PlaybackService.checkLineStart()
    this@PlaybackService.loading = false
    // Doar când vizualizatorul e pe ecran (sau sonda de sunet e pornită), ca pe celelalte motoare. ready()
    // vine după fiecare salt, piesă nouă sau trecere lină, și cu ecranul stins: captura repornită în fundal
    // consuma baterie, iar HyperOS/MIUI, ColorOS și Tecno/Infinix/itel puteau opri aplicația pentru asta.
    if (this@PlaybackService.showVisuals || this@PlaybackService.hearProbe()) {
        this@PlaybackService.attachVisualizer()
    }
    this@PlaybackService.pushVolume()
    this@PlaybackService.emit()
})
    }
    override fun failed() {
        this@PlaybackService.handler.post({ 
    if (this@PlaybackService.lineFallback()) {
        return@post
    }
    var next: Int = this@PlaybackService.index + 1
    if (next >= 0 && next < this@PlaybackService.tracks.size && this@PlaybackService.broken < this@PlaybackService.tracks.size) {
        this@PlaybackService.broken++
        // Săritură peste piesa stricată, ca în skipRest: o pauză cerută între timp se păstrează.
        this@PlaybackService.fromSkip = true
        try {
            this@PlaybackService.playIndex(next, false)
        } finally {
            this@PlaybackService.fromSkip = false
        }
    } else {
        this@PlaybackService.broken = 0
        this@PlaybackService.pendingCode = "decode"
        this@PlaybackService.pause()
    }
})
    }
})
            }
            this.line!!.repeat(this.repeat)
            this.line!!.speed(this.speed)
            this.line!!.stopAtEnd(this.lineEndNeeded())
            var startMs: Int = this.lineStart()
            // Pauză cerută cât se încărca piesa (inclusiv peste o piesă stricată sărită între timp): piesa
            // se pregătește, dar rămâne pe pauză, ca pe celelalte motoare, nu pornește singură pe difuzor.
            var held: Boolean = this.holdOpen
            if (!held) {
                this.pinBeforeSound()
            }
            this.line!!.sync(this.tracks, this.index, !held, this.fromZero, (startMs).toLong())
            this.fromZero = false
            this.lineEndSeen = false
            this.countStart()
            this.applyEffects()
            if (held) {
                this.line!!.pause()
                this.pushVolume()
                this.emit()
                return true
            }
            this.askFocus()
            this.armTick()
            this.show(this.title())
            this.pushVolume()
            this.emit()
            return true
        } catch (failed: Throwable) {
            this.dropLine()
            return false
        }
    }
    // Cheia piesei pe care motorul principal (ExoPlayer) n-a putut-o deschide. Aceeași piesă se încearcă
    // atunci o dată cu MediaPlayer-ul telefonului, care are decodoarele producătorului (WMA pe Samsung/LG,
    // MIDI, APE pe unele ROM-uri MediaTek) și, după el, decodorul propriu AAC, jurnalul de erori și setarea
    // „Rămâi pe piesa stricată”. Înainte piesa era sărită direct, fără mesaj, deși telefonul o putea reda.
    private var lineMissKey: String? = null
    private fun lineFallback(): Boolean {
        if (this.gone || this.index < 0 || this.index >= this.tracks.size) {
            return false
        }
        var key: String = this.tracks.get(this.index).toString()
        if (key.equals(this.lineMissKey)) {
            return false
        }
        var playing: String? = null
        try {
            playing = if (this.line != null) this.line!!.currentKey() else null
        } catch (ignored: RuntimeException) {
        }
        if (playing != null && !playing.equals(key)) {
            return false
        }
        this.lineMissKey = key
        // Ca la o săritură: o pauză cerută cât se deschidea piesa se păstrează.
        this.fromSkip = true
        try {
            this.playIndex(this.index, false)
        } finally {
            this.fromSkip = false
        }
        return true
    }
    private fun stopLine() {
        if (this.line == null) {
            return
        }
        try {
            this.line!!.stop()
        } catch (ignored: RuntimeException) {
        }
    }
    private fun dropLine() {
        var old: LinePlay? = this.line
        if (old != null && this.player == null) {
            this.releaseVisualizer()
            this.releaseEffects()
        }
        this.line = null
        if (old != null) {
            old.release()
        }
    }
    private fun onLineMove(index: Int, auto: Boolean) {
        var seen: Boolean = this.lineEndSeen
        this.lineEndSeen = false
        if (auto && index >= 0 && index < this.tracks.size) {
            // Piesa s-a terminat și motorul principal a trecut singur la următoarea (sau a reluat-o la
            // „Repetă piesa”), fără playIndex: facem aici ce se face la sfârșitul piesei pe celelalte motoare.
            if (!seen) {
                this.trackDone()
            }
            var old: Int = this.index
            var edit: SharedPreferences.Editor = this.prefs!!.edit()
            if (old >= 0 && old < this.tracks.size) {
                // Piesa ascultată până la capăt nu se mai reia de la mijloc data viitoare.
                edit.remove("pos:" + (this.tracks.get(old)).toString())
                if (old != index) {
                    this.history.add(old)
                    if (this.history.size > 40) {
                        this.history.removeAt(0)
                    }
                }
            }
            edit.remove("pos:" + (this.tracks.get(index)).toString())
            edit.apply()
            this.restored = false
            this.lineCheckAt = -1
            this.countStart()
        }
        if (index < 0 || index >= this.tracks.size || index == this.index) {
            this.show(this.title())
            this.emit()
            return
        }
        this.index = index
        this.lastPos = -1
        this.broken = 0
        this.lineNotes()
        // Bucla A-B a piesei noi (sau niciuna): altfel bucla piesei anterioare se aplica și acesteia.
        this.loadLoop()
        this.saveQueue()
        this.show(this.title())
        this.emit()
    }
    fun addLibrary(done: IntConsumer) {
        this.addLibrary(null, done)
    }
    fun libraryAlbums(done: Consumer<ArrayList<String>>) {
        var scan: Thread = Thread({ 
    var raws: ArrayList<String?> = ArrayList<String?>()
    try {
    this.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("album"), PlaybackService.musicWhere(), null, null)?.use { cursor2 ->
                var albumCol: Int = cursor2.getColumnIndex("album")
                while (albumCol >= 0 && cursor2.moveToNext() && raws.size < 20000) {
                    raws.add(cursor2.getString(albumCol))
                }
    }
    } catch (cursor2: Exception) {
    }
    var grouped: LinkedHashMap<String, ArrayList<String>> = AlbumNames.group(raws)
    var shown: ArrayList<String> = ArrayList(grouped.keys)
    this.handler.post({ 
    this.albumRaw = grouped
    done.accept(shown)
})
}, "halovyn-albums")
        if (!FireStart.go(scan)) {
            // Fără fir nou (memorie puțină): lista de albume apare goală, aplicația nu se închide.
            this.handler.post({ done.accept(ArrayList<String>()) })
        }
    }
    fun addLibrary(album: String?, done: IntConsumer?) {
        var rawAlbums: ArrayList<String>? = if (album == null) null else this.albumRaw?.get(album)
        var untitled: String = this.getString(R.string.track_untitled)
        var shelf: Thread = Thread({ 
    var found: ArrayList<Uri> = ArrayList<Uri>()
    var labels: ArrayList<String> = ArrayList<String>()
    try {
        var exact: ArrayList<String>? = if (album == null) null else (rawAlbums ?: arrayListOf(album))
        val stringArray: Array<String>? = if (exact == null || exact.isEmpty()) null else exact.toTypedArray()
        var contentResolver: ContentResolver = this.getContentResolver()
        var stringArray2: Array<String> = arrayOf("_id", "title", "artist")
        var string2: String = PlaybackService.musicWhere() + AlbumNames.where(if (stringArray == null) 0 else stringArray.size)
        contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, stringArray2, string2, stringArray, "title COLLATE NOCASE ASC")?.use { cursor ->
                if (cursor != null) {
                    var idCol: Int = cursor.getColumnIndexOrThrow("_id")
                    var titleCol: Int = cursor.getColumnIndexOrThrow("title")
                    var artistCol: Int = cursor.getColumnIndexOrThrow("artist")
                    var seen: Int = 0
                    while (cursor.moveToNext() && seen < 4000) {
                        ++seen
                        var title: String? = cursor.getString(titleCol)
                        if (title == null || title.trim().isEmpty()) {
                            title = untitled
                        }
                        val artistName = cursor.getString(artistCol)
                        if (!artistName.isNullOrEmpty() && !artistName.equals("<unknown>", ignoreCase = true)) {
                            title = title + " \u2014 " + artistName
                        }
                        var id: Long = cursor.getLong(idCol)
                        found.add(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI as Uri, (id).toLong()))
                        labels.add(title.trim())
                    }
                }
        }
    } catch (exception: Exception) {
        android.util.Log.w("Halovyn", "biblioteca nu a putut fi citită: " + exception)
    }
    this.handler.post({ 
    var added: Int = 0
    var from: Int = this.tracks.size
    var playing: Boolean = this.isPlaying()
    var have: HashSet<String> = HashSet<String>()
    for (uri in this.tracks) {
        have.add(uri.toString())
    }
    for (i in 0 until found.size) {
        if (!have.add((found.get(i) as Uri).toString())) {
            continue
        }
        this.tracks.add(found.get(i) as Uri)
        this.names.add(labels.get(i) as String)
        ++added
    }
    if (added > 0) {
        this.saveQueue()
        if (!playing) {
            this.fromZero = true
            this.endConsumed = false
            this.playIndex(from, false)
        } else if (this.line != null && this.line!!.active()) {
    this.line!!.sync(this.tracks, this.index, true, false)
    this.emit()
} else {
    this.emit()
}
    }
    if (done != null) {
        done.accept(added)
    }
})
}, "halovyn-library")
        if (!FireStart.go(shelf) && done != null) {
            // Fără fir nou (memorie puțină): nu s-a adăugat nimic, aplicația nu se închide.
            this.handler.post({ done.accept(0) })
        }
    }
    fun playIndex(next: Int, remember: Boolean) {
        if (this.gone) {
            // Serviciul a fost închis (aplicația scoasă din Recente, sistemul l-a oprit), dar un rezultat
            // întârziat (biblioteca citită, sfârșitul unei piese) a ajuns după: nu mai pornim nimic.
            return
        }
        ++this.gapTicket
        this.finishWaiting = false
        this.cancelMix(false)
        if (next < 0 || next >= this.tracks.size) {
            return
        }
        // Altă piesă (sau aceeași de la început): fără stingere în curs și fără aprindere la pornire.
        this.fadeInNext = false
        this.stopFade()
        this.holdOpen = OpenHold.keep(this.holdOpen, this.fromSkip, this.retryOpen)
        this.retryOpen = false
        this.preparing = null
        this.askedSeek = -1
        if (!this.fromSkip) {
            this.broken = 0
        }
        if (remember && this.index >= 0 && next != this.index) {
            this.history.add(this.index)
            if (this.history.size > 40) {
                this.history.removeAt(0)
            }
        }
        if (this.prefs!!.getBoolean("autoMark", false) && this.index >= 0 && next != this.index) {
            this.holdMark()
        }
        if (next != this.index) {
            this.sourceMiss = 0
        }
        this.index = next
        this.lastPos = -1
        if (this.fromZero && this.index >= 0 && this.index < this.tracks.size) {
            this.prefs!!.edit().remove("pos:" + (this.tracks.get(this.index)).toString()).apply()
        }
        this.restored = false
        this.outroSent = false
        this.aacTried = false
        this.loadLoop()
        var label: String = if (this.index < this.names.size) this.names.get(this.index) else ""
        var track: Uri = this.tracks.get(this.index)
        if (!OpenKind.dsd(label)) {
            val path = track.lastPathSegment
            if (path != null && OpenKind.dsd(path)) {
                label = path
            }
        }
        var dsdName: Boolean = OpenKind.dsd(label)
        var key: String = track.toString()
        if (this.lineMissKey != null && !key.equals(this.lineMissKey)) {
            this.lineMissKey = null
        }
        // Notele piesei anterioare (DSD, Hi-Res, MQA) nu rămân pe ecran și în notificare pentru piesa nouă.
        this.codecNote = ""
        this.hiresRate = 0
        this.hiresBits = 0
        // Piesă nouă aleasă: o deschidere mai veche (DSD/MediaPlayer) încă în curs pe firul „halovyn-open”
        // nu mai are voie să pornească peste ea, nici când piesa nouă merge pe motorul principal (LinePlay).
        ++this.playGeneration
        this.opening = Int.MIN_VALUE
        if (!dsdName && this.lineMissKey == null) {
            this.releasePlayer()
            if (this.openLine()) {
                this.lineNotes()
                return
            }
        }
        this.stopLine()
        var mqaName: Boolean = OpenKind.mqa(label) || OpenKind.mqa(track.lastPathSegment ?: "")
        var kept: MediaPlayer? = null
        if (!dsdName && this.prefs!!.getBoolean("reusePlayer", false) && this.player != null) {
            kept = this.player
            this.player = null
            this.releaseVisualizer()
            this.releaseEffects()
            this.cancelMix(false)
            if (this.dsd != null) {
                this.dsd!!.stop()
            }
            if (this.aac != null) {
                this.aac!!.stop()
            }
            // reset() se face pe firul de deschidere, nu aici pe firul principal.
            this.closeSource()
        } else {
            this.releasePlayer()
        }
        this.loading = true
        var token: Int = ++this.playGeneration
        this.opening = token
        this.codecNote = ""
        this.hiresRate = 0
        this.hiresBits = 0
        // Piesa va porni singură după deschidere (DSD, AAC, MediaPlayer): prim-planul se cere acum, înainte de
        // sunet, ca pe Android 17 sunetul și focusul să nu fie refuzate când aplicația e în fundal.
        if (!this.holdOpen) {
            this.pinBeforeSound()
        }
        this.emit()
        this.handler.removeCallbacks(this.loadWatch)
        var reuse: MediaPlayer? = kept
        var wantMqa: Boolean = mqaName
        var miss: Int = this.sourceMiss
        var songName: String = label
        var open: Thread = Thread({ 
    if (reuse != null) {
        try {
            reuse!!.reset()
        } catch (bad: RuntimeException) {
            dropLater(reuse, false)
            reuse = null
        }
    }
    // Telefoanele cu puține decodoare: playerul vechi se eliberează înainte să-l creăm pe cel nou.
    drops.settle(DROP_WAIT_MS)
    var dsd: Boolean = dsdName && DsdProbe.likely(this@PlaybackService as Context, track)
    var path: String = ""
    var fd: ParcelFileDescriptor? = null
    var length: Long = -1L
    var start: Long = 0L
    if (!dsd) {
        try {
            var song: java.io.File? = SongCopy.ensure(this@PlaybackService as Context, track, songName) { token != this@PlaybackService.playGeneration }
            if (song != null && song.isFile() && (song.length()).toLong() > 0L) {
                path = song.getAbsolutePath()
            }
        } catch (ignored: Exception) {
        }
        // Dacă între timp s-a ales altă piesă, nu mai deschidem sursa: finishOpen o ignoră oricum.
        if (path.isEmpty() && token == this@PlaybackService.playGeneration) {
            try {
                fd = this@PlaybackService.getContentResolver().openFileDescriptor(track, "r")
                if (fd != null) {
                    length = fd.getStatSize()
                }
            } catch (ignored: Exception) {
                fd = null
            }
        }
        // Unele furnizoare dau piesa ca bucată dintr-un fișier mai mare: openFileDescriptor o refuză,
        // dar AssetFileDescriptor o deschide. Tot aici, în fundal, nu pe firul principal.
        if (path.isEmpty() && fd == null && token == this@PlaybackService.playGeneration) {
            try {
                var asset: android.content.res.AssetFileDescriptor? = this@PlaybackService.getContentResolver().openAssetFileDescriptor(track, "r")
                if (asset != null) {
                    fd = asset.getParcelFileDescriptor()
                    start = SourceSpan.offset(asset.getStartOffset())
                    length = asset.getDeclaredLength()
                }
            } catch (ignored: Exception) {
                fd = null
                start = 0L
            }
        }
    }
    var songPath: String = path
    var opened: ParcelFileDescriptor? = fd
    var size: Long = length
    var from: Long = start
    var dsdFile: Boolean = dsd!!
    this@PlaybackService.handler.post({ this@PlaybackService.finishOpen(token, reuse, track, dsdFile, wantMqa, miss, opened, from, size, songPath) })
}, "halovyn-open")
        if (!FireStart.go(open)) {
            // Fără fir nou (memorie puțină, 32 de biți): finishOpen fără sursă deschisă trece piesa la
            // eroare (sau la următoarea), în loc să închidă aplicația sau să rămână la „se încarcă”.
            this.handler.post({ this.finishOpen(token, reuse, track, false, wantMqa, miss, null, 0L, -1L, "") })
        }
    }
    private fun finishOpen(token: Int, kept: MediaPlayer?, track: Uri, dsdFile: Boolean, mqaName: Boolean, miss: Int, fdIn: ParcelFileDescriptor?, start: Long, length: Long, songPath: String?) {
        var fd = fdIn
        if (token == this.opening) {
            this.opening = Int.MIN_VALUE
        }
        if (token != this.playGeneration) {
            closeLoose(fd)
            dropLater(kept, false)
            return
        }
        if (dsdFile && this.startDsd(token)) {
            closeLoose(fd)
            dropLater(kept, false)
            this.handler.removeCallbacks(this.loadWatch)
            return
        }
        this.player = if (kept != null) kept else MediaPlayer()!!
        if (kept != null) {
            try {
                this.player!!.reset()
            } catch (ignored: RuntimeException) {
            }
        }
        this.player!!.setLooping(false)
        this.player!!.setScreenOnWhilePlaying(false)
        this.player!!.setAudioAttributes(this.music())
        this.player!!.setWakeMode(this as Context, 1)
        try {
            this.closeSource()
            // Copia din cache poate fi ștearsă de sistem între timp; atunci redăm direct din sursă.
            if (songPath != null && !songPath.isEmpty() && java.io.File(songPath).isFile()) {
                closeLoose(fd)
                fd = null
                this.player!!.setDataSource(songPath)
            } else if (fd != null) {
    var copy: ParcelFileDescriptor? = fd
    try {
        copy = fd.dup()
        closeLoose(fd)
    } catch (ignored: Exception) {
        copy = fd!!
    }
    this.sourceFd = copy
    if (start > 0L) {
        this.player!!.setDataSource(copy.getFileDescriptor(), start, SourceSpan.length(length))
    } else if (length > 0L) {
        this.player!!.setDataSource(copy.getFileDescriptor(), 0L, length)
    } else {
        this.player!!.setDataSource(copy.getFileDescriptor())
    }
} else if (SourceSpan.mainMayOpen(track.getScheme(), dsdFile)) {
    this.player!!.setDataSource(this as Context, track)
} else {
    // Sursa nu s-a putut deschide în fundal (Google Drive fără rețea, card SD scos, permisiune pierdută):
    // nu mai încercăm pe firul principal, unde ar bloca ecranul, ci trecem la piesa următoare.
    throw java.io.FileNotFoundException("sursa piesei nu s-a putut deschide")
}
            this.player!!.setLooping(false)
            this.player!!.setOnPreparedListener(this::prepared)
            this.player!!.setOnCompletionListener({ mp -> this.handler.post({ 
    if (token != this.playGeneration || mp !== this.player) {
        return@post
    }
    try {
        mp.setLooping(false)
        if (mp.isPlaying()) {
            mp.pause()
        }
    } catch (ignored: IllegalStateException) {
    }
    this.finished()
}) })
            this.player!!.setOnErrorListener({ mp, what, extra -> 
    this.handler.post({ 
    if (token != this.playGeneration || mp !== this.player) {
        return@post
    }
    if (mp === this.preparing) {
        this.preparing = null
    }
    this.handler.removeCallbacks(this.loadWatch)
    if (this.sourceMiss < 1 && (extra == 0 || what == MediaPlayer.MEDIA_ERROR_UNKNOWN)) {
        this.sourceMiss++
        this.retryOpen = true
        this.playIndex(this.index, false)
        return@post
    }
    this.sourceMiss = 0
    this.pendingCode = if (extra == MediaPlayer.MEDIA_ERROR_IO) "gone" else "decode"
    this.pendingDetail = "MediaPlayer extra=" + (extra).toString()
    this.skipBroken()
})
    return@setOnErrorListener true
})
            this.preparing = this.player
            this.player!!.prepareAsync()
            this.handler.postDelayed(this.loadWatch, 4000L)
            var watch: Boolean = this.prefs!!.getBoolean(PrefKeys.PACE, false)
            this.timingFlac = watch && FlacWeight.flac(this.title())
            if (this.timingFlac) {
                this.flacPace.begin(true)
            } else {
                this.mp3Pace.begin(watch)
            }
            if (watch) {
                this.lastPace = if (this.timingFlac) "flac" else "mp3"
            }
            if (mqaName) {
                this.noteMqa(token, track)
            }
            this.show(this.title())
        } catch (denied: Exception) {
            this.handler.removeCallbacks(this.loadWatch)
            this.fail(denied)
        }
        this.emit()
    }
    private val loadWatch = Runnable { 
    if (!this.loading) {
        return@Runnable
    }
    var at: Int = this.index
    if (this.sourceMiss < 1 && at >= 0 && at < this.tracks.size) {
        this.sourceMiss++
        this.retryOpen = true
        this.playIndex(at, false)
        return@Runnable
    }
    this.loading = false
    // Fără sunet, serviciul iese din prim-plan (ca la pauză): altfel notificarea rămânea fixată, iar procesul
    // stătea în prim-plan fără muzică. Notificarea arăta „Pauză” cât piesa se încărca: acum arată „Redă”.
    try {
        this.stopForeground(2)
    } catch (ignored: RuntimeException) {
    }
    this.show(this.title())
    this.emit()
}
    // Piesa e tot cea curentă. Pe motorul principal (ExoPlayer) jetonul playGeneration nu se schimbă la
    // trecerea singură la piesa următoare, deci rezultatul unei citiri întârziate se verifică după piesă.
    private fun isCurrent(track: Uri): Boolean {
        return this.index >= 0 && this.index < this.tracks.size && track.equals(this.tracks.get(this.index))
    }
    // Notele Hi-Res și MQA pentru piesa redată de motorul principal, la deschidere și la trecerea singură
    // la piesa următoare. Înainte apăreau doar pe MediaPlayer: pe celelalte piese rămânea nota piesei
    // anterioare sau nu apărea deloc.
    private fun lineNotes() {
        this.codecNote = ""
        this.hiresRate = 0
        this.hiresBits = 0
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        var track: Uri = this.tracks.get(this.index)
        var label: String = if (this.index < this.names.size) this.names.get(this.index) else ""
        if (OpenKind.mqa(label) || OpenKind.mqa(track.lastPathSegment ?: "")) {
            this.noteMqa(this.playGeneration, track)
        }
        this.noteHiRes(this.playGeneration)
    }
    private fun noteMqa(token: Int, track: Uri) {
        var probe: Thread = Thread({ 
    var yes: Boolean = MqaProbe.likely(this@PlaybackService as Context, track)
    this@PlaybackService.handler.post({ 
    if (!yes || token != this@PlaybackService.playGeneration || !this@PlaybackService.isCurrent(track)) {
        return@post
    }
    this@PlaybackService.codecNote = "mqa"
    this@PlaybackService.emit()
})
}, "halovyn-mqa")
        // Doar o notă în ecran: dacă firul nu pornește, piesa cântă fără ea.
        FireStart.go(probe)
    }
    private fun noteHiRes(token: Int) {
        if (!this.prefs!!.getBoolean("hires", false) || this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        var uri: Uri = this.tracks.get(this.index)
        var rateScan: Thread = Thread({ 
    var rate: Int = 0
    var bits: Int = 0
    var fd: ParcelFileDescriptor? = null
    try {
        fd = this@PlaybackService.getContentResolver().openFileDescriptor(uri, "r")
        if (fd != null) {
            var head: ByteArray = ByteArray(128)
            var n: Int = HeadFill.fill(java.io.FileInputStream(fd.getFileDescriptor()), head)
            var info: HiRes.Info = HiRes.read(head, n)
            rate = info.rate
            bits = info.bits
        }
    } catch (ignored: Exception) {
        rate = 0
        bits = 0
    } finally {
        if (fd != null) {
            try {
                fd.close()
            } catch (ignored: Exception) {
            }
        }
    }
    var foundRate: Int = rate
    var foundBits: Int = bits
    this@PlaybackService.handler.post({ 
    if (token != this@PlaybackService.playGeneration || !this@PlaybackService.isCurrent(uri)) {
        return@post
    }
    this@PlaybackService.hiresRate = foundRate
    this@PlaybackService.hiresBits = foundBits
    if (this@PlaybackService.timingFlac && foundRate > 0) {
        var useBits: Int = if (foundBits >= 24) foundBits else 16
        this@PlaybackService.flacStage = FlacWeight.note(foundRate, 2, useBits)
    }
    this@PlaybackService.emit()
})
}, "halovyn-rate")
        // Doar o notă în ecran: dacă firul nu pornește, piesa cântă fără ea.
        FireStart.go(rateScan)
    }
    private fun prepared(mp: MediaPlayer) {
        if (mp !== this.player) {
            return
        }
        if (mp === this.preparing) {
            this.preparing = null
        }
        try {
            mp.setLooping(false)
        } catch (ignored: IllegalStateException) {
        }
        if (this.timingFlac) {
            this.flacPace.end(this.prefs!!.getBoolean(PrefKeys.PACE, false))
        } else {
            this.mp3Pace.end(this.prefs!!.getBoolean(PrefKeys.PACE, false))
        }
        this.handler.removeCallbacks(this.loadWatch)
        if (this.timingFlac) {
            this.flacStage = FlacWeight.note(44100, 2, 16)
        }
        var saved: Int = 0
        if (this.index >= 0 && this.index < this.tracks.size) {
            saved = this.prefs!!.getInt("pos:" + (this.tracks.get(this.index)).toString(), 0)
        }
        var duration: Int = 0
        try {
            duration = mp.getDuration()
        } catch (ignored: IllegalStateException) {
        }
        var atStart: Boolean = this.fromZero
        this.fromZero = false
        var asked: Int = this.askedSeek
        this.askedSeek = -1
        var resumeOn: Boolean = this.prefs!!.getBoolean("resume", true)
        var at: Int = OpenHold.startAt(asked, saved, this.prefs!!.getInt("intro", 0), duration, atStart, resumeOn)
        if (at >= 0) {
            try {
                mp.seekTo(at)
                this.restored = OpenHold.restores(asked, saved, duration, atStart, resumeOn)
            } catch (ignored: IllegalStateException) {
            }
        }
        this.pushVolume()
        this.broken = 0
        this.sourceMiss = 0
        this.problem = ""
        this.countStart()
        if (this.holdOpen) {
            // Pauză cerută cât se încărca piesa: rămâne pregătită, pe pauză, gata de „Redă”.
            this.loading = false
            this.handler.removeCallbacks(this.loadWatch)
        } else {
            this.startPlayer()
        }
        this.noteHiRes(this.playGeneration)
        this.emit()
    }
    private var aacProbing: Int = Int.MIN_VALUE
    // Înainte de a sări piesa stricată verificăm dacă e AAC/MP4 (o putem reda cu decodorul propriu).
    // Antetul se citește în fundal: pe firul principal, deschiderea unei piese din Google Drive sau de pe
    // un card SD lent putea bloca ecranul („Aplicația nu răspunde”) chiar în momentul erorii.
    private fun skipBroken() {
        if (!this.aacTried && this.index >= 0 && this.index < this.tracks.size) {
            val gen: Int = this.playGeneration
            if (this.aacProbing == gen) {
                return
            }
            this.aacProbing = gen
            val at: Int = this.index
            val uri: Uri = this.tracks.get(at)
            try {
                val probe: Thread = Thread({
                    var aac: Boolean = false
                    try {
                        aac = AacProbe.likely(this@PlaybackService as Context, uri)
                    } catch (ignored: Throwable) {
                    }
                    val found: Boolean = aac
                    this@PlaybackService.handler.post({
                        if (this@PlaybackService.aacProbing == gen) {
                            this@PlaybackService.aacProbing = Int.MIN_VALUE
                        }
                        // Între timp s-a ales altă piesă: rezultatul nu mai contează.
                        if (gen == this@PlaybackService.playGeneration && at == this@PlaybackService.index) {
                            this@PlaybackService.afterProbe(found)
                        }
                    })
                }, "halovyn-aac")
                probe.setDaemon(true)
                probe.start()
                return
            } catch (ignored: Throwable) {
                this.aacProbing = Int.MIN_VALUE
            }
        }
        this.skipRest()
    }
    private fun afterProbe(aac: Boolean) {
        if (aac && !this.aacTried && this.index >= 0 && this.index < this.tracks.size) {
            this.aacTried = true
            this.problem = ""
            this.releasePlayer()
            if (this.startAac()) {
                return
            }
        }
        this.skipRest()
    }
    private fun skipRest() {
        this.aacTried = false
        this.rememberFault()
        if (this.prefs!!.getBoolean("stay", false)) {
            this.broken = 0
            this.pause()
            return
        }
        ++this.broken
        var next: Int = this.index + 1
        if (this.broken <= this.tracks.size && next >= 0 && next < this.tracks.size) {
            this.fromSkip = true
            this.playIndex(next, false)
            this.fromSkip = false
        } else {
            this.broken = 0
            this.pause()
        }
    }
    private fun startPlayer() {
        if (this.gone) {
            return
        }
        this.holdOpen = false
        if (this.line != null && this.line!!.active()) {
            this.startedAt = android.os.SystemClock.elapsedRealtime()
            this.pinBeforeSound()
            this.askFocus()
            this.armFadeIn()
            this.line!!.play()
            this.loading = false
            this.armTick()
            this.show(this.title())
            this.emit()
            return
        }
        if (this.player == null) {
            return
        }
        if (OpenHold.waitPrepare(this.player != null, this.player === this.preparing)) {
            // „Redă” cât piesa încă se pregătește: pornește singură în prepared().
            this.loading = true
            this.handler.removeCallbacks(this.loadWatch)
            this.handler.postDelayed(this.loadWatch, 4000L)
            // Prim-planul se cere acum, cât ține scutirea dată de apăsare, nu abia după pregătire.
            this.pinBeforeSound()
            this.emit()
            return
        }
        this.startedAt = android.os.SystemClock.elapsedRealtime()
        this.pinBeforeSound()
        this.askFocus()
        this.armFadeIn()
        try {
            this.player!!.setLooping(false)
            this.player!!.start()
        } catch (ignored: IllegalStateException) {
            if (this.startMiss < 1 && this.index >= 0) {
                ++this.startMiss
                this.playIndex(this.index, false)
            } else {
                this.pendingCode = "start"
                this.skipBroken()
            }
            return
        }
        this.startMiss = 0
        this.loading = false
        this.handler.removeCallbacks(this.loadWatch)
        this.clearFaultIfCurrent()
        if (this.speed != 1.0f) {
            this.applySpeed()
        }
        this.applyEffects()
        if (this.showVisuals || this.hearProbe()) {
            this.attachVisualizer()
        }
        this.show(this.title())
        this.armTick()
        if (this.wake != null && !this.wake!!.isHeld() && DozePace.hold(true)) {
            this.wake!!.acquire(DozePace.holdMs())
        }
        this.emit()
    }
    fun codecNote(): String {
        return if (this.codecNote == null) "" else this.codecNote
    }
    private var genreIndex = Int.MIN_VALUE
    private var genreMask = 0
    private var genreGen = Int.MIN_VALUE
    private var genreLine = ""
    // Genul, titlul și editorul din etichete se citesc din fișierul piesei. Pentru piesele din Google Drive,
    // de pe cardul SD sau de pe un stick USB deschiderea fișierului poate dura secunde, deci citirea se face
    // în fundal: până e gata rândul rămâne gol, apoi interfața se reîmprospătează singură (emit()).
    fun flacGenre(): String {
        var genreOn: Boolean = this.prefs!!.getBoolean(PrefKeys.SHOW_GENRE, false)
        var titleOn: Boolean = this.prefs!!.getBoolean(PrefKeys.SHOW_TITLE, false)
        var pubOn: Boolean = this.prefs!!.getBoolean(PrefKeys.SHOW_PUB, false)
        if ((!genreOn && !titleOn && !pubOn) || this.loading || this.index < 0 || this.index >= this.tracks.size) {
            return ""
        }
        var mask: Int = (((if (genreOn) 1 else 0) or (if (titleOn) 2 else 0)) or (if (pubOn) 4 else 0))
        if (this.genreIndex == this.index && this.genreMask == mask && this.genreGen == this.playGeneration) {
            return this.genreLine
        }
        this.genreIndex = this.index
        this.genreMask = mask
        this.genreGen = this.playGeneration
        this.genreLine = ""
        val at: Int = this.index
        val gen: Int = this.playGeneration
        val uri: Uri = this.tracks.get(at)
        val title: String = this.title()
        try {
            val scan: Thread = Thread({
                var found: String = ""
                try {
                    found = this@PlaybackService.readTags(uri, genreOn, titleOn, pubOn, title)
                } catch (ignored: Throwable) {
                }
                val line: String = found
                this@PlaybackService.handler.post({
                    if (this@PlaybackService.genreIndex == at && this@PlaybackService.genreMask == mask && this@PlaybackService.genreGen == gen) {
                        this@PlaybackService.genreLine = line
                        if (!line.isEmpty()) {
                            this@PlaybackService.emit()
                        }
                    }
                })
            }, "halovyn-etichete")
            scan.setDaemon(true)
            scan.start()
        } catch (ignored: Throwable) {
        }
        return ""
    }
    // Rulează pe un fir de fundal: deschide și citește fișierul piesei.
    private fun readTags(uri: Uri, genreOn: Boolean, titleOn: Boolean, pubOn: Boolean, title: String): String {
        var line: String = ""
        var tool: String = ""
        var tagged: String = ""
        var pub: String = ""
        var fd: ParcelFileDescriptor? = null
        try {
            fd = this.getContentResolver().openFileDescriptor(uri, "r")
            if (fd != null) {
                var head: ByteArray = ByteArray(8192)
                var `in`: FileInputStream = FileInputStream(fd.getFileDescriptor())
                var n: Int = HeadFill.fill(`in`, head)
                tagged = GenreRead.titleId3(head, n)
                pub = GenreRead.publisherId3(head, n)
                if (genreOn) {
                    line = GenreRead.fromFlac(head, n)
                    if (line.isEmpty()) {
                        line = GenreRead.fromId3(head, n)
                    }
                    if (line.isEmpty()) {
                        line = GenreRead.fromMp4(head, n)
                    }
                    tool = GenreRead.toolId3(head, n)
                    if (tool.isEmpty()) {
                        tool = GenreRead.toolMp4(head, n)
                    }
                }
                if (genreOn && (line.isEmpty() || tool.isEmpty())) {
                    var size: Long = fd.getStatSize()
                    var want: Int = if (size > (8192).toLong()) 8192 else (size).toInt()
                    if (want >= 32 && (line.isEmpty() || tool.isEmpty())) {
                        `in`.getChannel().position(size - (want).toLong())
                        var tail: ByteArray = ByteArray(want)
                        var got: Int = HeadFill.fill(`in`, tail)
                        if (line.isEmpty()) {
                            line = GenreRead.fromApe(tail, got)
                        }
                        if (line.isEmpty()) {
                            line = GenreRead.fromMp4(tail, got)
                        }
                        if (tool.isEmpty()) {
                            tool = GenreRead.toolMp4(tail, got)
                        }
                        if (line.isEmpty() && got >= 128) {
                            var end: ByteArray = ByteArray(128)
                            System.arraycopy(tail, got - 128, end, 0, 128)
                            line = GenreRead.fromId3v1(end, 128)
                        }
                    }
                    if (line.isEmpty() && tool.isEmpty() && GenreRead.mp4(title) && size > (8192).toLong()) {
                        var wide: Int = if (size > (65536).toLong()) 65536 else (size).toInt()
                        var more: ByteArray = ByteArray(wide)
                        `in`.getChannel().position(0)
                        var got: Int = HeadFill.fill(`in`, more)
                        line = GenreRead.fromMp4(more, got)
                        tool = GenreRead.toolMp4(more, got)
                        if (line.isEmpty() || tool.isEmpty()) {
                            `in`.getChannel().position(size - (wide).toLong())
                            got = HeadFill.fill(`in`, more)
                            if (line.isEmpty()) {
                                line = GenreRead.fromMp4(more, got)
                            }
                            if (tool.isEmpty()) {
                                tool = GenreRead.toolMp4(more, got)
                            }
                        }
                    }
                }
            }
        } catch (ignored: Exception) {
            line = ""
            tool = ""
            tagged = ""
            pub = ""
        } finally {
            if (fd != null) {
                try {
                    fd.close()
                } catch (ignored: Exception) {
                }
            }
        }
        if (!genreOn) {
            line = ""
            tool = ""
        }
        if (genreOn && line.isEmpty()) {
            line = GenreRead.word(title)
        }
        if (genreOn && !tool.isEmpty()) {
            line = if (line.isEmpty()) tool else line + "\n" + tool
        }
        if (titleOn && !tagged.isEmpty()) {
            line = if (line.isEmpty()) tagged else line + "\n" + tagged
        }
        if (pubOn && !pub.isEmpty()) {
            line = if (line.isEmpty()) pub else line + "\n" + pub
        }
        return line
    }
    fun hiresRate(): Int {
        return this.hiresRate
    }
    fun hiresBits(): Int {
        return this.hiresBits
    }
    // Apelată din interfață la bifarea „Hi-Res”: citirea antetului se face în fundal (noteHiRes),
    // nu pe firul principal, ca să nu blocheze ecranul pentru piesele de pe Google Drive sau card SD.
    fun readHiRes() {
        this.hiresRate = 0
        this.hiresBits = 0
        this.noteHiRes(this.playGeneration)
    }
    fun codecRate(): Int {
        if (this.dsd != null && this.dsd!!.pcmRate() > 0) {
            return this.dsd!!.pcmRate()
        }
        return 0
    }
    fun driverShort(): Boolean {
        return this.dsd != null && this.dsd!!.driverShort()
    }
    fun driverMs(): Int {
        return if (this.dsd == null) 0 else this.dsd!!.driverMs()
    }
    private fun music(): AudioAttributes {
        return MusicOut.attributes(this.prefs!!.getBoolean(PrefKeys.SPATIAL_OFF, false))
    }
    private fun startDsd(token: Int): Boolean {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return false
        }
        if (this.dsd == null) {
            this.dsd = DsdPlayback()
        }
        this.dsd!!.lean(this.prefs!!.getBoolean(PrefKeys.LEAN_BUFFER, false))
        this.dsd!!.wide(this.prefs!!.getBoolean(PrefKeys.LONG_TRACK, false))
        this.dsd!!.trim(this.prefs!!.getBoolean(PrefKeys.TRIM_CACHE, false))
        this.dsd!!.watch(this.prefs!!.getBoolean(PrefKeys.PACE, false))
        this.dsd!!.hold(this.prefs!!.getBoolean(PrefKeys.DSD_HOLD, false))
        this.dsd!!.spatialOff(this.prefs!!.getBoolean(PrefKeys.SPATIAL_OFF, false))
        this.dsd!!.start(this as Context, this.tracks.get(this.index), { this.handler.post({ 
    if (token == this.playGeneration) {
        this.onDsdEnd()
    }
}) }, { this.handler.post({ 
    if (token == this.playGeneration) {
        this.onDsdError()
    }
}) })
        this.codecNote = "dsd"
        this.loading = false
        this.handler.removeCallbacks(this.loadWatch)
        this.clearFaultIfCurrent()
        this.countStart()
        if (this.holdOpen) {
            // Pauză cerută cât se încărca piesa: decodorul rămâne pregătit, pe pauză.
            this.dsd!!.pause()
            this.pushVolume()
            this.emit()
            return true
        }
        this.askFocus()
        this.show(this.title())
        this.armTick()
        if (this.wake != null && !this.wake!!.isHeld() && DozePace.hold(true)) {
            this.wake!!.acquire(DozePace.holdMs())
        }
        this.pushVolume()
        this.emit()
        return true
    }
    private fun resumeDsd() {
        if (this.dsd == null) {
            return
        }
        this.holdOpen = false
        this.pinBeforeSound()
        this.armFadeIn()
        this.dsd!!.resume()
        this.askFocus()
        this.show(this.title())
        this.armTick()
        if (this.wake != null && !this.wake!!.isHeld() && DozePace.hold(true)) {
            this.wake!!.acquire(DozePace.holdMs())
        }
        this.emit()
    }
    private fun onDsdEnd() {
        this.finished()
    }
    private fun onDsdError() {
        this.pendingCode = "dsd"
        this.skipBroken()
    }
    private fun startAac(): Boolean {
        if (this.index < 0 || this.index >= this.tracks.size) {
            return false
        }
        if (this.aac == null) {
            this.aac = AacPlayback()
        }
        this.aac!!.lean(this.prefs!!.getBoolean(PrefKeys.LEAN_BUFFER, false))
        this.aac!!.wide(this.prefs!!.getBoolean(PrefKeys.LONG_TRACK, false))
        this.aac!!.watch(this.prefs!!.getBoolean(PrefKeys.PACE, false))
        this.aac!!.spatialOff(this.prefs!!.getBoolean(PrefKeys.SPATIAL_OFF, false))
        this.ears(this.sleepGain)
        this.aac!!.volume(this.mixEars[0], this.mixEars[1])
        // Un sfârșit/o eroare întârziată de la piesa anterioară nu are voie să sară piesa curentă.
        var token: Int = this.playGeneration
        this.aac!!.start(this as Context, this.tracks.get(this.index), { this.handler.post({
    if (token == this.playGeneration) {
        this.onAacEnd()
    }
}) }, { this.handler.post({
    if (token == this.playGeneration) {
        this.onAacError()
    }
}) })
        this.loading = false
        this.handler.removeCallbacks(this.loadWatch)
        this.clearFaultIfCurrent()
        this.countStart()
        if (this.holdOpen) {
            // Pauză cerută cât se încărca piesa: decodorul rămâne pregătit, pe pauză.
            this.aac!!.pause()
            this.emit()
            return true
        }
        this.askFocus()
        this.show(this.title())
        this.armTick()
        if (this.wake != null && !this.wake!!.isHeld() && DozePace.hold(true)) {
            this.wake!!.acquire(DozePace.holdMs())
        }
        this.emit()
        return true
    }
    private fun resumeAac() {
        if (this.aac == null) {
            return
        }
        this.holdOpen = false
        this.pinBeforeSound()
        this.armFadeIn()
        this.aac!!.resume()
        this.askFocus()
        this.show(this.title())
        this.armTick()
        if (this.wake != null && !this.wake!!.isHeld() && DozePace.hold(true)) {
            this.wake!!.acquire(DozePace.holdMs())
        }
        this.emit()
    }
    private fun onAacEnd() {
        this.aacTried = false
        this.finished()
    }
    private fun onAacError() {
        if (!this.aacTried) {
            return
        }
        this.pendingCode = "aac"
        this.skipBroken()
    }
    private fun askFocus() {
        var audio: AudioManager? = this.getSystemService("audio") as? AudioManager
        if (audio == null) {
            return
        }
        var granted: Int = 0
        if (Build.VERSION.SDK_INT >= 26) {
            if (!(this.focusRequest is AudioFocusRequest)) {
                this.focusRequest = AudioFocusRequest.Builder(1).setAudioAttributes(this.music()).setOnAudioFocusChangeListener(this.focusListener, this.handler).setWillPauseWhenDucked(false).build()
            }
            granted = audio.requestAudioFocus(this.focusRequest as AudioFocusRequest)
        } else {
            granted = audio.requestAudioFocus(this.focusListener, 3, 1)
        }
        if (granted != 1 && this.prefs!!.getBoolean("focusNote", false)) {
            this.pendingCode = "focus"
            this.pendingDetail = "AudioFocus"
            this.rememberFault()
            this.emit()
        }
    }
    private fun dropFocus() {
        var audio: AudioManager? = this.getSystemService("audio") as? AudioManager
        if (audio == null) {
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && this.focusRequest is AudioFocusRequest) {
            audio.abandonAudioFocusRequest(this.focusRequest as AudioFocusRequest)
        } else if (Build.VERSION.SDK_INT < 26) {
    audio.abandonAudioFocus(this.focusListener)
}
    }
    private fun fail(error: Throwable) {
        this.pendingCode = ErrorText.code(error)
        this.pendingDetail = ErrorText.of(error)
        this.skipBroken()
    }
    fun toggle() {
        this.resumeAfterFocus = false
        // A doua apăsare cât muzica se stinge spre pauză: se întoarce lin la volumul de dinainte.
        if (this.keepPlaying()) {
            return
        }
        // O piesă care încă se deschide contează ca pornită: „Pauză” o oprește, nu o redeschide de la zero.
        if (this.isPlaying() || this.starting()) {
            this.softPause()
        } else if (this.aac != null && (this.aac!!.active() || this.aac!!.pending())) {
    this.resumeAac()
} else if (this.dsd != null && (this.dsd!!.active() || this.dsd!!.pending())) {
    this.resumeDsd()
} else if (this.line != null && this.line!!.active()) {
    this.startPlayer()
} else if (this.player != null) {
    this.startPlayer()
} else if (this.openPending()) {
    this.resumeOpen()
} else if (this.index >= 0) {
    this.playIndex(this.index, false)
}
    }
    // Reia motorul care a rămas pregătit după o întrerupere scurtă.
    private fun resumeEngine() {
        if (this.aac != null && (this.aac!!.active() || this.aac!!.pending())) {
            this.resumeAac()
        } else if (this.dsd != null && (this.dsd!!.active() || this.dsd!!.pending())) {
            this.resumeDsd()
        } else if (this.line != null && this.line!!.active() || this.player != null) {
            this.startPlayer()
        } else if (this.openPending()) {
            this.resumeOpen()
        }
    }
    // MediaPlayer încă în prepareAsync, cerut să pornească (și după ce paza de încărcare a renunțat pe un
    // telefon lent): la pierderea sunetului trebuie ținut pe pauză, altfel prepared() îl pornește peste apel.
    private fun stillPreparing(): Boolean {
        return OpenHold.stillPreparing(this.holdOpen, this.player != null, this.player === this.preparing)
    }
    // Piesa curentă încă se copiază sau se deschide pe firul „halovyn-open” (Google Drive, card SD, stick USB).
    private fun openPending(): Boolean {
        return OpenHold.openPending(this.player != null, this.index, this.opening, this.playGeneration)
    }
    // „Redă” după o pauză cerută cât piesa se deschidea: deschiderea în curs continuă și pornește piesa la
    // final (finishOpen → startDsd sau prepared), în loc s-o ia de la zero (pe Google Drive, o nouă descărcare).
    private fun resumeOpen() {
        this.holdOpen = false
        this.resumeAfterFocus = false
        this.loading = true
        // Prim-planul se cere acum, cât ține scutirea dată de apăsarea pe notificare, PiP sau căști, nu abia
        // la finalul deschiderii (pe Google Drive, după multe secunde): pe Android 12+ startForeground ar fi
        // refuzat, iar HyperOS/MIUI, One UI, ColorOS și telefoanele cu 1-2 GB RAM ar opri muzica în fundal.
        this.show(this.title())
        this.emit()
    }
    private fun armTick() {
        this.addHeard(true)
        var visible: Boolean = this.showVisuals || this.hearProbe()
        var outro: Boolean = this.prefs!!.getInt("outro", 0) > 0
        var mix: Boolean = this.prefs!!.getBoolean("mix", true)
        var fading: Boolean = NativeCore.fading(this.sleepUntil, android.os.SystemClock.elapsedRealtime(), this.prefs!!.getBoolean("sleepQuiet", false))
        var lean: Boolean = visible && this.prefs!!.getBoolean("leanTick", false)
        var step: Int = PlayPace.stepMs(lean, !visible, outro, mix, fading)
        this.handler.removeCallbacks(this.tick)
        this.handler.postDelayed(this.tick, (step).toLong())
    }
    // „Pauză” cerută de om (butonul din aplicație, notificare, widget, placa rapidă, căști, ecranul de
    // blocare): cu stingerea aleasă, muzica scade lin și abia apoi se pune pe pauză; altfel pe loc, ca înainte.
    // Piesa care încă se deschide sau o trecere lină între piese se opresc pe loc (nu e nimic de stins).
    fun softPause() {
        if (this.fadeRunning && !this.fadeRise) {
            return
        }
        var ms: Int = this.fadeChoice()
        var blending: Boolean = this.line != null && this.line!!.active() && this.line!!.blending()
        if (ms <= 0 || this.mixing || blending || !this.isPlaying() || this.starting() || !PauseFade.fits(this.duration(), this.position(), ms, this.speed)) {
            this.pause()
            this.fadeInNext = ms > 0
            return
        }
        this.beginFade(false, ms, PauseFade.levelOf(this.fadeGain))
    }
    // „Redă” cât muzica se stinge spre pauză: stingerea se întoarce în aprindere. true = comanda s-a folosit.
    private fun keepPlaying(): Boolean {
        if (!this.fadeRunning || this.fadeRise) {
            return false
        }
        this.beginFade(true, Math.max(this.fadeMs, 1), PauseFade.levelOf(this.fadeGain))
        return true
    }
    private fun fadeChoice(): Int {
        return if (this.prefs == null) PauseFade.OFF else PauseFade.valid(this.prefs!!.getInt(PauseFade.KEY, PauseFade.OFF))
    }
    private fun beginFade(rise: Boolean, ms: Int, from: Float) {
        this.handler.removeCallbacks(this.fadeTask)
        this.fadeRunning = true
        this.fadeRise = rise
        this.fadeBase = from
        this.fadeMs = ms
        this.fadeFrom = android.os.SystemClock.elapsedRealtime()
        this.fadeStep()
    }
    private fun fadeStep() {
        if (!this.fadeRunning) {
            return
        }
        var level: Float = PauseFade.level(this.fadeBase, android.os.SystemClock.elapsedRealtime() - this.fadeFrom, this.fadeMs, this.fadeRise)
        this.fadeGain = PauseFade.gain(level)
        this.pushVolume()
        if (!PauseFade.done(level, this.fadeRise)) {
            this.handler.postDelayed(this.fadeTask, PauseFade.STEP_MS)
            return
        }
        if (this.fadeRise) {
            this.stopFade()
        } else {
            // Liniște: abia acum pauza adevărată (halt oprește stingerea și readuce câștigul la 1).
            this.pause()
            this.fadeInNext = true
        }
    }
    // Oprește stingerea/aprinderea și readuce volumul întreg. Pe pauză motorul e deja oprit, deci volumul
    // întors nu se aude; reluarea fără aprindere (după un apel, setarea „Fără”) pornește la volumul obișnuit.
    private fun stopFade() {
        this.handler.removeCallbacks(this.fadeTask)
        this.fadeRunning = false
        this.fadeRise = false
        if (this.fadeGain != 1.0f) {
            this.fadeGain = 1.0f
            this.pushVolume()
        }
    }
    // Reluarea aceleiași piese după o pauză cerută de om: volumul pornește de la 0 înainte de sunet și crește lin.
    private fun armFadeIn() {
        if (!this.fadeInNext) {
            return
        }
        this.fadeInNext = false
        var ms: Int = this.fadeChoice()
        if (ms <= 0) {
            return
        }
        this.beginFade(true, ms, 0f)
    }
    fun pause() {
        this.resumeAfterFocus = false
        this.holdOpen = true
        this.halt()
        this.shownPlaying = false
        this.shownTitle = ""
        try {
            this.stopForeground(2)
        } catch (runtimeException: RuntimeException) {
        }
        this.showPaused()
        this.dropFocus()
        this.emit()
    }
    /**
     * După pauză, notificarea desprinsă de serviciu rămânea cea din timpul redării: cu butonul „Pauză”
     * și fixată (nu se putea închide). Pe Android 7.0–12L notificarea și controalele media din panou
     * își iau butoanele din notificare, deci muzica nu mai putea fi reluată din ea. O refacem o singură
     * dată pentru fiecare pauză (butonul „Redă”, se poate închide), fără prim-plan și fără buclă:
     * a doua pauză pe aceeași piesă nu o mai trimite (HyperOS/MIUI, One UI nu primesc notificări repetate).
     */
    private fun showPaused() {
        if (!this.noteUp || this.gone || this.isPlaying()) {
            return
        }
        var title: String = this.title()
        if (title.equals(this.shownTitle) && !this.shownPlaying) {
            return
        }
        try {
            var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
            if (manager == null) {
                return
            }
            var note: Notification = this.build(title)
            manager.notify(7, note)
            this.shownTitle = title
            this.shownPlaying = false
        } catch (ignored: Throwable) {
            // Unele ROM-uri aruncă din Notification.Builder / MediaStyle: rămâne notificarea veche, ca înainte.
        }
    }
    // Oprește motorul activ (DSD, AAC, LinePlay sau MediaPlayer) fără să renunțe la focus sau la notificare.
    private fun halt() {
        ++this.gapTicket
        this.finishWaiting = false
        this.cancelMix(true)
        this.remember(true)
        this.loading = false
        this.handler.removeCallbacks(this.loadWatch)
        // Și motorul care încă deschide piesa: altfel pauza nu ajungea la el și muzica pornea după deschidere.
        if (this.dsd != null && (this.dsd!!.active() || this.dsd!!.pending())) {
            this.dsd!!.pause()
        } else if (this.aac != null && (this.aac!!.active() || this.aac!!.pending())) {
    this.aac!!.pause()
} else if (this.line != null && this.line!!.active()) {
    this.line!!.pause()
} else if (this.player != null && this.player!!.isPlaying()) {
    this.player!!.pause()
}
        // După oprirea motorului: volumul întors la întreg nu se mai aude până la reluare.
        this.stopFade()
        this.releaseVisualizer()
        this.addHeard(false)
        this.handler.removeCallbacks(this.tick)
        if (this.wake != null && this.wake!!.isHeld()) {
            this.wake!!.release()
        }
    }
    fun next() {
        var count: Int = this.tracks.size
        if (count == 0) {
            return
        }
        this.fromZero = true
        this.endConsumed = false
        this.lastPos = -1
        if (count == 1) {
            this.restartHere()
            return
        }
        // „Amestecă” și „Treci doar la favorite” se aplică și la „Înainte” (din aplicație, notificare,
        // căști): înainte butonul trecea mereu la piesa de după, iar setările păreau să nu facă nimic.
        var next: Int = if (this.picksNext()) this.following(true) else -1
        this.playIndex(if (next >= 0) next else NativeCore.skip(this.index, count, 1), true)
    }
    fun previous() {
        var count: Int = this.tracks.size
        if (count == 0) {
            return
        }
        this.fromZero = true
        this.endConsumed = false
        this.lastPos = -1
        if (count == 1) {
            this.restartHere()
            return
        }
        this.playIndex(NativeCore.skip(this.index, count, -1), false)
    }
    private fun restartHere() {
        if (this.index < 0) {
            this.index = 0
        }
        if (this.player != null) {
            try {
                this.seekPlayer(0)
                if (!this.player!!.isPlaying()) {
                    this.startPlayer()
                }
            } catch (ignored: IllegalStateException) {
                this.playIndex(this.index, false)
            }
            this.emit()
            return
        }
        this.playIndex(Math.max(this.index, 0), false)
    }
    fun seekRatio(ratio: Float) {
        if (this.dsd != null && this.dsd!!.active()) {
            var duration: Int = this.dsd!!.duration()
            if (duration > 0) {
                this.dsd!!.seek(((Math.max(0.0f, Math.min(1.0f, ratio)) * (duration).toFloat())).toInt())
            }
            return
        }
        if (this.aac != null && this.aac!!.active()) {
            var duration: Int = this.aac!!.duration()
            if (duration > 0) {
                this.aac!!.seek(((Math.max(0.0f, Math.min(1.0f, ratio)) * (duration).toFloat())).toInt())
            }
            return
        }
        if (this.line != null && this.line!!.active()) {
            this.line!!.seekRatio(ratio)
            return
        }
        if (this.player == null) {
            return
        }
        var duration: Int = this.duration()
        if (duration <= 0) {
            return
        }
        this.seekPlayer(((Math.max(0.0f, Math.min(1.0f, ratio)) * duration.toFloat())).toInt())
    }
    fun nudge(delta: Int) {
        // Și cât piesa DSD/AAC încă se deschide: decodorul ține minte locul (de la poziția cerută până acum).
        if (this.dsd != null && (this.dsd!!.active() || this.dsd!!.pending())) {
            var duration: Int = this.dsd!!.duration()
            var next: Int = this.dsd!!.position() + delta
            if (next < 0) {
                next = 0
            }
            if (duration > 0 && next > duration) {
                next = duration
            }
            this.dsd!!.seek(next)
            return
        }
        if (this.aac != null && (this.aac!!.active() || this.aac!!.pending())) {
            var duration: Int = this.aac!!.duration()
            var next: Int = this.aac!!.position() + delta
            if (next < 0) {
                next = 0
            }
            if (duration > 0 && next > duration) {
                next = duration
            }
            this.aac!!.seek(next)
            return
        }
        // Redarea cu trecere lină între piese (LinePlay): înainte saltul nu făcea nimic aici,
        // pentru că `player` e gol cât timp cântă LinePlay.
        if (this.line != null && this.line!!.active()) {
            var duration: Int = this.line!!.duration()
            var next: Int = this.line!!.position() + delta
            if (next < 0) {
                next = 0
            }
            if (duration > 0 && next > duration) {
                next = duration
            }
            try {
                this.line!!.seekTo(next.toLong())
            } catch (ignored: RuntimeException) {
            }
            this.emit()
            return
        }
        if (this.player == null) {
            return
        }
        var duration: Int = this.duration()
        var next: Int = this.position() + delta
        if (next < 0) {
            next = 0
        }
        if (duration > 0 && next > duration) {
            next = duration
        }
        this.seekPlayer(next)
        this.emit()
    }
    // Căutare în MediaPlayer. Cât încă se pregătește, seekTo() ar da eroarea -38 (piesa se reîncărca
    // sau era sărită ca stricată), așa că poziția se ține minte și se aplică în prepared().
    private fun seekPlayer(pos: Int): Boolean {
        var mp: MediaPlayer? = this.player
        if (mp == null) {
            return false
        }
        if (mp === this.preparing) {
            this.askedSeek = Math.max(0, pos)
            return true
        }
        try {
            mp.seekTo(pos)
            return true
        } catch (ignored: IllegalStateException) {
            return false
        }
    }
    fun setVolume(value: Float) {
        this.volume = Math.max(0.0f, Math.min(1.0f, value))
        var edit: SharedPreferences.Editor = this.prefs!!.edit().putFloat("volume", this.volume)
        if (this.prefs!!.getBoolean("volRoute", false) && this.routeRank > 0) {
            edit.putFloat(this.volKey(this.routeRank), this.volume)
        }
        edit.apply()
        this.pushVolume()
    }
    fun refreshMix() {
        this.pushVolume()
    }
    private fun volKey(rank: Int): String {
        return "vol:" + (rank).toString()
    }
    fun setSpeed(value: Float) {
        this.speed = SpeedSteps.safe(value)
        this.prefs!!.edit().putFloat("speed", this.speed).apply()
        this.applySpeed()
    }
    fun setRepeat(mode: Int) {
        this.repeat = mode
        this.prefs!!.edit().putInt("repeat", mode).apply()
        if (this.line != null) {
            this.line!!.repeat(mode)
        }
        this.emit()
    }
    // Scurtăturile de pe iconiță („Redare”, „Amestecă”). Ca „Redă” din notificare: dacă lista salvată încă
    // se citește (pornire la rece pe un telefon lent), comanda se face după citire (askEarly / applyRestored).
    // „Amestecă” pornește amestecul și sare la o piesă la întâmplare. Întoarce false doar dacă lista e goală.
    fun playAsked(mix: Boolean): Boolean {
        if (mix && !this.shuffle) {
            this.setShuffle(true)
        }
        if (this.askEarly(if (mix) RestoreAsk.NEXT else RestoreAsk.PLAY)) {
            return true
        }
        if (this.tracks.isEmpty()) {
            return false
        }
        if (mix) {
            this.next()
        } else if (!this.isPlaying() && !this.starting()) {
            this.toggle()
        }
        return true
    }
    fun setShuffle(on: Boolean) {
        this.shuffle = on
        this.prefs!!.edit().putBoolean("shuffle", on).apply()
        this.syncLineEnd()
        this.emit()
    }
    fun setSensitivity(value: Float) {
        this.sensitivity = value
        this.prefs!!.edit().putFloat("sens", value).apply()
    }
    fun sensitivity(): Float {
        return this.sensitivity
    }
    fun sleep(minutes: Int) {
        this.sleepMinutes = minutes
        this.sleepAfterTrack = false
        this.syncLineEnd()
        this.sleepGain = 1.0f
        this.handler.removeCallbacks(this.sleepTask)
        if (minutes > 0) {
            this.sleepUntil = NativeCore.until(android.os.SystemClock.elapsedRealtime(), minutes)
            this.handler.postDelayed(this.sleepTask, (minutes).toLong() * 60000L)
        } else {
            this.sleepUntil = 0L
            this.pushVolume()
        }
    }
    private fun sleepFired() {
        this.sleepUntil = 0L
        this.sleepMinutes = 0
        this.sleepGain = 1.0f
        this.pushVolume()
        if (this.prefs!!.getBoolean("sleepEnd", false) && this.isPlaying()) {
            this.sleepAfterTrack = true
            this.syncLineEnd()
            this.emit()
            return
        }
        this.pause()
    }
    private fun fadeSleep() {
        var next: Float = NativeCore.gain(this.sleepUntil, android.os.SystemClock.elapsedRealtime(), this.prefs!!.getBoolean("sleepQuiet", false))
        if (next == this.sleepGain) {
            return
        }
        this.sleepGain = next
        this.pushVolume()
    }
    fun sleepMinutes(): Int {
        return this.sleepMinutes
    }
    fun sleepLeft(): Int {
        return NativeCore.minutesLeft(this.sleepUntil, android.os.SystemClock.elapsedRealtime())
    }
    // „Anulează ordonarea” în mai mulți pași: ultimele ordonări ale Listei (sortare, inversare,
    // amestecare, mutarea piesei curente sus), anulate pe rând. Se țin doar în memorie (copii ale
    // adreselor, fără nume): 5 pași, 3 pe telefoanele cu memorie puțină (OrderSteps.depthFor).
    // Fiecare pas e valabil cât lista a rămas exact cum a lăsat-o ordonarea: amprenta (hashCode pe
    // adrese, O(n), fără alocări) se schimbă la orice adăugare, ștergere sau mutare de mână, iar
    // butonul se stinge singur; un pas nou peste un lanț rupt aruncă pașii vechi.
    private val orderSteps: OrderSteps<Uri> = OrderSteps<Uri>(OrderSteps.depthFor(Runtime.getRuntime().maxMemory() / (1024L * 1024L)))
    private fun keepOrder() {
        this.orderSteps.keep(this.tracks)
    }
    // Ștergerile și mutările de mână intră în aceeași stivă, cu numele de dinainte (copii ale
    // referințelor, O(n), fără disc), ca piesele scoase să revină cu numele lor la „Anulează ordonarea”.
    private fun keepEdit() {
        this.orderSteps.keepEdit(this.tracks, this.names)
    }
    private fun markOrder() {
        // Lista era deja în ordinea cerută: nu e nimic de anulat, deci butonul nu apare degeaba.
        this.orderSteps.mark(this.tracks)
    }
    // Ultimul pas din stivă e o ștergere sau o mutare de mână (mesajul de după anulare diferă).
    fun undoIsEdit(): Boolean {
        return this.orderSteps.topIsEdit()
    }
    fun canUndoOrder(): Boolean {
        return this.names.size == this.tracks.size && this.orderSteps.canUndo(this.tracks)
    }
    fun undoOrder(): Boolean {
        var ok: Boolean = this.canUndoOrder()
        var back: OrderSteps.Back<Uri>? = if (ok) this.orderSteps.undoStep(this.tracks) else null
        if (!ok) {
            this.orderSteps.clear()
        }
        var kept: kotlin.collections.List<Uri>? = back?.before
        var labels: kotlin.collections.List<String>? = back?.labels
        if (kept != null && labels != null) {
            return this.undoEdit(kept, labels)
        }
        // Numele se iau din lista de acum (pot fi citite din etichete după ordonare), nu din copie.
        var spots: IntArray? = if (kept != null) OrderUndo.map(kept, this.tracks) else null
        if (kept == null || spots == null) {
            this.orderSteps.clear()
            this.emit()
            return false
        }
        var nextNames: ArrayList<String> = ArrayList<String>(spots.size)
        var nextIndex: Int = this.index
        for (i in 0 until spots.size) {
            nextNames.add(this.names.get(spots[i]))
            if (spots[i] == this.index) {
                nextIndex = i
            }
        }
        this.tracks.clear()
        this.tracks.addAll(kept)
        this.names.clear()
        this.names.addAll(nextNames)
        this.index = nextIndex
        this.saveQueue()
        this.emit()
        return true
    }
    // Anularea unei ștergeri sau mutări de mână: lista de dinainte revine întreagă, cu piesele scoase
    // la locul lor; piesa care cântă nu se oprește și nu se schimbă, doar își primește noul loc.
    private fun undoEdit(kept: kotlin.collections.List<Uri>, labels: kotlin.collections.List<String>): Boolean {
        var nextNames: kotlin.collections.List<String>? = OrderSteps.labelsFor(kept, labels, this.tracks, this.names)
        if (nextNames == null || kept.isEmpty()) {
            this.orderSteps.clear()
            this.emit()
            return false
        }
        var current: Uri? = if (this.index >= 0 && this.index < this.tracks.size) this.tracks.get(this.index) else null
        // Aceeași piesă poate fi de mai multe ori în listă: se ia locul cu același număr de ordine.
        var seen: Int = 0
        if (current != null) {
            for (i in 0 until this.index) {
                if (this.tracks.get(i).equals(current as Any)) {
                    ++seen
                }
            }
        }
        var nextIndex: Int = -1
        var first: Int = -1
        if (current != null) {
            var count: Int = 0
            for (i in kept.indices) {
                if (!kept.get(i).equals(current as Any)) {
                    continue
                }
                if (first < 0) {
                    first = i
                }
                if (count == seen) {
                    nextIndex = i
                    break
                }
                ++count
            }
        }
        if (nextIndex < 0) {
            nextIndex = first
        }
        var wasEmpty: Boolean = this.tracks.isEmpty()
        this.tracks.clear()
        this.tracks.addAll(kept)
        this.names.clear()
        this.names.addAll(nextNames)
        // Lista fusese golită de ștergere (piesa oprită și eliberată): ca la „Anulează golirea”,
        // prima piesă devine curentă, fără să pornească singură.
        this.index = if (nextIndex >= 0) nextIndex else if (wasEmpty || this.index < 0) 0 else Math.min(this.index, this.tracks.size - 1)
        this.saveQueue()
        this.emit()
        return true
    }
    fun sortByName() {
        this.sortByName(true)
    }
    fun sortByName(ascending: Boolean) {
        var total: Int = this.tracks.size
        if (total < 2) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < total) this.tracks.get(this.index) else null
        var order: Array<Int?> = arrayOfNulls<Int>(total)
        for (i in 0 until total) {
            order[i] = i
        }
        this.keepOrder()
        Arrays.sort(order, { a, b -> 
    var cmp: Int = this.names.get((a)!!.toInt())!!.compareTo(this.names.get((b)!!.toInt())!!, ignoreCase = true)
    return@sort if (ascending) cmp else -cmp
})
        var nextTracks: ArrayList<Uri> = ArrayList<Uri>()
        var nextNames: ArrayList<String> = ArrayList<String>()
        var nextIndex: Int = this.index
        for (i in 0 until total) {
            nextTracks.add(this.tracks.get(order[i]!!))
            nextNames.add(this.names.get(order[i]!!))
            if (current == null || !(this.tracks.get(order[i]!!).equals(current as Any))) {
                continue
            }
            nextIndex = i
        }
        this.tracks.clear()
        this.tracks.addAll(nextTracks)
        this.names.clear()
        this.names.addAll(nextNames)
        this.index = nextIndex
        this.markOrder()
        this.saveQueue()
        this.emit()
        if (this.prefs!!.getBoolean("sortRestart", false) && !this.tracks.isEmpty()) {
            this.playIndex(0, true)
        }
    }
    fun sortByArtist() {
        var total: Int = this.tracks.size
        if (total < 2) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < total) this.tracks.get(this.index) else null
        var order: Array<Int?> = arrayOfNulls<Int>(total)
        for (i in 0 until total) {
            order[i] = i
        }
        this.keepOrder()
        Arrays.sort(order, { a, b -> 
    var cmp: Int = this.artistKey(this.names.get((a)!!.toInt())!!).compareTo(this.artistKey(this.names.get((b)!!.toInt())!!), ignoreCase = true)
    if (cmp == 0) {
        cmp = this.names.get((a)!!.toInt())!!.compareTo(this.names.get((b)!!.toInt())!!, ignoreCase = true)
    }
    return@sort cmp
})
        var nextTracks: ArrayList<Uri> = ArrayList<Uri>()
        var nextNames: ArrayList<String> = ArrayList<String>()
        var nextIndex: Int = this.index
        for (i in 0 until total) {
            nextTracks.add(this.tracks.get(order[i]!!))
            nextNames.add(this.names.get(order[i]!!))
            if (current == null || !(this.tracks.get(order[i]!!).equals(current as Any))) {
                continue
            }
            nextIndex = i
        }
        this.tracks.clear()
        this.tracks.addAll(nextTracks)
        this.names.clear()
        this.names.addAll(nextNames)
        this.index = nextIndex
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    /**
     * Ordonează Lista după album (TrackFacts.BY_ALBUM), după durată (TrackFacts.BY_DURATION) sau după data
     * fișierului, cele mai noi întâi (TrackFacts.BY_DATE). Adresele
     * se copiază pe firul principal, informațiile lipsă din cache se citesc pe firul metaWork, iar noua
     * ordine se aplică înapoi pe firul principal, pe lista de atunci (piesele adăugate între timp rămân la
     * sfârșit). [done] primește pe firul principal: -1 dacă o citire e deja în lucru sau Lista are sub 2 piese, 0 dacă nicio piesă nu
     * are informația cerută (lista rămâne neschimbată) și altfel numărul pieselor ordonate. Nu ține
     * activitatea: cine cheamă trimite doar contextul aplicației.
     */
    fun sortByFacts(by: Int, done: (Int) -> Unit) {
        if (this.tracks.size < 2) {
            // Nimic de ordonat: fără mesaj.
            done(-1)
            return
        }
        if (this.metaBusy) {
            done(-1)
            return
        }
        this.metaBusy = true
        val wanted: ArrayList<Uri> = ArrayList<Uri>(this.tracks)
        val context: Context = this.getApplicationContext()
        val finish: (Map<String, TrackFacts.Facts>?) -> Unit = { facts ->
            this.metaBusy = false
            if (!this.gone) {
                done(if (facts == null) 0 else this.applyFacts(facts, by))
            }
        }
        try {
            this.metaWork.execute({
                var facts: LinkedHashMap<String, TrackFacts.Facts>? = null
                try {
                    val cache = TrackMeta.load(context)
                    var changed = false
                    for (uri in wanted) {
                        if (Thread.currentThread().isInterrupted()) {
                            break
                        }
                        val key = uri.toString()
                        val known: TrackFacts.Facts? = cache.remove(key)
                        // Piesele din Lista de acum trec la capăt (cele folosite cel mai recent), ca limita
                        // fișierului să scoată întâi piesele vechi, nu pe cele care tocmai se ordonează.
                        if (known != null && by == TrackFacts.BY_DATE && known.dateMs == TrackFacts.DATE_UNREAD) {
                            // Rând din codul 99, fără dată: se citește doar data, fără să se deschidă fișierul.
                            cache[key] = TrackFacts.Facts(known.durationMs, known.number, known.album, TrackMeta.date(context, uri))
                            changed = true
                        } else if (known != null) {
                            cache[key] = known
                        } else {
                            cache[key] = TrackMeta.read(context, uri)
                            changed = true
                        }
                    }
                    // Se scrie doar dacă s-a citit ceva nou (o ordonare din cache nu mai atinge discul).
                    if (changed) {
                        // Se salvează o copie tăiată la limită; ordonarea de acum folosește toate piesele citite.
                        TrackMeta.save(context, LinkedHashMap<String, TrackFacts.Facts>(cache))
                    }
                    facts = cache
                } catch (ignored: Throwable) {
                    // Memorie puțină sau disc ilizibil: lista rămâne cum era, fără cădere.
                }
                val out = facts
                this.handler.post({ finish(out) })
            })
        } catch (ignored: Throwable) {
            this.handler.post({ finish(null) })
        }
    }
    // Pe firul principal: aplică ordinea calculată de TrackFacts pe Lista de acum, ca sortByArtist.
    private fun applyFacts(facts: Map<String, TrackFacts.Facts>, by: Int): Int {
        val total: Int = this.tracks.size
        if (total < 2 || this.names.size != total) {
            return total
        }
        val keys = ArrayList<String>(total)
        var known = 0
        for (uri in this.tracks) {
            val key = uri.toString()
            keys.add(key)
            val f = facts[key]
            if (TrackFacts.has(f, by)) {
                ++known
            }
        }
        if (known == 0) {
            return 0
        }
        val order: IntArray = TrackFacts.order(keys, this.names, facts, by)
        val current: Uri? = if (this.index >= 0 && this.index < total) this.tracks.get(this.index) else null
        this.keepOrder()
        val nextTracks: ArrayList<Uri> = ArrayList<Uri>(total)
        val nextNames: ArrayList<String> = ArrayList<String>(total)
        var nextIndex: Int = this.index
        var found = false
        for (i in 0 until total) {
            nextTracks.add(this.tracks.get(order[i]))
            nextNames.add(this.names.get(order[i]))
            // Piesa curentă se urmărește după locul ei, ca o piesă repetată în Listă să nu sară pe altă copie.
            if (!found && current != null && order[i] == this.index) {
                nextIndex = i
                found = true
            }
        }
        this.tracks.clear()
        this.tracks.addAll(nextTracks)
        this.names.clear()
        this.names.addAll(nextNames)
        this.index = nextIndex
        this.markOrder()
        this.saveQueue()
        this.emit()
        return known
    }
    private fun artistKey(name: String): String {
        var at: Int = name.lastIndexOf(" \u2014 ")
        if (at >= 0 && at + 3 < name.length) {
            return name.substring(at + 3)
        }
        return name
    }
    fun forgetPlaces(): Int {
        return this.forgetPlaces(false)
    }
    private fun forgetPlaces(keepCurrent: Boolean): Int {
        var keep: String = ""
        if (keepCurrent && this.index >= 0 && this.index < this.tracks.size) {
            keep = "pos:" + (this.tracks.get(this.index)).toString()
        }
        var edit: SharedPreferences.Editor = this.prefs!!.edit()
        var cleared: Int = 0
        for (key in this.prefs!!.getAll().keys) {
            if (!key.startsWith("pos:") || key.equals(keep)) {
                continue
            }
            edit.remove(key)
            ++cleared
        }
        if (cleared > 0) {
            edit.apply()
        }
        return cleared
    }
    fun reverse() {
        var total: Int = this.tracks.size
        if (total < 2) {
            return
        }
        var current: Uri? = if (this.index >= 0 && this.index < total) this.tracks.get(this.index) else null
        this.keepOrder()
        Collections.reverse(this.tracks)
        Collections.reverse(this.names)
        if (current != null) {
            for (i in 0 until this.tracks.size) {
                if (!(this.tracks.get(i).equals(current as Any))) {
                    continue
                }
                this.index = i
                break
            }
        }
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun plainPlayback() {
        this.speed = 1.0f
        this.balance = 0
        this.prefs!!.edit().putFloat("speed", 1.0f).putInt("balance", 0).putInt("intro", 0).putInt("outro", 0).putBoolean("remain", false).apply()
        // Și pe motorul principal (majoritatea pieselor), nu doar pe MediaPlayer: altfel piesa curentă
        // rămânea la viteza veche, deși interfața arăta 1x. Pe MediaPlayer doar în timpul redării:
        // setPlaybackParams pe pauză pornește piesa singură.
        if (this.line != null && this.line!!.active() || this.player != null && this.isPlaying()) {
            this.applySpeed()
        }
        this.pushVolume()
        this.emit()
    }
    fun playKey(key: String?) {
        if (key == null || key.isEmpty()) {
            return
        }
        for (i in 0 until this.tracks.size) {
            if (!key.equals(this.tracks.get(i).toString())) {
                continue
            }
            this.playIndex(i, true)
            return
        }
    }
    fun nudgeKeys(keys: kotlin.collections.Collection<String>?, direction: Int) {
        if (keys == null || keys.isEmpty() || this.tracks.size < 2) {
            return
        }
        this.keepEdit()
        if (direction < 0) {
            for (i in 1 until this.tracks.size) {
                if (!keys.contains(this.tracks.get(i).toString()) || keys.contains(this.tracks.get(i - 1).toString())) {
                    continue
                }
                this.swap(i, i - 1)
            }
        } else {
            // Fiecare poziție se parcurge o singură dată. Înainte, o piesă neselectată
            // oprea scăderea lui i și bucla nu se mai termina (blocare pe firul principal).
            for (i in this.tracks.size - 2 downTo 0) {
                if (!keys.contains(this.tracks.get(i).toString()) || keys.contains(this.tracks.get(i + 1).toString())) {
                    continue
                }
                this.swap(i, i + 1)
            }
        }
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun keysAfterCurrent(keys: kotlin.collections.Collection<String>?) {
        if (keys == null || keys.isEmpty() || this.index < 0) {
            return
        }
        // Noua ordine se calculează o dată (PickNext) și se aplică dintr-o mutare, cu o singură salvare.
        // Înainte, bucla care muta piesele una câte una nu-și scădea contorul după o mutare și nu se mai
        // termina: firul principal rămânea blocat (ANR) la orice selecție cu altă piesă decât cea curentă.
        if (this.tracks.size != this.names.size) {
            return
        }
        var keyList: ArrayList<String> = ArrayList<String>(this.tracks.size)
        for (i in 0 until this.tracks.size) {
            keyList.add(this.tracks.get(i).toString())
        }
        var plan: PickNext.Plan = PickNext.plan(keyList, keys, this.index) ?: return
        this.keepEdit()
        var newTracks: ArrayList<Uri> = ArrayList<Uri>(this.tracks.size)
        var newNames: ArrayList<String> = ArrayList<String>(this.names.size)
        for (from in plan.order) {
            newTracks.add(this.tracks.get(from))
            newNames.add(this.names.get(from))
        }
        this.tracks.clear()
        this.tracks.addAll(newTracks)
        this.names.clear()
        this.names.addAll(newNames)
        this.index = plan.index
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun keepCurrentKind() {
        if (this.index < 0 || this.index >= this.names.size) {
            return
        }
        var kind: String = PlaybackService.kindOf(this.names.get(this.index))
        if (kind.isEmpty()) {
            return
        }
        var drop: HashSet<String> = HashSet<String>()
        for (i in 0 until this.names.size) {
            if (kind.equals(PlaybackService.kindOf(this.names.get(i)))) {
                continue
            }
            drop.add(this.tracks.get(i).toString())
        }
        this.removeKeys(drop)
    }
    private fun swap(a: Int, b: Int) {
        var uri: Uri = this.tracks.get(a)
        this.tracks.set(a, this.tracks.get(b))
        this.tracks.set(b, uri)
        var name: String = this.names.get(a)
        this.names.set(a, this.names.get(b))
        this.names.set(b, name)
        if (this.index == a) {
            this.index = b
        } else if (this.index == b) {
    this.index = a
}
    }
    fun bringToTop() {
        if (this.index <= 0 || this.index >= this.tracks.size) {
            return
        }
        this.keepOrder()
        var current: Uri = this.tracks.removeAt(this.index)
        var name: String = this.names.removeAt(this.index)
        this.tracks.add(0, current)
        this.names.add(0, name)
        this.index = 0
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun move(from: Int, to: Int) {
        if (from < 0 || to < 0 || from >= this.tracks.size || to >= this.tracks.size || from == to) {
            return
        }
        this.keepEdit()
        var track: Uri = this.tracks.removeAt(from)
        var name: String = this.names.removeAt(from)
        this.tracks.add(to, track)
        this.names.add(to, name)
        if (this.index == from) {
            this.index = to
        } else if (from < this.index && to >= this.index) {
    --this.index
} else if (from > this.index && to <= this.index) {
    ++this.index
}
        this.markOrder()
        this.saveQueue()
        this.emit()
    }
    fun playNext(at: Int) {
        var dest: Int = 0
        if (at < 0 || at >= this.tracks.size || at == this.index) {
            return
        }
        var n: Int = run { dest = if (this.index < 0) 0 else this.index + 1; dest }
        if (at < dest) {
            --dest
        }
        this.move(at, dest)
    }
    // „Redă-le” din „Cele mai ascultate”: piesele clasamentului (în ordinea lui) intră în listă dacă lipsesc,
    // se așază una după alta imediat după piesa curentă, iar prima pornește. Doar pe firul principal, singurul
    // care schimbă lista; mutările se fac fără salvare la fiecare pas, iar lista se salvează o singură dată.
    // Întoarce câte piese noi au intrat în listă, sau -1 dacă nu s-a putut porni nimic.
    fun playTop(uris: ArrayList<String>, labels: ArrayList<String>): Int {
        if (this.gone || this.tracks.size != this.names.size) {
            return -1
        }
        var added: Int = 0
        try {
            var have: HashSet<String> = HashSet<String>()
            for (uri in this.tracks) {
                have.add(uri.toString())
            }
            for (i in 0 until uris.size) {
                var raw: String = uris.get(i)
                if (raw.isEmpty() || !have.add(raw)) {
                    continue
                }
                var uri: Uri = Uri.parse(raw)
                var label: String = if (i < labels.size) labels.get(i) else ""
                this.tracks.add(uri)
                this.names.add(if (label.isEmpty()) this.shortName(uri) else label)
                ++added
            }
            var first: String? = null
            var dest: Int = -1
            for (raw in uris) {
                var at: Int = this.findKey(raw)
                if (at < 0) {
                    continue
                }
                if (first == null) {
                    first = raw
                    if (at == this.index) {
                        // Piesa care cântă e chiar prima din clasament: rămâne pe loc, celelalte vin după ea.
                        dest = at + 1
                        continue
                    }
                    dest = if (this.index < 0) 0 else this.index + 1
                }
                var to: Int = if (at < dest) dest - 1 else dest
                if (to >= this.tracks.size) {
                    to = this.tracks.size - 1
                }
                this.moveQuiet(at, to)
                dest = to + 1
            }
            if (first == null) {
                return -1
            }
            this.saveQueue()
            this.emit()
            var at: Int = this.findKey(first)
            if (at >= 0 && at == this.index) {
                if (!this.isPlaying()) {
                    this.toggle()
                }
            } else if (at >= 0) {
                this.playIndex(at, true)
            }
        } catch (ignored: RuntimeException) {
            return -1
        }
        return added
    }
    private fun findKey(key: String): Int {
        if (key.isEmpty()) {
            return -1
        }
        for (i in 0 until this.tracks.size) {
            if (key.equals(this.tracks.get(i).toString())) {
                return i
            }
        }
        return -1
    }
    // Ca move(), dar fără salvare și fără anunțarea ecranului (le face cine cheamă, o singură dată).
    private fun moveQuiet(from: Int, to: Int) {
        if (from < 0 || to < 0 || from >= this.tracks.size || to >= this.tracks.size || from == to) {
            return
        }
        var track: Uri = this.tracks.removeAt(from)
        var name: String = this.names.removeAt(from)
        this.tracks.add(to, track)
        this.names.add(to, name)
        if (this.index == from) {
            this.index = to
        } else if (from < this.index && to >= this.index) {
            --this.index
        } else if (from > this.index && to <= this.index) {
            ++this.index
        }
    }
    fun moveToEnd(at: Int) {
        if (at < 0 || at >= this.tracks.size - 1) {
            return
        }
        this.move(at, this.tracks.size - 1)
    }
    // Lista păstrată nu are limită (poate avea zeci de mii de piese): pe firul principal se copiază doar
    // adresele și numele, iar JSON-ul se construiește și se scrie pe firul saveWork, ca la playlisturi.
    fun keepList(done: (Boolean) -> Unit) {
        var count: Int = Math.min(this.tracks.size, this.names.size)
        var uris: ArrayList<String> = ArrayList<String>(count)
        var labels: ArrayList<String> = ArrayList<String>(count)
        for (i in 0 until count) {
            uris.add(this.tracks.get(i).toString())
            labels.add(this.names.get(i))
        }
        this.listWork(false, done, {
            this.writeBig(BigLists.KEPT, this.keptJson(JSONArray(uris), JSONArray(labels)))
        })
    }
    // Lista păstrată se citește pe firul saveWork și se adaugă în listă pe firul principal.
    // Fără interogarea furnizorului (fir principal): numele lipsă vine din adresă.
    fun bringKept(done: (Int) -> Unit) {
        this.listWork<Array<ArrayList<String>>?>(null, { read ->
            done(if (read == null || this.gone) 0 else this.addPlaylist(read[0], read[1]))
        }, {
            var fromFile: String? = this.readBig(BigLists.KEPT)
            var array: JSONArray
            var savedNames: JSONArray
            if (fromFile != null) {
                var one: JSONObject
                try {
                    one = JSONObject(fromFile)
                } catch (broken: org.json.JSONException) {
                    // Fișier stricat (oprire bruscă, card deteriorat): se pune deoparte ca kept.json.bad, ca la
                    // playlisturi, înainte ca „Păstrează lista” să scrie peste el; adresele din el își păstrează
                    // permisiunile (makeRoomForGrants citește și fișierele .bad).
                    this.setAsideBig(BigLists.KEPT)
                    throw broken
                }
                array = one.optJSONArray("u") ?: JSONArray()
                savedNames = one.optJSONArray("n") ?: JSONArray()
            } else {
                array = JSONArray(this.listString("kept") ?: "[]")
                savedNames = JSONArray(this.listString("keptNames") ?: "[]")
            }
            var outUris: ArrayList<String> = ArrayList<String>(array.length())
            var outLabels: ArrayList<String> = ArrayList<String>(array.length())
            for (i in 0 until array.length()) {
                outUris.add(array.optString(i, ""))
                outLabels.add(if (i < savedNames.length()) savedNames.optString(i, "") else "")
            }
            arrayOf(outUris, outLabels)
        })
    }
    // Playlisturile salvate (până la 12 × PLAYLIST_MAX piese, adică câțiva MB de JSON) se citesc și se scriu
    // pe firul saveWork, nu pe firul principal: pe telefoanele lente pe 32 de biți, cu 1-2 GB RAM și Android Go,
    // parsarea întregului fișier dura sute de ms la fiecare deschidere a listei de playlisturi. Firul e unul
    // singur, deci o salvare și o ștergere nu se pot suprapune (citire, schimbare, scriere). Rezultatul vine
    // înapoi pe firul principal; dacă firul a fost refuzat (serviciu oprit, memorie puțină), vine valoarea de eșec.
    private fun <T> listWork(failed: T, done: (T) -> Unit, work: () -> T) {
        try {
            this.saveWork.execute({
                var result: T = failed
                try {
                    result = work()
                } catch (ignored: Throwable) {
                    // JSON ilizibil sau memorie puțină: întoarcem valoarea de eșec, fără cădere.
                }
                val out: T = result
                this.handler.post({ done(out) })
            })
        } catch (ignored: Throwable) {
            this.handler.post({ done(failed) })
        }
    }
    // Numele playlisturilor salvate, în ordinea aleasă (PlaylistOrder): după nume sau cele mai noi întâi,
    // după ora salvării ținută în fiecare playlist. Totul pe firul saveWork, ca citirea fișierului.
    // Odată cu numele vin și ora salvării fiecăruia (0 = necunoscută, playlisturi din versiunile vechi) și
    // numărul de piese, în aceeași ordine, pentru rândul „Salvat pe … · Piese: …” din lista de alegere.
    fun playlistNames(order: Int, done: (Array<String>, LongArray, IntArray) -> Unit) {
        this.listWork(Triple(arrayOf<String>(), LongArray(0), IntArray(0)), { read -> done(read.first, read.second, read.third) }, {
            var all: JSONObject = this.readLists()
            var found: ArrayList<String> = ArrayList<String>()
            var saved: ArrayList<Long> = ArrayList<Long>()
            var counts: ArrayList<Int> = ArrayList<Int>()
            val keys = all.keys()
            while (keys.hasNext() && found.size < PlaylistCopy.MAX) {
                var key: String = keys.next()
                var one: JSONObject? = all.optJSONObject(key)
                found.add(key)
                saved.add(one?.optLong(PlaylistOrder.SAVED, 0L) ?: 0L)
                counts.add(one?.optJSONArray("u")?.length() ?: 0)
            }
            Triple(PlaylistOrder.sort(found, saved, order).toTypedArray(), PlaylistOrder.sortedTimes(found, saved, order), PlaylistOrder.sortedCounts(found, saved, counts, order))
        })
    }
    // Câte piese încap într-un playlist: destul pentru o bibliotecă mare, dar cu 12 playlisturi pline
    // fișierul cu liste rămâne mic în memorie pe telefoanele cu 1-2 GB RAM și Android Go.
    // Întoarce numărul de piese salvate (mai mic decât lista dacă a fost tăiată), -1 dacă sunt deja
    // 12 playlisturi, SAVE_FAILED dacă fișierul nu s-a putut scrie sau 0 dacă nu s-a putut salva. Lista se copiază acum, pe firul principal, ca
    // playlistul să fie exact cel de la apăsare, chiar dacă lista se schimbă până la scriere.
    fun savePlaylist(raw: String, done: (Int) -> Unit) {
        var name: String? = FormCheck.list(raw)
        if (name == null || name.isEmpty() || this.tracks.isEmpty()) {
            this.handler.post({ done(0) })
            return
        }
        var limit: Int = Math.min(Math.min(this.tracks.size, this.names.size), PLAYLIST_MAX)
        var uris: ArrayList<String> = ArrayList<String>(limit)
        var labels: ArrayList<String> = ArrayList<String>(limit)
        for (i in 0 until limit) {
            uris.add(this.tracks.get(i).toString())
            labels.add(this.names.get(i))
        }
        val key: String = name
        this.listWork(0, done, {
            var all: JSONObject = this.readLists()
            if (!all.has(key) && all.length() >= 12) {
                -1
            } else {
                var one: JSONObject = JSONObject()
                one.put("u", JSONArray(uris) as Any)
                one.put("n", JSONArray(labels) as Any)
                one.put(PlaylistOrder.SAVED, System.currentTimeMillis())
                all.put(key, one as Any)
                if (this.writeBig(BigLists.PLAYLISTS, all.toString())) limit else SAVE_FAILED
            }
        })
    }
    // Adresele și numele se citesc pe firul saveWork; adăugarea în listă se face pe firul principal,
    // singurul care schimbă lista de redare. Întoarce câte piese noi au intrat în listă.
    fun openPlaylist(name: String, done: (Int) -> Unit) {
        this.listWork<Array<ArrayList<String>>?>(null, { read ->
            done(if (read == null || this.gone) 0 else this.addPlaylist(read[0], read[1]))
        }, { this.readPlaylist(name) })
    }
    // Doar pe firul saveWork (ca readLists): adresele și numele pieselor unui playlist salvat, sau null
    // dacă playlistul nu mai există (șters între timp) ori fișierul nu poate fi citit.
    private fun readPlaylist(name: String): Array<ArrayList<String>>? {
        return this.pickPlaylist(this.readLists(), name)
    }
    private fun pickPlaylist(all: JSONObject, name: String): Array<ArrayList<String>>? {
        var one: JSONObject? = all.optJSONObject(name)
        var uris: JSONArray? = one?.optJSONArray("u")
        if (one == null || uris == null) {
            return null
        }
        var labels: JSONArray? = one.optJSONArray("n")
        var outUris: ArrayList<String> = ArrayList<String>(uris.length())
        var outLabels: ArrayList<String> = ArrayList<String>(uris.length())
        for (i in 0 until uris.length()) {
            outUris.add(uris.optString(i, ""))
            outLabels.add(if (labels == null) "" else labels.optString(i, ""))
        }
        return arrayOf(outUris, outLabels)
    }
    private fun addPlaylist(uris: ArrayList<String>, labels: ArrayList<String>): Int {
        var added: Int = 0
        try {
            var have: HashSet<String> = HashSet<String>()
            for (uri in this.tracks) {
                have.add(uri.toString())
            }
            for (i in 0 until uris.size) {
                var raw: String = uris.get(i)
                if (raw.isEmpty() || !have.add(raw)) {
                    continue
                }
                var uri: Uri = Uri.parse(raw)
                this.tracks.add(uri)
                var label: String = if (i < labels.size) labels.get(i) else ""
                this.names.add(if (label.isEmpty()) this.shortName(uri) else label)
                ++added
            }
        } catch (ignored: Exception) {
        }
        if (added > 0) {
            this.saveQueue()
            this.emit()
        }
        return added
    }
    fun deletePlaylist(name: String, done: (Boolean) -> Unit) {
        this.listWork(false, done, {
            var all: JSONObject = this.readLists()
            if (all.remove(name) == null) {
                false
            } else {
                this.writeBig(BigLists.PLAYLISTS, all.toString())
            }
        })
    }
    // Redenumirea unui playlist salvat, cu piesele lui neatinse: citirea, schimbarea și scrierea se fac pe
    // firul saveWork (singurul care atinge fișierul cu playlisturi), deci nu se pot amesteca cu o salvare sau
    // o ștergere. Numele nou nu poate fi al altui playlist (s-ar fi pierdut piesele lui). Întoarce un cod din
    // PlaylistRename sau SAVE_FAILED dacă fișierul nu s-a putut scrie (card scos, memorie plină).
    fun renamePlaylist(from: String, raw: String, done: (Int) -> Unit) {
        this.listWork(PlaylistRename.MISSING, done, {
            var all: JSONObject = this.readLists()
            var names: ArrayList<String> = ArrayList<String>()
            val keys = all.keys()
            while (keys.hasNext()) {
                names.add(keys.next())
            }
            var verdict: Int = PlaylistRename.decide(names, from, raw)
            var one: JSONObject? = all.optJSONObject(from)
            if (verdict != PlaylistRename.OK) {
                verdict
            } else if (one == null) {
                PlaylistRename.MISSING
            } else {
                all.remove(from)
                all.put(FormCheck.list(raw) ?: from, one as Any)
                if (this.writeBig(BigLists.PLAYLISTS, all.toString())) PlaylistRename.OK else SAVE_FAILED
            }
        })
    }
    // Duplicarea unui playlist salvat: o copie a pieselor lui sub alt nume, originalul rămâne neatins. Ca la
    // redenumire, totul se face pe firul saveWork, iar numele și limita de 12 playlisturi se verifică din nou
    // aici (alt playlist poate fi salvat între timp). Copia e un obiect JSON nou, nu același obiect pus sub
    // două chei. Întoarce un cod din PlaylistCopy sau SAVE_FAILED dacă fișierul nu s-a putut scrie.
    fun copyPlaylist(from: String, raw: String, done: (Int) -> Unit) {
        this.listWork(PlaylistCopy.MISSING, done, {
            var all: JSONObject = this.readLists()
            var names: ArrayList<String> = ArrayList<String>()
            val keys = all.keys()
            while (keys.hasNext()) {
                names.add(keys.next())
            }
            var verdict: Int = PlaylistCopy.decide(names, from, raw)
            var one: JSONObject? = all.optJSONObject(from)
            if (verdict != PlaylistCopy.OK) {
                verdict
            } else if (one == null) {
                PlaylistCopy.MISSING
            } else {
                // Copia e un playlist nou: primește ora de acum, ca să apară sus la „cele mai noi întâi”.
                var copy: JSONObject = JSONObject(one.toString())
                copy.put(PlaylistOrder.SAVED, System.currentTimeMillis())
                all.put(FormCheck.list(raw) ?: from, copy as Any)
                if (this.writeBig(BigLists.PLAYLISTS, all.toString())) PlaylistCopy.OK else SAVE_FAILED
            }
        })
    }
    // Adăugarea piesei care cântă la capătul unui playlist salvat, fără să salvezi din nou toată lista.
    // Adresa și numele piesei se copiază acum, pe firul principal (piesa de la apăsare, chiar dacă redarea
    // trece la următoarea până la scriere); citirea, verificarea și scrierea se fac pe firul saveWork, ca la
    // celelalte operații cu playlisturi. O piesă aflată deja în playlist nu se pune a doua oară. Întoarce un
    // cod din PlaylistAdd sau SAVE_FAILED dacă fișierul nu s-a putut scrie (card scos, memorie plină).
    fun addCurrentToPlaylist(name: String, done: (Int) -> Unit) {
        var at: Int = this.index
        if (at < 0 || at >= this.tracks.size || at >= this.names.size) {
            this.handler.post({ done(PlaylistAdd.NOTHING) })
            return
        }
        this.addToPlaylist(name, this.tracks.get(at).toString(), this.names.get(at), done)
    }
    // Adăugarea unei piese oarecare din coadă (meniul piesei), după cheie (adresa ei): piesa se caută lângă
    // poziția știută, fiindcă lista se poate schimba cât e deschisă alegerea playlistului. Dacă piesa a fost
    // scoasă între timp din coadă, întoarce PlaylistAdd.NOTHING, fără să scrie nimic.
    fun addKeyToPlaylist(name: String, key: String, hint: Int, done: (Int) -> Unit) {
        var at: Int = KeyNear.find(key, hint, Math.min(this.tracks.size, this.names.size), { i -> this.trackKey(i) })
        if (at < 0) {
            this.handler.post({ done(PlaylistAdd.NOTHING) })
            return
        }
        this.addToPlaylist(name, key, this.names.get(at), done)
    }
    // Adăugarea pieselor bifate din Coadă într-un playlist salvat, dintr-o singură alegere. Adresele și numele
    // se copiază acum, pe firul principal, în ordinea din Coadă (o trecere O(n) prin listă, cu cheile într-un
    // HashSet); citirea, planul (PlaylistAdd.planMany) și o singură scriere a fișierului se fac pe firul
    // saveWork. Rezultatul: codul (din PlaylistAdd sau SAVE_FAILED), câte s-au adăugat, câte erau deja în
    // playlist și câte nu au mai încăput sub limită.
    fun addKeysToPlaylist(name: String, keys: kotlin.collections.Collection<String>?, done: (IntArray) -> Unit) {
        var uris: ArrayList<String> = ArrayList<String>()
        var labels: ArrayList<String> = ArrayList<String>()
        if (keys != null && !keys.isEmpty()) {
            var wanted: HashSet<String> = HashSet<String>(keys)
            var size: Int = Math.min(this.tracks.size, this.names.size)
            for (i in 0 until size) {
                var key: String = this.tracks.get(i).toString()
                if (wanted.contains(key)) {
                    uris.add(key)
                    labels.add(this.names.get(i))
                }
            }
        }
        this.listWork(intArrayOf(PlaylistAdd.MISSING, 0, 0, 0), done, {
            var all: JSONObject = this.readLists()
            var one: JSONObject? = all.optJSONObject(name)
            var list: JSONArray? = one?.optJSONArray("u")
            var have: ArrayList<String>? = null
            if (list != null) {
                have = ArrayList<String>(list.length())
                for (i in 0 until list.length()) {
                    have.add(list.optString(i, ""))
                }
            }
            var plan: PlaylistAdd.Many = PlaylistAdd.planMany(have, uris, PLAYLIST_MAX)
            if (plan.code != PlaylistAdd.OK || one == null || list == null || have == null) {
                intArrayOf(plan.code, 0, plan.already, plan.full)
            } else {
                // Ca la o singură piesă: numele vechi lipsă se completează cu goluri, ca fiecare nume nou să
                // stea în dreptul adresei lui.
                var old: JSONArray = one.optJSONArray("n") ?: JSONArray()
                var fixed: JSONArray = JSONArray()
                for (i in 0 until have.size) {
                    fixed.put(if (i < old.length()) old.optString(i, "") else "")
                }
                for (at in plan.take) {
                    list.put(uris.get(at))
                    fixed.put(labels.get(at))
                }
                one.put("n", fixed as Any)
                if (this.writeBig(BigLists.PLAYLISTS, all.toString())) intArrayOf(PlaylistAdd.OK, plan.take.size, plan.already, plan.full) else intArrayOf(SAVE_FAILED, 0, 0, 0)
            }
        })
    }
    private fun addToPlaylist(name: String, uri: String, label: String, done: (Int) -> Unit) {
        this.listWork(PlaylistAdd.MISSING, done, {
            var all: JSONObject = this.readLists()
            var one: JSONObject? = all.optJSONObject(name)
            var uris: JSONArray? = one?.optJSONArray("u")
            var have: ArrayList<String>? = null
            if (uris != null) {
                have = ArrayList<String>(uris.length())
                for (i in 0 until uris.length()) {
                    have.add(uris.optString(i, ""))
                }
            }
            var verdict: Int = PlaylistAdd.decide(have, uri, PLAYLIST_MAX)
            if (verdict != PlaylistAdd.OK || one == null || uris == null || have == null) {
                verdict
            } else {
                // Numele vechi pot lipsi sau fi mai puține (playlisturi scrise de versiuni vechi): se completează
                // cu goluri, ca numele piesei noi să stea în dreptul adresei ei.
                var labels: JSONArray = one.optJSONArray("n") ?: JSONArray()
                var fixed: JSONArray = JSONArray()
                for (i in 0 until have.size) {
                    fixed.put(if (i < labels.length()) labels.optString(i, "") else "")
                }
                fixed.put(label)
                uris.put(uri)
                one.put("n", fixed as Any)
                if (this.writeBig(BigLists.PLAYLISTS, all.toString())) PlaylistAdd.OK else SAVE_FAILED
            }
        })
    }
    // Piesele unui playlist salvat, pentru „Scoate o piesă dintr-un playlist”: adresele și numele, citite
    // pe firul saveWork (fișierul poate avea câțiva MB). Piesele fără nume salvat primesc numele fișierului,
    // ca la deschiderea playlistului. null dacă playlistul nu mai există sau fișierul nu poate fi citit.
    fun playlistTracks(name: String, done: (Array<ArrayList<String>>?) -> Unit) {
        this.listWork<Array<ArrayList<String>>?>(null, done, {
            var read: Array<ArrayList<String>>? = this.readPlaylist(name)
            if (read != null) {
                var labels: ArrayList<String> = read[1]
                for (i in 0 until labels.size) {
                    if (labels.get(i).isEmpty()) {
                        labels.set(i, this.shortName(Uri.parse(read[0].get(i))))
                    }
                }
            }
            read
        })
    }
    // Scoaterea unei piese dintr-un playlist salvat, fără să-l deschizi în coadă. Piesa se caută după adresă
    // lângă poziția atinsă (o scoatere de dinainte, încă nescrisă când s-a atins, poate muta pozițiile); citirea,
    // schimbarea și scrierea se fac pe firul saveWork, ca la celelalte operații cu playlisturi. Întoarce un cod
    // din PlaylistTrim sau SAVE_FAILED dacă fișierul nu s-a putut scrie (card scos, memorie plină).
    fun removeFromPlaylist(name: String, uri: String, hint: Int, done: (Int) -> Unit) {
        this.listWork(PlaylistTrim.MISSING, done, {
            var all: JSONObject = this.readLists()
            var one: JSONObject? = all.optJSONObject(name)
            var uris: JSONArray? = one?.optJSONArray("u")
            if (one == null || uris == null) {
                PlaylistTrim.MISSING
            } else {
                var have: ArrayList<String> = ArrayList<String>(uris.length())
                for (i in 0 until uris.length()) {
                    have.add(uris.optString(i, ""))
                }
                var at: Int = PlaylistTrim.at(have, uri, hint)
                if (at < 0) {
                    PlaylistTrim.GONE
                } else {
                    var labels: JSONArray? = one.optJSONArray("n")
                    var oldLabels: ArrayList<String> = ArrayList<String>()
                    if (labels != null) {
                        for (i in 0 until labels.length()) {
                            oldLabels.add(labels.optString(i, ""))
                        }
                    }
                    var keep: ArrayList<String> = PlaylistTrim.labelsWithout(oldLabels, have.size, at)
                    have.removeAt(at)
                    one.put("u", JSONArray(have) as Any)
                    one.put("n", JSONArray(keep) as Any)
                    if (this.writeBig(BigLists.PLAYLISTS, all.toString())) PlaylistTrim.OK else SAVE_FAILED
                }
            }
        })
    }
    // „Anulează ultima scoatere”: piesa scoasă ultima dată se pune la loc în playlist, pe poziția de dinainte
    // (cel mult la capăt, dacă între timp s-au scos alte piese), cu numele ei. Pe firul saveWork, ca scoaterea,
    // deci după orice scoatere încă nescrisă. FULL la limita de piese.
    fun restoreToPlaylist(name: String, uri: String, label: String, at: Int, done: (Int) -> Unit) {
        this.listWork(PlaylistTrim.MISSING, done, {
            var all: JSONObject = this.readLists()
            var one: JSONObject? = all.optJSONObject(name)
            var uris: JSONArray? = one?.optJSONArray("u")
            if (one == null || uris == null) {
                PlaylistTrim.MISSING
            } else {
                var have: ArrayList<String> = ArrayList<String>(uris.length() + 1)
                for (i in 0 until uris.length()) {
                    have.add(uris.optString(i, ""))
                }
                var place: Int = PlaylistTrim.restoreAt(have, uri, at, PLAYLIST_MAX)
                if (place < 0) {
                    PlaylistAdd.FULL
                } else {
                    var labels: JSONArray? = one.optJSONArray("n")
                    var oldLabels: ArrayList<String> = ArrayList<String>()
                    if (labels != null) {
                        for (i in 0 until labels.length()) {
                            oldLabels.add(labels.optString(i, ""))
                        }
                    }
                    // Numele arătat era cel al fișierului când piesa nu avea nume salvat: se pune la loc tot gol,
                    // ca playlistul să rămână exact ca înainte de scoatere.
                    var saved: String = label
                    try {
                        if (label.equals(this.shortName(Uri.parse(uri)))) {
                            saved = ""
                        }
                    } catch (ignored: RuntimeException) {
                    }
                    var keep: ArrayList<String> = PlaylistTrim.labelsWith(oldLabels, have.size, place, saved)
                    have.add(place, uri)
                    one.put("u", JSONArray(have) as Any)
                    one.put("n", JSONArray(keep) as Any)
                    if (this.writeBig(BigLists.PLAYLISTS, all.toString())) PlaylistTrim.OK else SAVE_FAILED
                }
            }
        })
    }
    // Exportul listei într-un fișier .m3u (UTF-8) ales de utilizator (selectorul de sistem, fără permisiuni noi).
    // Adresele și numele se copiază acum, pe firul principal; căile se află și fișierul se scrie pe un fir
    // propriu, ca o listă de zeci de mii de piese să nu țină nici ecranul, nici salvarea listei (saveWork).
    // Întoarce câte piese s-au scris sau -1 dacă fișierul nu s-a putut scrie (Drive fără rețea, card scos).
    fun exportM3u(doc: Uri, done: (Int) -> Unit) {
        var count: Int = Math.min(this.tracks.size, this.names.size)
        var uris: ArrayList<Uri> = ArrayList<Uri>(count)
        var labels: ArrayList<String> = ArrayList<String>(count)
        for (i in 0 until count) {
            uris.add(this.tracks.get(i))
            labels.add(this.names.get(i))
        }
        this.writeM3u(doc, uris, labels, done)
    }
    // Exportul unui playlist salvat, direct din lista de playlisturi, fără să-l mai deschizi în coadă.
    // Playlistul se citește pe firul saveWork (singurul care citește și scrie fișierul cu playlisturi),
    // iar căile se află și fișierul se scrie pe un fir propriu, ca la exportul listei. Piesele fără nume
    // salvat primesc numele fișierului, ca la deschiderea playlistului. Întoarce câte piese s-au scris
    // sau -1 dacă playlistul nu mai există ori fișierul nu s-a putut scrie.
    fun exportPlaylist(name: String, doc: Uri, done: (Int) -> Unit) {
        this.listWork<Array<ArrayList<String>>?>(null, { read ->
            if (read == null || this.gone) {
                done(-1)
            } else {
                var uris: ArrayList<Uri> = ArrayList<Uri>(read[0].size)
                var labels: ArrayList<String> = ArrayList<String>(read[0].size)
                this.m3uRows(read[0], read[1], uris, labels)
                this.writeM3u(doc, uris, labels, done)
            }
        }, { this.readPlaylist(name) })
    }
    // Exportul tuturor playlisturilor salvate odată, într-un dosar ales de om (selectorul de dosare de sistem,
    // fără permisiuni noi; merge și spre card SD sau stick USB): câte un fișier .m3u pentru
    // fiecare playlist, cu numele lui făcut potrivit pentru orice sistem de fișiere (PlaylistFiles).
    // Playlisturile se citesc pe firul saveWork (doar adresele și numele, fără JSON-ul întreg ținut după),
    // iar fișierele se scriu pe un fir propriu, unul câte unul, ca memoria să rămână mică și pe telefoanele
    // cu 1-2 GB RAM. Întoarce [scrise, total] (total 0 = niciun playlist salvat) sau null dacă playlisturile
    // nu s-au putut citi ori dosarul nu mai poate fi folosit (card scos, acces retras).
    fun exportAllPlaylists(tree: Uri, done: (IntArray?) -> Unit) {
        this.listWork<ArrayList<Array<ArrayList<String>>>?>(null, { read ->
            if (read == null || this.gone) {
                done(null)
            } else if (read.isEmpty()) {
                done(intArrayOf(0, 0))
            } else {
                this.writeAllM3u(tree, read, done)
            }
        }, {
            var all: JSONObject = this.readLists()
            var found: ArrayList<Array<ArrayList<String>>> = ArrayList<Array<ArrayList<String>>>()
            var names: ArrayList<String> = ArrayList<String>()
            val keys = all.keys()
            while (keys.hasNext() && names.size < PlaylistCopy.MAX) {
                names.add(keys.next())
            }
            // Aceeași ordine ca în lista de playlisturi (după nume), ca numerele „ (2)” să fie previzibile.
            for (name in PlaylistOrder.sort(names, ArrayList<Long>(), PlaylistOrder.BY_NAME)) {
                var one: Array<ArrayList<String>>? = this.pickPlaylist(all, name)
                if (one != null) {
                    found.add(arrayOf(arrayListOf(name), one[0], one[1]))
                }
            }
            found
        })
    }
    private fun writeAllM3u(tree: Uri, read: ArrayList<Array<ArrayList<String>>>, done: (IntArray?) -> Unit) {
        this.fileWork<IntArray?>(null, done, "halovyn-m3u-all", {
            var resolver: ContentResolver = this.getContentResolver()
            var parent: Uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
            var titles: ArrayList<String> = ArrayList<String>(read.size)
            for (one in read) {
                titles.add(one[0].get(0))
            }
            var files: kotlin.collections.List<String> = PlaylistFiles.names(titles)
            var written: Int = 0
            for (i in 0 until read.size) {
                var uris: ArrayList<Uri> = ArrayList<Uri>(read.get(i)[1].size)
                var labels: ArrayList<String> = ArrayList<String>(read.get(i)[1].size)
                this.m3uRows(read.get(i)[1], read.get(i)[2], uris, labels)
                // Adresele citite se eliberează pe rând, ca în memorie să stea doar playlistul scris acum.
                read.get(i)[1].clear()
                read.get(i)[2].clear()
                var doc: Uri? = null
                try {
                    // Pe Android 7.0–9 createDocument aruncă FileNotFoundException, pe 10+ poate întoarce null;
                    // un furnizor care are deja un fișier cu acest nume adaugă singur „ (1)”, fără să-l șteargă.
                    doc = android.provider.DocumentsContract.createDocument(resolver, parent, "audio/x-mpegurl", files.get(i))
                    if (doc != null && this.m3uOut(doc, uris, labels) >= 0) {
                        written++
                        doc = null
                    }
                } catch (failed: Exception) {
                    // Un playlist care nu se poate scrie (dosar plin, card scos) nu le oprește pe celelalte.
                }
                if (doc != null) {
                    // Fișierul gol rămas dintr-o scriere eșuată se șterge, ca să nu pară un playlist fără piese.
                    try {
                        android.provider.DocumentsContract.deleteDocument(resolver, doc)
                    } catch (ignored: Exception) {
                    }
                }
            }
            intArrayOf(written, read.size)
        })
    }
    // Adresele și numele unui playlist salvat, cum se scriu în .m3u: rândurile goale se sar, iar piesele fără
    // nume salvat primesc numele fișierului, ca la deschiderea playlistului.
    private fun m3uRows(raw: ArrayList<String>, names: ArrayList<String>, uris: ArrayList<Uri>, labels: ArrayList<String>) {
        for (i in 0 until raw.size) {
            var one: String = raw.get(i)
            if (one.isEmpty()) {
                continue
            }
            var uri: Uri = Uri.parse(one)
            var label: String = if (i < names.size) names.get(i) else ""
            uris.add(uri)
            labels.add(if (label.isEmpty()) this.shortName(uri) else label)
        }
    }
    private fun writeM3u(doc: Uri, uris: ArrayList<Uri>, labels: ArrayList<String>, done: (Int) -> Unit) {
        this.fileWork(-1, done, "halovyn-m3u-out", { this.m3uOut(doc, uris, labels) })
    }
    // Doar pe un fir de fundal. Întoarce câte piese s-au scris sau -1 dacă documentul nu s-a putut deschide.
    private fun m3uOut(doc: Uri, uris: ArrayList<Uri>, labels: ArrayList<String>): Int {
        var places: ArrayList<String> = this.m3uPlaces(uris)
        var text: ByteArray = M3u.write(places, labels).toByteArray(java.nio.charset.StandardCharsets.UTF_8)
        var resolver: ContentResolver = this.getContentResolver()
        // „wt” golește fișierul vechi; unii furnizori (Google Drive, unele „Fișiere” vechi) știu doar „w”.
        var out: java.io.OutputStream? = try {
            resolver.openOutputStream(doc, "wt")
        } catch (unsupported: IllegalArgumentException) {
            resolver.openOutputStream(doc, "w")
        } catch (unsupported: java.io.FileNotFoundException) {
            resolver.openOutputStream(doc, "w")
        }
        if (out == null) {
            return -1
        }
        out.use { stream ->
            stream.write(text)
            stream.flush()
        }
        return uris.size
    }
    // Căile scrise în .m3u: pentru piesele din bibliotecă (content://media/…) calea fișierului, citită
    // din MediaStore în grupuri de câte 400 (sub limita de 999 de parametri a SQLite de pe Android 7);
    // pentru documentele din „Fișiere” calea din numele documentului; altfel adresa, pe care Halovyn o
    // recunoaște la import. Fără permisiunea pentru muzică rămân adresele, fără cădere.
    private fun m3uPlaces(uris: ArrayList<Uri>): ArrayList<String> {
        var places: ArrayList<String> = ArrayList<String>(uris.size)
        var media: HashMap<Long, ArrayList<Int>> = HashMap<Long, ArrayList<Int>>()
        for (i in 0 until uris.size) {
            var uri: Uri = uris.get(i)
            places.add(uri.toString())
            try {
                if ("file".equals(uri.getScheme())) {
                    var path: String? = uri.getPath()
                    if (!path.isNullOrEmpty()) {
                        places.set(i, path)
                    }
                } else if ("media".equals(uri.getAuthority())) {
                    var id: Long = ContentUris.parseId(uri)
                    if (id >= 0) {
                        media.getOrPut(id, { ArrayList<Int>(1) }).add(i)
                    }
                } else if (android.provider.DocumentsContract.isDocumentUri(this, uri)) {
                    var path: String? = M3u.docPath(uri.getAuthority(), android.provider.DocumentsContract.getDocumentId(uri))
                    if (path != null) {
                        places.set(i, path)
                    }
                }
            } catch (ignored: RuntimeException) {
                // Adresă neobișnuită (id care nu e număr): rămâne adresa întreagă.
            }
        }
        var ids: ArrayList<Long> = ArrayList<Long>(media.keys)
        var from: Int = 0
        while (from < ids.size) {
            var part: kotlin.collections.List<Long> = ids.subList(from, Math.min(from + 400, ids.size))
            from += part.size
            var marks: StringBuilder = StringBuilder("_id IN (")
            var args: Array<String> = Array<String>(part.size, { k -> part.get(k).toString() })
            for (k in 0 until part.size) {
                marks.append(if (k == 0) "?" else ",?")
            }
            marks.append(")")
            try {
                this.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "_data"), marks.toString(), args, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        var path: String? = cursor.getString(1)
                        var spots: ArrayList<Int>? = media.get(cursor.getLong(0))
                        if (path.isNullOrEmpty() || spots == null) {
                            continue
                        }
                        for (spot in spots) {
                            places.set(spot, path)
                        }
                    }
                }
            } catch (ignored: RuntimeException) {
                // Fără permisiune (SecurityException) sau bibliotecă indisponibilă: rămân adresele.
            }
        }
        return places
    }
    // Importul unui .m3u / .m3u8 ales de utilizator: fișierul se citește și piesele se caută în biblioteca
    // telefonului pe un fir propriu; adăugarea în listă se face pe firul principal, ca la playlisturi.
    // Întoarce {adăugate, negăsite} sau null dacă fișierul nu s-a putut citi.
    fun importM3u(doc: Uri, done: (IntArray?) -> Unit) {
        this.fileWork<Array<Any>?>(null, { read ->
            if (this.gone) {
                // Serviciul s-a oprit între timp: nimic de adăugat și niciun mesaj de eroare.
            } else if (read == null) {
                done(null)
            } else {
                @Suppress("UNCHECKED_CAST")
                var added: Int = this.addPlaylist(read[0] as ArrayList<String>, read[1] as ArrayList<String>)
                done(intArrayOf(added, read[2] as Int))
            }
        }, "halovyn-m3u-in", { this.resolveM3u(doc) })
    }
    // Importul unui .m3u / .m3u8 ca playlist salvat nou, cu numele fișierului (PlaylistImport): fișierul se
    // citește și piesele se caută pe firul importului, iar scrierea în fișierul cu playlisturi se face pe
    // firul saveWork, singurul care îl atinge, ca la salvare. Lista de redare nu se schimbă. Rezultatul:
    // numele folosit (null la eșec) și {cod PlaylistImport sau SAVE_FAILED, piese salvate, negăsite};
    // null cu cod -1 dacă fișierul nu s-a putut citi. Cu replace (reluarea după acordul pentru muzică),
    // playlistul salvat la prima încercare, cu mai puține piese, se înlocuiește în loc să apară o copie.
    fun importM3uSaved(doc: Uri, replace: String?, done: (String?, IntArray) -> Unit) {
        this.fileWork<Array<Any>?>(null, { read ->
            if (this.gone) {
                // Serviciul s-a oprit între timp: nimic de salvat și niciun mesaj de eroare.
            } else if (read == null) {
                done(null, intArrayOf(-1, 0, 0))
            } else {
                @Suppress("UNCHECKED_CAST")
                var uris: ArrayList<String> = read[0] as ArrayList<String>
                @Suppress("UNCHECKED_CAST")
                var labels: ArrayList<String> = read[1] as ArrayList<String>
                val missing: Int = read[2] as Int
                val base: String = PlaylistImport.baseName(read[3] as String?)
                this.listWork<Pair<String?, IntArray>>(Pair(null, intArrayOf(SAVE_FAILED, 0, missing)), { out -> done(out.first, out.second) }, {
                    var all: JSONObject = this.readLists()
                    var again: Boolean = replace != null && all.has(replace)
                    if (again) {
                        all.remove(replace)
                    }
                    var verdict: Int = PlaylistImport.decide(all.length(), uris.size)
                    var names: ArrayList<String> = ArrayList<String>()
                    val keys = all.keys()
                    while (keys.hasNext()) {
                        names.add(keys.next())
                    }
                    var name: String? = if (verdict != PlaylistImport.OK) null else if (again) replace else PlaylistImport.pickName(names, base)
                    if (verdict != PlaylistImport.OK) {
                        Pair(null, intArrayOf(verdict, 0, missing))
                    } else if (name == null) {
                        Pair(null, intArrayOf(PlaylistImport.NO_NAME, 0, missing))
                    } else {
                        // Aceeași limită de piese ca la salvare; piesele dublate din fișier intră o singură dată.
                        var seen: HashSet<String> = HashSet<String>()
                        var keptUris: ArrayList<String> = ArrayList<String>(Math.min(uris.size, PLAYLIST_MAX))
                        var keptLabels: ArrayList<String> = ArrayList<String>(Math.min(uris.size, PLAYLIST_MAX))
                        for (i in 0 until uris.size) {
                            if (keptUris.size >= PLAYLIST_MAX) {
                                break
                            }
                            var uri: String = uris.get(i)
                            if (uri.isEmpty() || !seen.add(uri)) {
                                continue
                            }
                            keptUris.add(uri)
                            keptLabels.add(if (i < labels.size) labels.get(i) else "")
                        }
                        var one: JSONObject = JSONObject()
                        one.put("u", JSONArray(keptUris) as Any)
                        one.put("n", JSONArray(keptLabels) as Any)
                        one.put(PlaylistOrder.SAVED, System.currentTimeMillis())
                        all.put(name, one as Any)
                        if (this.writeBig(BigLists.PLAYLISTS, all.toString())) Pair(name, intArrayOf(PlaylistImport.OK, keptUris.size, missing)) else Pair(null, intArrayOf(SAVE_FAILED, 0, missing))
                    }
                })
            }
        }, "halovyn-m3u-in", {
            var read: Array<Any> = this.resolveM3u(doc)
            arrayOf<Any>(read[0], read[1], read[2], this.docName(doc) ?: "")
        })
    }
    // Numele afișat al documentului ales („Rock.m3u”), fără să-l deschidă; null dacă furnizorul nu-l spune.
    private fun docName(doc: Uri): String? {
        try {
            if ("file".equals(doc.getScheme())) {
                return doc.getLastPathSegment()
            }
            this.getContentResolver().query(doc, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    return cursor.getString(0)
                }
            }
        } catch (ignored: RuntimeException) {
            // Furnizor fără coloana DISPLAY_NAME, permisiune retrasă: numele de rezervă.
        }
        return null
    }
    // Pe firul importului: piesele din fișier, căutate în biblioteca telefonului. {adrese, nume, negăsite}.
    private fun resolveM3u(doc: Uri): Array<Any> {
        run {
            var raw: ByteArray = this.readSmall(doc)
            var entries: ArrayList<M3u.Entry> = M3u.parse(String(raw, java.nio.charset.StandardCharsets.UTF_8))
            var folder: String? = null
            try {
                if (android.provider.DocumentsContract.isDocumentUri(this, doc)) {
                    folder = M3u.folder(M3u.docPath(doc.getAuthority(), android.provider.DocumentsContract.getDocumentId(doc)))
                } else if ("file".equals(doc.getScheme())) {
                    folder = M3u.folder(doc.getPath())
                }
            } catch (ignored: RuntimeException) {
            }
            var byPath: HashMap<String, String>? = null
            var byName: HashMap<String, String>? = null
            var outUris: ArrayList<String> = ArrayList<String>(entries.size)
            var outLabels: ArrayList<String> = ArrayList<String>(entries.size)
            var missing: Int = 0
            for (entry in entries) {
                var place: String = entry.place
                if (place.regionMatches(0, "content://", 0, 10, ignoreCase = true)) {
                    outUris.add(place)
                    outLabels.add(entry.label)
                    continue
                }
                var path: String? = M3u.path(place)
                if (path == null) {
                    // Adresă de internet: aplicația nu pornește conexiuni noi.
                    ++missing
                    continue
                }
                if (byPath == null) {
                    byPath = HashMap<String, String>()
                    byName = HashMap<String, String>()
                    this.mediaIndex(byPath, byName)
                }
                var whole: String? = M3u.absolute(path, folder)
                var found: String? = if (whole == null) null else byPath.get(M3u.key(whole))
                if (found == null) {
                    found = byName!!.get(M3u.fileName(path).lowercase())
                }
                if (found == null) {
                    ++missing
                    continue
                }
                outUris.add(found)
                outLabels.add(entry.label)
            }
            return arrayOf<Any>(outUris, outLabels, missing)
        }
    }
    // Toate piesele audio ale telefonului, după cale și după numele fișierului (o singură interogare, pe
    // firul importului). Fără permisiunea pentru muzică (SecurityException) hărțile rămân goale.
    private fun mediaIndex(byPath: HashMap<String, String>, byName: HashMap<String, String>) {
        try {
            this.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, arrayOf("_id", "_data", "_display_name"), null, null, null)?.use { cursor ->
                var seen: Int = 0
                while (cursor.moveToNext() && seen < 50000) {
                    ++seen
                    var uri: String = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cursor.getLong(0)).toString()
                    var path: String? = cursor.getString(1)
                    var name: String? = cursor.getString(2)
                    if (!path.isNullOrEmpty()) {
                        byPath.put(M3u.key(path), uri)
                        if (name.isNullOrEmpty()) {
                            name = M3u.fileName(path)
                        }
                    }
                    if (!name.isNullOrEmpty()) {
                        var lower: String = name.lowercase()
                        if (!byName.containsKey(lower)) {
                            byName.put(lower, uri)
                        }
                    }
                }
            }
        } catch (ignored: RuntimeException) {
        }
    }
    // Citește cel mult M3u.MAX_BYTES dintr-un document ales; aruncă IOException dacă nu se poate deschide.
    private fun readSmall(doc: Uri): ByteArray {
        var input: java.io.InputStream = this.getContentResolver().openInputStream(doc) ?: throw java.io.IOException("m3u")
        input.use { stream ->
            var out: java.io.ByteArrayOutputStream = java.io.ByteArrayOutputStream(16384)
            var buffer: ByteArray = ByteArray(16384)
            while (out.size() < M3u.MAX_BYTES) {
                var read: Int = stream.read(buffer, 0, Math.min(buffer.size, M3u.MAX_BYTES - out.size()))
                if (read < 0) {
                    break
                }
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }
    // Lucru cu fișiere alese de utilizator pe un fir propriu (un document din Google Drive poate întârzia
    // zeci de secunde fără rețea): nu blochează nici ecranul, nici salvarea listei. Rezultatul vine pe
    // firul principal; orice eroare sau lipsa unui fir nou (memorie puțină) dă valoarea de eșec.
    private fun <T> fileWork(failed: T, done: (T) -> Unit, label: String, work: () -> T) {
        var job: Thread = Thread({
            var result: T = failed
            try {
                result = work()
            } catch (ignored: Throwable) {
                // Fișier ilizibil, permisiune retrasă, memorie puțină: valoarea de eșec, fără cădere.
            }
            val out: T = result
            this.handler.post({ done(out) })
        }, label)
        if (!FireStart.go(job)) {
            this.handler.post({ done(failed) })
        }
    }
    // Doar pe firul saveWork. Un fișier care există, dar nu poate fi citit (IOException), oprește
    // operația, ca o salvare să nu scrie peste toate playlisturile. Un fișier cu JSON stricat (scris pe
    // jumătate când redenumirea a eșuat și s-a scris direct, card de memorie sau f2fs deteriorat după o
    // oprire bruscă) se pune deoparte ca playlists.json.bad, ca la queue.json: înainte, următoarea salvare
    // scria peste el doar playlistul nou, iar celelalte se pierdeau fără urmă. Dacă nu poate fi pus
    // deoparte, operația se oprește (valoarea de eșec), fără să scrie peste el.
    private fun readLists(): JSONObject {
        var fromFile: String? = this.readBig(BigLists.PLAYLISTS)
        var raw: String? = BigLists.pick(fromFile, { this.listString(BigLists.LISTS_KEY) })
        try {
            return JSONObject(raw ?: "{}")
        } catch (ignored: org.json.JSONException) {
            if (BigLists.setAside(fromFile != null) && !this.setAsideBig(BigLists.PLAYLISTS)) {
                throw java.io.IOException(BigLists.PLAYLISTS)
            }
            return JSONObject()
        }
    }
    // Redenumește fișierul stricat din files/lists/ în <nume>.bad (exclus din backup, ca tot dosarul).
    private fun setAsideBig(name: String): Boolean {
        synchronized(this.bigLock) {
            try {
                var file: java.io.File = this.bigFile(name)
                var bad: java.io.File = this.bigFile(name + BigLists.BAD)
                if (bad.exists()) {
                    bad.delete()
                }
                return file.renameTo(bad) || !file.exists()
            } catch (ignored: RuntimeException) {
                return false
            }
        }
    }
    fun dedupe() {
        var i: Int = 0
        var current: Uri? = if (this.index >= 0 && this.index < this.tracks.size) this.tracks.get(this.index) else null
        var currentName: String = if (this.index >= 0 && this.index < this.names.size) this.names.get(this.index) else ""
        var nextTracks: ArrayList<Uri> = ArrayList<Uri>()
        var nextNames: ArrayList<String> = ArrayList<String>()
        var seen: HashSet<String> = HashSet<String>()
        var nextIndex: Int = -1
        for (at in this.tracks.indices) {
            var key: String = this.names.get(at).lowercase(Locale.ROOT)
            if (!seen.add(key)) {
                continue
            }
            if (current != null && this.tracks.get(at).equals(current)) {
                nextIndex = nextTracks.size
            }
            nextTracks.add(this.tracks.get(at))
            nextNames.add(this.names.get(at))
        }
        if (nextIndex < 0) {
            for (at in nextNames.indices) {
                if (nextNames.get(at).equals(currentName, ignoreCase = true)) {
                    nextIndex = at
                    break
                }
            }
        }
        this.keepEdit()
        this.tracks.clear()
        this.tracks.addAll(nextTracks)
        this.names.clear()
        this.names.addAll(nextNames)
        this.markOrder()
        if (nextIndex >= 0) {
            this.index = nextIndex
        } else if (this.index >= this.tracks.size) {
    this.index = this.tracks.size - 1
}
        this.saveQueue()
        this.emit()
    }
    fun removeAt(at: Int) {
        remove(at)
    }
    // Piesa curentă a fost scoasă din listă: se deschide cea care îi ia locul. Dacă muzica era pe pauză
    // (sau nu pornise), piesa nouă rămâne pe pauză, ca la o săritură. Înainte pornea singură pe difuzor,
    // cu telefonul în buzunar sau într-un loc liniștit, deși nimeni nu apăsase „Redă”.
    private fun openAfterRemove(at: Int) {
        if (this.isPlaying() || this.starting()) {
            this.playIndex(at, false)
            return
        }
        this.holdOpen = true
        this.fromSkip = true
        try {
            this.playIndex(at, false)
        } finally {
            this.fromSkip = false
        }
    }
    fun remove(at: Int) {
        if (at < 0 || at >= this.tracks.size) {
            return
        }
        var current: Boolean = at == this.index
        this.keepEdit()
        this.tracks.removeAt(at)
        this.names.removeAt(at)
        this.markOrder()
        if (this.tracks.isEmpty()) {
            this.index = -1
            // Deschiderea în curs vede jetonul schimbat și nu mai pornește o piesă scoasă din listă.
            ++this.playGeneration
            this.pause()
            this.releasePlayer()
        } else if (current) {
    this.openAfterRemove(Math.min(at, this.tracks.size - 1))
} else if (at < this.index) {
    --this.index
}
        this.saveQueue()
        this.emit()
    }
    fun clear() {
        this.undoTracks.clear()
        this.undoNames.clear()
        this.undoTracks.addAll(this.tracks)
        this.undoNames.addAll(this.names)
        // Deschiderea în curs (fir de deschidere, sonda AAC) vede jetonul schimbat și renunță: altfel
        // pregătea pe firul principal o piesă care nu mai e în listă (ANR posibil pe Drive sau card SD lent).
        ++this.playGeneration
        this.pause()
        this.releasePlayer()
        this.tracks.clear()
        this.names.clear()
        this.history.clear()
        this.index = -1
        this.saveQueue()
        this.emit()
    }
    fun canUndo(): Boolean {
        return !this.undoTracks.isEmpty() && this.tracks.isEmpty()
    }
    fun undoClear() {
        if (!this.canUndo()) {
            return
        }
        this.tracks.addAll(this.undoTracks)
        this.names.addAll(this.undoNames)
        this.undoTracks.clear()
        this.undoNames.clear()
        this.index = if (this.tracks.isEmpty()) -1 else 0
        this.saveQueue()
        this.emit()
    }
    private var ended: Boolean = false
    fun takeEnded(): Boolean {
        if (!this.ended) {
            return false
        }
        this.ended = false
        return true
    }
    private fun finished() {
        if (this.endConsumed) {
            return
        }
        if (this.mixHandoff) {
            this.mixHandoff = false
            return
        }
        this.endConsumed = true
        this.trackDone()
        if (this.sleepAfterTrack) {
            this.sleepAfterTrack = false
            this.syncLineEnd()
            this.pause()
            return
        }
        if (this.prefs!!.getBoolean("haltOnce", false)) {
            this.prefs!!.edit().putBoolean("haltOnce", false).apply()
            this.pause()
            return
        }
        // „Repetă piesa” reia piesa curentă și când lista are mai multe piese (înainte, doar la o singură piesă).
        if (this.repeat == 2 && this.index >= 0 && this.line != null && this.line!!.active()) {
            this.line!!.seekTo(0L)
            this.startPlayer()
            this.countStart()
            return
        }
        if (this.repeat == 2 && this.index >= 0 && this.dsd != null && this.dsd!!.active()) {
            this.dsd!!.seek(0)
            this.countStart()
            return
        }
        if (this.repeat == 2 && this.index >= 0 && this.aac != null && this.aac!!.active()) {
            this.aac!!.seek(0)
            this.countStart()
            return
        }
        if (this.repeat == 2 && this.player != null && this.index >= 0) {
            this.player!!.seekTo(0)
            this.startPlayer()
            this.countStart()
            return
        }
        var next: Int = if (this.picksNext()) this.following(this.repeat == 1) else NativeCore.after(this.index, this.tracks.size, if (this.repeat == 1) 1 else 0)
        this.fromZero = true
        if (this.mixing && this.mixPlayer != null) {
            this.finishWaiting = true
            return
        }
        // Sursa piesei următoare încă se deschide (ex. Google Drive lent): renunțăm la trecerea lină
        // și mergem mai departe normal, ca redarea să nu rămână oprită până răspunde sursa.
        if (this.mixing) {
            this.cancelMix(false)
        }
        if (next < 0) {
            var end: Int = EndQueue.action(this.prefs!!.getBoolean(PrefKeys.END_AGAIN, false), this.prefs!!.getBoolean(PrefKeys.END_REWIND, false), this.tracks.size)
            if (this.prefs!!.getBoolean(PrefKeys.END_NOTE, false)) {
                this.ended = true
            }
            if (end == EndQueue.AGAIN) {
                this.playIndex(0, false)
                return
            }
            this.pause()
            if (end == EndQueue.REWIND) {
                // Motorul rămânea pe ultima piesă: „Redă” nu pornea nimic (ExoPlayer) sau pornea ultima
                // piesă sub titlul primei (MediaPlayer). Îl eliberăm, ca „Redă” să deschidă chiar piesa 1.
                this.releasePlayer()
                this.stopLine()
                this.index = 0
                this.emit()
            }
        } else if (this.prefs!!.getBoolean("gap", false)) {
    var ticket: Int = ++this.gapTicket
    var at: Int = next
    this.handler.postDelayed({ 
    if (ticket == this.gapTicket) {
        this.playIndex(at, true)
    }
}, 1000L)
} else {
    this.playIndex(next, true)
}
    }
    private fun advanceIfEnded() {
        if (this.line != null && this.line!!.active()) {
            return
        }
        var duration: Int = this.duration()
        var pos: Int = this.position()
        if (duration > 2000 && pos > 800 && pos < duration - 800) {
            this.endConsumed = false
        }
        if (this.endConsumed || this.loading || this.repeat == 2 || this.tracks.size < 2 || this.index < 0) {
            if (pos >= 0) {
                this.lastPos = pos
            }
            return
        }
        var atEnd: Boolean = duration > 2000 && pos >= duration - 400
        var restarted: Boolean = duration > 2000 && this.lastPos > duration - 2000 && this.lastPos > 2000 && pos >= 0 && pos < 800
        if (pos >= 0) {
            this.lastPos = pos
        }
        if (atEnd || restarted) {
            this.finished()
        }
    }
    private fun following(wrap: Boolean): Int {
        var next: Int = 0
        var total: Int = this.tracks.size
        if (total == 0) {
            return -1
        }
        var favoritesOnly: Boolean = this.prefs!!.getBoolean("favNext", false)
        if (!favoritesOnly) {
            if (this.shuffle && total > 1) {
                var next2: Int = this.random.nextInt(total)
                if (next2 == this.index) {
                    next2 = (next2 + 1) % total
                }
                return next2
            }
            var next3: Int = this.index + 1
            if (next3 < total) {
                return next3
            }
            return if (wrap) 0 else -1
        }
        if (this.shuffle && total > 1) {
            var pool: ArrayList<Int> = ArrayList<Int>()
            for (i in 0 until total) {
                if (i == this.index || !this.isFavoriteAt(i)) {
                    continue
                }
                pool.add(i)
            }
            if (!pool.isEmpty()) {
                return pool.get(this.random.nextInt(pool.size)) as Int
            }
        }
        for (step in 1..total) {
            var next4: Int = this.index + step
            if (next4 >= total) {
                if (!wrap) {
                    return -1
                }
                next4 %= total
            }
            if (next4 == this.index) {
                break
            }
            if (!this.isFavoriteAt(next4)) {
                continue
            }
            return next4
        }
        if (this.shuffle && total > 1) {
            next = this.random.nextInt(total)
            if (next == this.index) {
                next = (next + 1) % total
            }
            return next
        }
        next = this.index + 1
        if (next < total) {
            return next
        }
        return if (wrap) 0 else -1
    }
    private fun applySpeed() {
        if (this.line != null && this.line!!.active()) {
            this.line!!.speed(this.speed)
            return
        }
        if (this.player == null || Build.VERSION.SDK_INT < 23) {
            return
        }
        try {
            this.player!!.setPlaybackParams(this.player!!.getPlaybackParams().setSpeed(this.speed))
        } catch (refused: RuntimeException) {
            // IllegalStateException în stare greșită; IllegalArgumentException când ieșirea audio
            // (DAC USB, Hi-Res direct pe unele Samsung/Xiaomi) refuză viteza. Piesa merge mai departe la 1x.
        }
    }
    fun lowCapture(on: Boolean) {
        if (this.lowCapture == on) {
            return
        }
        this.lowCapture = on
        if (this.visualizer != null && (this.showVisuals || this.hearProbe())) {
            this.attachVisualizer()
        }
    }
    fun visuals(on: Boolean) {
        this.showVisuals = on
        if ((on || this.hearProbe()) && this.isPlaying()) {
            this.attachVisualizer()
        } else {
            this.releaseVisualizer()
        }
    }
    fun setProbe() {
        this.refreshProbeFlags()
        if ((this.showVisuals || this.hearProbe()) && this.isPlaying()) {
            this.attachVisualizer()
        } else if (!this.showVisuals) {
    this.releaseVisualizer()
}
        if (!this.hearProbe()) {
            this.probeDb = -100
            this.probeHz = 0
            this.probeLow = 0
            this.probeMid = 0
            this.probeHigh = 0
            this.probeCenter = 0
        }
    }
    private fun refreshProbeFlags() {
        this.probeOn = this.prefs!!.getBoolean("probe", false)
        this.spectrumOn = this.prefs!!.getBoolean("spectrum", false)
    }
    private fun hearProbe(): Boolean {
        return this.probeOn || this.spectrumOn
    }
    fun probeDb(): Int {
        return this.probeDb
    }
    fun probeHz(): Int {
        return this.probeHz
    }
    fun probeLow(): Int {
        return this.probeLow
    }
    fun probeMid(): Int {
        return this.probeMid
    }
    fun probeHigh(): Int {
        return this.probeHigh
    }
    fun probeCenter(): Int {
        return this.probeCenter
    }
    fun eqOn(): Boolean {
        return this.eqOn
    }
    fun eqMissing(): Boolean {
        return this.eqMissing
    }
    fun preset(): String {
        return this.presetId
    }
    fun bandCount(): Int {
        try {
            return if (this.equalizer == null) 0 else (this.equalizer!!.getNumberOfBands()).toInt()
        } catch (ignored: RuntimeException) {
            return 0
        }
    }
    fun bandLabel(band: Int): String {
        try {
            if (this.equalizer == null || band < 0 || band >= this.equalizer!!.getNumberOfBands()) {
                return ""
            }
            var hz: Int = this.equalizer!!.getCenterFreq((band).toShort()) / 1000
            if (hz >= 1000) {
                return (hz / 1000).toString() + " kHz"
            }
            return (hz).toString() + " Hz"
        } catch (ignored: RuntimeException) {
            return ""
        }
    }
    fun bandProgress(band: Int): Int {
        try {
            if (this.equalizer == null) {
                return 50
            }
            var range: ShortArray = this.equalizer!!.getBandLevelRange()
            var level: Short = this.equalizer!!.getBandLevel((band).toShort())
            if (range.size < 2 || range[1] == range[0]) {
                return 50
            }
            return Math.max(0, Math.min(100, Math.round(((level - range[0])).toFloat() * 100.0f / ((range[1] - range[0])).toFloat())))
        } catch (ignored: RuntimeException) {
            return 50
        }
    }
    fun setBand(band: Int, progress: Int) {
        if (this.equalizer == null) {
            return
        }
        this.presetId = "manual"
        this.prefs!!.edit().putString("preset", this.presetId).apply()
        try {
            var range: ShortArray = this.equalizer!!.getBandLevelRange()
            var level: Short = (((range[0]).toFloat() + ((range[1] - range[0])).toFloat() * ((progress).toFloat() / 100.0f))).toInt().toShort()
            this.equalizer!!.setBandLevel((band).toShort(), level)
            this.saveBands()
        } catch (runtimeException: RuntimeException) {
        }
    }
    fun setEq(on: Boolean) {
        this.eqOn = on
        this.prefs!!.edit().putBoolean("eq", on).apply()
        if (this.effectSession() != 0) {
            this.applyEffects()
        }
    }
    fun resetEq() {
        this.eqOn = false
        this.presetId = "flat"
        this.bassLevel = 0
        this.spaceLevel = 0
        this.reverbPreset = 0
        this.prefs!!.edit().putBoolean("eq", false).putString("preset", "flat").putString("bands", "").putInt("bass", 0).putInt("space", 0).putInt("reverb", 0).apply()
        this.releaseEffects()
        this.applyLoudness()
    }
    fun setPreset(id: String?) {
        this.presetId = if (id == null) "flat" else id
        this.prefs!!.edit().putString("preset", this.presetId).apply()
        if (this.eqOn && this.effectSession() != 0) {
            this.applyEffects()
        }
    }
    fun bass(): Int {
        return this.bassLevel / 10
    }
    fun setBass(percent: Int) {
        this.bassLevel = Math.max(0, Math.min(100, percent)) * 10
        this.prefs!!.edit().putInt("bass", this.bassLevel).apply()
        if (this.bassBoost != null) {
            try {
                if (this.bassBoost!!.getStrengthSupported()) {
                    this.bassBoost!!.setStrength((this.bassLevel).toShort())
                }
                this.bassBoost!!.setEnabled(this.eqOn && this.bassLevel > 0)
            } catch (runtimeException: RuntimeException) {
            }
        } else if (this.eqOn && !this.eqBlocked()) {
            // Basul pornit de la 0: efectul nu exista încă, îl creăm acum, nu abia la piesa următoare.
            this.attachBass(this.effectSession())
        }
    }
    fun space(): Int {
        return this.spaceLevel / 10
    }
    fun setSpace(percent: Int) {
        this.spaceLevel = Math.max(0, Math.min(100, percent)) * 10
        this.prefs!!.edit().putInt("space", this.spaceLevel).apply()
        if (this.virtualizer != null) {
            try {
                if (this.virtualizer!!.getStrengthSupported()) {
                    this.virtualizer!!.setStrength((this.spaceLevel).toShort())
                }
                this.virtualizer!!.setEnabled(this.eqOn && this.spaceLevel > 0)
            } catch (runtimeException: RuntimeException) {
            }
        } else if (this.eqOn && !this.eqBlocked()) {
            // Spațiul pornit de la 0: efectul nu exista încă, îl creăm acum, nu abia la piesa următoare.
            this.attachSpace(this.effectSession())
        }
    }
    fun reverb(): Int {
        return this.reverbPreset
    }
    fun setReverb(preset: Int) {
        this.reverbPreset = preset
        this.prefs!!.edit().putInt("reverb", preset).apply()
        if (this.effectSession() != 0) {
            this.applyEffects()
        }
    }
    private fun onFocus(change: Int) {
        // Paza de la pornire ignoră doar pierderile scurte (unele telefoane le trimit fals chiar la
        // pornirea piesei). O pierdere definitivă (altă aplicație pornește un video sau muzică) nu mai
        // e ignorată: după ea sistemul nu mai trimite nimic și ambele aplicații cântau deodată.
        // Ceasul de la pornirea telefonului nu sare la schimbarea orei.
        if (change != FocusRule.GAIN && change != FocusRule.LOSS && android.os.SystemClock.elapsedRealtime() - this.startedAt < 1200L) {
            return
        }
        if (change == FocusRule.GAIN) {
            this.duck = 1.0f
            this.pushVolume()
            var wanted: Boolean = this.resumeAfterFocus
            this.resumeAfterFocus = false
            if (FocusRule.resume(change, wanted, this.prefs!!.getBoolean("noResume", false), this.isPlaying())) {
                this.resumeEngine()
            }
        } else if (change == FocusRule.LOSS) {
    this.resumeAfterFocus = false
    this.duck = 1.0f
    // Și piesa care încă se deschide: altfel pornea peste aplicația care a luat sunetul.
    if (this.isPlaying() || this.starting() || this.stillPreparing()) {
        this.pause()
    }
} else if (change == FocusRule.LOSS_TRANSIENT) {
    // Apel, alarmă sau asistent vocal: oprim sunetul, dar păstrăm focusul și notificarea,
    // ca sistemul să ne anunțe când se termină întreruperea și să putem relua piesa.
    if (this.isPlaying() || this.starting() || this.stillPreparing()) {
        this.resumeAfterFocus = true
        // Piesa care încă se deschide rămâne pe pauză până se termină apelul (nu pornește peste el).
        this.holdOpen = true
        this.halt()
        this.show(this.title())
        this.emit()
    }
} else if (change == FocusRule.LOSS_DUCK) {
    if (this.prefs!!.getBoolean("noDuck", false)) {
        return
    }
    this.duck = 0.3f
    this.pushVolume()
}
    }
    private fun pushVolume() {
        if (this.mixing) {
            return
        }
        if (this.dsd != null && this.dsd!!.active()) {
            this.ears(this.sleepGain)
            this.dsd!!.volume(this.mixEars[0], this.mixEars[1])
            return
        }
        if (this.aac != null && this.aac!!.active()) {
            this.ears(this.sleepGain)
            this.aac!!.volume(this.mixEars[0], this.mixEars[1])
            return
        }
        if (this.line != null && this.line!!.active()) {
            if (this.line!!.blending()) {
                return
            }
            this.ears(this.sleepGain)
            this.line!!.volume((this.mixEars[0] + this.mixEars[1]) / 2f)
            return
        }
        if (this.player == null) {
            return
        }
        this.pushVolumeScaled(this.player, this.sleepGain)
    }
    private fun ears(sleep: Float) {
        var mono: Boolean = this.prefs != null && this.prefs!!.getBoolean(PrefKeys.MONO, false)
        NativePcm.write(this.volume, this.duck, sleep * this.fadeGain, this.balance, mono, this.mixEars)
    }
    private fun pushVolumeScaled(target: MediaPlayer?, gain: Float) {
        if (target == null) {
            return
        }
        this.ears(gain)
        target.setVolume(this.mixEars[0], this.mixEars[1])
    }
    private fun maybeMix() {
        if (!this.isPlaying() || this.fadeRunning) {
            return
        }
        if (this.sleepAfterTrack || this.prefs!!.getBoolean("haltOnce", false) || this.prefs!!.getBoolean("gap", false)) {
            // „Oprește după piesa curentă” sau temporizatorul care termină piesa: fără trecere lină
            // în piesa următoare, ca oprirea să se facă la capătul piesei, pe orice motor. La fel pentru
            // „O secundă între piese”: înainte trecerea lină (pornită implicit) o acoperea și pauza nu apărea.
            return
        }
        if (this.aac != null && this.aac!!.active()) {
            return
        }
        if (this.dsd != null && this.dsd!!.active()) {
            return
        }
        if (this.line != null && this.line!!.active()) {
            if (this.line!!.blending()) {
                return
            }
            var window: Int = this.mixWindow()
            var duration: Int = this.duration()
            var left: Int = duration - this.position()
            if (duration < window + 2000 || !NativeCore.mixStart(left, window)) {
                return
            }
            var next: Int = if (this.repeat != 2 && this.picksNext()) this.following(this.repeat == 1) else NativeCore.mixNext(this.index, this.tracks.size, this.repeat)
            if (next < 0) {
                return
            }
            this.ears(this.sleepGain)
            var gain: Float = (this.mixEars[0] + this.mixEars[1]) / 2f
            this.line!!.blend(next, window, gain, { this.handler.post({ 
    // Trecerea lină s-a încheiat: piesa veche s-a terminat, cea nouă a început.
    this.lineEndSeen = false
    this.lineCheckAt = -1
    this.trackDone()
    if (this.index >= 0 && this.index != next) {
        this.history.add(this.index)
        if (this.history.size > 40) {
            this.history.removeAt(0)
        }
    }
    this.countStart()
    this.index = next
    this.lastPos = -1
    this.broken = 0
    // Ca la trecerea fără amestec (onLineMove): notele și bucla A-B sunt ale piesei noi.
    this.lineNotes()
    this.loadLoop()
    this.saveQueue()
    this.show(this.title())
    this.emit()
}) })
            return
        }
        if (this.mixing || this.repeat == 2 || this.player == null) {
            return
        }
        var duration: Int = this.duration()
        var left: Int = duration - this.position()
        if (duration < 8000 || left > 2200 || left < 500) {
            return
        }
        var next: Int = this.following(this.repeat == 1)
        if (next < 0 || next == this.index) {
            return
        }
        this.beginMix(next)
    }
    private fun mixWindow(): Int {
        var sec: Int = if (this.prefs == null) 6 else this.prefs!!.getInt("mixSec", 6)
        if (sec < 3) {
            sec = 3
        }
        if (sec > 12) {
            sec = 12
        }
        return sec * 1000
    }
    // Deschide sursa piesei următoare pe un fir de fundal: pe Google Drive, cardul SD sau un stick USB
    // openFileDescriptor poate dura secunde, iar pe firul principal ar produce „Aplicația nu răspunde”.
    private fun beginMix(next: Int) {
        if (next < 0 || next >= this.tracks.size) {
            return
        }
        this.mixing = true
        var token: Int = ++this.mixToken
        var uri: Uri = this.tracks.get(next)
        this.mixKey = uri.toString()
        var open: Thread = Thread({ 
    drops.settle(DROP_WAIT_MS)
    var fd: ParcelFileDescriptor? = null
    var length: Long = -1L
    try {
        fd = this@PlaybackService.getContentResolver().openFileDescriptor(uri, "r")
        if (fd != null) {
            length = fd.getStatSize()
        }
    } catch (ignored: Throwable) {
        closeLoose(fd)
        fd = null
    }
    var opened: ParcelFileDescriptor? = fd
    var size: Long = length
    if (!this@PlaybackService.handler.post({ this@PlaybackService.mixOpened(token, next, opened, size) })) {
        closeLoose(opened)
    }
}, "halovyn-mix")
        open.setDaemon(true)
        try {
            open.start()
        } catch (failed: Throwable) {
            this.cancelMix(true)
        }
    }
    private fun mixOpened(token: Int, next: Int, fd: ParcelFileDescriptor?, length: Long) {
        if (token != this.mixToken) {
            closeLoose(fd)
            return
        }
        if (fd == null || this.player == null) {
            closeLoose(fd)
            this.cancelMix(true)
            return
        }
        var incoming: MediaPlayer? = null
        try {
            incoming = MediaPlayer()
            incoming.setAudioAttributes(this.music())
            if (length > 0L) {
                incoming.setDataSource(fd.getFileDescriptor(), 0, length)
            } else {
                incoming.setDataSource(fd.getFileDescriptor())
            }
            var ready: MediaPlayer = incoming
            ready.setOnPreparedListener({ mp -> this.handler.post({ this.rampMix(token, next, mp) }) })
            ready.setOnErrorListener({ mp, what, extra -> 
    this.handler.post({ 
    if (token == this.mixToken) {
        this.cancelMix(true)
    }
})
    return@setOnErrorListener true
})
            this.mixPlayer = ready
            this.mixFd = fd
            ready.prepareAsync()
        } catch (ignored: Exception) {
            if (this.mixPlayer === incoming) {
                this.mixPlayer = null
                this.mixFd = null
            }
            if (incoming != null) {
                try {
                    incoming.release()
                } catch (runtimeException: RuntimeException) {
                }
            }
            closeLoose(fd)
            this.cancelMix(true)
        }
    }
    private fun rampMix(token: Int, next: Int, incoming: MediaPlayer) {
        if (token != this.mixToken || this.player == null) {
            this.cancelMix(true)
            return
        }
        try {
            incoming.start()
        } catch (ignored: IllegalStateException) {
            this.cancelMix(true)
            return
        }
        this.rampStep(token, next, incoming, 0)
    }
    private fun rampStep(token: Int, next: Int, incoming: MediaPlayer, step: Int) {
        if (token != this.mixToken || this.player == null || incoming !== this.mixPlayer) {
            this.cancelMix(true)
            return
        }
        var t: Float = (step).toFloat() / 8.0f
        this.pushVolumeScaled(this.player, (Math.cos((t).toDouble() * Math.PI / 2.0)).toFloat())
        this.pushVolumeScaled(incoming, (Math.sin((t).toDouble() * Math.PI / 2.0)).toFloat())
        if (step >= 8) {
            this.finishMix(token, next, incoming)
            return
        }
        this.handler.postDelayed({ this.rampStep(token, next, incoming, step + 1) }, 120L)
    }
    private fun finishMix(token: Int, planned: Int, incoming: MediaPlayer) {
        if (token != this.mixToken || incoming !== this.mixPlayer) {
            return
        }
        // Lista s-a putut schimba cât piesa se deschidea și se amesteca (ștergere, mutare, sortare,
        // amestecare): luăm locul actual al piesei, nu indicele de la început. Dacă piesa a fost scoasă
        // din listă, renunțăm la trecere și piesa curentă se termină normal. Înainte, titlul, notificarea
        // și favoritele puteau arăta altă piesă decât cea care cânta, iar indicele putea ieși din listă.
        var keyList: ArrayList<String> = ArrayList<String>(this.tracks.size)
        for (i in 0 until this.tracks.size) {
            keyList.add(this.tracks.get(i).toString())
        }
        var next: Int = PickNext.locate(keyList, planned, this.mixKey)
        if (next < 0) {
            this.cancelMix(true)
            return
        }
        var old: MediaPlayer? = this.player
        var opened: ParcelFileDescriptor? = this.mixFd
        this.mixPlayer = null
        this.mixFd = null
        this.mixing = false
        this.player = incoming
        this.closeSource()
        this.sourceFd = opened
        if (this.index >= 0 && next != this.index) {
            this.history.add(this.index)
            if (this.history.size > 40) {
                this.history.removeAt(0)
            }
        }
        this.index = next
        this.restored = false
        this.outroSent = false
        this.aacTried = false
        this.loadLoop()
        incoming.setOnCompletionListener({ mp -> this.handler.post({ 
    if (mp === this.player) {
        this.finished()
    }
}) })
        incoming.setOnErrorListener({ mp, what, extra -> 
    this.handler.post({ 
    if (mp !== this.player) {
        return@post
    }
    if (this.sourceMiss < 1 && (extra == 0 || what == MediaPlayer.MEDIA_ERROR_UNKNOWN)) {
        this.sourceMiss++
        this.playIndex(this.index, false)
        return@post
    }
    this.sourceMiss = 0
    this.pendingCode = if (extra == MediaPlayer.MEDIA_ERROR_IO) "gone" else "decode"
    this.pendingDetail = "MediaPlayer extra=" + (extra).toString()
    this.skipBroken()
})
    return@setOnErrorListener true
})
        this.mixHandoff = true
        this.handler.post({ 
    this.mixHandoff = false
})
        dropLater(old, false)
        if (this.speed != 1.0f) {
            this.applySpeed()
        }
        this.applyEffects()
        if (this.showVisuals || this.hearProbe()) {
            this.attachVisualizer()
        }
        this.pushVolume()
        this.show(this.title())
        this.emit()
    }
    private fun cancelMix(restore: Boolean) {
        var ended: Boolean = this.finishWaiting
        this.finishWaiting = false
        ++this.mixToken
        this.mixing = false
        var extra: MediaPlayer? = this.mixPlayer
        this.mixPlayer = null
        dropLater(extra, false)
        if (this.mixFd != null) {
            try {
                this.mixFd!!.close()
            } catch (exception: Exception) {
            }
            this.mixFd = null
        }
        if (restore) {
            this.pushVolume()
        }
        if (ended && restore) {
            this.handler.post(this::finished)
        }
    }
    fun effects() {
        if (this.effectSession() != 0) {
            this.applyEffects()
        }
    }
    // Sesiunea audio pe care se atașează efectele: MediaPlayer (DSD și redarea clasică)
    // sau ExoPlayer (LinePlay), folosit pentru majoritatea pieselor.
    private fun effectSession(): Int {
        try {
            if (this.player != null) {
                return this.player!!.getAudioSessionId()
            }
            if (this.line != null) {
                return this.line!!.session()
            }
        } catch (ignored: RuntimeException) {
        }
        return 0
    }
    private fun applyEffects() {
        this.releaseEffects()
        if (this.effectSession() == 0) {
            return
        }
        this.applyLoudness()
        if (!this.eqOn) {
            return
        }
        if (this.eqBlocked()) {
            return
        }
        var session: Int = this.effectSession()
        // Egalizatorul e efectul de bază: doar lipsa lui înseamnă „egalizator indisponibil”.
        try {
            this.equalizer = Equalizer(0, session)
            this.equalizer!!.setEnabled(true)
            this.paintPreset()
            this.eqMissing = false
        } catch (ignored: RuntimeException) {
            this.eqMissing = true
            this.releaseEffect(this.equalizer)
            this.equalizer = null
        }
        // Basul, spațiul și reverbul sunt opționale și lipsesc pe multe telefoane (Android Go,
        // Tecno/Infinix/itel, unele ROM-uri Samsung/Xiaomi fără DSP). Fiecare se pornește separat,
        // ca lipsa unuia să nu oprească egalizatorul și celelalte efecte.
        this.attachBass(session)
        this.attachSpace(session)
        this.attachReverb(session)
    }
    private fun attachBass(session: Int) {
        if (this.bassBoost != null || this.bassLevel <= 0 || session == 0) {
            return
        }
        try {
            this.bassBoost = BassBoost(0, session)
            if (this.bassBoost!!.getStrengthSupported()) {
                this.bassBoost!!.setStrength((this.bassLevel).toShort())
            }
            this.bassBoost!!.setEnabled(true)
        } catch (ignored: RuntimeException) {
            this.releaseEffect(this.bassBoost)
            this.bassBoost = null
        }
    }
    private fun attachSpace(session: Int) {
        if (this.virtualizer != null || this.spaceLevel <= 0 || session == 0) {
            return
        }
        try {
            this.virtualizer = Virtualizer(0, session)
            if (this.virtualizer!!.getStrengthSupported()) {
                this.virtualizer!!.setStrength((this.spaceLevel).toShort())
            }
            this.virtualizer!!.setEnabled(true)
        } catch (ignored: RuntimeException) {
            this.releaseEffect(this.virtualizer)
            this.virtualizer = null
        }
    }
    private fun attachReverb(session: Int) {
        if (this.reverb != null || (this.reverbPreset).toInt() == 0 || session == 0) {
            return
        }
        try {
            this.reverb = PresetReverb(0, session)
            this.reverb!!.setPreset(this.reverbPreset.toShort())
            this.reverb!!.setEnabled(true)
            if (this.player != null) {
                this.player!!.attachAuxEffect(this.reverb!!.getId())
                this.player!!.setAuxEffectSendLevel(1.0f)
            } else if (this.line != null) {
                this.line!!.auxEffect(this.reverb!!.getId(), 1.0f)
            }
        } catch (ignored: RuntimeException) {
            // Playerul în altă stare (IllegalStateException) sau reverb nesuportat: scoatem doar reverbul.
            if (this.player != null) {
                try {
                    this.player!!.setAuxEffectSendLevel(0.0f)
                } catch (again: RuntimeException) {
                }
            }
            if (this.line != null) {
                try {
                    this.line!!.auxEffect(0, 0f)
                } catch (again: RuntimeException) {
                }
            }
            this.releaseEffect(this.reverb)
            this.reverb = null
        }
    }
    // Egalizatorul e oprit singur pe ieșirile cu fir când utilizatorul a ales asta.
    private fun eqBlocked(): Boolean {
        return this.prefs!!.getBoolean("eqWire", false) && this.routeRank > 0 && this.routeRank <= 10
    }
    private fun applyLoudness() {
        this.releaseEffect(this.loudness)
        this.loudness = null
        var session: Int = this.effectSession()
        if (session == 0 || !this.prefs!!.getBoolean("loud", false)) {
            return
        }
        try {
            var effect: LoudnessEnhancer = LoudnessEnhancer(session)
            effect.setTargetGain(this.prefs!!.getInt("loudMb", AudioChain.millibels(1)))
            effect.setEnabled(true)
            this.loudness = effect
        } catch (ignored: RuntimeException) {
            this.loudness = null
        }
    }
    fun setLoud(on: Boolean, choice: Int) {
        this.prefs!!.edit().putBoolean("loud", on).putInt("loudMb", AudioChain.millibels(choice)).apply()
        if (this.effectSession() != 0) {
            this.applyLoudness()
        }
    }
    fun loudOn(): Boolean {
        return this.prefs!!.getBoolean("loud", false)
    }
    private fun paintPreset() {
        if (this.equalizer == null) {
            return
        }
        if ("manual".equals(this.presetId)) {
            this.restoreBands()
            return
        }
        var curve: ShortArray = this.curve(this.presetId)
        var bands: Short = this.equalizer!!.getNumberOfBands()
        var range: ShortArray = this.equalizer!!.getBandLevelRange()
        var i: Short = (0).toShort()
        while (i < bands) {
            var from: Int = Math.min(curve.size - 1, (i).toInt() * curve.size / Math.max(1, (bands).toInt()))
            var level: Short = curve[from]
            if (level < range[0]) {
                level = range[0]
            }
            if (level > range[1]) {
                level = range[1]
            }
            this.equalizer!!.setBandLevel(i, level)
            i = (((i).toInt() + 1)).toShort()
        }
    }
    private fun saveBands() {
        if (this.equalizer == null) {
            return
        }
        var saved: StringBuilder = StringBuilder()
        var count: Short = this.equalizer!!.getNumberOfBands()
        var i: Short = (0).toShort()
        while (i < count) {
            if ((i).toInt() > 0) {
                saved.append(',')
            }
            saved.append(this.equalizer!!.getBandLevel(i))
            i = (((i).toInt() + 1)).toShort()
        }
        this.prefs!!.edit().putString("bands", saved.toString()).apply()
    }
    fun keepCurve(): Boolean {
        val saved = this.prefs!!.getString("bands", "")
        if (saved.isNullOrEmpty()) {
            return false
        }
        this.prefs!!.edit().putString("curve", saved).apply()
        return true
    }
    fun loadCurve(): Boolean {
        val saved = this.prefs!!.getString("curve", "")
        if (saved.isNullOrEmpty()) {
            return false
        }
        this.prefs!!.edit().putString("bands", saved).apply()
        if (this.equalizer != null) {
            try {
                this.restoreBands()
            } catch (ignored: RuntimeException) {
            }
        }
        return true
    }
    // Întoarce numărul de semne șterse sau -1 când lista nu e citită încă (interfața arată „Se încarcă”).
    fun trimMarks(): Int {
        var saved: SharedPreferences = this.prefs ?: return -1
        if (!this.queueReady || this.restoreFailed) {
            // Lista nu e citită încă (sau citirea a eșuat): am șterge pozițiile, semnele și buclele
            // tuturor pieselor din lista salvată.
            return -1
        }
        var live: HashSet<String> = HashSet<String>(this.tracks.size + this.undoTracks.size)
        for (uri in this.tracks) {
            live.add(uri.toString())
        }
        for (uri in this.undoTracks) {
            live.add(uri.toString())
        }
        var drop: kotlin.collections.List<String> = PlaceTrim.stale(saved.getAll().keys, live)
        if (!drop.isEmpty()) {
            var edit: SharedPreferences.Editor = saved.edit()
            for (key in drop) {
                edit.remove(key)
            }
            edit.apply()
        }
        return drop.size
    }
    private fun restoreBands() {
        if (this.equalizer == null) {
            return
        }
        val saved = this.prefs!!.getString("bands", "")
        if (saved.isNullOrEmpty()) {
            return
        }
        val parts = saved.split(",").toTypedArray()
        var range: ShortArray = this.equalizer!!.getBandLevelRange()
        var count: Short = this.equalizer!!.getNumberOfBands()
        var i: Short = (0).toShort()
        while (i < count && (i).toInt() < parts.size) {
            try {
                var level: Short = java.lang.Short.parseShort(parts[i.toInt()])
                if (level < range[0]) {
                    level = range[0]
                }
                if (level > range[1]) {
                    level = range[1]
                }
                this.equalizer!!.setBandLevel(i, level)
            } catch (numberFormatException: NumberFormatException) {
            }
            i = (((i).toInt() + 1)).toShort()
        }
    }
    private fun curve(id: String): ShortArray {
        if ("pop".equals(id)) {
            return shortArrayOf((-100).toShort(), (200).toShort(), (400).toShort(), (200).toShort(), (-100).toShort())
        }
        if ("rock".equals(id)) {
            return shortArrayOf((400).toShort(), (200).toShort(), (-100).toShort(), (200).toShort(), (500).toShort())
        }
        if ("jazz".equals(id)) {
            return shortArrayOf((300).toShort(), (150).toShort(), (-100).toShort(), (200).toShort(), (350).toShort())
        }
        if ("dance".equals(id)) {
            return shortArrayOf((500).toShort(), (300).toShort(), (0).toShort(), (200).toShort(), (100).toShort())
        }
        if ("vocal".equals(id)) {
            return shortArrayOf((-200).toShort(), (100).toShort(), (450).toShort(), (300).toShort(), (-100).toShort())
        }
        if ("classic".equals(id)) {
            return shortArrayOf((400).toShort(), (200).toShort(), (0).toShort(), (200).toShort(), (400).toShort())
        }
        if ("bass".equals(id)) {
            return shortArrayOf((600).toShort(), (400).toShort(), (100).toShort(), (0).toShort(), (-100).toShort())
        }
        if ("treble".equals(id)) {
            return shortArrayOf((-100).toShort(), (0).toShort(), (100).toShort(), (400).toShort(), (600).toShort())
        }
        return shortArrayOf((0).toShort(), (0).toShort(), (0).toShort(), (0).toShort(), (0).toShort())
    }
    private fun releaseEffects() {
        if (this.player != null) {
            try {
                this.player!!.setAuxEffectSendLevel(0.0f)
            } catch (runtimeException: RuntimeException) {
            }
        }
        if (this.reverb != null && this.line != null) {
            this.line!!.auxEffect(0, 0f)
        }
        this.releaseEffect(this.equalizer)
        this.releaseEffect(this.bassBoost)
        this.releaseEffect(this.virtualizer)
        this.releaseEffect(this.reverb)
        this.releaseEffect(this.loudness)
        this.equalizer = null
        this.bassBoost = null
        this.virtualizer = null
        this.reverb = null
        this.loudness = null
    }
    private fun releaseEffect(effect: AudioEffect?) {
        if (effect == null) {
            return
        }
        try {
            effect.setEnabled(false)
            effect.release()
        } catch (runtimeException: RuntimeException) {
        }
    }
    private fun attachVisualizer() {
        this.releaseVisualizer()
        var session: Int = 0
        if (this.line != null && this.line!!.session() != 0) {
            session = this.line!!.session()
        } else if (this.player != null) {
    session = this.player!!.getAudioSessionId()
}
        if (session == 0 || !this.captureAllowed()) {
            return
        }
        try {
            this.visualizer = Visualizer(session)
            var range: IntArray = Visualizer.getCaptureSizeRange()
            var lean: Boolean = BatteryPace.leanCapture(this.prefs!!.getBoolean("battery", false), if (this.lowCapture) 0 else 100, false)
            this.visualizer!!.setCaptureSize(NativePace.captureSize(range[0], range[1]))
            var rate: Int = Math.max(1000, Visualizer.getMaxCaptureRate() / BatteryPace.captureDiv(lean))
            this.visualizer!!.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
    override fun onWaveFormDataCapture(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {
    }
    override fun onFftDataCapture(visualizer: Visualizer, fft: ByteArray, samplingRate: Int) {
        this@PlaybackService.readFft(fft, samplingRate)
    }
}, rate, false, true)
            if (this.visualizer!!.setEnabled(true) != 0) {
                this.releaseVisualizer()
            }
        } catch (ignored: RuntimeException) {
            this.releaseVisualizer()
        }
    }
    /**
     * Visualizer cere permisiunea de microfon (RECORD_AUDIO) pe toate versiunile de Android.
     * Fără ea, crearea lui face degeaba un apel către serverul audio de pe firul principal, care
     * eșuează mereu cu excepție (la fiecare piesă, trecere lină și revenire în aplicație). De la
     * versiunea în care microfonul nu mai e cerut la deschidere, așa e la mulți utilizatori.
     * Verificarea permisiunii e locală și ieftină, deci o facem înainte.
     */
    private fun captureAllowed(): Boolean {
        try {
            return this.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (ignored: RuntimeException) {
            return true
        }
    }
    private fun readFft(fft: ByteArray?, samplingRate: Int) {
        if (fft == null || fft.size < 4) {
            return
        }
        if (this.showVisuals) {
            var boost: Float = 0.65f + this.sensitivity * 0.95f
            var pairs: Int = fft.size / 2
            for (i in 0 until this.bands.size) {
                var start: Int = 1 + i * (pairs - 1) / this.bands.size
                var end: Int = 1 + (i + 1) * (pairs - 1) / this.bands.size
                var mag: Float = 0.0f
                var count: Int = 0
                var p: Int = start
                while (p < end && p * 2 + 1 < fft.size) {
                    var re: Float = (fft[p * 2]).toFloat()
                    var im: Float = (fft[p * 2 + 1]).toFloat()
                    mag += Math.sqrt((re * re + im * im).toDouble()).toFloat()
                    ++count
                    ++p
                }
                if (count > 0) {
                    mag /= (count).toFloat()
                }
                this.bands[i] = Math.max(0.0f, Math.min(1.0f, (Math.log1p(mag.toDouble()) / LOG96.toDouble()).toFloat() * boost))
            }
        }
        if (!this.probeOn && !this.spectrumOn) {
            return
        }
        SoundMath.fill(fft, samplingRate, this.spectrumOn, this.scratch)
        this.probeDb = this.scratch.db
        this.probeHz = this.scratch.hz
        if (this.spectrumOn) {
            this.probeLow = this.scratch.low
            this.probeMid = this.scratch.mid
            this.probeHigh = this.scratch.high
            this.probeCenter = this.scratch.center
        }
    }
    fun nextTitle(): String {
        var next: Int = 0
        if (this.tracks.size < 2 || this.index < 0 || this.index >= this.names.size) {
            return ""
        }
        if (this.shuffle) {
            return "\u0001"
        }
        if (this.prefs!!.getBoolean("favNext", false)) {
            for (step in 1..this.tracks.size) {
                var at: Int = this.index + step
                if (at >= this.tracks.size) {
                    if (this.repeat != 1) {
                        return ""
                    }
                    at %= this.tracks.size
                }
                if (at == this.index) {
                    return ""
                }
                if (!this.isFavoriteAt(at)) {
                    continue
                }
                return this.names.get(at)
            }
        }
        if ((run { next = this.index + 1; next }) >= this.tracks.size) {
            if (this.repeat != 1) {
                return ""
            }
            next = 0
        }
        if (next == this.index) {
            return ""
        }
        return this.names.get(next)
    }
    private fun remember(force: Boolean) {
        if (this.prefs!!.getBoolean("noPlace", false)) {
            return
        }
        if (this.index < 0 || this.index >= this.tracks.size) {
            return
        }
        if (!this.engineLoaded()) {
            return
        }
        var pos: Int = this.position()
        var away: Boolean = !this.showVisuals && !this.hearProbe()
        var gap: Int = PlayPace.placeGap(away)
        if (!force && this.index == this.rememberedAt && Math.abs(pos - this.remembered) < gap) {
            return
        }
        var key: String = this.tracks.get(this.index).toString()
        if (!force && key.equals(this.rememberedKey) && Math.abs(pos - this.remembered) < gap) {
            return
        }
        this.remembered = pos
        this.rememberedAt = this.index
        this.rememberedKey = key
        var edit: SharedPreferences.Editor = this.prefs!!.edit()
        if (this.duration() > 8000 && pos > 4000 && this.duration() - pos > 4000) {
            edit.putInt("pos:" + key, pos)
        } else {
            edit.remove("pos:" + key)
        }
        edit.apply()
    }
    private fun saveQueue() {
        if (!this.queueReady || this.restoreFailed) {
            // Încă citim lista salvată (sau n-am putut-o citi): o scriere acum ar înlocui-o cu una incompletă.
            return
        }
        if (this.line != null && this.line!!.active()) {
            try {
                this.line!!.sync(this.tracks, this.index, false, false)
            } catch (ignored: RuntimeException) {
            }
        }
        if (!this.tracks.isEmpty()) {
            this.undoTracks.clear()
            this.undoNames.clear()
        }
        // Pe firul principal doar copiem listele; JSON-ul și compararea se fac pe firul de scriere.
        this.queueSeq++
        var draft: QueueDraft = QueueDraft(ArrayList(this.tracks), ArrayList(this.names), this.index, this.queueSeq)
        if (!this.queueSave.offer(draft)) {
            return
        }
        try {
            this.saveWork.execute({ this.flushQueue() })
        } catch (ignored: Throwable) {
            // Serviciul se închide (RejectedExecutionException): onDestroy scrie lista sincron.
            // Sau sistemul n-a putut porni firul (OutOfMemoryError, memorie puțină): lista rămâne de
            // scris, iar următoarea salvare (sau onDestroy) o scrie.
            this.queueSave.unqueue()
        }
    }
    // Rulează pe firul saveWork (și o dată, sincron, în onDestroy).
    private fun flushQueue() {
        var draft: QueueDraft? = this.queueSave.take()
        if (draft == null) {
            return
        }
        var snap: QueueSnap
        var payload: String
        try {
            var keys: ArrayList<String> = ArrayList(draft.tracks.size)
            for (uri in draft.tracks) {
                keys.add(uri.toString())
            }
            snap = QueueSnap(keys, draft.names, draft.index, draft.seq)
            synchronized(this.queueLock) {
                if (snap.sameAs(this.writtenQueue)) {
                    return
                }
            }
            payload = snap.json()
        } catch (ignored: RuntimeException) {
            return
        } catch (ignored: OutOfMemoryError) {
            return
        }
        var written: Boolean = false
        synchronized(this.queueLock) {
            var last: QueueSnap? = this.writtenQueue
            if (last != null && last.seq > snap.seq) {
                // Între timp s-a scris o versiune mai nouă (ex. onDestroy în paralel cu firul de scriere).
                return
            }
            written = this.writeQueueFile(payload)
            if (written) {
                this.writtenQueue = snap
            }
        }
        if (written) {
            this.dropOldQueuePrefs()
        }
    }
    // Versiunile vechi țineau lista și în setări; după ce fișierul e scris o ștergem de acolo,
    // ca setările (citite la fiecare pornire) să nu mai conțină mii de adrese.
    private fun dropOldQueuePrefs() {
        var saved: SharedPreferences? = this.prefs
        if (saved == null || !(saved.contains("queue") || saved.contains("names"))) {
            return
        }
        try {
            saved.edit().remove("queue").remove("names").remove("index").apply()
        } catch (ignored: RuntimeException) {
        }
    }
    private fun syncQuiet(out: java.io.FileOutputStream) {
        // Doar pe firul de scriere: în onDestroy (firul principal) fsync pe eMMC lent ar putea ține
        // interfața sute de milisecunde; acolo datele ajung pe disc oricum, prin sistem.
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            return
        }
        try {
            out.flush()
            out.getFD().sync()
        } catch (ignored: java.io.IOException) {
            // Unele sisteme de fișiere (card SD vechi, FUSE) nu știu sync: datele rămân scrise ca înainte.
        }
    }
    private fun writeQueueFile(payload: String): Boolean {
        synchronized(this.queueLock) {
            var dir: java.io.File = this.getFilesDir()
            var tmp: java.io.File = java.io.File(dir, "queue.json.tmp")
            var file: java.io.File = java.io.File(dir, "queue.json")
            try {
                var raw: ByteArray = payload.toByteArray(java.nio.charset.StandardCharsets.UTF_8)
                if (!QueueFile.fits(raw.size)) {
                    // O listă prea mare n-ar mai putea fi citită la pornire: păstrăm ultima listă care încape.
                    return false
                }
                // Conținutul ajunge pe disc înaintea redenumirii: altfel, la o oprire bruscă a telefonului
                // (baterie descărcată, repornire a nucleului), pe f2fs (Samsung, Xiaomi, OPPO, vivo)
                // queue.json putea rămâne gol și lista de redare se pierdea.
                java.io.FileOutputStream(tmp, false).use { out ->
                        out.write(raw)
                        syncQuiet(out)
                }
                if (!tmp.renameTo(file)) {
                    java.io.FileOutputStream(file, false).use { out ->
                            out.write(raw)
                            syncQuiet(out)
                    }
                    if (tmp.exists() && !tmp.delete()) {
                        tmp.deleteOnExit()
                    }
                }
                return true
            } catch (ignored: Exception) {
                if (tmp.exists() && !tmp.delete()) {
                    tmp.deleteOnExit()
                }
                return false
            } catch (ignored: OutOfMemoryError) {
                return false
            }
        }
    }
    // disk: conținutul exact al queue.json din care s-a citit lista (null pentru lista veche din setări
    // sau după filtrarea unei restaurări din backup), ca aceeași listă să nu fie rescrisă la pornire.
    private class SavedQueue(val tracks: ArrayList<Uri>, val names: ArrayList<String>, val index: Int, val disk: QueueSnap? = null)
    private class QueueDraft(val tracks: ArrayList<Uri>, val names: ArrayList<String>, val index: Int, val seq: Long)
    // Citirea listei salvate (fișier + nume lipsă din MediaStore / Google Drive / card SD) rula pe firul
    // principal la pornire; la liste mari sau după o actualizare din Play bloca aplicația („nu răspunde”).
    // Lista salvată n-a putut fi citită la pornire (fir refuzat pe telefoanele cu memorie puțină): la
    // următoarea comandă (deschiderea aplicației, butoanele din notificare) mai încercăm o dată. Până
    // atunci schimbările listei nu se salvează, ca să nu scriem o listă incompletă peste cea de pe disc.
    private fun retryRestore() {
        if (!this.restoreFailed || this.restoreBusy || this.gone || this.unreadTries >= QueueFile.MAX_RETRIES) {
            // După câteva citiri eșuate nu mai încercăm la fiecare piesă (alocări mari pe telefoanele cu
            // memorie puțină); lista de pe disc rămâne neatinsă pentru pornirea următoare a aplicației.
            return
        }
        this.restoreTries = 0
        this.restoreLater()
    }
    private fun restoreLater() {
        if (this.restoreBusy) {
            return
        }
        try {
            this.restoreBusy = true
            this.saveWork.execute({
                // Favoritele și playlisturile ies din halovyn.xml (o singură dată, după actualizare).
                this.moveLists()
                var restored: Boolean = false
                try {
                    restored = this.cameFromBackup()
                } catch (ignored: Throwable) {
                }
                var saved: SavedQueue? = null
                var unreadable: Boolean = false
                var wroteFiltered: Boolean = false
                try {
                    saved = this.readSaved()
                    if (restored) {
                        saved = this.keepLocalOnly(saved)
                        // Lista filtrată înlocuiește pe loc lista veche (fișier .tmp, fsync și redenumire),
                        // înainte ca restaurarea să fie socotită încheiată. Înainte, queue.json se ștergea
                        // aici și lista filtrată se scria abia mai târziu, printr-un post pe firul principal:
                        // dacă sistemul oprea aplicația între timp (Xiaomi/HyperOS, Samsung, OPPO/realme,
                        // vivo, Tecno/Infinix/itel, Android Go), piesele locale restaurate se pierdeau.
                        synchronized(this.queueLock) {
                            var filtered: SavedQueue? = saved
                            if (filtered == null || filtered.tracks.isEmpty()) {
                                java.io.File(this.getFilesDir(), "queue.json").delete()
                                wroteFiltered = !java.io.File(this.getFilesDir(), "queue.json").isFile()
                            } else {
                                var keys: ArrayList<String> = ArrayList(filtered.tracks.size)
                                for (uri in filtered.tracks) {
                                    keys.add(uri.toString())
                                }
                                var snap: QueueSnap = QueueSnap.onDisk(keys, filtered.names, filtered.index)
                                if (this.writeQueueFile(snap.json())) {
                                    saved = SavedQueue(filtered.tracks, filtered.names, filtered.index, snap)
                                    wroteFiltered = true
                                } else {
                                    // Scrierea n-a reușit (memorie internă plină după o restaurare mare): ca
                                    // înainte, lista veche se șterge, iar cea filtrată o scrie saveQueue() din
                                    // applyRestored. Altfel marcajul rămânea și filtrarea se relua la fiecare
                                    // pornire, scoțând piesele adăugate între timp pe telefonul nou.
                                    java.io.File(this.getFilesDir(), "queue.json").delete()
                                    wroteFiltered = !java.io.File(this.getFilesDir(), "queue.json").isFile()
                                }
                            }
                        }
                        // Lista din setările versiunilor vechi (citită când queue.json lipsea) era nefiltrată:
                        // n-o mai lăsăm acolo, ca la pornirea următoare să nu revină adresele vechiului telefon.
                        if (wroteFiltered) {
                            this.dropOldQueuePrefs()
                        }
                    }
                } catch (ignored: QueueUnreadable) {
                    unreadable = true
                } catch (ignored: Throwable) {
                }
                // Abia acum, după ce lista filtrată a înlocuit-o pe cea veche (sau lista veche a fost
                // ștearsă), restaurarea se socotește încheiată; altfel se reîncearcă la pornirea următoare.
                if (!restored || wroteFiltered || !java.io.File(this.getFilesDir(), "queue.json").isFile()) {
                    RestoreMark.done(this)
                }
                // Lista de pe disc devine „ultima scrisă”: saveQueue() din applyRestored nu mai rescrie
                // tot queue.json (câțiva MB la mii de piese) la fiecare deschidere, ci doar dacă diferă.
                var disk: QueueSnap? = if (saved == null) null else saved.disk
                if (disk != null) {
                    synchronized(this.queueLock) {
                        if (this.writtenQueue == null) {
                            this.writtenQueue = disk
                        }
                    }
                }
                var faultText: String = ""
                try {
                    faultText = this.readFaultFile()
                } catch (ignored: Throwable) {
                }
                val found: SavedQueue? = saved
                val faultsFound: String = faultText
                val keepDisk: Boolean = unreadable
                this.handler.post({
                    this.restoreBusy = false
                    // Citirea a reușit (chiar dacă nu era nicio listă pe disc): de acum lista din memorie
                    // e completă, deci se poate salva din nou (și după o reîncercare, vezi retryRestore).
                    // Dacă queue.json există, dar n-a putut fi citit, nu scriem peste el; mai încercăm.
                    this.restoreFailed = keepDisk
                    if (keepDisk) {
                        this.unreadTries++
                    }
                    this.applyFaultText(faultsFound)
                    if (keepDisk && this.queueReady) {
                        // Reîncercare care tot n-a putut citi lista: nimic nou de aplicat sau de afișat.
                        return@post
                    }
                    this.applyRestored(found)
                })
            })
            // Playlisturile și lista păstrată trec în fișierele lor după citirea listei de redare, nu înaintea
            // ei: cu o listă păstrată de mii de piese, mutarea (câțiva MB) ar fi întârziat lista la prima
            // deschidere după actualizare. Până atunci citirile iau lista din setări (vezi BigLists.pick).
            if (!this.bigMoved) {
                this.bigMoved = true
                try {
                    this.saveWork.execute({ this.moveBig() })
                } catch (ignored: Throwable) {
                    // Firul a fost refuzat: mutarea se face la pornirea următoare, listele rămân în setări.
                }
            }
        } catch (ignored: Throwable) {
            // RejectedExecutionException sau OutOfMemoryError la pornirea firului (memorie puțină, 32 de
            // biți): aplicația nu se închide. Reîncercăm de câteva ori; dacă tot nu merge, serviciul
            // pornește cu lista din memorie, dar fără să scrie peste lista salvată (rămâne pentru data viitoare).
            this.restoreBusy = false
            this.restoreTries++
            if (this.restoreTries < 3 && !this.gone) {
                this.restoreBusy = true
                this.handler.postDelayed({
                    this.restoreBusy = false
                    if (!this.gone && (!this.queueReady || this.restoreFailed)) {
                        this.restoreLater()
                    }
                }, 1500L)
            } else if (!this.queueReady) {
                this.restoreFailed = true
                this.applyRestored(null)
            } else {
                // O reîncercare (vezi retryRestore) a eșuat și ea: lista rămâne cum era, iar comanda
                // următoare mai încearcă o dată.
                this.restoreFailed = true
            }
        }
    }
    // Rulează pe firul de fundal saveWork, la prima pornire a serviciului.
    // Datele aduse din backup de pe alt telefon (versiunile până la codul 89 salvau lista de redare
    // și jurnalul de erori): setările nu intră niciodată în backup, deci lista fără setări și fără
    // marcajul local (ținut în noBackupFilesDir) vine de pe alt telefon. Jurnalul de erori al acelui
    // telefon se șterge, iar din listă rămân doar piesele care există aici (vezi keepLocalOnly).
    private fun cameFromBackup(): Boolean {
        // Decizia e luată la pornirea procesului (RestoreMark.look în HalovynApp), nu aici: până să pornească
        // serviciul, alte părți ale aplicației puteau scrie deja halovyn.xml și restaurarea nu mai era recunoscută.
        var restored: Boolean = RestoreMark.fromBackup(this)
        if (restored) {
            try {
                java.io.File(this.getFilesDir(), "fault.log").delete()
            } catch (ignored: RuntimeException) {
            }
        }
        return restored
    }
    // Adresele MediaStore și permisiunile pentru fișierele alese erau ale vechiului telefon: aici arată
    // spre alte piese sau spre nimic. Păstrăm doar fișierele locale care există cu aceeași cale.
    private fun keepLocalOnly(saved: SavedQueue?): SavedQueue? {
        if (saved == null) {
            return null
        }
        var keys: ArrayList<String> = ArrayList()
        for (uri in saved.tracks) {
            keys.add(uri.toString())
        }
        var plan: RestoreGuard.Plan = RestoreGuard.keepLocal(keys, saved.index, { key ->
            var uri: Uri = Uri.parse(key)
            var path: String? = uri.getPath()
            "file".equals(uri.getScheme()) && path != null && java.io.File(path).isFile()
        })
        var tracks: ArrayList<Uri> = ArrayList()
        var names: ArrayList<String> = ArrayList()
        for (at in plan.keep) {
            tracks.add(saved.tracks.get(at))
            names.add(if (at < saved.names.size) saved.names.get(at) else this.shortName(saved.tracks.get(at)))
        }
        return SavedQueue(tracks, names, plan.index, null)
    }
    private fun applyRestored(saved: SavedQueue?) {
        if (this.gone) {
            return
        }
        try {
            if (saved != null && !saved.tracks.isEmpty()) {
                var current: ArrayList<Uri> = ArrayList(this.tracks)
                var currentNames: ArrayList<String> = ArrayList(this.names)
                var savedKeys: ArrayList<String> = ArrayList()
                for (uri in saved.tracks) {
                    savedKeys.add(uri.toString())
                }
                var currentKeys: ArrayList<String> = ArrayList()
                for (uri in current) {
                    currentKeys.add(uri.toString())
                }
                var plan: QueueRestore.Plan = QueueRestore.plan(savedKeys, saved.index, currentKeys, this.index)
                this.tracks.clear()
                this.names.clear()
                for (i in 0 until saved.tracks.size) {
                    this.tracks.add(saved.tracks.get(i))
                    this.names.add(if (i < saved.names.size) saved.names.get(i) else this.shortName(saved.tracks.get(i)))
                }
                // Piese adăugate între timp (ex. deschise din altă aplicație) rămân după cele salvate.
                for (at in plan.extra) {
                    this.tracks.add(current.get(at))
                    this.names.add(if (at < currentNames.size) currentNames.get(at) else this.shortName(current.get(at)))
                }
                this.index = plan.index
            }
        } catch (ignored: RuntimeException) {
        }
        this.queueReady = true
        this.trimPlacesLater()
        try {
            this.saveQueue()
            var ask: Int = this.restoreAsk
            this.restoreAsk = RestoreAsk.NONE
            if (!this.isPlaying()) {
                if (ask == RestoreAsk.NEXT) {
                    this.next()
                } else if (ask == RestoreAsk.PREV) {
                    this.previous()
                } else if (ask == RestoreAsk.PLAY) {
                    var at: Int = RestoreAsk.playAt(this.index, this.tracks.size)
                    if (at >= 0) {
                        this.playIndex(at, false)
                    }
                }
            }
            this.show(this.title())
            this.emit()
        } catch (ignored: RuntimeException) {
        }
        this.restoreAsk = RestoreAsk.NONE
    }
    // O dată pe pornire, după citirea listei: pozițiile pieselor care nu mai sunt în listă se șterg
    // când sunt prea multe (vezi PlaceTrim), pe firul de scriere, nu pe cel principal.
    private fun trimPlacesLater() {
        if (this.restoreFailed) {
            // Lista din memorie e incompletă: n-am ști ce piese sunt încă în listă.
            return
        }
        var saved: SharedPreferences = this.prefs ?: return
        val live: HashSet<String> = HashSet<String>(this.tracks.size + this.undoTracks.size)
        for (uri in this.tracks) {
            live.add(uri.toString())
        }
        for (uri in this.undoTracks) {
            live.add(uri.toString())
        }
        try {
            this.saveWork.execute({
                try {
                    var drop: kotlin.collections.List<String> = PlaceTrim.drop(HashSet<String>(saved.getAll().keys), live)
                    if (!drop.isEmpty()) {
                        var edit: SharedPreferences.Editor = saved.edit()
                        for (key in drop) {
                            edit.remove(key)
                        }
                        edit.apply()
                    }
                } catch (ignored: Throwable) {
                }
            })
        } catch (ignored: Throwable) {
            // Fir refuzat (memorie puțină): curățăm la pornirea următoare.
        }
    }
    private fun readSaved(): SavedQueue? {
        var fromFile: SavedQueue? = this.readSavedFile()
        if (fromFile != null) {
            return fromFile
        }
        try {
            var saved: SharedPreferences = this.prefs ?: return null
            var array: JSONArray = JSONArray(saved.getString("queue", "[]") ?: "[]")
            var savedNames: JSONArray = JSONArray(saved.getString("names", "[]") ?: "[]")
            return this.parseSaved(array, savedNames, saved.getInt("index", -1))
        } catch (ignored: Exception) {
            return null
        }
    }
    // queue.json există, dar acum nu poate fi citit: nu scriem lista din memorie peste el (vezi QueueFile).
    private class QueueUnreadable : Exception()
    private fun readSavedFile(): SavedQueue? {
        var file: java.io.File = java.io.File(this.getFilesDir(), "queue.json")
        var step: Int = QueueFile.before(file.isFile(), (file.length()).toLong())
        if (step == QueueFile.MISSING) {
            return null
        }
        if (step == QueueFile.TOO_BIG) {
            if (!this.setAsideQueue(file)) {
                throw QueueUnreadable()
            }
            return null
        }
        try {
            var len: Int = (file.length()).toInt()
            var raw: ByteArray = ByteArray(len)
            var off: Int = 0
            synchronized(this.queueLock) {
                java.io.FileInputStream(file).use { `in` ->
                    while (off < len) {
                        var n: Int = `in`.read(raw, off, len - off)
                        if (n < 0) {
                            break
                        }
                        off += n
                    }
                }
            }
            var obj: JSONObject = JSONObject(String(raw, 0, off, java.nio.charset.StandardCharsets.UTF_8))
            var array: JSONArray = obj.getJSONArray("u")
            var savedNames: JSONArray = obj.optJSONArray("n") ?: JSONArray()
            var index: Int = obj.optInt("i", -1)
            var parsed: SavedQueue = this.parseSaved(array, savedNames, index)
            var keys: ArrayList<String> = ArrayList(array.length())
            var fileNames: ArrayList<String> = ArrayList(array.length())
            for (i in 0 until array.length()) {
                keys.add(array.getString(i))
                fileNames.add(if (i < savedNames.length()) savedNames.optString(i, "") else "")
            }
            return SavedQueue(parsed.tracks, parsed.names, parsed.index, QueueSnap.onDisk(keys, fileNames, index))
        } catch (ignored: org.json.JSONException) {
            // Fișier stricat (oprire bruscă a telefonului în timpul scrierii): nu se va putea citi niciodată.
            // Îl punem deoparte ca queue.json.bad, iar lista pornește de la zero în loc să rămână nesalvată.
            if (!this.setAsideQueue(file)) {
                throw QueueUnreadable()
            }
            return null
        } catch (ignored: Exception) {
            // Eroare de citire trecătoare (IOException, SecurityException): lista rămâne pe disc neatinsă.
            throw QueueUnreadable()
        } catch (ignored: OutOfMemoryError) {
            // Memorie puțină (Android Go, 32 de biți): data viitoare poate reuși; nu scriem peste ea.
            throw QueueUnreadable()
        }
    }
    private fun setAsideQueue(file: java.io.File): Boolean {
        try {
            synchronized(this.queueLock) {
                var bad: java.io.File = java.io.File(file.getParentFile(), "queue.json.bad")
                if (bad.exists()) {
                    bad.delete()
                }
                return file.renameTo(bad) || !file.exists()
            }
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    private fun parseSaved(array: JSONArray, savedNames: JSONArray, index: Int): SavedQueue {
        var tracks: ArrayList<Uri> = ArrayList()
        var names: ArrayList<String> = ArrayList()
        var asked: Int = 0
        for (i in 0 until array.length()) {
            var uri: Uri = Uri.parse(array.getString(i) as String)
            tracks.add(uri)
            var saved: String = if (i < savedNames.length()) savedNames.optString(i, "") else ""
            if (saved.isEmpty()) {
                // Interogăm furnizorul doar pentru primele nume lipsă; restul primesc numele din adresă.
                saved = if (asked < 200) this.displayName(uri) else this.shortName(uri)
                asked++
            }
            names.add(saved)
        }
        return SavedQueue(tracks, names, Math.min(index, tracks.size - 1))
    }
    private fun shortName(uri: Uri): String {
        var last: String? = uri.getLastPathSegment()
        return if (last == null || last.isEmpty()) this.getString(R.string.track_untitled) else last
    }
    private fun displayName(uri: Uri): String {
        try {
        this.getContentResolver().query(uri, arrayOf("_display_name"), null, null, null)?.use { cursor2222 ->
                if (cursor2222.moveToFirst()) {
                    val shown = cursor2222.getString(0)
                    if (!shown.isNullOrEmpty()) {
                        return shown
                    }
                }
        }
        } catch (cursor2222: RuntimeException) {
        }
        var last: String? = uri.getLastPathSegment()
        if (last == null) {
            return this.getString(R.string.track_untitled)
        }
        var string2: String = last
        return string2
    }
    fun refreshNote() {
        this.show(this.title())
    }
    // Pentru notificare, piesa cerută care încă se deschide sau își umple tamponul (ExoPlayer în BUFFERING,
    // MediaPlayer în pregătire, DSD/AAC înainte de primul bloc) contează ca redare: altfel la prima piesă nu
    // apărea nicio notificare și serviciul nu intra în prim-plan (HyperOS/MIUI, One UI, ColorOS, Tecno/Infinix/itel
    // și telefoanele cu 1-2 GB RAM opreau muzica în fundal), iar o notificare deja afișată rămânea cu „Redă”.
    private fun noteSaysPlaying(): Boolean {
        return this.isPlaying() || this.starting() || this.pinAhead
    }
    // Widgetul: trimis doar când se schimbă titlul, starea sau limba (vezi HalovynWidget.push).
    private fun pushWidget() {
        try {
            HalovynWidget.push(this as Context, this.getResources(), this.tongue, this.title(), this.noteSaysPlaying())
        } catch (ignored: Throwable) {
        }
    }
    private var settleTries: Int = 0
    // După o comandă din widget care nu pornește muzica (Pauză, Înainte pe pauză, listă goală), serviciul iese
    // din prim-plan, ca la pauza obișnuită: notificarea rămâne, dar se poate închide, iar procesul poate fi oprit
    // de sistem (baterie și memorie pe telefoanele cu 1-2 GB RAM). Cât lista salvată încă se citește, mai așteptăm.
    private val widgetSettle: Runnable = object : Runnable {
        override fun run() {
            try {
                if (this@PlaybackService.gone || this@PlaybackService.isPlaying() || this@PlaybackService.starting()) {
                    return
                }
                if (!this@PlaybackService.queueReady && this@PlaybackService.settleTries < 4) {
                    this@PlaybackService.settleTries++
                    this@PlaybackService.handler.postDelayed(this, 4000L)
                    return
                }
                this@PlaybackService.stopForeground(2)
                this@PlaybackService.shownTitle = ""
                this@PlaybackService.show(this@PlaybackService.title())
            } catch (ignored: Throwable) {
            }
        }
    }
    private fun widgetPin() {
        var note: Notification? = null
        this.pinAhead = true
        try {
            note = this.build(this.title())
        } catch (failed: RuntimeException) {
        } finally {
            this.pinAhead = false
        }
        if (note == null) {
            note = this.plainNote()
        }
        if (note != null) {
            this.pinNote(note)
            // Următorul show() trebuie să refacă notificarea cu starea adevărată a redării.
            this.shownTitle = ""
        }
        this.handler.removeCallbacks(this.widgetSettle)
        this.settleTries = 0
        this.handler.postDelayed(this.widgetSettle, 4000L)
    }
    // Android 17 (API 37): sunetul, focusul audio și volumul cerute din fundal sunt refuzate fără nicio eroare
    // (focusul dă AUDIOFOCUS_REQUEST_FAILED, piesa pornește fără sunet) dacă serviciul nu e deja în prim-plan.
    // După pauză serviciul iese din prim-plan, deci „Redă” din căști, ceas, mașină, ecranul de blocare sau
    // notificare trebuie să-l pună întâi în prim-plan (cât ține scutirea dată de apăsare) și abia apoi să ceară
    // focusul și să pornească sunetul. Pe Android 7.0–16 ordinea nu schimbă nimic: notificarea e aceeași.
    private fun pinBeforeSound() {
        this.pinAhead = true
        try {
            this.show(this.title())
        } catch (ignored: RuntimeException) {
        } finally {
            this.pinAhead = false
        }
    }
    private fun show(title: String) {
        var playing: Boolean = this.noteSaysPlaying()
        if (title.equals(this.shownTitle) && playing == this.shownPlaying) {
            return
        }
        // Fără muzică, fără o piesă în curs de deschidere și fără o notificare deja afișată (ex. la pornire,
        // după citirea listei salvate) nu punem serviciul în prim-plan: notificarea apare când pornește muzica.
        if (!playing && !this.loading && !this.noteUp) {
            return
        }
        this.shownTitle = title
        this.shownPlaying = playing
        // Pe Android 8+ startService aruncă IllegalStateException când aplicația e de mult în fundal
        // (ex. redare reluată din căștile Bluetooth după o pauză lungă); serviciul rulează deja, deci ignorăm.
        try {
            this.startService(Intent(this as Context, PlaybackService::class.java))
        } catch (ignored: RuntimeException) {
        }
        var note: Notification? = null
        try {
            note = this.build(title)
        } catch (failed: RuntimeException) {
            // Unele ROM-uri (Xiaomi, Huawei, Samsung vechi) aruncă din Notification.Builder / MediaStyle:
            // încercăm din nou data viitoare, dar până atunci ținem redarea în prim-plan cu o notificare simplă.
            this.shownTitle = ""
            if (playing) {
                note = this.plainNote()
            }
        }
        if (note == null) {
            return
        }
        // Pe pauză (schimbarea limbii, „Butoane în notificare”, o piesă care n-a putut fi deschisă) doar
        // actualizăm notificarea: startForeground punea serviciul din nou în prim-plan fără muzică, notificarea
        // redevenea fixată (nu se mai putea închide) și procesul nu mai putea fi oprit de sistem în fundal
        // (baterie și memorie pe telefoanele cu 1-2 GB RAM, „rulează în fundal” pe HyperOS/MIUI și One UI).
        // Dacă serviciul e încă în prim-plan (apel sau alarmă), notify() cu același id îl actualizează oricum.
        if (playing || this.loading) {
            this.pinNote(note)
        } else {
            this.postNote(note)
        }
    }
    // Afișează sau actualizează notificarea fără a pune serviciul în prim-plan.
    private fun postNote(note: Notification) {
        this.noteUp = true
        try {
            var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
            if (manager != null) {
                manager.notify(7, note)
            }
        } catch (ignored: RuntimeException) {
        }
    }
    // Pune notificarea în prim-plan; dacă sistemul refuză (ForegroundServiceStartNotAllowedException pe 31+,
    // SecurityException pe 34+), o afișează măcar ca notificare simplă, ca butoanele să rămână vizibile.
    private fun pinNote(note: Notification) {
        this.noteUp = true
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                this.startForeground(7, note, 2)
            } else {
                this.startForeground(7, note)
            }
            return
        } catch (ignored: Throwable) {
        }
        try {
            this.startForeground(7, note)
            return
        } catch (again: Throwable) {
        }
        try {
            var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
            if (manager != null) {
                manager.notify(7, note)
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun build(title: String?): Notification {
        val playing: Boolean = this.noteSaysPlaying()
        var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
        if (Build.VERSION.SDK_INT >= 26 && manager != null && !this.channelReady) {
            var channel: NotificationChannel = NotificationChannel(CHANNEL, this.getString(R.string.play) as CharSequence, 2)
            channel.setShowBadge(false)
            manager.createNotificationChannel(channel)
            this.channelReady = true
        }
        if (this.openPi == null) {
            var open: Intent = Intent(this as Context, MainActivity::class.java)
            open.setFlags(0x24000000)
            this.openPi = PendingIntent.getActivity(this as Context, (0).toInt(), open as Intent, (0xC000000).toInt())
        }
        var toggle: PendingIntent = if (playing) this.pauseIntent() else this.playIntent()
        var builder: Notification.Builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this as Context, CHANNEL) else Notification.Builder(this as Context)
        var shown: String = if (title == null) "Halovyn" else title
        if (this.prefs != null && this.prefs!!.getBoolean("favNote", false) && this.favorite()) {
            shown = "\u2605 " + shown
        }
        if (this.prefs != null && this.prefs!!.getBoolean("routeNote", false) && this.route != null && !this.route.isEmpty()) {
            shown = shown + " \u00b7 " + this.route
        }
        if (this.prefs != null && this.prefs!!.getBoolean("kindNote", false)) {
            var kind: String = if ("dsd".equals(this.codecNote)) "DSD" else if ("mqa".equals(this.codecNote)) "MQA" else PlaybackService.kindOf(if (title == null) "" else title)
            if (!kind.isEmpty()) {
                shown = shown + " \u00b7 " + kind
            }
        }
        builder.setSmallIcon(R.drawable.ic_note).setContentTitle("Halovyn" as CharSequence).setContentText(shown as CharSequence).setOngoing(playing).setOnlyAlertOnce(true).setContentIntent(this.openPi)
        if (this.session != null) {
            var style: Notification.MediaStyle = Notification.MediaStyle().setMediaSession(this.session!!.getSessionToken())
            if (this.prefs != null && this.prefs!!.getBoolean("noteActions", false)) {
                builder.addAction(android.R.drawable.ic_media_previous, this.getString(R.string.prev) as CharSequence, this.prevIntent())
                builder.addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, this.getString(if (playing) R.string.pause else R.string.play) as CharSequence, toggle)
                builder.addAction(android.R.drawable.ic_media_next, this.getString(R.string.next) as CharSequence, this.nextIntent())
                style.setShowActionsInCompactView(0, 1, 2)
            } else {
                builder.addAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, this.getString(if (playing) R.string.pause else R.string.play) as CharSequence, toggle)
                style.setShowActionsInCompactView(0)
            }
            builder.setStyle(style as Notification.Style)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(1)
        }
        return builder.build()
    }
    private fun pauseIntent(): PendingIntent {
        if (this.pausePi == null) {
            this.pausePi = this.serviceIntent(1, ACTION_PAUSE)
        }
        return this.pausePi!!
    }
    private fun playIntent(): PendingIntent {
        if (this.playPi == null) {
            this.playPi = this.serviceIntent(4, ACTION_PLAY)
        }
        return this.playPi!!
    }
    private fun prevIntent(): PendingIntent {
        if (this.prevPi == null) {
            this.prevPi = this.serviceIntent(2, ACTION_PREV)
        }
        return this.prevPi!!
    }
    private fun nextIntent(): PendingIntent {
        if (this.nextPi == null) {
            this.nextPi = this.serviceIntent(3, ACTION_NEXT)
        }
        return this.nextPi!!
    }
    private fun serviceIntent(code: Int, action: String): PendingIntent {
        var intent: Intent = Intent(this as Context, PlaybackService::class.java)
        intent.setAction(action)
        return PendingIntent.getService(this as Context, (code).toInt(), intent as Intent, (0xC000000).toInt())
    }
    private fun emit() {
        this.pulseSession()
        this.pushWidget()
        var copy: java.util.ArrayList<Runnable> = java.util.ArrayList<Runnable>(this.listeners)
        this.handler.post({ 
    for (i in 0 until copy.size) {
        copy.get(i).run()
    }
})
    }
    private fun pulseSession() {
        if (this.session == null) {
            return
        }
        var live: Boolean = this.line != null && this.line!!.active()
        var loaded: Boolean = this.index >= 0 || live || this.player != null || this.aac != null && this.aac!!.active() || this.dsd != null && this.dsd!!.active()
        var state: Int = if (this.loading && !this.isPlaying()) PlaybackState.STATE_BUFFERING else (if (this.isPlaying()) PlaybackState.STATE_PLAYING else (if (loaded) PlaybackState.STATE_PAUSED else PlaybackState.STATE_STOPPED))
        var actions: Long = ((((((((PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE) or PlaybackState.ACTION_PLAY_PAUSE) or PlaybackState.ACTION_SKIP_TO_NEXT) or PlaybackState.ACTION_SKIP_TO_PREVIOUS) or PlaybackState.ACTION_SEEK_TO) or PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM) or PlaybackState.ACTION_STOP)).toLong()
        var rate: Float = if (this.isPlaying()) this.speed else 0f
        var pos: Long = (this.position()).toLong()
        var now: Long = android.os.SystemClock.elapsedRealtime()
        // Starea se trimite doar când se schimbă sau când poziția se depărtează de cea calculată de sistem
        // (vezi SessionPace). Înainte pleca la fiecare tic al redării (la 2 s, la 8 s în fundal), iar
        // cardul media din HyperOS/MIUI, One UI, ColorOS, ecranul de blocare și căștile Bluetooth
        // se refăceau degeaba cât timp mergea muzica.
        if (SessionPace.resend(state, actions, rate, pos, now, this.sentState, this.sentActions, this.sentRate, this.sentPos, this.sentAt, this.sentState == PlaybackState.STATE_PLAYING)) {
            this.session!!.setPlaybackState(PlaybackState.Builder().setActions(actions).setState(state, pos, rate, now).build())
            this.sentState = state
            this.sentActions = actions
            this.sentRate = rate
            this.sentPos = pos
            this.sentAt = now
        }
        // Metadatele se trimit doar când se schimbă: la fiecare tick, interfața de sistem
        // (HyperOS/MIUI, One UI) și Bluetooth refăceau cardul media degeaba.
        var shownTitle: String = this.title()
        var shownLength: Long = (Math.max(0, this.duration())).toLong()
        var meta: String = shownTitle + "\u0000" + shownLength + "\u0000" + this.index + "\u0000" + this.tracks.size
        if (!meta.equals(this.sessionMeta)) {
            this.sessionMeta = meta
            this.session!!.setMetadata(MediaMetadata.Builder().putString("android.media.metadata.TITLE", shownTitle).putString("android.media.metadata.ARTIST", this.artistOf(shownTitle)).putLong("android.media.metadata.DURATION", shownLength).putLong("android.media.metadata.TRACK_NUMBER", (this.index).toLong() + 1L).putLong("android.media.metadata.NUM_TRACKS", (this.tracks.size).toLong()).build())
        }
        this.publishQueue()
    }
    private fun publishQueue() {
        if (this.session == null) {
            return
        }
        var from: Int = Math.max(0, this.index - 12)
        var to: Int = Math.min(this.tracks.size, from + 24)
        // Amprenta cuprinde și piesele din fereastra trimisă: după mutare, „Redă următoarea”, sortare sau
        // inversare, mărimea listei și poziția rămân aceleași, dar ordinea nu. Cu o coadă veche, atingerea
        // unei piese pe ecranul de blocare sau pe sistemul Bluetooth al mașinii pornea altă piesă.
        var mix: Int = 17
        for (i in from until to) {
            mix = 31 * mix + this.tracks.get(i).hashCode()
            mix = 31 * mix + (this.names.getOrNull(i) ?: "").hashCode()
        }
        var stamp: String = (this.tracks.size).toString() + ":" + (this.index).toString() + ":" + mix
        if (stamp.equals(this.sessionQueue)) {
            return
        }
        this.sessionQueue = stamp
        var items: ArrayList<MediaSession.QueueItem> = ArrayList<MediaSession.QueueItem>()
        for (i in from until to) {
            var description: MediaDescription = MediaDescription.Builder().setTitle((this.names.getOrNull(i) ?: "") as CharSequence).setMediaId(i.toString()).build()
            items.add(MediaSession.QueueItem(description, (i).toLong()))
        }
        this.session!!.setQueue(items)
        this.session!!.setQueueTitle(this.getString(R.string.queue_title) as CharSequence)
    }
    private fun artistOf(name: String): String {
        var cut: Int = name.indexOf(" - ")
        if (cut <= 0) {
            return ""
        }
        return name.substring(0, cut)
    }
    fun outputName(): String {
        return this.route
    }
    fun dacKind(): Int {
        return DacPath.kind(this.routeType)
    }
    private fun watchRoute() {
        var audio: AudioManager? = this.getSystemService("audio") as? AudioManager
        if (audio == null) {
            return
        }
        this.routes = object : AudioDeviceCallback() {
    override fun onAudioDevicesAdded(added: Array<AudioDeviceInfo>) {
        this@PlaybackService.refreshRoute()
    }
    override fun onAudioDevicesRemoved(removed: Array<AudioDeviceInfo>) {
        this@PlaybackService.refreshRoute()
    }
}
        audio.registerAudioDeviceCallback(this.routes, this.handler)
        this.refreshRoute()
    }
    private fun refreshRoute() {
        var capped: Float = 0f
        var audio: AudioManager? = this.getSystemService("audio") as? AudioManager
        if (audio == null) {
            return
        }
        var best: Int = 0
        var chosenType: Int = 2
        var next: String = ""
        for (info in audio.getDevices(2)) {
            var score: Int = this.routeScore(info.getType())
            if (score <= best) {
                continue
            }
            best = score
            next = this.routeName(info.getType())
            chosenType = info.getType()
        }
        if (next.equals(this.route) && best == this.routeRank && chosenType == this.routeType) {
            return
        }
        var previous: Int = this.routeRank
        if (previous > 0 && this.prefs!!.getBoolean("volRoute", false)) {
            this.prefs!!.edit().putFloat(this.volKey(previous), this.volume).apply()
        }
        this.route = next
        this.routeRank = best
        this.routeType = chosenType
        var moved: Boolean = false
        if (best > 0 && this.prefs!!.getBoolean("volRoute", false) && this.prefs!!.contains(this.volKey(best))) {
            this.volume = this.prefs!!.getFloat(this.volKey(best), this.volume)
            moved = true
        }
        if (best <= 10 && previous > 10 && this.prefs!!.getBoolean("speakerSoft", false) && (run { capped = NativePcm.capSpeaker(this.volume); capped }) != this.volume) {
            this.volume = capped
            moved = true
        }
        if (moved) {
            var edit: SharedPreferences.Editor = this.prefs!!.edit().putFloat("volume", this.volume)
            if (this.prefs!!.getBoolean("volRoute", false) && best > 0) {
                edit.putFloat(this.volKey(best), this.volume)
            }
            edit.apply()
            this.pushVolume()
        }
        if (previous >= 20 && best <= 10 && this.prefs!!.getBoolean("speakerPause", false) && this.isPlaying()) {
            this.pause()
        } else if (this.effectSession() != 0 && this.isPlaying()) {
    this.applyEffects()
}
        this.emit()
    }
    private fun routeScore(type: Int): Int {
        if (type == 8 || type == 26 || type == 27) {
            return 30
        }
        if (type == 4 || type == 3 || UsbAudio.output(type)) {
            return 20
        }
        if (type == 2) {
            return 10
        }
        return 0
    }
    private fun routeName(type: Int): String {
        if (this.routeScore(type) >= 30) {
            return this.getString(R.string.route_bt)
        }
        if (UsbAudio.output(type)) {
            return this.getString(R.string.route_usb)
        }
        if (this.routeScore(type) >= 20) {
            return this.getString(R.string.route_wire)
        }
        return this.getString(R.string.route_speaker)
    }
    private fun releaseVisualizer() {
        if (this.visualizer != null) {
            try {
                this.visualizer!!.setEnabled(false)
                this.visualizer!!.release()
            } catch (runtimeException: RuntimeException) {
            }
            this.visualizer = null
        }
    }
    private fun releasePlayer() {
        this.cancelMix(false)
        if (this.dsd != null) {
            this.dsd!!.stop()
        }
        if (this.aac != null) {
            this.aac!!.stop()
        }
        this.releaseVisualizer()
        this.releaseEffects()
        var old: MediaPlayer? = this.player
        this.player = null
        dropLater(old, true)
        this.closeSource()
    }
    private fun closeSource() {
        if (this.sourceFd == null) {
            return
        }
        try {
            this.sourceFd!!.close()
        } catch (exception: Exception) {
        }
        this.sourceFd = null
    }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        var skin: Int = OemPace.skin(Build.MANUFACTURER, Build.BRAND)
        if (MemoryTrim.dropUndo(level) || OemPace.earlyTrim(skin, level)) {
            this.orderSteps.clear()
            if (!this.tracks.isEmpty()) {
                this.undoTracks.clear()
                this.undoNames.clear()
            }
        }
        if (MemoryTrim.dropCache(level) || OemPace.earlyTrim(skin, level)) {
            this.favCache = null
        }
        if (MemoryTrim.dropIdleBuffers(level, this.isPlaying()) && this.dsd != null) {
            this.dsd!!.freeIdle()
        }
        // Pozițiile de reluare (pos:) nu se mai șterg aici: sistemul trimite acest semnal la fiecare
        // ieșire din aplicație, iar ștergerea pierdea locul din cărțile audio și mixurile lungi.
        if (MemoryTrim.dropVisualizer(level, this.isPlaying())) {
            this.releaseVisualizer()
        }
        var keep: Int = MemoryTrim.historyKeep(level, this.history.size)
        while (this.history.size > keep) {
            this.history.removeAt(0)
        }
    }
    override fun onLowMemory() {
        super.onLowMemory()
        this.onTrimMemory(80)
    }
    fun memoryLabel(): String {
        var runtime: Runtime = Runtime.getRuntime()
        var used: Long = HeapMark.mega(HeapMark.usedBytes(runtime.totalMemory(), runtime.freeMemory()))
        var max: Long = HeapMark.mega(runtime.maxMemory())
        var nativeMb: Long = HeapMark.mega(Debug.getNativeHeapAllocatedSize())
        var base: String = (used).toString() + " / " + (max).toString() + " MB \u00b7 " + (nativeMb).toString()
        if (!this.prefs!!.getBoolean(PrefKeys.PACE, false)) {
            this.wallAt = (0).toLong()
            this.cpuPct = -1
            this.batPct = -1
            return base
        }
        var cpu: Long = android.os.Process.getElapsedCpuTime()
        var now: Long = android.os.SystemClock.elapsedRealtime()
        var pct: Int = CpuWatch.percent(cpu, now, this.cpuAt, this.wallAt)
        if (pct != -2) {
            if (pct >= 0) {
                this.cpuPct = pct
            }
            this.cpuAt = cpu
            this.wallAt = now
            this.readBattery()
        }
        if (this.cpuPct >= 0) {
            base = base + " \u00b7 cpu " + (this.cpuPct).toString() + "%"
        }
        var bat: String = BatWatch.note(this.batPct, this.batCharge)
        if (!bat.isEmpty()) {
            base = base + " \u00b7 " + bat
        }
        var mark: String = ""
        if (this.dsd != null && this.dsd!!.active()) {
            mark = this.dsd!!.paceLabel()
        } else if (this.aac != null && this.aac!!.active()) {
    mark = this.aac!!.paceLabel()
} else if ("flac".equals(this.lastPace)) {
    var time: String = this.flacPace.label()
    var body: String = if (this.flacStage == null) "" else this.flacStage
    if (!time.isEmpty()) {
        body = if (body.isEmpty()) time else body + " \u00b7 " + time
    }
    if (!body.isEmpty()) {
        mark = "flac " + body
    }
} else {
    var mp3: String = this.mp3Pace.label()
    if (!mp3.isEmpty()) {
        mark = "mp3 " + mp3
    }
}
        return if (mark.isEmpty()) base else base + " \u00b7 " + mark
    }
    private fun readBattery() {
        if (this.batFilter == null) {
            this.batFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        }
        // Ca stickyBattery() din MainActivity: unele ROM-uri (fără Google, Android Go) aruncă
        // SecurityException sau RuntimeException la citirea stării bateriei; atunci doar o sărim.
        var sticky: Intent? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) this.registerReceiver(null, this.batFilter, Context.RECEIVER_NOT_EXPORTED) else this.registerReceiver(null, this.batFilter)
        } catch (ignored: RuntimeException) {
            null
        }
        if (sticky == null) {
            return
        }
        var level: Int = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        var scale: Int = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        var status: Int = sticky.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        this.batPct = BatWatch.percent(level, scale)
        this.batCharge = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }
    override fun onDestroy() {
        this.gone = true
        // Deschiderile încă în lucru (fir de deschidere, sonda AAC, trecerea lină) văd jetonul schimbat
        // și își eliberează fișierele în loc să pornească muzica pe un serviciu fără notificare.
        ++this.playGeneration
        ++this.mixToken
        this.addWork.shutdownNow()
        this.metaWork.shutdownNow()
        // Secundele încă nescrise din „Cele mai ascultate” intră în coadă înainte de oprirea firului.
        this.flushListen()
        this.saveWork.shutdown()
        // Scriem acum ultima versiune a listei, dacă firul de scriere n-a apucat-o.
        this.flushQueue()
        this.remember(true)
        this.prefs!!.edit().putInt("heard", this.heard).apply()
        try {
            this.prefs!!.unregisterOnSharedPreferenceChangeListener(this.langWatch)
        } catch (ignored: RuntimeException) {
        }
        this.handler.removeCallbacksAndMessages(null)
        try {
            HalovynWidget.stopped(this as Context, this.getResources(), this.tongue, this.title())
        } catch (ignored: Throwable) {
        }
        try {
            this.unregisterReceiver(this.unplug)
        } catch (illegalArgumentException: IllegalArgumentException) {
        }
        var audio: AudioManager? = this.getSystemService("audio") as? AudioManager
        if (audio != null && this.routes != null) {
            audio.unregisterAudioDeviceCallback(this.routes)
        }
        this.dropFocus()
        this.releasePlayer()
        this.dropLine()
        if (this.session != null) {
            this.session!!.release()
        }
        if (this.wake != null && this.wake!!.isHeld()) {
            this.wake!!.release()
        }
        // Serviciul se închide (de ex. aplicația scoasă din Recente): notificarea lui nu mai are cine s-o
        // asculte. Înainte rămânea pe ecran, fixată, cu butoane care nu mai făceau nimic.
        try {
            this.stopForeground(1)
        } catch (ignored: RuntimeException) {
        }
        try {
            var manager: NotificationManager? = this.getSystemService("notification") as? NotificationManager
            if (manager != null) {
                manager.cancel(7)
            }
        } catch (ignored: RuntimeException) {
        }
        this.noteUp = false
        super.onDestroy()
    }
    override fun onTaskRemoved(rootIntent: Intent?) {
        this.pause()
        this.stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    inner class Local : Binder() {
        fun service(): PlaybackService {
            return this@PlaybackService
        }
    }
    companion object {
        const val ACTION_PAUSE = "pause"
        const val ACTION_PLAY = "play"
        const val ACTION_NEXT = "next"
        const val ACTION_PREV = "prev"
        private const val CHANNEL = "halovyn.play"
        private const val NOTE = 7
        // Piese într-un playlist salvat (înainte 300, tăiate fără niciun mesaj).
        private const val PLAYLIST_MAX = 2000
        // Întoarsă de savePlaylist când fișierul nu s-a putut scrie (memorie internă plină).
        const val SAVE_FAILED = -2
        private val LOG96 = (Math.log(96.0)).toFloat()
        // Un singur fir pentru tot procesul: și un serviciu recreat așteaptă eliberările celui vechi.
        private val drops: SerialDrop = SerialDrop("halovyn-elibereaza")
        // Cât așteaptă firul de deschidere eliberarea playerelor vechi înainte de a crea unul nou.
        private const val DROP_WAIT_MS = 1500L
        // MediaPlayer.reset()/release() pot dura sute de milisecunde pe telefoanele MediaTek/Unisoc
        // (Tecno, Infinix, itel, Blackview, Doogee, Oukitel, Ulefone) și pe cele vechi pe 32 de biți,
        // iar pe firul principal produceau sacadări și „Aplicația nu răspunde” la schimbarea piesei.
        // Playerul predat aici nu mai este folosit de nimeni altcineva.
        @JvmStatic private fun dropLater(old: MediaPlayer?, reset: Boolean) {
            if (old == null) {
                return
            }
            try {
                old.setOnCompletionListener(null)
                old.setOnErrorListener(null)
                old.setOnPreparedListener(null)
                old.setOnInfoListener(null)
            } catch (ignored: RuntimeException) {
            }
            try {
                // Liniște imediată (doar setează volumul pistei, nu așteaptă decodorul).
                old.setVolume(0f, 0f)
            } catch (ignored: RuntimeException) {
            }
            drops.later(Runnable {
                if (reset) {
                    try {
                        old.reset()
                    } catch (ignored: RuntimeException) {
                    }
                }
                try {
                    old.release()
                } catch (ignored: RuntimeException) {
                }
            })
        }
        @JvmStatic private fun closeLoose(fd: ParcelFileDescriptor?) {
            if (fd == null) {
                return
            }
            try {
                fd.close()
            } catch (ignored: Exception) {
            }
        }
        // Durata lipsește (NULL sau 0) pentru piesele încă nescanate: pe Android 11+ un fișier abia
        // descărcat, copiat sau primit prin Bluetooth intră în MediaStore fără durată, iar unele
        // scanere de producător (Huawei, Xiaomi) o lasă goală. Înainte, „duration>5000” le ascundea
        // din bibliotecă. Le primim, dar fără sonerii, notificări și alarme (coloane prezente de la API 1).
        @JvmStatic private fun musicWhere(): String {
            return "(is_music!=0 OR mime_type IN ('audio/flac','audio/x-flac','application/flac','application/x-flac','audio/wav','audio/x-wav','audio/aiff','audio/x-aiff','audio/alac'))" +
                " AND (duration>5000 OR ((duration IS NULL OR duration<=0)" +
                " AND (is_ringtone IS NULL OR is_ringtone=0) AND (is_notification IS NULL OR is_notification=0) AND (is_alarm IS NULL OR is_alarm=0)))"
        }
        @JvmStatic private fun kindOf(name: String): String {
            var dot: Int = name.lastIndexOf('.')
            if (dot < 0 || dot >= name.length - 1) {
                return ""
            }
            return name.substring(dot + 1).uppercase(Locale.ROOT)
        }
    }
}
