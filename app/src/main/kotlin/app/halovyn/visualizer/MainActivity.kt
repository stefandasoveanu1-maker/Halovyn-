package app.halovyn.visualizer

import android.Manifest
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.content.ServiceConnection
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.view.Gravity
import android.widget.FrameLayout
import android.graphics.drawable.GradientDrawable
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.BaseAdapter
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.ArrayList
import java.util.HashSet
import java.util.Locale
import android.app.Activity

open class MainActivity : Activity() {
    private var askedCapture: Boolean = false
    private var waveGestures: GestureDetector? = null
    private var ear: SpeechRecognizer? = null
    private var twoStart: Float = 0f
    private var twoDown: Boolean = false
    private var gestureSent: Boolean = false
    private var voiceDone: Boolean = false
    private var gestureX: Float = 0f
    private var gestureY: Float = 0f
    private var gestureAt: Long = 0L
    private var twoAt: Long = 0L
    private var voiceMic: AudioRecord? = null
    private var voiceThread: Thread? = null
    private var voiceHold: Boolean = false
    // Fereastra e vizibilă (între onStart și onStop). Microfonul pentru gestul vocal se deschide doar atunci.
    private var started: Boolean = false
    private var voiceGap: Int = 0
    private var batteryTick: Runnable? = null
    private var voiceWasLoud: Boolean = false
    private var voiceBurst: Long = 0L
    private val connection = object : ServiceConnection {
    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        try {
            player = (binder as PlaybackService.Local).service()
            // Legarea poate sosi după onStop: atunci ascultătorul se adaugă abia în onStart,
            // ca fereastra ascunsă să nu refacă lista de redare la fiecare piesă.
            if (started) {
                player!!.addListener(refresh)
            } else {
                player!!.addListener(hiddenTick)
            }
            player!!.lowCapture(BatteryPace.leanCapture(prefs!!.getBoolean("battery", false), batPct, batCharging))
            // Legarea poate sosi după onStop (ecran blocat sau Acasă imediat după deschiderea din notificare,
            // mai ales pe telefoanele cu 1-2 GB): atunci vizualizatorul nu se mai vede și nu trebuie pornit,
            // altfel captura rămânea activă în fundal ore întregi.
            if (ownsPlayback() && started) {
                player!!.visuals(true)
            }
            if (isPage()) {
                applyPage(pageName())
            } else {
                reopenSaved()
            }
            render()
            runShortcut()
            if (wantLibrary) {
                wantLibrary = false
                openLibrary()
            }
            if (!pendingPicks.isEmpty()) {
                var picks: ArrayList<Uri> = ArrayList(pendingPicks)
                pendingPicks.clear()
                player!!.add(picks)
                closeSheet()
            }
            var m3u: Uri? = pendingM3u
            if (m3u != null) {
                pendingM3u = null
                sendM3u(pendingMode, m3u)
            }
        } catch (ignored: Throwable) {
        }
    }
    override fun onServiceDisconnected(name: ComponentName) {
        player = null
    }
}
    private var player: PlaybackService? = null
    private var bound: Boolean = false
    // Un singur Runnable pentru toată viața ferestrei: cu „this::render”, fiecare addListener / removeListener
    // primea alt obiect, deci serviciul nu scotea niciodată ascultătorul. Se adunau dubluri la fiecare revenire
    // în aplicație (render de N ori la fiecare schimbare), iar ferestrele închise rămâneau ținute în memorie.
    private val refresh = Runnable { render() }
    // Cât fereastra e ascunsă: doar bifa piesei care pornește și mesajul cu titlul, fără refacerea cozii.
    private val hiddenTick = Runnable {
        try {
            noteTrack()
            markPlayingHidden()
        } catch (ignored: RuntimeException) {
        }
    }
    private var prefs: SharedPreferences? = null
    // Limba în care e afișată această fereastră (aleasă în attachBaseContext).
    private var shownTongue: String = ""
    // Configurația sistemului când s-a creat fereastra; mărimea fontului cu care au fost create textele
    // și ultima mărime raportată de sistem (vezi staleScale).
    private var baseConfig: Configuration? = null
    private var shownScale: Float = 0f
    private var systemScale: Float = 0f
    // Semnul PrefCarry.RESTORED văzut la crearea ferestrei (vezi staleRestore) și ascultătorul lui,
    // ținut în câmp fiindcă SharedPreferences păstrează ascultătorii doar prin referințe slabe.
    private var shownRestore: Long = 0L
    private val restoreWatch: SharedPreferences.OnSharedPreferenceChangeListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (PrefCarry.RESTORED == key && started && !isFinishing() && !isDestroyed() && staleRestore()) {
            recreate()
        }
    }
    private var wave: WaveView? = null
    private var title: TextView? = null
    private var sub: TextView? = null
    private var empty: TextView? = null
    private var seek: SeekBar? = null
    private var seeking: Boolean = false
    // Tragerea barei de derulare (vezi SeekDrag): când s-a trimis ultima căutare și locul încă netrimis.
    private var seekSentAt: Long = -1L
    private var seekWanted: Float = -1f
    private var micOn: Boolean = false
    private var queueMark: Long = 0L
    private var queueHeld: Boolean = false
    private var told = ""
    private var loadingLibrary: Boolean = false
    private var sleepLeftView: TextView? = null
    private var playsView: TextView? = null
    private var heardView: TextView? = null
    private var memoryView: TextView? = null
    private var stateView: TextView? = null
    private var upcomingView: TextView? = null
    private var routeView: TextView? = null
    private val usbAsked = java.util.HashSet<String>()
    private var usbListening: Boolean = false
    private var dolbyPhone: Boolean? = null
    private val usbPermit = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
    }
}
    private var codecView: TextView? = null
    private var lastRoute = "\u0000"
    private var roomAsked: Boolean = false
    private var roomCached = ""
    private var lastCodec = "\u0000"
    private var lastUpcoming = "\u0000"
    private var stateBg: GradientDrawable? = null
    private var lastState = ""
    private var notedTitle: String? = null
    private var followed = -2
    private var clockView: TextView? = null
    private var clockMinute = -1
    private var clockPattern: String? = null
    private var lastMemory = ""
    private var lastSleep = "\u0000"
    private var lastPlays = -1
    private var lastHeard = -1
    private var drawTick: Int = 0
    private var lastShownPos = -1000
    private var lastSeekBar = -1
    private var batteryPref: Boolean = false
    private var powerSave: Boolean = false
    private var powerSeenAt: Long = 0L
    private var wantProbe: Boolean = false
    private var wantHz: Boolean = false
    private var wantSpectrum: Boolean = false
    private var lastShownDur = -1
    private var lastPlace = ""
    // Un singur Runnable, ca removeCallbacks să anuleze căutarea programată la tasta anterioară.
    private val searchTask = Runnable { fillQueue() }
    private val picked = HashSet<String>()
    private var pickedHidden: Boolean = false
    private var mic: AudioRecord? = null
    private var micThread: Thread? = null
    private var mode: Int = 0
    private var color: Int = 0
    private var waveTheme: Int = WaveTheme.NONE
    private val ui: android.os.Handler = SafeHandler("ecran")
    private val clock = object : Runnable {
    override fun run() {
        try {
            paintTime()
            if (player != null && player!!.takeEnded()) {
                Toast.makeText(this@MainActivity, R.string.end_done, Toast.LENGTH_SHORT).show()
            }
            var active: Boolean = micOn || (player != null && player!!.isPlaying())
            if (wave != null) {
                var denied: String = getString(R.string.wave_denied)
                var idleScreen: Boolean = WaveHint.blank(active, micOn, if (player == null) -1 else player!!.count())
                syncEmpty(idleScreen)
                var hint: String = if (idleScreen) "" else WaveHint.pick(active, captureDenied, getString(R.string.wave_idle), denied, denied)
                if (!hint.equals(wave!!.hint)) {
                    wave!!.hint = hint
                    wave!!.setContentDescription(hint)
                    wave!!.invalidate()
                }
                wave!!.playing = active
                if (active && player != null && !micOn) {
                    player!!.loopIfNeeded()
                    wave!!.push(player!!.bands())
                } else if (!active) {
    wave!!.rest()
}
            }
            if (sleepLeftView == null) {
                sleepLeftView = findViewById(R.id.sleep_left)
            }
            var left: Int = if (player == null) 0 else player!!.sleepLeft()
            var sleepText: String = if (left > 0) getString(R.string.sleep_left, left) else ""
            if (!sleepText.equals(lastSleep)) {
                lastSleep = sleepText
                if (sleepLeftView != null) {
                    sleepLeftView!!.setText(sleepText)
                }
                paintSleep(left)
            }
            if (FramePace.meter(wantProbe || wantSpectrum, active, drawTick)) {
                paintProbe()
            }
            paintVolume()
            var saver: Boolean = batteryPref
            if (!saver && android.os.Build.VERSION.SDK_INT >= 34) {
                var now: Long = android.os.SystemClock.elapsedRealtime()
                if (now - powerSeenAt > 5000L) {
                    powerSeenAt = now
                    var power: android.os.PowerManager? = getSystemService(POWER_SERVICE) as? android.os.PowerManager
                    powerSave = power != null && power.isPowerSaveMode()
                }
                saver = powerSave
            }
            var pipOn: Boolean = pipWanted()
            if (pipOn != pipArmed) {
                pipArmed = pipOn
                armPip()
            } else if (pipTitleStale()) {
                armPip()
            }
            ui.postDelayed(this, OemPace.drawMs(RamPace.drawMs(active, saver, miui, heapMb, batPct, batCharging), active, oem).toLong())
        } catch (ignored: Throwable) {
            ui.postDelayed(this, 400)
        }
    }
}
    // Ticul paginilor deschise separat (PageActivity) actualizează timpul și butoanele la 700 ms. Lista
    // cozii se reface la fiecare schimbare din serviciu (refresh); aici doar o dată la 10 ticuri, pentru
    // setările schimbate din altă fereastră. Înainte toată coada (mii de piese) se refăcea la 700 ms pe
    // firul principal: sacadări și baterie pe telefoanele lente pe 32 de biți cu 1-2 GB RAM.
    private var pageTicks: Int = 0
    private val pageTick = object : Runnable {
    override fun run() {
        pageTicks = (pageTicks + 1) % 10
        render(pageTicks == 0)
        ui.postDelayed(this, 700)
    }
}
    open protected fun isPage(): Boolean {
        return false
    }
    open protected fun ownsPlayback(): Boolean {
        return true
    }
    private var entered: Boolean = false
    private var wantLibrary: Boolean = false
    private val pendingPicks = ArrayList<Uri>()
    // Fișierul .m3u ales cât fereastra era refăcută (telefonul a oprit-o ca să elibereze memorie):
    // se trimite serviciului imediat ce se leagă, ca la pendingPicks.
    private var pendingM3u: Uri? = null
    private var pendingMode: Int = M3U_IMPORT
    // Fișierul .m3u de importat din nou după ce utilizatorul dă acces la muzică.
    private var retryImport: Uri? = null
    private var retrySaved: Boolean = false
    private var retryName: String? = null
    // Numele playlistului salvat ales pentru export, cât e deschis selectorul de fișiere; null pentru
    // exportul listei de acum. Se păstrează în onSaveInstanceState, ca după oprirea procesului de
    // către telefon (1-2 GB RAM, Android Go) fișierul ales să primească tot playlistul ales.
    private var exportName: String? = null
    private var wizardOpen: Boolean = false
    // Ghidul arată pasul „Gata” (după alegerea limbii); „Înapoi” se întoarce atunci la limbă.
    private var wizardReady: Boolean = false
    private var captureDenied: Boolean = false
    private var applying: Boolean = false
    private var shownPage = ""
    private val pages = java.util.ArrayDeque<String>()
    // Foaia deschisă în ecranul principal când sistemul a refăcut fereastra (vezi onSaveInstanceState);
    // se redeschide o singură dată, după legarea serviciului.
    private var savedPage: String = ""
    private fun pageName(): String {
        if (!isPage()) {
            return if (shownPage == null) "" else shownPage
        }
        var page: String? = if (getIntent() == null) null else getIntent().getStringExtra("page")
        return if (page == null) "" else page
    }
    private fun openPage(page: String?) {
        if (page == null || page.isEmpty() || applying) {
            return
        }
        if (wizardOpen) {
            var sheet: View? = findViewById(R.id.sheet)
            if (sheet != null && sheet.visibility == View.VISIBLE) {
                return
            }
            wizardOpen = false
        }
        var sheet: View? = findViewById(R.id.sheet)
        if (sheet == null) {
            return
        }
        if (!isPage()) {
            if (page.equals(shownPage) && sheet.getVisibility() == View.VISIBLE) {
                return
            }
            if (shownPage != null && !shownPage.isEmpty() && !shownPage.equals(page)) {
                pages.addLast(shownPage)
            }
            while (pages.size > 12) {
                pages.removeFirst()
            }
            shownPage = page!!
            try {
                applyPage(page!!)
            } catch (error: Throwable) {
                shownPage = ""
                applying = false
                closeSheet()
            }
            return
        }
        if (page.equals(pageName())) {
            return
        }
        var prev: String? = pageName()
        if (prev != null && !prev.isEmpty() && !prev.equals(page)) {
            pages.addLast(prev)
        }
        while (pages.size > 12) {
            pages.removeFirst()
        }
        getIntent().putExtra("page", page)
        try {
            applyPage(page!!)
        } catch (error: Throwable) {
            // Numele excepției merge în jurnal, nu pe ecran: utilizatorul vede un mesaj tradus.
            android.util.Log.w("Halovyn", "pagina de meniu nu s-a deschis", error)
            Toast.makeText(this, R.string.menu_failed, Toast.LENGTH_LONG).show()
        }
    }
    protected fun slide(open: Boolean) {
        var kind: Int = motionKind()
        var enter: Int = R.anim.page_in
        var exit: Int = R.anim.page_out
        if (kind == MotionPace.FADE) {
            enter = R.anim.fade_in
            exit = R.anim.fade_out
        } else if (kind == MotionPace.RISE) {
    enter = R.anim.rise_in
    exit = R.anim.rise_out
} else if (!open) {
    enter = R.anim.page_back_in
    exit = R.anim.page_back_out
}
        overridePendingTransition(enter, exit)
    }
    private fun motionKind(): Int {
        if (prefs != null && prefs!!.getBoolean("lessMotion", false)) {
            return MotionPace.FADE
        }
        return MotionPace.kind(if (prefs == null) MotionPace.SLIDE else prefs!!.getInt("motion", MotionPace.SLIDE))
    }
    override fun attachBaseContext(newBase: Context) {
        try {
            var prefs: SharedPreferences = newBase.getSharedPreferences("halovyn", MODE_PRIVATE)
            var code: String = Langs.current(prefs!!.getString("lang", ""))
            shownTongue = code
            var system: Configuration = Configuration(newBase.getResources().getConfiguration())
            baseConfig = system
            shownScale = system.fontScale
            systemScale = system.fontScale
            var locale: Locale = Locale.forLanguageTag(code)
            // Doar limba și modul întunecat: orientarea, ecranul, densitatea și fontul urmează telefonul (vezi TongueConfig).
            super.attachBaseContext(newBase.createConfigurationContext(TongueConfig.of(locale, true, system.fontScale)))
        } catch (ignored: Throwable) {
            super.attachBaseContext(newBase)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepSaved(savedInstanceState)
        var retry: String? = savedInstanceState?.getString(SAVED_IMPORT)
        if (retry != null && !retry.isEmpty()) {
            retryImport = Uri.parse(retry)
            retrySaved = savedInstanceState?.getBoolean(SAVED_IMPORT_SAVED, false) ?: false
            retryName = savedInstanceState?.getString(SAVED_IMPORT_NAME)
        }
        exportName = savedInstanceState?.getString(SAVED_EXPORT_NAME)
        var system: Configuration? = baseConfig
        if (system != null) {
            TongueConfig.probe(this, system)
        }
        if (ownsPlayback() && savedInstanceState == null) {
            // Citirea crash.txt / hang.txt de pe disc se face în fundal, nu pe firul principal.
            showLastHang()
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::onBackInvoked)
            } catch (ignored: Throwable) {
            }
        }
        try {
            setContentView(R.layout.activity_main)
            dressButtons(findViewById(android.R.id.content))
            mirrorFocus(findViewById(android.R.id.content), rtlLayout())
            fitWindow()
            fitBars()
            ringOnFocus()
        } catch (failed: Throwable) {
            var plain: TextView = TextView(this)
            plain.setText("Halovyn")
            plain.setTextColor(0xFFF4F4F5.toInt())
            plain.setBackgroundColor(0xFF07070B.toInt())
            plain.setGravity(Gravity.CENTER)
            setContentView(plain)
            return
        }
        try {
            prefs = getSharedPreferences("halovyn", MODE_PRIVATE)
            // Citit înaintea oricărei alte setări: dacă semnul e vechi, setările citite mai jos pot fi
            // vechi sau noi; dacă e nou, sunt sigur cele readuse din backup.
            shownRestore = prefs!!.getLong(PrefCarry.RESTORED, 0L)
            // Scurtătura de pe iconiță se ține minte până la legarea serviciului (onStart). La o fereastră
            // refăcută (savedInstanceState) sistemul dă din nou intenția veche, deci nu se repetă.
            if (savedInstanceState == null) {
                takeShortcut(getIntent())
            }
            oem = OemPace.skin(android.os.Build.MANUFACTURER, android.os.Build.BRAND)
            miui = oem == OemPace.MIUI
            var manager: android.app.ActivityManager? = getSystemService(ACTIVITY_SERVICE) as? android.app.ActivityManager
            if (manager != null) {
                heapMb = RamPace.budget(manager.getMemoryClass())
            }
            batteryTick = Runnable { 
    var battery: Intent? = stickyBattery()
    var pct: Int = 100
    var charge: Boolean = false
    if (battery != null) {
        pct = BatteryPace.percent(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
        var status: Int = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        charge = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        batC = BatWatch.celsius(battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0))
    }
    voiceGap = BatteryPace.voiceSleepMs(prefs!!.getBoolean("batterySaver", false), pct, charge)
    batPct = pct
    batCharging = charge
    batSeen = pct
    batChargeSeen = charge
    batSeenAt = android.os.SystemClock.elapsedRealtime()
    if (batCells == null) {
        batCells = getSystemService(BATTERY_SERVICE) as? android.os.BatteryManager
    }
    if (batCells != null) {
        // Serviciul de baterie poate reporni (DeadObjectException) sau poate lipsi pe unele ROM-uri:
        // fără try, excepția oprea definitiv acest ceas (bateria, RAM și pauza gestului vocal înghețate).
        try {
            batMa = BatWatch.milliAmps(batCells!!.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CURRENT_NOW))
        } catch (ignored: RuntimeException) {
        }
    }
    if (charge || batAnchor < 0 || pct > batAnchor) {
        batAnchor = pct
        batAnchorAt = batSeenAt
        batDrain = 0
    } else {
        batDrain = BatWatch.perHour(batAnchor, pct, batSeenAt - batAnchorAt)
    }
    var heap: Runtime = Runtime.getRuntime()
    var used: Long = HeapMark.usedBytes(heap.totalMemory(), heap.freeMemory())
    var max: Long = heap.maxMemory()
    if (used > peakUsed) {
        peakUsed = used
    }
    var level: Int = if (miui) 10 else 15
    used = noteGc(level, batSeenAt, used, max)
    if (used > peakUsed) {
        peakUsed = used
    }
    var usedMb: Long = HeapMark.mega(used)
    var maxMb: Long = HeapMark.mega(max)
    if (usedMb != ramUsed.toLong() || maxMb != ramMax.toLong()) {
        ramUsed = usedMb.toInt()
        ramMax = maxMb.toInt()
        ramLine = HeapMark.line(used, max)
    }
    if (pct != shownPct || charge != shownCharge || batMa != shownMa || batDrain != shownDrain || batC != shownC) {
        shownPct = pct
        shownCharge = charge
        shownMa = batMa
        shownDrain = batDrain
        shownC = batC
        batLine = BatWatch.tail(pct, charge, batMa, batDrain, batC)
    }
    var cpuNow: Long = android.os.Process.getElapsedCpuTime()
    var cpu: Int = CpuWatch.percent(cpuNow, batSeenAt, cpuAt, wallAt)
    if (cpu != -2) {
        if (cpu >= 0) {
            cpuPct = cpu
        }
        cpuAt = cpuNow
        wallAt = batSeenAt
    }
    if (cpuPct != shownCpu) {
        shownCpu = cpuPct
        cpuLine = PerfMark.cpu(cpuPct)
    }
    var nativeBytes: Long = android.os.Debug.getNativeHeapAllocatedSize()
    var nativeMb: Long = HeapMark.mega(nativeBytes)
    var freedBytes: Long = if (lastFreed < 0L) 0L else lastFreed
    var freedMb: Long = HeapMark.mega(freedBytes)
    var peakMb: Long = HeapMark.mega(peakUsed)
    if (HeapMark.moved(usedMb, maxMb, peakMb, nativeMb, freedMb, profileUsed, profileMax, shownPeak, shownNative, shownFreed)) {
        profileUsed = usedMb
        profileMax = maxMb
        shownPeak = peakMb
        shownNative = nativeMb
        shownFreed = freedMb
        profileLine = HeapMark.profile(used, max, peakUsed, nativeBytes, freedBytes)
    }
    if (profileLine !== perfProfile || cpuLine !== perfCpu) {
        perfProfile = profileLine
        perfCpu = cpuLine
        perfLine = PerfMark.line(profileLine, cpuLine)
    }
    var lean: Boolean = BatteryPace.leanCapture(prefs!!.getBoolean("battery", false), pct, charge)
    if (player != null && lean != shownLean) {
        shownLean = lean
        try {
            player!!.lowCapture(lean)
        } catch (ignored: RuntimeException) {
        }
    }
    ui.postDelayed(batteryTick!!, BatteryPace.pollMs(miui, pct, charge).toLong())
    Unit
}
            mode = prefs!!.getInt("mode", 0)
            color = prefs!!.getInt("color", COLORS[0])
            waveTheme = WaveTheme.valid(prefs!!.getInt(WaveTheme.KEY, WaveTheme.NONE))
            wave = findViewById(R.id.wave)
            title = findViewById(R.id.title)
            sub = findViewById(R.id.sub)
            empty = findViewById(R.id.empty)
            seek = findViewById(R.id.seek)
            if (seek != null) {
                speak(seek!!, getString(R.string.seek_name), "", getString(R.string.seek_hint))
            }
            if (wave != null) {
                wave!!.mode = mode
                wave!!.detail = RamPace.detail(prefs!!.getInt("detail", 1), heapMb, miui)
                wave!!.color = color
                wave!!.theme = waveTheme
                wave!!.battery = prefs!!.getBoolean("battery", false)
            }
            bindClicks()
            buildColors()
            paintModes()
            buildJumps()
            leanLists()
            if (isPage()) {
                applyPage(pageName())
            }
            ui.postDelayed({ 
    if (!isFinishing() && !isDestroyed()) {
        explainAll(findViewById(R.id.stage))
    }
}, 5000)
        } catch (ignored: Throwable) {
        }
    }
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (MemoryTrim.dropCache(level) || OemPace.earlyTrim(oem, level)) {
            CacheHold.forget()
            tongueWords.clear()
            dropQueue()
            choiceDetail = null
            explainQueue.clear()
            walkQueue.clear()
            favoriteBuf = BooleanArray(0)
            nameBuf = arrayOfNulls<String>(0)
            releaseSettings()
            var now: Long = android.os.SystemClock.elapsedRealtime()
            var runtime: Runtime = Runtime.getRuntime()
            var used: Long = runtime.totalMemory() - runtime.freeMemory()
            noteGc(level, now, used, runtime.maxMemory())
        }
    }
    override fun onLowMemory() {
        super.onLowMemory()
        onTrimMemory(80)
    }
    private fun forgetSettingsViews() {
        sleepLeftView = null
        playsView = null
        heardView = null
        memoryView = null
        lastSleep = "\u0000"
        lastPlays = -1
        lastHeard = -1
        lastMemory = ""
    }
    private fun releaseSettings() {
        if (!settingsReady || wizardOpen || applying) {
            return
        }
        var sheet: View? = findViewById(R.id.sheet)
        var settings: View? = findViewById(R.id.settings_page)
        if (settings == null) {
            settingsReady = false
            return
        }
        if (sheet != null && sheet.getVisibility() == View.VISIBLE && settings.getVisibility() == View.VISIBLE) {
            return
        }
        var parent: android.view.ViewParent = settings.getParent()
        if (!(parent is android.view.ViewGroup)) {
            return
        }
        var group: android.view.ViewGroup = parent as android.view.ViewGroup
        var index: Int = group.indexOfChild(settings)
        var params: android.view.ViewGroup.LayoutParams? = settings.getLayoutParams()
        group.removeView(settings)
        // Vederile memorate din pagina scoasă ar ține în memorie toată pagina veche, iar după reumflare
        // statisticile (ascultări, minute, memorie, temporizator) s-ar scrie în ele, nu pe ecran.
        forgetSettingsViews()
        try {
            var stub: android.view.ViewStub = android.view.ViewStub(this)
            stub.setId(R.id.settings_stub)
            stub.setInflatedId(R.id.settings_page)
            stub.setLayoutResource(R.layout.settings_body)
            if (params != null) {
                group.addView(stub, index, params)
            } else {
                group.addView(stub, index)
            }
            settingsReady = false
        } catch (ignored: RuntimeException) {
            group.addView(settings, index)
        }
    }
    override fun onStart() {
        super.onStart()
        started = true
        HangWatch.arm(this, 20)
        // Limba s-a schimbat cât timp fereastra era în spate (din altă pagină sau din Setările Android):
        // o refacem o singură dată în limba nouă. Fără buclă: după recreare limbile coincid.
        if (staleTongue() || staleScale() || staleRestore()) {
            recreate()
            return
        }
        try {
            prefs?.registerOnSharedPreferenceChangeListener(restoreWatch)
        } catch (ignored: RuntimeException) {
        }
        syncSystemTongue()
        // Ceasul își recitește formatul (12/24 de ore, limba) și ora la revenirea în aplicație.
        clockPattern = null
        clockMinute = -1
        try {
            if (!bound) {
                var root: View? = findViewById(R.id.root)
                if (root != null) {
                    root.post(this::connectPlayer)
                } else {
                    ui.post(this::connectPlayer)
                }
            } else if (player != null) {
    player!!.removeListener(hiddenTick)
    player!!.addListener(refresh)
    if (ownsPlayback()) {
        player!!.visuals(true)
    }
    if (isPage()) {
        applyPage(pageName())
    }
    render()
    showHiddenPicks()
}
            ui.post(if (ownsPlayback()) clock else pageTick)
            applyVoiceGesture()
            ui.removeCallbacks(batteryTick!!)
            ui.postDelayed(batteryTick!!, 8000)
            listenUsb()
            askUsb()
            // Fereastra refăcută cât e în „imagine în imagine” (mărimea fontului sau setări restaurate schimbate
            // între timp) nu primește onPictureInPictureModeChanged: fără asta, fereastra mică arăta toate
            // butoanele, iar la ieșire elementele nu se mai potriveau. Android 8+, toți producătorii.
            if (Build.VERSION.SDK_INT >= 26 && !inPip) {
                try {
                    if (isInPictureInPictureMode()) {
                        applyPip(true)
                    }
                } catch (ignored: Throwable) {
                }
            }
            fitPane()
            var pane: View? = findViewById(R.id.root)
            if (pane != null) {
                pane.post({ 
    fitPane()
    armPip()
})
            }
        } catch (ignored: Throwable) {
        }
    }
    /**
     * Mărimea fontului s-a schimbat în Setările telefonului (inclusiv scalarea neliniară de pe Android 14+).
     * Activitatea nu se recreează singură (configChanges include fontScale), iar textele deja create își
     * păstrează mărimea veche; pe Android 7.x nici resursele ferestrei deschise nu primesc fontul nou.
     * Comparăm ce raportează sistemul acum cu ce raporta când s-a creat fereastra și o refacem o singură
     * dată. Fără buclă: fereastra nouă pornește cu mărimea curentă, deci valorile coincid.
     */
    private fun staleScale(): Boolean {
        return shownScale > 0f && systemScale > 0f && Math.abs(systemScale - shownScale) > 0.001f
    }
    /**
     * Pe un telefon nou (restaurare Google, Smart Switch, Mi Mover, Clone Phone) PrefCopy readuce setările
     * pe firul „halovyn-setari”, în paralel cu prima deschidere; fereastra creată înainte arăta tema, culoarea
     * și limba implicite. O refacem o singură dată: după recreare semnul citit coincide, deci fără buclă.
     */
    private fun staleRestore(): Boolean {
        try {
            var store: SharedPreferences = prefs ?: return false
            return store.getLong(PrefCarry.RESTORED, 0L) != shownRestore
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    private fun staleTongue(): Boolean {
        try {
            var store: SharedPreferences? = prefs
            return store != null && !shownTongue.isEmpty() && !Langs.current(store.getString("lang", "")).equals(shownTongue)
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    /**
     * Android 13+ arată limba aplicației și în Setări → Aplicații → Halovyn → Limbă (localeConfig).
     * O ținem de acord cu limba din aplicație, în ambele sensuri (vezi LangSync). Apelul către sistem
     * (LocaleManager, prin binder) se face pe un fir de fundal, nu pe firul principal la pornire.
     */
    private fun syncSystemTongue() {
        if (Build.VERSION.SDK_INT < 33) {
            return
        }
        var store: SharedPreferences = prefs ?: return
        var app: Context = getApplicationContext()
        try {
            var sync: Thread = Thread({
                if (Build.VERSION.SDK_INT >= 33 && tongueSync(app, store)) {
                    ui.post({
                        if (!isFinishing() && !isDestroyed() && staleTongue()) {
                            recreate()
                        }
                    })
                }
            }, "halovyn-limba")
            sync.setDaemon(true)
            sync.start()
        } catch (ignored: Throwable) {
        }
    }
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun tongueSync(app: Context, store: SharedPreferences): Boolean {
        synchronized(LangSync) {
            try {
                var manager: android.app.LocaleManager = app.getSystemService(android.app.LocaleManager::class.java) ?: return false
                var list: android.os.LocaleList? = manager.getApplicationLocales()
                var first: Locale? = if (list == null || list.isEmpty()) null else list.get(0)
                var tag: String = if (first == null) "" else first.toLanguageTag()
                var system: String = if (tag.isEmpty() || tag == "und") "" else TongueMatch.pick(tag, Langs.codes())
                var saved: String = store.getString("lang", "") ?: ""
                var synced: String? = if (store.contains(LANG_SYNCED)) (store.getString(LANG_SYNCED, "") ?: "") else null
                var step: LangSync.Step = LangSync.decide(system, saved, synced)
                var push: String? = step.push
                if (push != null) {
                    manager.setApplicationLocales(if (push.isEmpty()) android.os.LocaleList.getEmptyLocaleList() else android.os.LocaleList.forLanguageTags(push))
                }
                var adopt: String? = step.adopt
                var record: String? = step.record
                if (adopt == null && record == null) {
                    return false
                }
                var edit: SharedPreferences.Editor = store.edit()
                if (adopt != null) {
                    if (adopt.isEmpty()) {
                        edit.remove("lang")
                    } else {
                        edit.putString("lang", adopt)
                    }
                }
                if (record != null) {
                    edit.putString(LANG_SYNCED, record)
                }
                // apply(): valoarea e vizibilă imediat în proces (și pentru recreate()), scrierea pe disc e în fundal.
                edit.apply()
                return adopt != null
            } catch (ignored: Throwable) {
                return false
            }
        }
    }
    private fun leanLists() {
        if (!OemPace.heavy(oem) && !RamPace.leanCache(heapMb, miui)) {
            return
        }
        var menu: android.widget.ListView? = findViewById(R.id.menu_list)
        var rows: android.widget.ListView? = findViewById(R.id.list)
        if (menu != null) {
            menu.setScrollingCacheEnabled(false)
        }
        if (rows != null) {
            rows.setScrollingCacheEnabled(false)
        }
    }
    private fun connectPlayer() {
        if (bound || isFinishing()) {
            return
        }
        try {
            var intent: Intent = Intent(this, PlaybackService::class.java)
            bound = bindService(intent, connection, BIND_AUTO_CREATE)
            try {
                startService(intent)
            } catch (ignored: RuntimeException) {
            }
        } catch (ignored: Throwable) {
            bound = false
        }
    }
    // O cădere sau o blocare de data trecută (prinsă de CrashCatch / HangWatch sau raportată de
    // sistem pe Android 11+) se citește în fundal și se arată pe ecranul de eroare,
    // ca omul s-o poată trimite. Căderea are întâietate față de blocare.
    private fun showLastHang() {
        try {
            val app: Context = getApplicationContext()
            val look = Thread({
                val crash: String = CrashCatch.last(app)
                val report: String = if (crash.isNotEmpty()) crash else HangWatch.pending(app)
                if (report.isNotEmpty()) {
                    ui.post({
                        if (!isFinishing() && !isDestroyed()) {
                            try {
                                val open = Intent(this, CrashActivity::class.java)
                                open.putExtra(CrashCatch.EXTRA, report)
                                if (crash.isEmpty()) {
                                    open.putExtra(CrashCatch.KIND, CrashCatch.HANG)
                                }
                                startActivity(open)
                            } catch (ignored: RuntimeException) {
                            }
                        }
                    })
                }
            }, "halovyn-blocari")
            look.setDaemon(true)
            look.start()
        } catch (ignored: Throwable) {
        }
    }
    override fun onResume() {
        super.onResume()
        if (!wizardOpen && prefs != null && !prefs!!.getBoolean("wizardDone", false)) {
            ui.post(this::openWizard)
        }
    }
    /**
     * Ecranul principal ținea foaia deschisă (Setări, Coada, un meniu) și drumul „Înapoi” doar în
     * memorie. Când sistemul reface fereastra (procesul oprit în fundal pe telefoanele cu 1-2 GB RAM
     * și Android Go, recreate() după schimbarea limbii sau a fontului, culorile tapetului pe Android 12+),
     * utilizatorul ajungea înapoi pe ecranul principal și pierdea locul. PageActivity își ține pagina
     * în intent, deci are deja acest lucru.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Pe telefoanele cu memorie puțină sistemul poate închide procesul cât e deschis dialogul de
        // permisiune; fără asta, după „Permite” importul .m3u nu se mai relua.
        var retry: Uri? = retryImport
        if (retry != null) {
            outState.putString(SAVED_IMPORT, retry.toString())
            outState.putBoolean(SAVED_IMPORT_SAVED, retrySaved)
            var named: String? = retryName
            if (named != null) {
                outState.putString(SAVED_IMPORT_NAME, named)
            }
        }
        var named: String? = exportName
        if (named != null) {
            outState.putString(SAVED_EXPORT_NAME, named)
        }
        if (isPage() || wizardOpen) {
            return
        }
        try {
            var sheet: View? = findViewById(R.id.sheet)
            if (shownPage.isEmpty() || sheet == null || sheet.getVisibility() != View.VISIBLE) {
                return
            }
            outState.putString(SAVED_PAGE, shownPage)
            outState.putStringArrayList(SAVED_PAGES, ArrayList(pages))
        } catch (ignored: RuntimeException) {
        }
    }
    private fun keepSaved(state: Bundle?) {
        if (state == null || isPage()) {
            return
        }
        try {
            var page: String? = state.getString(SAVED_PAGE)
            if (page == null || page.isEmpty()) {
                return
            }
            pages.clear()
            var trail: ArrayList<String>? = state.getStringArrayList(SAVED_PAGES)
            if (trail != null) {
                for (item in trail) {
                    // Meniul unei piese ține poziția ei în coadă, care după refacere poate aparține altei piese.
                    if (item != null && !item.isEmpty() && !item.startsWith("track:") && pages.size < 12) {
                        pages.addLast(item)
                    }
                }
            }
            if (page.startsWith("track:")) {
                var prev: String? = pages.pollLast()
                page = if (prev == null) "" else prev
            }
            savedPage = page
        } catch (ignored: RuntimeException) {
            savedPage = ""
            pages.clear()
        }
    }
    private fun reopenSaved() {
        var page: String = savedPage
        savedPage = ""
        if (page.isEmpty() || wizardOpen || isFinishing() || prefs == null || !prefs!!.getBoolean("wizardDone", false)) {
            pages.clear()
            return
        }
        try {
            applyPage(page)
        } catch (ignored: Throwable) {
            applying = false
            closeSheet()
        }
    }
    override fun onBackPressed() {
        goBack()
    }
    private fun onBackInvoked() {
        goBack()
    }
    private fun goBack() {
        if (isFinishing()) {
            return
        }
        if (wizardOpen) {
            wizardBack()
            return
        }
        var sheet: View? = findViewById(R.id.sheet)
        var open: Boolean = sheet != null && sheet.getVisibility() == View.VISIBLE
        if (open && !pages.isEmpty()) {
            var prev: String = pages.removeLast()
            if (isPage() && getIntent() != null) {
                getIntent().putExtra("page", prev)
            } else {
                shownPage = prev
            }
            try {
                applyPage(prev)
            } catch (ignored: Throwable) {
                closeSheet()
            }
            return
        }
        if (open) {
            pages.clear()
            if (isPage()) {
                finish()
            } else {
                closeSheet()
            }
            return
        }
        if (isPage()) {
            finish()
            return
        }
        moveTaskToBack(true)
    }
    /**
     * „Înapoi” în ghidul de la prima deschidere. Înainte nu făcea nimic (pe Android 13+ gestul era
     * prins de OnBackInvokedCallback, pe 7–12 de onBackPressed), iar utilizatorul rămânea fără ieșire.
     * La pasul „Gata” ne întoarcem la alegerea limbii; la alegerea limbii aplicația trece în fundal,
     * cu ghidul păstrat: la întoarcere, onResume nu-l redeschide (wizardOpen rămâne adevărat), iar după
     * oprirea procesului openWizard îl reia de la pasul salvat. Fără recreate și fără buclă.
     */
    private fun wizardBack() {
        try {
            if (wizardReady && !isPage() && prefs != null) {
                showLanguage(true)
                return
            }
        } catch (ignored: Throwable) {
        }
        moveTaskToBack(true)
    }
    private fun safePage(page: String) {
        try {
            openPage(page)
        } catch (ignored: Throwable) {
            closeSheet()
        }
    }
    override fun onStop() {
        ui.removeCallbacks(clock)
        ui.removeCallbacks(pageTick)
        // Căutarea din Coadă întârziată cu 140 ms ar reface lista după releaseLists(), în fundal, adică
        // exact memoria tocmai eliberată. La revenire, render() reface oricum coada vizibilă.
        ui.removeCallbacks(searchTask)
        if (batteryTick != null) {
            ui.removeCallbacks(batteryTick!!)
        }
        started = false
        try {
            prefs?.unregisterOnSharedPreferenceChangeListener(restoreWatch)
        } catch (ignored: RuntimeException) {
        }
        releaseLists()
        saveSearch()
        stopMic()
        // O comandă vocală începută chiar înainte de ieșire ar redeschide microfonul în fundal
        // (onError / onResults cheamă applyVoiceGesture), deci o oprim aici, nu abia în onDestroy.
        stopEar()
        stopVoiceGesture()
        if (usbListening) {
            try {
                unregisterReceiver(usbPermit)
            } catch (ignored: IllegalArgumentException) {
            }
            usbListening = false
        }
        if (ownsPlayback() && player != null) {
            player!!.visuals(false)
        }
        // Cât fereastra nu se vede, serviciul nu mai cere redesenarea ei (coada, etichetele, mesajele):
        // memoria eliberată de releaseLists() nu se mai realocă în fundal. onStart îl adaugă la loc.
        if (player != null) {
            player!!.removeListener(refresh)
            player!!.addListener(hiddenTick)
        }
        super.onStop()
    }
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        TongueConfig.probe(this, newConfig)
        systemScale = newConfig.fontScale
        if (staleScale()) {
            ui.post({
                if (!isFinishing() && !isDestroyed() && staleScale()) {
                    recreate()
                }
            })
        }
        // Pe Android 13+ schimbarea limbii aplicației din Setări ajunge aici (configChanges include locale).
        syncSystemTongue()
        clockPattern = null
        clockMinute = -1
        syncKeysHelp(newConfig)
        // fitPane rulează din ascultătorul de așezare al lui root, după ce acesta are mărimea nouă.
        armPip()
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShortcut(intent)
        askUsb()
        fitPane()
    }
    override fun onDestroy() {
        closeDialog()
        ui.removeCallbacks(clock)
        ui.removeCallbacks(pageTick)
        if (batteryTick != null) {
            ui.removeCallbacks(batteryTick!!)
        }
        stopMic()
        stopEar()
        stopVoiceGesture()
        if (player != null) {
            player!!.removeListener(refresh)
            player!!.removeListener(hiddenTick)
        }
        if (bound) {
            try {
                unbindService(connection)
            } catch (ignored: IllegalArgumentException) {
            }
            bound = false
        }
        // Tot ce mai așteaptă pe firul ecranului (explicațiile de după 5 s, căutarea întârziată, pașii
        // explicațiilor) ținea fereastra închisă în memorie până la rulare, de exemplu la fiecare rotire.
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
    private fun fitWindow() {
    }
    private fun fitBars() {
        var root: View? = findViewById(R.id.root)
        if (root == null) {
            return
        }
        ViewCompat.setOnApplyWindowInsetsListener(root, { view, insets ->
            var bars: androidx.core.graphics.Insets = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            var navId: Int = getResources().getIdentifier("navigation_bar_height", "dimen", "android")
            var nav: Int = if (navId > 0) getResources().getDimensionPixelSize(navId) else dp(48)
            var split: Boolean = isInMultiWindowMode()
            var bottom: Int = BarPad.bottom(Build.VERSION.SDK_INT, bars.bottom, bars.left, bars.right, nav, split)
            // Android 15+ (fereastra e mereu sub bare): adjustResize nu mai micșorează fereastra, deci
            // ridicăm singuri conținutul deasupra tastaturii (câmpurile din Setări, căutarea din Coadă).
            bottom = BarPad.keyboard(Build.VERSION.SDK_INT, bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            view.setPadding(Math.max(0, bars.left), Math.max(0, bars.top), Math.max(0, bars.right), bottom)
            view.post(this::fitScroll)
            insets
        })
        ViewCompat.requestApplyInsets(root)
        // După rotire, ferestre multiple, deschiderea unui pliabil sau schimbarea barelor, scena se
        // potrivește din nou abia când root are dimensiunile noi (în onConfigurationChanged root are
        // încă mărimea veche). post: nu schimbăm parametrii în mijlocul așezării.
        root.addOnLayoutChangeListener({ _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                ui.post(this::fitPane)
            }
        })
    }
    // Închide tastatura de pe ecran după o căutare. Unele telefoane (Android Go, versiuni modificate)
    // pot să nu aibă serviciul de tastatură, deci totul e protejat.
    private fun hideKeyboard(field: View) {
        try {
            var keys: InputMethodManager? = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            keys?.hideSoftInputFromWindow(field.getWindowToken(), 0)
        } catch (ignored: RuntimeException) {
        }
    }
    private fun askNotes() {
        if (isPage() || prefs!!.getBoolean("askedNotes", false)) {
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        prefs!!.edit().putBoolean("askedNotes", true).apply()
        askPermit(Manifest.permission.POST_NOTIFICATIONS, NOTES)
    }
    // Pe telefoanele și tabletele folosite cu tastatură (sau cu accesibilitatea prin comutatoare)
    // nu se vedea ce buton e ales: fundalurile butoanelor nu au stare de focus. Prima dată când un
    // element primește focusul din taste, îi punem un inel care apare doar cât timp e ales. Acoperă
    // și butoanele create din cod (ecou, liste) și pagina de setări. Atingerea nu e afectată.
    private var keyNav: Boolean = false
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.getAction() == KeyEvent.ACTION_DOWN && KeyNav.moves(event.getKeyCode())) {
            keyNav = true
        }
        return super.dispatchKeyEvent(event)
    }
    // Scurtăturile de redare (vezi KeyShort). Activity.onKeyDown primește doar tastele pe care niciun
    // element nu le-a folosit, deci câmpurile de text, listele și bara de derulare își păstrează tastele.
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        try {
            var act: Int = KeyShort.action(keyCode, event.getMetaState(), event.getRepeatCount())
            if (act == KeyShort.HELP && !wizardOpen && !isFinishing()) {
                // Foaia scurtăturilor merge și fără serviciul de redare legat (nu atinge muzica).
                showKeys()
                return true
            }
            if (act != KeyShort.NONE && act != KeyShort.HELP && !wizardOpen && player != null && !isFinishing()) {
                act = KeyShort.mirror(act, getWindow().getDecorView().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL)
                if (act == KeyShort.TOGGLE) {
                    // Pe Android 7.x butoanele nu folosesc încă Spațiul: îl transformăm în apăsare pe
                    // butonul ales din taste, ca pe Android 8+, în loc să pornim muzica.
                    var focus: View? = getCurrentFocus()
                    if (keyNav && focus != null && focus.isClickable() && focus.isEnabled()) {
                        focus.performClick()
                        return true
                    }
                    player!!.toggle()
                } else if (act == KeyShort.NEXT) {
                    player!!.next()
                } else if (act == KeyShort.PREV) {
                    player!!.previous()
                } else if (act == KeyShort.FORWARD) {
                    player!!.nudge(jumpMs())
                } else if (act == KeyShort.BACK) {
                    player!!.nudge(-jumpMs())
                } else if (act == KeyShort.UNDO) {
                    // Într-un câmp de text (căutarea din Coadă, numele unui playlist) Ctrl+Z rămâne al
                    // câmpului: scurtăturile lui se cer abia după Activity.onKeyDown.
                    if (getCurrentFocus() is android.widget.EditText || !player!!.canUndoOrder()) {
                        return super.onKeyDown(keyCode, event)
                    }
                    undoOrder()
                } else if (act == KeyShort.SLOWER || act == KeyShort.FASTER) {
                    // O treaptă (0,05×) la fiecare apăsare, ca butoanele „−” / „+” din Setări > Viteză;
                    // la 0,5× și la 2× tasta nu mai schimbă nimic.
                    var now: Float = nowSpeed()
                    var next: Int = SpeedSteps.nudge(SPEEDS, SpeedSteps.nearest(SPEEDS, now), now, if (act == KeyShort.SLOWER) -1 else 1)
                    if (SPEEDS.isNotEmpty() && SPEEDS[next] != now) {
                        pickSpeed(SPEEDS[next])
                    }
                } else if (act == KeyShort.NORMAL) {
                    if (nowSpeed() != 1f) {
                        pickSpeed(1f)
                    }
                } else if (act == KeyShort.SLEEP) {
                    // Treapta următoare a temporizatorului; un temporizator expirat contează ca oprit.
                    var running: Int = if (player!!.sleepLeft() > 0) player!!.sleepMinutes() else 0
                    var next: Int = KeyShort.nextSleep(running)
                    armSleep(next)
                    // Lista „Temporizator” din Setări, dacă e deschisă, arată treapta nouă.
                    if (findViewById<View>(R.id.sleeps) != null) {
                        buildSleep()
                    }
                    // Mesajul scurt e citit și de TalkBack, deci se aude ce treaptă s-a ales.
                    var left: Int = player!!.sleepLeft()
                    Toast.makeText(this, if (next > 0 && left > 0) getString(R.string.sleep_left, left) else getString(R.string.toggle_off, getString(R.string.time_menu)), Toast.LENGTH_SHORT).show()
                } else if (act == KeyShort.FAVORITE) {
                    // Ca butonul „Favorită” de pe ecranul principal, dar cu lista goală tasta nu face
                    // nimic (nu deschide alegerea fișierelor dintr-o apăsare întâmplătoare).
                    if (player!!.count() == 0) {
                        return super.onKeyDown(keyCode, event)
                    }
                    player!!.toggleFavorite()
                    // Mesajul scurt e citit și de TalkBack: se aude dacă piesa are acum steluță.
                    Toast.makeText(this, getString(if (player!!.favorite()) R.string.toggle_on else R.string.toggle_off, getString(R.string.fav)), Toast.LENGTH_SHORT).show()
                } else if (act == KeyShort.NEXT_FAVORITE) {
                    // Ca „Următoarea favorită” din meniu; cu lista goală tasta nu face nimic.
                    if (player!!.count() == 0) {
                        return super.onKeyDown(keyCode, event)
                    }
                    nextFavorite()
                } else if (act == KeyShort.LIST || act == KeyShort.FIND) {
                    openQueueKeys(act == KeyShort.FIND)
                } else if (act == KeyShort.PLAYLISTS) {
                    // Ca rândul „Playlisturi” din meniul principal: deschide pagina meniului, fără să aleagă
                    // nimic din ea; dacă meniul e deja deschis, openPage nu face nimic.
                    openPage("menu:playlist")
                } else if (act == KeyShort.SETTINGS) {
                    // Ca butonul „Setări”; dacă Setările sunt deja deschise, openPage nu face nimic.
                    openPage("settings")
                } else if (act == KeyShort.REPEAT || act == KeyShort.SHUFFLE) {
                    // Ca butoanele „Repetă” și „Amestecă”: cu butonul blocat din Setări, tasta nu schimbă
                    // nimic, ca o apăsare întâmplătoare să nu strice alegerea blocată.
                    if (!repeatOrShuffleKey(act == KeyShort.REPEAT)) {
                        return super.onKeyDown(keyCode, event)
                    }
                }
                return true
            }
        } catch (ignored: RuntimeException) {
        }
        return super.onKeyDown(keyCode, event)
    }
    // Ctrl+L deschide Lista, Ctrl+F o deschide cu cursorul în căutare (ca butoanele „Listă” și câmpul
    // „Caută în listă”). Dacă Lista e deja deschisă, doar mută cursorul în căutare și selectează textul,
    // ca o căutare nouă să înlocuiască vechea dintr-o tastare. Pagina se arată sincron (applyPage),
    // deci câmpul există imediat; dacă pagina n-a putut fi deschisă (ghidul de început e pe ecran),
    // câmpul ascuns nu primește focusul și nu se întâmplă nimic.
    private fun openQueueKeys(find: Boolean) {
        openPage("queue")
        if (!find) {
            return
        }
        val search: EditText = findViewById<EditText>(R.id.search) ?: return
        if (!search.isShown() || !search.isEnabled()) {
            return
        }
        if (search.requestFocus()) {
            search.selectAll()
        }
    }
    // Ctrl+R trece prin modurile de repetare (oprit → lista → piesa), Ctrl+S pornește sau oprește
    // amestecarea. Mesajul scurt e citit și de TalkBack, ca omul să audă modul ales fără să vadă butonul.
    // Întoarce false dacă butonul e blocat din Setări (tasta rămâne atunci liberă).
    private fun repeatOrShuffleKey(repeat: Boolean): Boolean {
        val play: PlaybackService = player ?: return false
        val store: android.content.SharedPreferences = prefs ?: return false
        if (store.getBoolean(if (repeat) PrefKeys.LOCK_REPEAT else PrefKeys.LOCK_SHUFFLE, false)) {
            return false
        }
        var text: String
        if (repeat) {
            val mode: Int = (play.repeatMode() + 1) % 3
            play.setRepeat(mode)
            // Etichetele butonului au rândul rupt („Repetă\nlista”); în mesaj stau pe un rând.
            text = getString(if (mode == 1) R.string.repeat_all else if (mode == 2) R.string.repeat_one else R.string.repeat_off).replace('\n', ' ')
        } else {
            val on: Boolean = !play.shuffle()
            play.setShuffle(on)
            text = getString(if (on) R.string.toggle_on else R.string.toggle_off, getString(R.string.shuffle))
        }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        return true
    }
    // „Următoarea favorită” (meniul favoritelor, meniul redării, Shift+M). Fără nicio piesă cu steluță în
    // Listă, înainte nu se întâmpla nimic și apăsarea părea pierdută; acum un mesaj scurt, citit și de
    // TalkBack, spune de ce.
    private fun nextFavorite() {
        if (player == null) {
            return
        }
        if (!player!!.nextFavorite()) {
            Toast.makeText(this, R.string.no_favs, Toast.LENGTH_SHORT).show()
        }
    }
    // Scurtăturile de tastatură, câte un rând (nume, tastă, modificatori): aceeași listă pentru
    // ajutorul de sistem (Meta+/) și pentru foaia din aplicație (Setări > Scurtături de tastatură,
    // Ctrl+/ sau „?”), care lipsește la unii producători. Pe ecranele de la dreapta la stânga
    // săgețile se inversează, ca în onKeyDown.
    private fun keyRows(): ArrayList<Triple<String, Int, Int>> {
        var rtl: Boolean = getWindow().getDecorView().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
        var rows: ArrayList<Triple<String, Int, Int>> = ArrayList()
        rows.add(Triple(getString(R.string.key_toggle), KeyEvent.KEYCODE_SPACE, 0))
        rows.add(Triple(getString(R.string.key_next), KeyShort.arrow(true, rtl), KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.key_prev), KeyShort.arrow(false, rtl), KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.key_fwd), KeyShort.arrow(true, rtl), KeyEvent.META_SHIFT_ON))
        rows.add(Triple(getString(R.string.key_back), KeyShort.arrow(false, rtl), KeyEvent.META_SHIFT_ON))
        rows.add(Triple(getString(R.string.undo_order), KeyEvent.KEYCODE_Z, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.speed_down), KeyEvent.KEYCODE_LEFT_BRACKET, 0))
        rows.add(Triple(getString(R.string.speed_up), KeyEvent.KEYCODE_RIGHT_BRACKET, 0))
        rows.add(Triple(getString(R.string.speed) + " " + SpeedSteps.label(1f, getResources().getConfiguration().getLocales().get(0)), KeyEvent.KEYCODE_BACKSLASH, 0))
        rows.add(Triple(getString(R.string.time_menu), KeyEvent.KEYCODE_T, 0))
        rows.add(Triple(getString(R.string.fav) + " / " + getString(R.string.unfav), KeyEvent.KEYCODE_M, 0))
        rows.add(Triple(getString(R.string.next_fav), KeyEvent.KEYCODE_M, KeyEvent.META_SHIFT_ON))
        rows.add(Triple(getString(R.string.queue), KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.search), KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.playlists), KeyEvent.KEYCODE_P, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.settings), KeyEvent.KEYCODE_COMMA, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.repeat), KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.shuffle), KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON))
        rows.add(Triple(getString(R.string.keys_help), KeyEvent.KEYCODE_SLASH, KeyEvent.META_CTRL_ON))
        return rows
    }
    // Lista scurtăturilor din ajutorul de sistem (Meta+/ sau „Comenzi rapide de la tastatură”).
    override fun onProvideKeyboardShortcuts(data: MutableList<android.view.KeyboardShortcutGroup>?, menu: android.view.Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        if (data == null) {
            return
        }
        try {
            var keys: ArrayList<android.view.KeyboardShortcutInfo> = ArrayList()
            for (row in keyRows()) {
                keys.add(android.view.KeyboardShortcutInfo(row.first, row.second, row.third))
            }
            data.add(android.view.KeyboardShortcutGroup(getString(R.string.key_group), keys))
        } catch (ignored: RuntimeException) {
        }
    }
    // Foaia scurtăturilor din aplicație: un rând pe scurtătură, cu tastele îngroșate. Textul se
    // derulează în dialog pe ecranele mici și cu fonturi mari, iar TalkBack îl citește rând cu rând.
    private fun showKeys() {
        try {
            var text: android.text.SpannableStringBuilder = android.text.SpannableStringBuilder()
            var space: String = getString(R.string.key_space)
            for (row in keyRows()) {
                var keys: String = KeyShort.label(row.second, row.third, space)
                if (keys.isEmpty()) {
                    continue
                }
                if (text.length > 0) {
                    text.append("\n")
                }
                var from: Int = text.length
                text.append(keys)
                text.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.append("  \u2014  ").append(row.first)
            }
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.keys_help).setMessage(text).setPositiveButton(R.string.close, null))
        } catch (ignored: RuntimeException) {
        }
    }
    // „Cele mai ascultate” (Setări): primele 10 piese după numărul de redări, cu minutele ascultate din
    // fiecare, plus totalul redărilor și minutele ascultate. Fișierul se citește pe un fir de fundal (fără disc pe firul principal, nici pe
    // telefoanele lente cu 1-2 GB RAM); dialogul se arată doar dacă ecranul încă trăiește. Datele stau
    // doar pe telefon (files/plays-top.txt, exclus din backup) și nu se trimit nicăieri.
    private fun showTopPlays() {
        try {
            val app: Context = getApplicationContext()
            FireStart.spawn("halovyn-statistici", Runnable {
                val top: List<PlayTally.Entry> = PlayTop.top(app, 10)
                ui.post({
                    if (!isFinishing() && !isDestroyed()) {
                        topPlaysDialog(top)
                    }
                })
            })
        } catch (ignored: Throwable) {
        }
    }
    private fun topPlaysDialog(top: List<PlayTally.Entry>) {
        try {
            var text: android.text.SpannableStringBuilder = android.text.SpannableStringBuilder()
            var plays: Int = if (prefs == null) 0 else prefs!!.getInt("plays", 0)
            var seconds: Int = if (player != null) player!!.heard() else if (prefs == null) 0 else prefs!!.getInt("heard", 0)
            text.append(getString(R.string.plays, plays)).append("\n").append(getString(R.string.heard, seconds / 60)).append("\n\n")
            if (top.isEmpty()) {
                text.append(getString(R.string.top_plays_empty))
            }
            var place: Int = 1
            for (entry in top) {
                var name: String = if (entry.name.isEmpty()) getString(R.string.track_untitled) else entry.name
                var from: Int = text.length
                text.append(place.toString()).append(". ").append(name)
                text.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), from, text.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                text.append("  \u2014  ").append(getString(R.string.plays, entry.count))
                // Minutele ascultate de fapt din piesă (din codul 102); piesele numărate înainte au doar redările.
                if (entry.seconds >= 60) {
                    text.append("  \u00B7  ").append(getString(R.string.sleep_min, entry.seconds / 60))
                }
                text.append("\n")
                place++
            }
            text.append("\n").append(getString(R.string.top_plays_note))
            var builder: AlertDialog.Builder = AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.top_plays).setMessage(text).setPositiveButton(R.string.close, null)
            if (!top.isEmpty()) {
                builder.setNeutralButton(R.string.top_plays_clear, { d, w -> askClearTopPlays() })
                builder.setNegativeButton(R.string.top_plays_play, { d, w -> playTopPlays(top) })
            }
            showDialog(builder)
        } catch (ignored: RuntimeException) {
        }
    }
    // „Redă-le”: piesele clasamentului se pun una după alta după piesa curentă (cele care lipsesc intră
    // în listă) și pornește prima. Serviciul schimbă lista pe firul principal, ca la „Urmează”; fără
    // serviciu legat (pornire încă în curs) se arată doar mesajul, fără cădere.
    private fun playTopPlays(top: List<PlayTally.Entry>) {
        try {
            var service: PlaybackService? = player
            var uris: ArrayList<String> = ArrayList<String>(top.size)
            var labels: ArrayList<String> = ArrayList<String>(top.size)
            for (entry in top) {
                uris.add(entry.key)
                labels.add(entry.name)
            }
            var added: Int = if (service == null) -1 else service.playTop(uris, labels)
            if (added < 0) {
                Toast.makeText(this, R.string.top_plays_none, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, getString(R.string.top_plays_added, added), Toast.LENGTH_SHORT).show()
            }
        } catch (ignored: RuntimeException) {
        }
    }

    private fun storeUrl(): String = "https://play.google.com/store/apps/details?id=" + packageName

    /** „Evaluează Halovyn”: aplicația Google Play pe pagina Halovyn; fără ea (de exemplu Huawei/Honor fără
     *  Google), pagina în browser; fără niciuna, un mesaj. Fără bibliotecă nouă, fără permisiuni, fără date. */
    private fun openStorePage() {
        val market = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + packageName))
        market.setPackage("com.android.vending")
        try {
            startActivity(market)
            return
        } catch (ignored: RuntimeException) {
            // ActivityNotFoundException (fără Google Play) sau SecurityException pe unele ROM-uri.
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(storeUrl())))
        } catch (ignored: RuntimeException) {
            Toast.makeText(this, R.string.store_missing, Toast.LENGTH_SHORT).show()
        }
    }

    /** „Recomandă Halovyn”: meniul de distribuire al telefonului, cu un text scurt și linkul din Google Play. */
    private fun shareApp() {
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_SUBJECT, "Halovyn")
        send.putExtra(Intent.EXTRA_TEXT, getString(R.string.share_app_text, storeUrl()))
        try {
            startActivity(Intent.createChooser(send, getString(R.string.share_app)))
        } catch (ignored: RuntimeException) {
            // Meniul de sistem lipsește doar pe ROM-uri foarte tăiate: nu e nimic de arătat în plus.
        }
    }

    // „Despre piesă” (Setări, din codul 106): formatul, frecvența, biții, canalele, debitul, durata,
    // mărimea și locul fișierului piesei care cântă. Adresa și numele vin din memoria serviciului; fișierul
    // și furnizorul se citesc pe un fir de fundal (fără disc pe firul principal, nici pe telefoanele lente
    // pe 32 de biți cu 1-2 GB RAM, nici pe cardul SD sau Google Drive), iar dialogul apare doar dacă
    // ecranul încă trăiește. Rândurile pe care fișierul nu le spune nu se arată.
    private fun showTrackAbout() {
        try {
            var service: PlaybackService? = player
            var uri: android.net.Uri? = if (service == null) null else service.nowTrack()
            if (service == null || uri == null) {
                Toast.makeText(this, R.string.track_about_none, Toast.LENGTH_SHORT).show()
                return
            }
            val app: Context = getApplicationContext()
            val track: android.net.Uri = uri
            val shown: String = service.nowName()
            // Referință slabă: un furnizor lent (Google Drive, card SD) nu ține ecranul în memorie după închidere.
            val screen: java.lang.ref.WeakReference<MainActivity> = java.lang.ref.WeakReference<MainActivity>(this)
            FireStart.spawn("halovyn-despre-piesa", Runnable {
                val facts: TrackAboutRead = TrackAboutRead.read(app, track, shown)
                val alive: MainActivity = screen.get() ?: return@Runnable
                alive.ui.post({
                    val now: MainActivity? = screen.get()
                    if (now != null && !now.isFinishing() && !now.isDestroyed()) {
                        now.trackAboutDialog(facts)
                    }
                })
            })
        } catch (ignored: Throwable) {
        }
    }
    private fun trackAboutDialog(facts: TrackAboutRead) {
        try {
            var locale: Locale = getResources().getConfiguration().getLocales().get(0) ?: Locale.getDefault()
            var text: StringBuilder = StringBuilder()
            var line = { label: Int, value: String ->
                if (!value.isEmpty()) {
                    if (text.length > 0) {
                        text.append("\n")
                    }
                    text.append(getString(label)).append(": ").append(value)
                }
            }
            line(R.string.cat_kind, TrackAbout.format(facts.ext, facts.mime))
            var khz: String = TrackAbout.khz(facts.rate, locale)
            line(R.string.track_about_rate, if (khz.isEmpty()) "" else khz + " kHz")
            var bits: Int = TrackAbout.bits(facts.bits)
            line(R.string.track_about_bits, if (bits > 0) bits.toString() else "")
            var channels: Int = TrackAbout.channels(facts.channels)
            line(R.string.track_about_channels, if (channels > 0) channels.toString() else "")
            var kbps: Int = TrackAbout.kbps(facts.bitrate)
            line(R.string.track_about_bitrate, if (kbps > 0) kbps.toString() + " kbps" else "")
            line(R.string.sort_duration, if (facts.durationMs >= 1000L && facts.durationMs < Int.MAX_VALUE) clock(facts.durationMs.toInt()) else "")
            line(R.string.track_about_size, if (facts.size > 0L) android.text.format.Formatter.formatShortFileSize(this, facts.size) else "")
            line(R.string.track_about_place, if (!facts.folder.isEmpty()) facts.folder else facts.source)
            var title: String = if (facts.name.isEmpty()) getString(R.string.track_untitled) else facts.name
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(title).setMessage(if (text.length == 0) getString(R.string.track_about_unknown) else text.toString()).setPositiveButton(R.string.close, null))
        } catch (ignored: RuntimeException) {
        }
    }
    // Golirea cere o confirmare (o atingere greșită nu șterge lista); totalul redărilor și minutele rămân.
    private fun askClearTopPlays() {
        try {
            val app: Context = getApplicationContext()
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.top_plays_clear).setMessage(R.string.top_plays).setNegativeButton(R.string.sleep_cancel, null).setPositiveButton(R.string.top_plays_clear, { d, w ->
                FireStart.spawn("halovyn-statistici", Runnable { PlayTop.clear(app) })
            }))
        } catch (ignored: RuntimeException) {
        }
    }
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (keyNav && event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            keyNav = false
        }
        return super.dispatchTouchEvent(event)
    }
    private fun ringOnFocus() {
        try {
            getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener({ old, now ->
                // Inelul pleacă de pe elementul vechi, ca să nu reapară singur mai târziu.
                if (old != null && old.getTag(R.id.key_ring) != null) {
                    try {
                        old.setForeground(null)
                        old.setTag(R.id.key_ring, null)
                    } catch (ignored: Throwable) {
                    }
                }
                // Doar după o tastă de navigare: Android iese din „modul tactil” și la pornire sau
                // după unele butoane fizice, iar inelul verde apărea pe telefoanele folosite cu degetul.
                if (keyNav && now != null && !now.isInTouchMode() && now.getForeground() == null && now !is android.widget.EditText) {
                    try {
                        now.setForeground(getDrawable(R.drawable.focus_ring))
                        now.setTag(R.id.key_ring, true)
                    } catch (ignored: Throwable) {
                    }
                }
            })
        } catch (ignored: Throwable) {
        }
    }
    private fun dressButtons(root: View?) {
        if (root == null) {
            return
        }
        if (root is Button) {
            var play: Boolean = root.getId() == R.id.play
            root.setAllCaps(false)
            root.setMinHeight(dp(56))
            root.setMinimumHeight(dp(56))
            root.setTextSize(if (play) 18f else 15f)
            if (play) {
                root.setTextColor(0xFF10210A.toInt())
                root.setBackgroundResource(R.drawable.play_bg)
            } else if (root.getBackground() == null) {
                root.setTextColor(0xFFF3F7EF.toInt())
                root.setBackgroundResource(R.drawable.bg_chip)
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.getChildCount()) {
                dressButtons(root.getChildAt(i))
            }
        }
    }
    private fun tap(id: Int, listener: View.OnClickListener) {
        click(findViewById(id), listener)
    }
    private fun click(view: View?, listener: View.OnClickListener?) {
        if (view == null || listener == null) {
            return
        }
        view.setOnClickListener({ v ->
            if (isFinishing() || isDestroyed()) {
                return@setOnClickListener
            }
            if (wizardOpen) {
                var sheet: View? = findViewById(R.id.sheet)
                if (sheet == null || sheet.visibility != View.VISIBLE) {
                    wizardOpen = false
                }
            }
            try {
                listener.onClick(v)
            } catch (ignored: Throwable) {
            }
        })
    }
    private fun later(listener: android.widget.AdapterView.OnItemClickListener?): android.widget.AdapterView.OnItemClickListener {
        return android.widget.AdapterView.OnItemClickListener { parent, view, position, id ->
            ui.post {
                if (isFinishing() || isDestroyed() || listener == null) {
                    return@post
                }
                listener.onItemClick(parent, view, position, id)
            }
        }
    }
    private var settingsReady: Boolean = false
    private var miui: Boolean = false
    private var oem: Int = 0
    private var heapMb = 256
    private val tongueWords: TongueWords = TongueWords(4)
    private var batPct = 100
    private var batCharging: Boolean = false
    private var shownLean: Boolean = false
    private var batMa: Int = 0
    private var batC: Int = 0
    private var batDrain: Int = 0
    private var batLine = ""
    private var batAnchor = -1
    private var batAnchorAt: Long = 0L
    private var lastGcAt: Long = 0L
    private var lastFreed = -1L
    private var lastGcUsed: Long = 0L
    private var peakUsed: Long = 0L
    private var profileLine = ""
    private var profileUsed = -1L
    private var profileMax = -1L
    private var shownPeak = -1L
    private var shownNative = -1L
    private var shownFreed = -1L
    private var shownPct = -2
    private var shownCharge: Boolean = false
    private var shownMa = -1
    private var shownDrain = -1
    private var shownC = -1
    private var shownCpu = Int.MIN_VALUE
    private var perfProfile = ""
    private var perfCpu = ""
    private var ramLine = ""
    private var ramUsed = -1
    private var ramMax = -1
    private var cpuAt: Long = 0L
    private var wallAt: Long = 0L
    private var cpuPct = -1
    private var cpuLine = ""
    private var perfLine = ""
    private var headLine = "Halovyn"
    private var headIndex = Int.MIN_VALUE
    private var headCount = -1
    private var headRestored: Boolean = false
    private var headBatOn: Boolean = false
    private var headRamOn: Boolean = false
    private var headCpuOn: Boolean = false
    private var headBat = ""
    private var headRam = ""
    private var headCpu = ""
    private var batCells: android.os.BatteryManager? = null
    private var favoriteBuf = BooleanArray(0)
    private var nameBuf = arrayOfNulls<String>(0)
    private fun ensureSettings() {
        if (settingsReady) {
            return
        }
        var stub: View? = findViewById(R.id.settings_stub)
        if (stub is android.view.ViewStub) {
            try {
                (stub as android.view.ViewStub).inflate()
            } catch (ignored: Throwable) {
                return
            }
        }
        if (findViewById<android.view.View>(R.id.settings_page) == null) {
            return
        }
        settingsReady = true
        try {
            bindClicks()
            buildColors()
            buildSpeeds()
            buildSleep()
            buildDetails()
            buildIntros()
            buildOutros()
            buildMotions()
            buildEq()
            paintModes()
            chainRow(intArrayOf(R.id.cat_tab_play, R.id.cat_tab_list, R.id.cat_tab_draw, R.id.cat_tab_screen, R.id.cat_tab_eq, R.id.cat_tab_app, R.id.cat_tab_pick, R.id.cat_tab_out, R.id.cat_tab_gap, R.id.cat_tab_kind, R.id.cat_tab_mark, R.id.cat_tab_fav, R.id.cat_tab_time, R.id.cat_tab_fx, R.id.cat_tab_order, R.id.cat_tab_gesture))
            explainAll(findViewById(R.id.settings_page))
            dressButtons(findViewById(R.id.settings_page))
        } catch (ignored: Throwable) {
            settingsReady = false
        }
    }
    private fun bindClicks() {
        tap(R.id.play, { v -> playOrPick() })
        tap(R.id.prev, { v -> skipOrPick(false) })
        tap(R.id.next, { v -> skipOrPick(true) })
        tap(R.id.shuffle, { v -> 
    if (player != null && !prefs!!.getBoolean(PrefKeys.LOCK_SHUFFLE, false)) {
        player!!.setShuffle(!player!!.shuffle())
    }
})
        tap(R.id.repeat, { v -> 
    if (player != null && !prefs!!.getBoolean(PrefKeys.LOCK_REPEAT, false)) {
        player!!.setRepeat((player!!.repeatMode() + 1) % 3)
    }
})
        // Butonul de viteză de lângă Amestec / Repetare: fiecare atingere trece la 0,75× / 1× / 1,25× /
        // 1,5× / 2×, iar ținut apăsat revine la 1×. Pasul fin (0,05×) rămâne în Setări > Viteză.
        tap(R.id.speed_chip, { v -> pickSpeed(SpeedSteps.cycle(nowSpeed())) })
        findViewById<View>(R.id.speed_chip)?.setOnLongClickListener({ v ->
            if (!isFinishing() && !isDestroyed() && !wizardOpen && nowSpeed() != 1f) {
                pickSpeed(1f)
            }
            true
        })
        tap(R.id.sleep_15, { v -> armSleep(15) })
        tap(R.id.sleep_30, { v -> armSleep(30) })
        tap(R.id.sleep_60, { v -> armSleep(60) })
        tap(R.id.sleep_cancel, { v -> armSleep(0) })
        tap(R.id.fav, { v -> 
    if (player == null || player!!.count() == 0) {
        openFiles()
    } else {
        player!!.toggleFavorite()
    }
})
        tap(R.id.add, { v -> openFiles() })
        tap(R.id.empty, { v -> openFiles() })
        tap(R.id.mic, { v -> askMic() })
        tap(R.id.menu, { v -> safePage("hub") })
        tap(R.id.play_menu, { v -> playMenu() })
        tap(R.id.time_menu, { v -> timeMenu() })
        tap(R.id.back, { v -> goBack() })
        var catTabs: IntArray = intArrayOf(R.id.cat_tab_play, R.id.cat_tab_list, R.id.cat_tab_draw, R.id.cat_tab_screen, R.id.cat_tab_eq, R.id.cat_tab_app, R.id.cat_tab_pick, R.id.cat_tab_out, R.id.cat_tab_gap, R.id.cat_tab_kind, R.id.cat_tab_mark, R.id.cat_tab_fav, R.id.cat_tab_time, R.id.cat_tab_fx, R.id.cat_tab_order, R.id.cat_tab_gesture, R.id.cat_tab_session, R.id.cat_tab_energy, R.id.cat_tab_guard, R.id.cat_tab_find, R.id.cat_tab_genre, R.id.cat_tab_end)
        for (i in 0 until catTabs.size) {
            var tab: Int = i
            var tabView: View? = findViewById(catTabs[i])
            if (tabView != null) {
                click(tabView, { v -> showCategory(tab) })
            }
        }
        bindCheck(R.id.cb_done, "countDone")
        bindCheck(R.id.cb_follow, "followRow")
        bindCheck(R.id.cb_thick, "thickBars", { checked -> 
    if (wave != null) {
        wave!!.thick = checked
        wave!!.invalidate()
    }
})
        bindCheck(R.id.cb_clock, "showClock")
        bindCheck(R.id.cb_eqlock, "eqLock")
        bindCheck(R.id.cb_note, "trackNote")
        bindCheck(R.id.cb_confirm, "confirmPick")
        bindCheck(R.id.cb_keep, "keepCurrent")
        bindCheck(R.id.cb_hide, "hidePicks", { checked -> fillQueue() })
        bindCheck(R.id.cb_hold, "noResume")
        bindCheck(R.id.cb_mark, "markPlay")
        bindCheck(R.id.cb_calm, "calmWave", { checked -> 
    if (wave != null) {
        wave!!.calm = checked
        wave!!.invalidate()
    }
})
        bindCheck(R.id.cb_lock, "lockSeek")
        bindCheck(R.id.cb_eqwire, "eqWire", { checked -> 
    if (player != null) {
        player!!.effects()
    }
})
        bindCheck(R.id.cb_clear, "clearPicks")
        bindCheck(R.id.cb_speaker, "speakerPause")
        bindCheck(R.id.cb_gap, "gap")
        // Implicit pornită, fără s-o scriem în setări: pe un telefon nou PrefCopy readuce din backup doar cheile
        // care lipsesc, iar o valoare implicită scrisă aici, înaintea lui, ar fi șters alegerea pentru totdeauna.
        bindCheck(R.id.cb_mix, "mix", true, null)
        paintMixTime()
        tap(R.id.mix_3, { v -> chooseMix(3) })
        tap(R.id.mix_6, { v -> chooseMix(6) })
        tap(R.id.mix_9, { v -> chooseMix(9) })
        tap(R.id.mix_12, { v -> chooseMix(12) })
        paintPauseFade()
        tap(R.id.fade_0, { v -> choosePauseFade(PauseFade.CHOICES[0]) })
        tap(R.id.fade_1, { v -> choosePauseFade(PauseFade.CHOICES[1]) })
        tap(R.id.fade_2, { v -> choosePauseFade(PauseFade.CHOICES[2]) })
        bindCheck(R.id.cb_hide_played, "hidePlayed", { checked -> fillQueue() })
        var pin: CompoundButton? = findViewById(R.id.cb_pin)
        if (pin != null) {
            pin.setChecked(prefs!!.getBoolean("pinTrack", true))
            pin.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean("pinTrack", checked).apply()
    fillQueue()
})
        }
        bindCheck(R.id.cb_keep_search, "keepSearch", { checked ->
    // Oprită, textul ținut minte se șterge, ca să nu rămână pe telefon o căutare veche.
    if (!checked && prefs != null) {
        keepSearchText(prefs!!, "")
    }
})
        bindCheck(R.id.cb_back_track, "backToTrack")
        bindCheck(R.id.cb_mirror, "mirrorBars", { checked -> 
    if (wave != null) {
        wave!!.mirror = checked
        wave!!.invalidate()
    }
})
        bindCheck(R.id.cb_big, "bigText", { checked -> applyText() })
        bindCheck(R.id.cb_one, "onePick")
        bindCheck(R.id.cb_route_note, "routeNote")
        bindCheck(R.id.cb_no_place, "noPlace")
        bindCheck(R.id.cb_still, "stillWave", { checked -> 
    if (wave != null) {
        wave!!.still = checked
        wave!!.invalidate()
    }
})
        bindCheck(R.id.cb_eq_warn, "eqWarn", { checked -> paintCodec() })
        bindCheck(R.id.cb_same, "sameKind")
        bindCheck(R.id.cb_kind_row, "kindRow", { checked -> fillQueue() })
        bindCheck(R.id.cb_kind, "kindAll", { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_kind_note, "kindNote")
        bindCheck(R.id.cb_hires, "hires", { checked -> 
    if (player != null) {
        player!!.readHiRes()
    }
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_lossless, "losslessNote", { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_unique, "uniqueAdd")
        bindCheck(R.id.cb_halt, "haltOnce")
        bindCheck(R.id.cb_sort_restart, "sortRestart")
        bindCheck(R.id.cb_focus, "focusNote")
        bindCheck(R.id.cb_menu_close, "menuClose")
        bindCheck(R.id.cb_auto_mark, "autoMark")
        bindCheck(R.id.cb_mark_note, "markNote", { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_fav_done, "favDone")
        bindCheck(R.id.cb_fav_note, "favNote")
        bindCheck(R.id.cb_sleep_end, "sleepEnd")
        bindCheck(R.id.cb_sleep_quiet, "sleepQuiet")
        bindCheck(R.id.cb_loud, "loud", { checked -> 
    if (player != null) {
        player!!.setLoud(checked, if (checked) Math.max(1, prefs!!.getInt("loudMb", 200) / 200) else 0)
    }
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_loud_note, "loudNote", { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_probe, "probe", { checked -> 
    wantProbe = checked
    if (player != null) {
        player!!.setProbe()
    }
    paintProbe()
})
        bindCheck(R.id.cb_probe_hz, "probeHz", { checked -> 
    wantHz = checked
    paintProbe()
})
        bindCheck(R.id.cb_spectrum, "spectrum", { checked -> 
    wantSpectrum = checked
    if (player != null) {
        player!!.setProbe()
    }
    paintProbe()
})
        bindCheck(R.id.cb_vol_route, "volRoute")
        bindCheck(R.id.cb_speaker_soft, "speakerSoft")
        bindCheck(R.id.cb_reuse, "reusePlayer")
        bindCheck(R.id.cb_lean, "leanTick")
        bindCheck(R.id.cb_noduck, "noDuck")
        bindCheck(R.id.cb_wave_tap, "waveTap", { checked -> applyGestures() })
        bindCheck(R.id.cb_wave_swipe, "waveSwipe", { checked -> applyGestures() })
        bindCheck(R.id.cb_wave_double, "waveDouble", { checked -> applyGestures() })
        bindCheck(R.id.cb_wave_hold, "waveHold", { checked -> applyGestures() })
        bindCheck(R.id.cb_wave_volume, "waveVolume", { checked -> applyGestures() })
        bindCheck(R.id.cb_wave_two, "waveTwo", { checked -> applyGestures() })
        bindCheck(R.id.cb_skip_toast, "skipToast")
        bindCheck(R.id.cb_title_copy, "titleCopy")
        // Implicit tema întunecată (ca în applyTheme), fără scriere în setări, din același motiv ca „mix”.
        bindCheck(R.id.cb_dark, "darkMode", true, { checked -> applyTheme() })
        bindCheck(R.id.cb_soft, "softTheme", { checked -> applyTheme() })
        bindCheck(R.id.cb_lean_buffer, "leanBuffer")
        bindCheck(R.id.cb_battery, "batterySaver", { checked -> 
    voiceGap = BatteryPace.voiceSleepMs(checked, batteryPercent(), charging())
    ui.removeCallbacks(batteryTick!!)
    ui.post(batteryTick!!)
})
        bindCheck(R.id.cb_voice, "voiceCmd")
        bindCheck(R.id.cb_voice_gesture, "voiceGesture", { checked -> applyVoiceGesture(checked) })
        bindCheck(R.id.cb_note_actions, "noteActions", { checked -> 
    if (player != null) {
        player!!.refreshNote()
    }
})
        bindCheck(R.id.cb_mono, "monoMix", { checked -> 
    if (player != null) {
        player!!.refreshMix()
    }
})
        bindCheck(R.id.cb_haptic, "hapticSkip")
        bindCheck(R.id.cb_large_time, "largeTime", { checked -> paintTime() })
        bindCheck(R.id.cb_pace, PrefKeys.PACE)
        bindCheck(R.id.cb_long, PrefKeys.LONG_TRACK)
        bindCheck(R.id.cb_show_bat, PrefKeys.SHOW_BAT, { checked -> paintTime() })
        bindCheck(R.id.cb_show_ram, PrefKeys.SHOW_RAM, { checked -> paintTime() })
        bindCheck(R.id.cb_save_draw, PrefKeys.SAVE_DRAW, { checked -> applySaveDraw() })
        bindCheck(R.id.cb_smooth, PrefKeys.SMOOTH_ROWS)
        bindCheck(R.id.cb_trim, PrefKeys.TRIM_CACHE)
        bindCheck(R.id.cb_lock_repeat, PrefKeys.LOCK_REPEAT, { checked -> render() })
        bindCheck(R.id.cb_lock_shuffle, PrefKeys.LOCK_SHUFFLE, { checked -> render() })
        bindCheck(R.id.cb_show_ext, PrefKeys.SHOW_EXT, { checked -> render() })
        bindCheck(R.id.cb_seek_case, PrefKeys.SEEK_CASE, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_seek_start, PrefKeys.SEEK_START, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_seek_exact, PrefKeys.SEEK_EXACT, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_seek_fold, PrefKeys.SEEK_FOLD, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_seek_rank, PrefKeys.SEEK_RANK, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_only_flac, PrefKeys.ONLY_FLAC, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_genre_only, PrefKeys.GENRE_ONLY, { checked -> 
    dropQueue()
    fillQueue()
})
        bindCheck(R.id.cb_show_genre, PrefKeys.SHOW_GENRE, { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_show_title, PrefKeys.SHOW_TITLE, { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_show_pub, PrefKeys.SHOW_PUB, { checked -> 
    lastCodec = "\u0000"
    paintCodec()
})
        bindCheck(R.id.cb_end_note, PrefKeys.END_NOTE)
        bindCheck(R.id.cb_end_rewind, PrefKeys.END_REWIND)
        bindCheck(R.id.cb_end_again, PrefKeys.END_AGAIN)
        bindCheck(R.id.cb_driver_note, PrefKeys.DRIVER_NOTE)
        bindCheck(R.id.cb_dsd_hold, PrefKeys.DSD_HOLD)
        bindCheck(R.id.cb_spatial_off, PrefKeys.SPATIAL_OFF)
        tap(R.id.end_menu, { v -> endMenu() })
        tap(R.id.driver_menu, { v -> driverMenu() })
        tap(R.id.genre_menu, { v -> genreMenu() })
        tap(R.id.guard_menu, { v -> guardMenu() })
        tap(R.id.find_menu, { v -> findMenu() })
        tap(R.id.gesture_menu, { v -> gestureMenu() })
        tap(R.id.session_menu, { v -> sessionMenu() })
        tap(R.id.energy_menu, { v -> energyMenu() })
        applyGestures()
        applyTheme()
        bindPhrases()
        if (title != null) {
            title!!.setOnLongClickListener({ v -> 
    if (!prefs!!.getBoolean("titleCopy", false)) {
        return@setOnLongClickListener false
    }
    copyTitle(title!!.getText().toString())
    return@setOnLongClickListener true
})
        }
        tap(R.id.pace_menu, { v -> paceMenu() })
        tap(R.id.volume_menu, { v -> volumeMenu() })
        tap(R.id.process_menu, { v -> processMenu() })
        tap(R.id.analyze_menu, { v -> analyzeMenu() })
        if (wave != null) {
            wave!!.still = prefs!!.getBoolean("stillWave", false)
        }
        applySaveDraw()
        if (wave != null) {
            wave!!.mirror = prefs!!.getBoolean("mirrorBars", false)
        }
        applyText()
        if (wave != null) {
            wave!!.calm = prefs!!.getBoolean("calmWave", false)
        }
        if (wave != null) {
            wave!!.thick = prefs!!.getBoolean("thickBars", false)
        }
        tap(R.id.clear, { v -> showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.clear).setMessage(R.string.clear_body).setPositiveButton(R.string.clear, { dialog, which -> 
    if (player != null) {
        player!!.clear()
    }
}).setNegativeButton(R.string.not_now, null)) })
        tap(R.id.mode_bars, { v -> setMode(0) })
        tap(R.id.mode_circle, { v -> setMode(1) })
        tap(R.id.mode_rings, { v -> setMode(2) })
        tap(R.id.about, { v -> showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.about).setMessage(R.string.about_body).setPositiveButton(R.string.close, null)) })
        tap(R.id.language, { v -> chooseLanguage() })
        tap(R.id.keys_help, { v -> showKeys() })
        tap(R.id.top_plays, { v -> showTopPlays() })
        tap(R.id.track_about, { v -> showTrackAbout() })
        tap(R.id.rate_app, { v -> openStorePage() })
        tap(R.id.share_app, { v -> shareApp() })
        tap(R.id.back10, { v -> 
    if (player != null) {
        player!!.nudge(-jumpMs())
    }
})
        tap(R.id.fwd10, { v -> 
    if (player != null) {
        player!!.nudge(jumpMs())
    }
})
        tap(R.id.filter_all, { v -> 
    prefs!!.edit().putBoolean("favOnly", false).apply()
    fillQueue()
})
        tap(R.id.filter_fav, { v -> 
    prefs!!.edit().putBoolean("favOnly", true).apply()
    fillQueue()
})
        tap(R.id.sort_name, { v -> 
    if (player != null) {
        player!!.sortByName(true)
    }
})
        tap(R.id.sort_artist, { v -> 
    if (player != null) {
        player!!.sortByArtist()
    }
})
        tap(R.id.sort_album, { v -> sortByFacts(TrackFacts.BY_ALBUM) })
        tap(R.id.sort_duration, { v -> sortByFacts(TrackFacts.BY_DURATION) })
        tap(R.id.sort_date, { v -> sortByFacts(TrackFacts.BY_DATE) })
        tap(R.id.sort_za, { v -> 
    if (player != null) {
        player!!.sortByName(false)
    }
})
        tap(R.id.dedupe, { v -> 
    if (player != null) {
        player!!.dedupe()
    }
})
        tap(R.id.to_top, { v -> 
    if (player != null) {
        player!!.bringToTop()
    }
})
        tap(R.id.reverse, { v -> 
    if (player != null) {
        player!!.reverse()
    }
})
        tap(R.id.mix, { v -> 
    if (player != null) {
        player!!.shuffleOrder()
    }
})
        tap(R.id.list_menu, { v -> queueMenu() })
        tap(R.id.order_menu, { v -> orderMenu() })
        tap(R.id.mark_a, { v -> 
    if (player == null) {
        return@tap
    }
    player!!.markA()
    Toast.makeText(this, R.string.loop_set, Toast.LENGTH_SHORT).show()
})
        tap(R.id.mark_b, { v -> 
    if (player == null) {
        return@tap
    }
    player!!.markB()
    Toast.makeText(this, R.string.loop_set, Toast.LENGTH_SHORT).show()
})
        tap(R.id.loop_off, { v -> 
    if (player != null) {
        player!!.clearLoop()
    }
})
        tap(R.id.reveal, { v -> revealCurrent() })
        tap(R.id.search_recent, { v -> showSearchHistory() })
        tap(R.id.fault_retry, { v -> 
    if (player == null) {
        return@tap
    }
    var at: Int = player!!.faultIndex()
    if (at >= 0) {
        player!!.playIndex(at, false)
    }
})
        tap(R.id.fault_hide, { v -> 
    if (player != null) {
        player!!.clearFault()
    }
})
        tap(R.id.fault_menu, { v -> faultMenu() })
        tap(R.id.off_list, { v -> 
    prefs!!.edit().putBoolean("favOnly", false).apply()
    var search: EditText? = findViewById(R.id.search)
    if (search != null) {
        search.setText("")
    }
    fillQueue()
})
        tap(R.id.pick_all, { v -> pickVisible(true) })
        tap(R.id.pick_none, { v -> pickVisible(false) })
        tap(R.id.pick_fav, { v -> 
    if (player == null || picked.isEmpty()) {
        return@tap
    }
    player!!.favoriteKeys(HashSet<String>(picked) as Set<String>)
    fillQueue()
})
        tap(R.id.pick_remove, { v -> askRemovePicked() })
        tap(R.id.pick_top, { v -> placePicked(true) })
        tap(R.id.pick_end, { v -> placePicked(false) })
        tap(R.id.pick_invert, { v -> invertPicked() })
        tap(R.id.pick_from, { v -> pickFromCurrent() })
        tap(R.id.library, { v -> openLibrary() })
        tap(R.id.undo_clear, { v -> 
    if (player != null) {
        player!!.undoClear()
    }
})
        tap(R.id.undo_order, { v -> undoOrder() })
        tap(R.id.undo_order_set, { v -> undoOrder() })
        tap(R.id.keep_list, { v -> 
    if (player == null) {
        return@tap
    }
    var service: PlaybackService = player!!
    service.keepList({ kept ->
        Toast.makeText(service, if (kept) R.string.kept_done else R.string.list_save_failed, Toast.LENGTH_SHORT).show()
    })
})
        tap(R.id.bring_list, { v -> 
    if (player == null) {
        return@tap
    }
    var service: PlaybackService = player!!
    service.bringKept({ added -> Toast.makeText(service, service.getString(R.string.brought, added), Toast.LENGTH_SHORT).show() })
})
        tap(R.id.playlists, { v -> playlistMenu() })
        var remain: Switch? = findViewById(R.id.remain)
        if (remain != null) {
            remain.setChecked(prefs!!.getBoolean("remain", false))
            remain.setOnCheckedChangeListener({ button, checked -> prefs!!.edit().putBoolean("remain", checked).apply() })
        }
        tap(R.id.eq_reset, { v -> 
    if (player != null) {
        player!!.resetEq()
    }
    buildEq()
})
        tap(R.id.keep_curve, { v -> 
    var saved: Boolean = player != null && player!!.keepCurve()
    Toast.makeText(this, if (saved) R.string.curve_saved else R.string.curve_empty, Toast.LENGTH_SHORT).show()
})
        tap(R.id.load_curve, { v -> 
    var loaded: Boolean = player != null && player!!.loadCurve()
    Toast.makeText(this, if (loaded) R.string.curve_loaded else R.string.curve_empty, Toast.LENGTH_SHORT).show()
    if (loaded) {
        buildEq()
    }
})
        tap(R.id.copy_title, { v -> 
    if (player == null) {
        return@tap
    }
    var clips: ClipboardManager? = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
    if (clips == null) {
        return@tap
    }
    clips.setPrimaryClip(ClipData.newPlainText("Halovyn", player!!.title()))
    Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
})
        tap(R.id.trim_marks, { v -> 
    if (player == null) {
        return@tap
    }
    var trimmed: Int = player!!.trimMarks()
    Toast.makeText(this, if (trimmed < 0) getString(R.string.state_loading) else getString(R.string.trimmed, trimmed), Toast.LENGTH_SHORT).show()
})
        var stay: Switch? = findViewById(R.id.stay)
        if (stay != null) {
            stay.setChecked(prefs!!.getBoolean("stay", false))
            stay.setOnCheckedChangeListener({ button, checked -> prefs!!.edit().putBoolean("stay", checked).apply() })
        }
        var dimPause: Switch? = findViewById(R.id.dim_pause)
        if (dimPause != null) {
            dimPause.setChecked(prefs!!.getBoolean("dimPause", false))
            dimPause.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean("dimPause", checked).apply()
    applyGlow()
})
        }
        var glow: SeekBar? = findViewById(R.id.glow)
        if (glow != null) {
            glow.setProgress(prefs!!.getInt("glow", 100))
            glow.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        if (!fromUser) {
            return
        }
        prefs!!.edit().putInt("glow", progress).apply()
        applyGlow()
    }
    override fun onStartTrackingTouch(bar: SeekBar) {
    }
    override fun onStopTrackingTouch(bar: SeekBar) {
    }
})
        }
        var resume: Switch? = findViewById(R.id.resume)
        if (resume != null) {
            resume.setChecked(prefs!!.getBoolean("resume", true))
            resume.setOnCheckedChangeListener({ button, checked -> prefs!!.edit().putBoolean("resume", checked).apply() })
        }
        var favNext: Switch? = findViewById(R.id.fav_next)
        if (favNext != null) {
            favNext.setChecked(prefs!!.getBoolean("favNext", false))
            favNext.setOnCheckedChangeListener({ button, checked -> prefs!!.edit().putBoolean("favNext", checked).apply() })
        }
        tap(R.id.forget, { v -> 
    if (player == null) {
        return@tap
    }
    player!!.forgetPlaces()
    Toast.makeText(this, R.string.forget_done, Toast.LENGTH_SHORT).show()
})
        if (seek != null) {
            seek!!.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null && !prefs!!.getBoolean("lockSeek", false)) {
            var ratio: Float = (progress).toFloat() / 1000f
            var now: Long = android.os.SystemClock.uptimeMillis()
            if (SeekDrag.sendNow(seeking, now, seekSentAt)) {
                player!!.seekRatio(ratio)
                seekSentAt = now
                seekWanted = -1f
            } else {
                seekWanted = ratio
            }
        }
    }
    override fun onStartTrackingTouch(bar: SeekBar) {
        seeking = true
        seekSentAt = -1L
        seekWanted = -1f
    }
    override fun onStopTrackingTouch(bar: SeekBar) {
        seeking = false
        // Locul unde s-a ridicat degetul se trimite mereu, chiar dacă a venit între două căutări.
        if (seekWanted >= 0f && player != null && !prefs!!.getBoolean("lockSeek", false)) {
            player!!.seekRatio(seekWanted)
        }
        seekWanted = -1f
        seekSentAt = -1L
        // Bara se repictează din poziția reală: cu „Blochează derularea” sau dacă motorul a refuzat
        // căutarea, rămânea unde a lăsat-o degetul până se schimba poziția (în pauză, la nesfârșit).
        lastSeekBar = -1
    }
})
        }
        var volume: SeekBar? = findViewById(R.id.volume)
        if (volume != null) {
            volume.setProgress(Math.round(prefs!!.getFloat("volume", 1f) * 100))
            volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null) {
            player!!.setVolume((progress).toFloat() / 100f)
        }
    }
    override fun onStartTrackingTouch(bar: SeekBar) {
    }
    override fun onStopTrackingTouch(bar: SeekBar) {
    }
})
        }
        var balance: SeekBar? = findViewById(R.id.balance)
        var balanceValue: TextView? = findViewById(R.id.balance_value)
        if (balance != null && balanceValue != null) {
            var savedBalance: Int = prefs!!.getInt("balance", 0)
            balance.setProgress(savedBalance + 100)
            balanceValue.setText(balanceText(savedBalance))
            balance.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        var value: Int = progress - 100
        balanceValue.setText(balanceText(value))
        if (fromUser && player != null) {
            player!!.setBalance(value)
        }
    }
    override fun onStartTrackingTouch(bar: SeekBar) {
    }
    override fun onStopTrackingTouch(bar: SeekBar) {
    }
})
        }
        tap(R.id.restart, { v -> 
    if (player != null) {
        player!!.restart()
    }
})
        tap(R.id.center, { v -> 
    prefs!!.edit().putInt("balance", 0).apply()
    var balanceBar: SeekBar? = findViewById(R.id.balance)
    var balanceLabel: TextView? = findViewById(R.id.balance_value)
    if (balanceBar != null) {
        balanceBar.setProgress(100)
    }
    if (balanceLabel != null) {
        balanceLabel.setText(balanceText(0))
    }
    if (player != null) {
        player!!.setBalance(0)
    }
})
        var unplug: Switch? = findViewById(R.id.unplug)
        if (unplug != null) {
            unplug.setChecked(prefs!!.getBoolean("unplug", false))
            unplug.setOnCheckedChangeListener({ button, checked -> prefs!!.edit().putBoolean("unplug", checked).apply() })
        }
        tap(R.id.plain, { v -> 
    if (player != null) {
        player!!.plainPlayback()
    } else {
        prefs!!.edit().putFloat("speed", 1f).putInt("balance", 0).putInt("intro", 0).putInt("outro", 0).putBoolean("remain", false).apply()
    }
    var balanceBar: SeekBar? = findViewById(R.id.balance)
    var balanceLabel: TextView? = findViewById(R.id.balance_value)
    var remainBox: Switch? = findViewById(R.id.remain)
    if (balanceBar != null) {
        balanceBar.setProgress(100)
    }
    if (balanceLabel != null) {
        balanceLabel.setText(balanceText(0))
    }
    if (remainBox != null) {
        remainBox.setChecked(false)
    }
    buildSpeeds()
    buildIntros()
    buildOutros()
})
        tap(R.id.hold_mark, { v -> 
    if (player == null) {
        return@tap
    }
    player!!.holdMark()
    Toast.makeText(this, R.string.mark_saved, Toast.LENGTH_SHORT).show()
})
        tap(R.id.go_mark, { v -> 
    if (player == null) {
        return@tap
    }
    var found: Boolean = player!!.goToMark()
    Toast.makeText(this, if (found) R.string.mark_back else R.string.mark_missing, Toast.LENGTH_SHORT).show()
})
        var sensitivity: SeekBar? = findViewById(R.id.sensitivity)
        if (sensitivity != null) {
            sensitivity.setProgress(Math.round((prefs!!.getFloat("sens", 1.15f) - 0.45f) / 1.85f * (100).toFloat()))
            sensitivity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null) {
            player!!.setSensitivity(0.45f + (progress).toFloat() / 100f * 1.85f)
        }
    }
    override fun onStartTrackingTouch(bar: SeekBar) {
    }
    override fun onStopTrackingTouch(bar: SeekBar) {
    }
})
        }
        var wake: Switch? = findViewById(R.id.wake)
        if (wake != null) {
            wake.setChecked(prefs!!.getBoolean("wake", false))
            wake.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean("wake", checked).apply()
    applyWake()
})
        }
        batteryPref = prefs!!.getBoolean("battery", false)
        wantProbe = prefs!!.getBoolean("probe", false)
        wantHz = prefs!!.getBoolean("probeHz", false)
        wantSpectrum = prefs!!.getBoolean("spectrum", false)
        var battery: Switch? = findViewById(R.id.battery)
        if (battery != null) {
            battery.setChecked(prefs!!.getBoolean("battery", false))
            battery.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean("battery", checked).apply()
    batteryPref = checked
    if (wave != null) {
        wave!!.battery = checked
    }
    // Doar fereastra principală, vizibilă, repornește captura cu noua rată; dintr-o pagină de setări
    // (sau cu fereastra principală oprită) captura ar fi pornit fără să se vadă nimic.
    if (player != null && player!!.isPlaying() && ownsPlayback() && started) {
        player!!.visuals(false)
        player!!.visuals(true)
    }
})
        }
        var search: EditText? = findViewById(R.id.search)
        if (search != null && search.getTag() == null) {
            search.setTag("1")
            search.addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
    }
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        ui.removeCallbacks(searchTask)
        ui.postDelayed(searchTask, 140)
    }
    override fun afterTextChanged(s: Editable) {
    }
})
            // Tasta „Caută” de pe tastatura de pe ecran (sau Enter pe o tastatură fizică) caută imediat
            // și închide tastatura, ca lista găsită să se vadă întreagă și pe ecranele mici.
            search.setOnEditorActionListener({ field, actionId, event ->
                if (!KeyNav.enter(actionId, if (event == null) -1 else event.getKeyCode(), if (event == null) -1 else event.getAction())) {
                    // Ridicarea lui Enter o consumăm și pe ea, ca să nu ajungă mai departe ca tastă nefolosită.
                return@setOnEditorActionListener event != null && KeyNav.isEnter(event.getKeyCode())
                }
                ui.removeCallbacks(searchTask)
                searchTask.run()
                rememberSearch(field.getText()?.toString())
                hideKeyboard(field)
                true
            })
            var memory: UiMemory = UiMemory.unpack(prefs!!.getString("ui", ""))
            if (prefs!!.getBoolean("keepSearch", false) && !memory.search.isEmpty()) {
                search.setText(memory.search)
            }
        }
    }
    private fun applyPage(pageIn: String?) {
        var page = pageIn
        if (applying) {
            return
        }
        applying = true
        try {
            if (page == null || page.isEmpty()) {
                page = "hub"
            }
            if (page.startsWith("cat:")) {
                ensureSettings()
            }
            if (isPage() && getIntent() != null) {
                getIntent().putExtra("page", page)
            } else {
                shownPage = page!!
            }
            var stage: View? = findViewById(R.id.stage)
            if (stage != null) {
                stage.setVisibility(View.GONE)
            }
            var sheet: View? = findViewById(R.id.sheet)
            var back: Button? = findViewById(R.id.back)
            if (sheet == null || back == null) {
                return
            }
            sheet.setVisibility(View.VISIBLE)
            parkGo()
            back.setText(R.string.back_page)
            click(back, { v -> goBack() })
            hide(R.id.queue_page)
            hide(R.id.settings_page)
            hide(R.id.menu_page)
            var shownId: Int = R.id.menu_page
            if ("queue".equals(page)) {
                shownId = R.id.queue_page
            } else if (page.startsWith("cat:")) {
    shownId = R.id.settings_page
}
            onlyPage(shownId)
            if ("queue".equals(page)) {
                findViewById<android.view.View>(R.id.queue_page).setVisibility(View.VISIBLE)
                fillQueue()
                // „Deschide lista la piesa care cântă” (Setări > Listă) face la fiecare deschidere ce face
                // „reveal” când lista e cerută anume pentru piesa curentă.
                if (getIntent().getBooleanExtra("reveal", false) || prefs!!.getBoolean("backToTrack", false)) {
                    scrollToCurrent()
                }
            } else if (page.startsWith("cat:")) {
    var settings: View? = findViewById(R.id.settings_page)
    if (settings == null) {
        return
    }
    settings.setVisibility(View.VISIBLE)
    var tabs: View? = findViewById(R.id.cat_tabs)
    if (tabs != null) {
        tabs.setVisibility(View.GONE)
    }
    var which: Int = 0
    try {
        which = java.lang.Integer.parseInt(page.substring(4))
    } catch (ignored: NumberFormatException) {
    }
    showCategory(which)
} else if ("settings".equals(page)) {
    fillSettingsHome()
} else if ("menu:play".equals(page)) {
    playMenu()
} else if ("menu:time".equals(page)) {
    timeMenu()
} else if ("menu:process".equals(page)) {
    processMenu()
} else if ("menu:volume".equals(page)) {
    volumeMenu()
} else if ("menu:analyze".equals(page)) {
    analyzeMenu()
} else if ("menu:fav".equals(page)) {
    favMenu()
} else if ("menu:list".equals(page)) {
    queueMenu()
} else if ("menu:order".equals(page)) {
    orderMenu()
} else if ("menu:pace".equals(page)) {
    paceMenu()
} else if ("menu:gesture".equals(page)) {
    gestureMenu()
} else if ("menu:session".equals(page)) {
    sessionMenu()
} else if ("menu:energy".equals(page)) {
    energyMenu()
} else if ("menu:guard".equals(page)) {
    guardMenu()
} else if ("menu:find".equals(page)) {
    findMenu()
} else if ("menu:genre".equals(page)) {
    genreMenu()
} else if ("menu:end".equals(page)) {
    endMenu()
} else if ("menu:driver".equals(page)) {
    driverMenu()
} else if ("menu:fault".equals(page)) {
    faultMenu()
} else if ("menu:log".equals(page)) {
    showFaultLog()
} else if ("menu:playlist".equals(page)) {
    playlistMenu()
} else if ("menu:plopen".equals(page)) {
    pickPlaylist(PL_OPEN)
} else if ("menu:pldel".equals(page)) {
    pickPlaylist(PL_DELETE)
} else if ("menu:plexp".equals(page)) {
    pickPlaylist(PL_EXPORT)
} else if ("menu:plren".equals(page)) {
    pickPlaylist(PL_RENAME)
} else if ("menu:plcopy".equals(page)) {
    pickPlaylist(PL_COPY)
} else if ("menu:pladd".equals(page)) {
    pickPlaylist(PL_ADD)
} else if ("menu:plpicks".equals(page)) {
    pickPlaylist(PL_PICKS)
} else if ("menu:pltrim".equals(page)) {
    pickPlaylist(PL_TRIM)
} else if (page.startsWith(PL_TRIM_PAGE)) {
    trimPlaylist(page.substring(PL_TRIM_PAGE.length), -1, 0)
} else if (page.startsWith(PL_TRACK_PAGE)) {
    pickPlaylist(PL_TRACK, page)
} else if (page.startsWith("track:")) {
    trackMenu(trackAt(page!!))
} else {
    fillHub()
}
            entered = true
            try {
                markPage()
            } catch (ignored: Throwable) {
            }
        } finally {
            applying = false
        }
    }
    private fun hide(id: Int) {
        var view: View? = findViewById(id)
        if (view != null) {
            view.setVisibility(View.GONE)
        }
    }
    private fun onlyPage(show: Int) {
        var ids: IntArray = intArrayOf(R.id.menu_page, R.id.queue_page, R.id.settings_page)
        for (id in ids) {
            var view: View? = findViewById(id)
            if (view == null) {
                continue
            }
            var on: Boolean = id == show
            view.setVisibility(if (on) View.VISIBLE else View.GONE)
            var raw: ViewGroup.LayoutParams = view.getLayoutParams()
            if (raw is LinearLayout.LayoutParams) {
                var lp: LinearLayout.LayoutParams = raw as LinearLayout.LayoutParams
                lp.width = LinearLayout.LayoutParams.MATCH_PARENT
                lp.height = 0
                lp.weight = if (on) 1f else 0f
                view.setLayoutParams(lp)
            }
        }
    }
    private fun closeSheet() {
        parkGo()
        findViewById<android.view.View>(R.id.sheet).setVisibility(View.GONE)
        var stage: View? = findViewById(R.id.stage)
        if (stage != null) {
            stage.setVisibility(View.VISIBLE)
            stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO)
        }
        if (!isPage()) {
            shownPage = ""
        }
        pages.clear()
    }
    private fun markPage() {
        var stage: View? = findViewById(R.id.stage)
        if (stage != null) {
            stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
        }
        var sheet: View? = findViewById(R.id.sheet)
        var name: CharSequence? = getString(R.string.hub)
        var menuTitle: TextView? = findViewById(R.id.menu_title)
        var menuPage: View? = findViewById(R.id.menu_page)
        if (menuPage != null && menuPage.getVisibility() == View.VISIBLE && menuTitle != null && menuTitle.getText().length > 0) {
            name = menuTitle.getText()
        } else if (findViewById<android.view.View>(R.id.queue_page) != null && findViewById<android.view.View>(R.id.queue_page).getVisibility() == View.VISIBLE) {
    name = getString(R.string.queue)
} else if (findViewById<android.view.View>(R.id.settings_page) != null && findViewById<android.view.View>(R.id.settings_page).getVisibility() == View.VISIBLE) {
    name = getString(R.string.settings)
}
        if (sheet != null && Build.VERSION.SDK_INT >= 28 && name != null) {
            sheet.setAccessibilityPaneTitle(name)
        }
    }
    private fun trackAt(page: String): Int {
        try {
            return java.lang.Integer.parseInt(page.substring(6))
        } catch (ignored: NumberFormatException) {
            return -1
        }
    }
    // Dialogul deschis acum: îl închidem în onDestroy (care rulează și la fiecare recreate()),
    // ca fereastra lui să nu rămână scăpată și să nu țină activitatea veche în memorie.
    private var openDialog: AlertDialog? = null
    private fun closeDialog() {
        var shown: AlertDialog? = openDialog
        openDialog = null
        if (shown == null) {
            return
        }
        try {
            shown.dismiss()
        } catch (ignored: Throwable) {
        }
    }
    private fun showDialog(builder: AlertDialog.Builder) {
        if (isFinishing() || isDestroyed()) {
            return
        }
        // Un singur dialog odată: apăsări repetate rapid nu mai pun dialoguri unul peste altul.
        closeDialog()
        try {
            var dialog: AlertDialog = builder.create()
            dialog.setOnDismissListener({ gone ->
                if (openDialog === dialog) {
                    openDialog = null
                }
            })
            dialog.setOnShowListener({ shown -> 
    var ink: Int = 0xFFC4B5FD.toInt()
    for (which in intArrayOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)) {
        var button: Button? = dialog.getButton(which)
        if (button == null) {
            continue
        }
        button.setTextColor(ink)
        button.setAllCaps(false)
    }
})
            dialog.show()
            openDialog = dialog
        } catch (ignored: Throwable) {
        }
    }
    private var choiceDetail: Array<String?>? = null
    // Ultima piesă scoasă dintr-un playlist (numele playlistului, adresa, numele piesei) și poziția ei.
    private var trimUndo: Array<String>? = null
    private var trimUndoAt: Int = 0
    private fun showChoices(title: String, items: Array<String>?, action: java.util.function.IntConsumer) {
        showChoices(title!!, items, null, action)
    }
    // label poate da un text propriu pentru un rând (de exemplu o setare cu valoarea ei de acum); null = textul obișnuit.
    private fun showNamed(title: String, names: IntArray, action: java.util.function.IntConsumer, label: java.util.function.IntFunction<String?>? = null) {
        var items: Array<String?> = arrayOfNulls<String>(names.size)
        var detail: Array<String?> = arrayOfNulls<String>(names.size)
        for (i in 0 until names.size) {
            try {
                items[i] = label?.apply(names[i]) ?: getString(names[i])
            } catch (ignored: Throwable) {
                items[i] = ""
            }
            detail[i] = ""
            try {
                var hint: Int = getResources().getIdentifier("d_" + (getResources().getResourceEntryName(names[i])).toString(), "string", getPackageName())
                if (hint != 0) {
                    detail[i] = getString(hint)
                }
            } catch (ignored: Throwable) {
            }
        }
        showChoices(title!!, items, detail, action)
    }
    private fun showChoices(title: String?, items: Array<out String?>?, detail: Array<String?>?, action: java.util.function.IntConsumer?) {
        choiceDetail = detail
        onlyPage(R.id.menu_page)
        var heading: TextView? = findViewById(R.id.menu_title)
        var list: ListView? = findViewById(R.id.menu_list)
        var note: View? = findViewById(R.id.menu_note)
        if (heading == null || list == null || items == null || action == null) {
            return
        }
        heading.setText(if (title == null) "" else title)
        if (note != null) {
            note.setVisibility(View.GONE)
        }
        list.setLayoutAnimation(null)
        list.setDivider(android.graphics.drawable.ColorDrawable(0))
        list.setDividerHeight(((8 * getResources().getDisplayMetrics().density)).toInt())
        list.setSelector(android.R.color.transparent)
        list.setAdapter(object : BaseAdapter() {
    override fun getCount(): Int {
        return items.size
    }
    override fun getItem(position: Int): Any {
        return items[position]!!
    }
    override fun getItemId(position: Int): Long {
        return (position).toLong()
    }
    override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
        try {
            var label: TextView = if (convert is TextView) convert as TextView else TextView(this@MainActivity)
            var line: String? = if (position >= 0 && position < items.size) items[position] else ""
            val detailArr = choiceDetail
            var extra: String? = if (detailArr != null && position < detailArr.size && detailArr[position] != null) detailArr[position] else ""
            label.setText(twoLines(line ?: "", extra))
            label.setContentDescription(if (extra.isNullOrEmpty()) line else line + ". " + extra)
            label.setTextColor(0xFFF4F4F5.toInt())
            label.setTextSize(16f)
            label.setBackgroundResource(R.drawable.bg_row)
            var pad: Int = ((16 * getResources().getDisplayMetrics().density)).toInt()
            label.setPadding(pad, pad, pad, pad)
            return label
        } catch (ignored: Throwable) {
            return View(this@MainActivity)
        }
    }
})
        list.setOnItemClickListener(later({ parent, view, position, id -> 
    try {
        if (position >= 0 && position < items.size) {
            action.accept(position)
        }
    } catch (ignored: Throwable) {
    }
}))
    }
    private fun fillHub() {
        var pages: Array<String> = arrayOf("queue", "settings", "menu:play", "menu:time", "menu:process", "menu:volume", "menu:analyze", "menu:fav", "menu:list", "menu:order", "menu:pace", "menu:fault", "menu:playlist", "menu:gesture", "menu:session", "menu:energy", "menu:guard", "menu:find", "menu:genre", "menu:end", "menu:driver")
        showNamed(getString(R.string.hub), intArrayOf(R.string.queue, R.string.settings, R.string.play_menu, R.string.time_menu, R.string.process_menu, R.string.volume_menu, R.string.analyze_menu, R.string.fav_menu, R.string.list_menu, R.string.order_menu, R.string.pace_menu, R.string.fault_menu, R.string.playlists, R.string.gesture_menu, R.string.session_menu, R.string.energy_menu, R.string.guard_menu, R.string.find_menu, R.string.genre_menu, R.string.end_menu, R.string.driver_menu), { which -> openPage(pages[which]!!) })
        var note: TextView? = findViewById(R.id.menu_note)
        if (note != null) {
            note.setText(R.string.control_hint)
            note.setVisibility(View.VISIBLE)
        }
    }
    private fun fillSettingsHome() {
        var names: IntArray = intArrayOf(R.string.cat_play, R.string.cat_list, R.string.cat_draw, R.string.cat_screen, R.string.cat_eq, R.string.cat_app, R.string.cat_pick, R.string.cat_out, R.string.cat_gap, R.string.cat_kind, R.string.cat_mark, R.string.cat_fav, R.string.cat_time, R.string.cat_fx, R.string.cat_order, R.string.cat_gesture, R.string.cat_session, R.string.cat_energy, R.string.cat_guard, R.string.cat_find, R.string.cat_genre, R.string.cat_end, R.string.cat_driver)
        showNamed(getString(R.string.settings), names, { which -> openPage("cat:" + (which).toString()) })
        val note: TextView = findViewById<TextView>(R.id.menu_note) ?: return
        note.setText(R.string.switch_hint)
        note.setVisibility(View.VISIBLE)
    }
    private fun showSheet(queue: Boolean) {
        openPage(if (queue) "queue" else "settings")
    }
    // „Ține minte căutarea” (Setări > Listă): textul din căutarea Cozii se păstrează când închizi lista și
    // se pune înapoi la redeschidere (vezi citirea lui „ui” la legarea căutării). Doar pagina Cozii îl
    // scrie, ca fereastra principală, cu câmpul ei gol, să nu-l șteargă la ieșire. Se scrie doar dacă
    // s-a schimbat, deci nu se adaugă scrieri pe disc la fiecare ieșire din aplicație.
    private fun saveSearch() {
        val store: SharedPreferences = prefs ?: return
        if (!isPage() || !"queue".equals(pageName())) {
            return
        }
        val search: EditText = findViewById<EditText>(R.id.search) ?: return
        // Căutarea cu care omul a ieșit din Coadă intră în istoric (cine nu apasă „Caută” pe tastatură,
        // ci atinge direct piesa găsită, o regăsește la fel în „Căutări recente”). La rotire sau la
        // schimbarea ferestrei activitatea doar se reface, deci un text pe jumătate scris nu intră.
        if (!isChangingConfigurations()) {
            rememberSearch(search.getText()?.toString())
        }
        val text: String = if (store.getBoolean("keepSearch", false)) search.getText().toString() else ""
        keepSearchText(store, text)
    }
    // „Căutări recente” din Coadă: ultimele 5 căutări (SearchHistory în :core), doar în preferințele de pe
    // telefon. Se scrie doar când istoricul chiar se schimbă, cu apply(), fără disc pe firul principal.
    private fun rememberSearch(text: String?) {
        val store: SharedPreferences = prefs ?: return
        val old: String = store.getString("searchHistory", "") ?: ""
        val next: String = SearchHistory.add(old, text)
        if (next != old) {
            store.edit().putString("searchHistory", next).apply()
        }
    }
    private fun showSearchHistory() {
        val store: SharedPreferences = prefs ?: return
        val recent: List<String> = SearchHistory.list(store.getString("searchHistory", ""))
        if (recent.isEmpty()) {
            Toast.makeText(this, R.string.search_recent_none, Toast.LENGTH_LONG).show()
            return
        }
        val items: Array<String> = (recent + getString(R.string.search_recent_clear)).toTypedArray()
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.search_recent).setItems(items, { dialog, which ->
            if (which >= recent.size) {
                store.edit().remove("searchHistory").apply()
                Toast.makeText(this, R.string.search_recent_cleared, Toast.LENGTH_SHORT).show()
                return@setItems
            }
            val search: EditText = findViewById<EditText>(R.id.search) ?: return@setItems
            val query: String = recent[which]
            search.setText(query)
            search.setSelection(search.length())
            ui.removeCallbacks(searchTask)
            searchTask.run()
            rememberSearch(query)
        }).setNegativeButton(R.string.not_now, null))
    }
    private fun keepSearchText(store: SharedPreferences, text: String) {
        val memory: UiMemory = UiMemory.unpack(store.getString("ui", ""))
        val next: UiMemory = UiMemory(memory.tab, memory.page, text)
        if (next.search != memory.search) {
            store.edit().putString("ui", next.pack()).apply()
        }
    }
    private fun scrollToCurrent() {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        for (i in 0 until list.getCount()) {
            if ((list.getItemAtPosition(i).toString()).startsWith("▶")) {
                list.setSelection(i)
                return
            }
        }
    }
    private fun showCategory(whichIn: Int) {
        var which = whichIn
        ensureSettings()
        if (which < 0 || which > 22) {
            which = 0
        }
        prefs!!.edit().putInt("settingsTab", which).apply()
        var column: LinearLayout? = findViewById(R.id.settings_column)
        if (column == null) {
            return
        }
        var headers: IntArray = intArrayOf(R.id.sec_play, R.id.sec_list, R.id.sec_draw, R.id.sec_screen, R.id.sec_eq, R.id.sec_app, R.id.sec_pick, R.id.sec_out, R.id.sec_gap, R.id.sec_kind, R.id.sec_mark, R.id.sec_fav, R.id.sec_time, R.id.sec_fx, R.id.sec_order, R.id.sec_gesture, R.id.sec_session, R.id.sec_energy, R.id.sec_guard, R.id.sec_find, R.id.sec_genre, R.id.sec_end, R.id.sec_driver)
        var tabs: IntArray = intArrayOf(R.id.cat_tab_play, R.id.cat_tab_list, R.id.cat_tab_draw, R.id.cat_tab_screen, R.id.cat_tab_eq, R.id.cat_tab_app, R.id.cat_tab_pick, R.id.cat_tab_out, R.id.cat_tab_gap, R.id.cat_tab_kind, R.id.cat_tab_mark, R.id.cat_tab_fav, R.id.cat_tab_time, R.id.cat_tab_fx, R.id.cat_tab_order, R.id.cat_tab_gesture, R.id.cat_tab_session, R.id.cat_tab_energy, R.id.cat_tab_guard, R.id.cat_tab_find, R.id.cat_tab_genre, R.id.cat_tab_end, R.id.cat_tab_driver)
        var starts: IntArray = IntArray(headers.size)
        for (i in 0 until column.getChildCount()) {
            var id: Int = column.getChildAt(i).getId()
            for (section in 0 until headers.size) {
                if (id == headers[section]) {
                    starts[section] = i
                }
            }
        }
        var from: Int = starts[which]
        var to: Int = if (which == headers.size - 1) column.getChildCount() else starts[which + 1]
        if (to < from) {
            to = column.getChildCount()
        }
        keysHelpRoom = false
        var keyboard: Boolean = keyboardOn(getResources().getConfiguration())
        for (i in 0 until column.getChildCount()) {
            var child: View = column.getChildAt(i)
            var show: Boolean = i >= from && i < to
            if (child.getId() == R.id.keys_help) {
                // „Scurtături de tastatură” apare doar cu o tastatură fizică conectată (Ctrl + / merge oricum).
                keysHelpRoom = show
                show = show && keyboard
            }
            child.setVisibility(if (show) View.VISIBLE else View.GONE)
        }
        for (section in 0 until tabs.size) {
            markButton(tabs[section], section == which)
        }
        if (which == 4) {
            buildEq()
        }
    }
    // Pagina de Setări arată acum secțiunea în care stă „Scurtături de tastatură”.
    private var keysHelpRoom = false
    // O tastatură fizică (USB, Bluetooth sau de andocare la tabletă) conectată și deschisă.
    // Tastatura de pe ecran nu se socotește: ea nu schimbă Configuration.keyboard.
    private fun keyboardOn(config: Configuration?): Boolean {
        if (config == null) {
            return false
        }
        return config.keyboard == Configuration.KEYBOARD_QWERTY && config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    }
    // Tastatura s-a conectat sau s-a scos cât Setările sunt deschise: butonul apare sau dispare pe loc.
    private fun syncKeysHelp(config: Configuration?) {
        if (!settingsReady) {
            return
        }
        var button: View? = findViewById(R.id.keys_help)
        if (button == null) {
            return
        }
        var want: Int = if (keysHelpRoom && keyboardOn(config)) View.VISIBLE else View.GONE
        if (button.getVisibility() != want) {
            button.setVisibility(want)
        }
    }
    private fun applyGlow() {
        if (wave == null) {
            return
        }
        var level: Float = prefs!!.getInt("glow", 100) / 100f
        var dim: Boolean = prefs!!.getBoolean("dimPause", false) && player != null && !player!!.isPlaying() && !micOn
        wave!!.setAlpha(if (dim) level * 0.35f else level)
    }
    private fun dropQueue() {
        queueHeld = false
    }
    private fun releaseLists() {
        if (RamPace.keepNames(false)) {
            return
        }
        nameBuf = arrayOfNulls<String>(0)
        favoriteBuf = BooleanArray(0)
        queueHeld = false
        explainQueue.clear()
        walkQueue.clear()
        CacheHold.forget()
    }
    private fun fillQueue() {
        if (player == null) {
            return
        }
        var search: EditText? = findViewById(R.id.search)
        if (search == null) {
            return
        }
        var query: String = search.getText().toString().trim()
        var fromStart: Boolean = prefs!!.getBoolean(PrefKeys.SEEK_START, false)
        var exact: Boolean = prefs!!.getBoolean(PrefKeys.SEEK_EXACT, false)
        var matchCase: Boolean = prefs!!.getBoolean(PrefKeys.SEEK_CASE, false)
        var fold: Boolean = prefs!!.getBoolean(PrefKeys.SEEK_FOLD, false)
        var rank: Boolean = prefs!!.getBoolean(PrefKeys.SEEK_RANK, false)
        var labels: ArrayList<String> = ArrayList()
        var indexes: ArrayList<Int> = ArrayList()
        var names = player!!.names()
        var favOnly: Boolean = prefs!!.getBoolean("favOnly", false)
        markButton(R.id.filter_all, !favOnly)
        markButton(R.id.filter_fav, favOnly)
        var favorites: Int = 0
        for (i in 0 until names.size) {
            if (player!!.isFavoriteAt(i)) {
                favorites++
            }
        }
        findViewById<android.view.View>(R.id.undo_clear).setVisibility(if (player!!.canUndo()) View.VISIBLE else View.GONE)
        paintUndoOrder()
        var count: Int = names.size
        if (favoriteBuf.size != count) {
            favoriteBuf = BooleanArray(count)
        }
        if (nameBuf.size != count) {
            nameBuf = arrayOfNulls<String>(count)
        }
        var favorite: BooleanArray = favoriteBuf
        var nameList = nameBuf
        for (i in 0 until names.size) {
            nameList[i] = names.get(i)
            favorite[i] = player!!.isFavoriteAt(i)
        }
        var visible: IntArray = QueueFilter.visible(names.size, player!!.index(), favorite, nameList, query, favOnly, prefs!!.getBoolean("hidePlayed", false), prefs!!.getBoolean("pinTrack", true), fromStart, exact, matchCase, fold, rank)
        for (i in visible) {
            var name: String = names.get(i)
            if (i != player!!.index() && prefs!!.getBoolean(PrefKeys.ONLY_FLAC, false) && !FlacWeight.flac(name)) {
                continue
            }
            if (i != player!!.index() && prefs!!.getBoolean(PrefKeys.GENRE_ONLY, false) && GenreRead.word(name).isEmpty()) {
                continue
            }
            labels.add((if (i == player!!.index()) "▶ " else "") + ((i + 1)).toString() + ". " + name + kindSuffix(name) + (if (player!!.isFavoriteAt(i)) "  ★" else ""))
            indexes.add(i)
        }
        var countLine: String = getString(R.string.queue_count, names.size, favorites)
        if ((fold || rank) && !query.isEmpty()) {
            countLine = countLine + "  ·  " + (labels.size).toString()
        } else if (prefs!!.getBoolean(PrefKeys.ONLY_FLAC, false) || prefs!!.getBoolean(PrefKeys.GENRE_ONLY, false)) {
    countLine = countLine + "  ·  " + (labels.size).toString()
}
        var countView: TextView? = findViewById(R.id.queue_count)
        if (countView != null) {
            countView.setText(countLine)
        }
        var shown: Boolean = false
        for (at in indexes) {
            if (at == player!!.index()) {
                shown = true
            }
        }
        findViewById<android.view.View>(R.id.off_list).setVisibility(if (player!!.index() >= 0 && !shown) View.VISIBLE else View.GONE)
        var mark: Long = QueueMark.start(names.size, player!!.index(), favOnly, query)
        mark = QueueMark.mix(mark, if (fromStart) 1 else 0)
        mark = QueueMark.mix(mark, if (exact) 1 else 0)
        mark = QueueMark.mix(mark, if (matchCase) 1 else 0)
        mark = QueueMark.mix(mark, if (fold) 1 else 0)
        mark = QueueMark.mix(mark, if (rank) 1 else 0)
        mark = QueueMark.mix(mark, if (prefs!!.getBoolean(PrefKeys.ONLY_FLAC, false)) 1 else 0)
        mark = QueueMark.mix(mark, if (prefs!!.getBoolean(PrefKeys.GENRE_ONLY, false)) 1 else 0)
        mark = QueueMark.mix(mark, if (prefs!!.getBoolean("hidePicks", false)) 1 else 0)
        mark = QueueMark.mix(mark, if (prefs!!.getBoolean("hidePlayed", false)) 1 else 0)
        mark = QueueMark.mix(mark, if (prefs!!.getBoolean("kindRow", false)) 1 else 0)
        for (label in labels) {
            mark = QueueMark.mix(mark, label.hashCode())
        }
        if (queueHeld && mark == queueMark) {
            return
        }
        queueHeld = true
        queueMark = mark
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        list.setAdapter(object : BaseAdapter() {
    override fun getCount(): Int {
        return labels.size
    }
    override fun getItem(position: Int): Any {
        return labels.get(position)
    }
    override fun getItemId(position: Int): Long {
        return indexes.get(position).toLong()
    }
    override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
        val row = if (convert != null) convert else getLayoutInflater().inflate(R.layout.track_row, parent, false)
        val label: TextView = row.findViewById<TextView>(R.id.label) ?: return row
        val box: CheckBox = row.findViewById<CheckBox>(R.id.pick) ?: return row
        var at: Int = indexes.get(position)
        var key: String = player!!.trackKey(at)
        label.setText(labels.get(position))
        speak(label, labels.get(position), if (at == player!!.index()) getString(R.string.playing_state) else "", "")
        var hide: Boolean = prefs!!.getBoolean("hidePicks", false)
        box.setVisibility(if (hide) View.GONE else View.VISIBLE)
        speak(box, labels.get(position), "", getString(R.string.pick_hint))
        box.setOnCheckedChangeListener(null)
        box.setChecked(picked.contains(key))
        box.setOnCheckedChangeListener({ button, checked -> 
    if (checked) {
        if (prefs!!.getBoolean("onePick", false)) {
            picked.clear()
        }
        picked.add(key)
        if (prefs!!.getBoolean("sameKind", false) && !prefs!!.getBoolean("onePick", false)) {
            pickSameKind(at)
        }
        if (prefs!!.getBoolean("onePick", false) || prefs!!.getBoolean("sameKind", false)) {
            ui.post({ 
    dropQueue()
    fillQueue()
})
        }
    } else {
        picked.remove(key)
    }
    paintPicked()
})
        return row!!
    }
})
        list.setOnItemClickListener(later({ parent, view, position, id -> 
    player!!.playIndex(indexes.get(position), true)
    if (prefs!!.getBoolean("clearPicks", false)) {
        picked.clear()
        paintPicked()
    }
    if (isPage()) {
        finish()
    } else {
        closeSheet()
    }
}))
        list.setOnItemLongClickListener({ parent, view, position, id -> 
    ui.post({ 
    if (isFinishing() || isDestroyed()) {
        return@post
    }
    var at: Int = indexes.get(position)
    trackMenu(at)
})
    return@setOnItemLongClickListener true
})
        paintPicked()
    }
    private fun playMenu() {
        if (!"menu:play".equals(pageName())) {
            openPage("menu:play")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.play_menu), intArrayOf(R.string.hold_mark, R.string.go_mark, R.string.clear_mark, R.string.copy_time, R.string.from_start, R.string.sleep_off, R.string.next_fav, R.string.time_menu, R.string.process_menu, R.string.volume_menu, R.string.cb_reuse, R.string.cb_lean, R.string.cb_noduck, R.string.gesture_menu), { which -> 
    if (which == 0) {
        player!!.holdMark()
        Toast.makeText(this, R.string.mark_saved, Toast.LENGTH_SHORT).show()
    } else if (which == 1) {
    var found: Boolean = player!!.goToMark()
    Toast.makeText(this, if (found) R.string.mark_back else R.string.mark_missing, Toast.LENGTH_SHORT).show()
} else if (which == 2) {
    player!!.clearMark()
    lastCodec = "\u0000"
    paintCodec()
} else if (which == 3) {
    copyTitle(clock(player!!.position()) + " / " + clock(player!!.duration()))
} else if (which == 4) {
    player!!.restart()
} else if (which == 5) {
    player!!.sleep(0)
} else if (which == 6) {
    nextFavorite()
} else if (which == 7) {
    timeMenu()
} else if (which == 8) {
    processMenu()
} else if (which == 9) {
    volumeMenu()
} else if (which == 10) {
    flipCheck("reusePlayer", R.id.cb_reuse)
} else if (which == 11) {
    flipCheck("leanTick", R.id.cb_lean)
} else if (which == 12) {
    flipCheck("noDuck", R.id.cb_noduck)
} else {
    gestureMenu()
}
})
    }
    private fun processMenu() {
        if (!"menu:process".equals(pageName())) {
            openPage("menu:process")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.process_menu), intArrayOf(R.string.loud_off, R.string.loud_low, R.string.loud_mid, R.string.loud_high, R.string.cb_mono), { which -> 
    if (which == 4) {
        flipCheck("monoMix", R.id.cb_mono)
        return@showNamed
    }
    player!!.setLoud(which > 0, which)
    var loud: CompoundButton? = findViewById(R.id.cb_loud)
    if (loud != null) {
        loud.setChecked(which > 0)
    }
    lastCodec = "\u0000"
    paintCodec()
})
    }
    private fun timeMenu() {
        if (!"menu:time".equals(pageName())) {
            openPage("menu:time")
            return
        }
        if (player == null) {
            return
        }
        showNamed(if (player!!.sleepLeft() > 0) getString(R.string.sleep_left, player!!.sleepLeft()) else getString(R.string.time_menu), intArrayOf(R.string.sleep_15, R.string.sleep_30, R.string.sleep_60, R.string.sleep_off, R.string.cb_large_time), { which -> 
    if (which == 0) {
        player!!.sleep(15)
    } else if (which == 1) {
    player!!.sleep(30)
} else if (which == 2) {
    player!!.sleep(60)
} else if (which == 3) {
    player!!.sleep(0)
} else {
    flipCheck("largeTime", R.id.cb_large_time)
}
})
    }
    private fun favMenu() {
        if (!"menu:fav".equals(pageName())) {
            openPage("menu:fav")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.fav_menu), intArrayOf(R.string.next_fav, R.string.pick_favs, R.string.fav_picks, R.string.unfav_picks), { which -> 
    if (which == 0) {
        nextFavorite()
    } else if (which == 1) {
    pickFavorites()
} else if (which == 2) {
    player!!.favoriteKeys(picked as Set<String>)
    fillQueue()
} else {
    player!!.dropFavoriteKeys(picked as Set<String>)
    fillQueue()
}
})
    }
    private fun pickFavorites() {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        for (i in 0 until list.getCount()) {
            var row: Int = (list.getItemIdAtPosition(i)).toInt()
            if (row < 0 || row >= player!!.names().size || !player!!.isFavoriteAt(row)) {
                continue
            }
            var key: String = player!!.trackKey(row)
            if (!key.isEmpty()) {
                picked.add(key)
            }
        }
        dropQueue()
        fillQueue()
    }
    private fun trackMenu(at: Int) {
        var page: String = "track:" + (at).toString()
        if (!page.equals(pageName())) {
            openPage(page)
            return
        }
        if (player == null || at < 0 || at >= player!!.names().size) {
            return
        }
        var name: String = player!!.names().get(at)
        var fav: Boolean = player!!.isFavoriteAt(at)
        var key: String = player!!.trackKey(at)
        showChoices(name, arrayOf(getString(R.string.move_up), getString(R.string.move_down), getString(if (fav) R.string.unfav else R.string.fav), getString(R.string.play_next), getString(R.string.move_end), getString(R.string.copy_name), getString(R.string.pick_same), getString(R.string.pl_add_track), getString(R.string.remove)), arrayOf(getString(R.string.d_move_up), getString(R.string.d_move_down), getString(if (fav) R.string.d_unfav else R.string.d_fav), getString(R.string.d_play_next), getString(R.string.d_move_end), getString(R.string.d_copy_name), getString(R.string.d_pick_same), getString(R.string.d_pl_add_track), getString(R.string.d_remove)), { which -> trackAction(key, at, which, name) })
    }
    // Acțiunea aleasă în meniul unei piese. Meniul rămâne deschis după „Mută în sus/jos”, „Favorit” etc.,
    // iar lista se poate schimba între timp (altă acțiune, trecerea la piesa următoare, notificarea):
    // piesa se caută după cheie, nu după poziția de la deschiderea meniului. Înainte, a doua apăsare pe
    // „Mută în sus” anula prima, iar „Elimină” după o mutare ștergea piesa vecină, nu cea din titlu.
    private fun trackAction(key: String, at: Int, which: Int, name: String) {
        var service: PlaybackService? = player
        if (service == null) {
            return
        }
        var now: Int = keyAt(service, key, at)
        if (now < 0) {
            goBack()
            return
        }
        var after: Int = now
        if (which == 0) {
            service.move(now, now - 1)
            after = now - 1
        } else if (which == 1) {
            service.move(now, now + 1)
            after = now + 1
        } else if (which == 2) {
            service.toggleFavoriteAt(now)
        } else if (which == 3) {
            service.playNext(now)
        } else if (which == 4) {
            service.moveToEnd(now)
            after = service.names().size - 1
        } else if (which == 5) {
            copyTitle(name)
            return
        } else if (which == 6) {
            picked.add(service.trackKey(now))
            pickSameKind(now)
            dropQueue()
            fillQueue()
            return
        } else if (which == 7) {
            // Alegerea playlistului ține cheia piesei (adresa) și poziția de acum ca indiciu: dacă lista se
            // schimbă între timp, piesa se caută după cheie, ca în meniul piesei.
            pickPlaylist(PL_TRACK, PL_TRACK_PAGE + (now).toString() + ":" + key)
            return
        } else {
            service.removeAt(now)
            goBack()
            return
        }
        var moved: Int = keyAt(service, key, after)
        if (moved < 0) {
            goBack()
            return
        }
        // Meniul se redesenează pe loc, cu poziția și eticheta „Favorit” noi, fără o pagină în plus la „Înapoi”.
        var page: String = "track:" + (moved).toString()
        if (isPage()) {
            if (getIntent() != null) {
                getIntent().putExtra("page", page)
            }
        } else {
            shownPage = page
        }
        trackMenu(moved)
    }
    // Poziția actuală a piesei din meniu (vezi KeyNear), sau -1 dacă nu mai e în listă.
    private fun keyAt(service: PlaybackService, key: String, hint: Int): Int {
        return KeyNear.find(key, hint, service.names().size) { at -> service.trackKey(at) }
    }
    private fun queueMenu() {
        if (!"menu:list".equals(pageName())) {
            openPage("menu:list")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.list_menu), intArrayOf(R.string.menu_play_picks, R.string.menu_up, R.string.menu_down, R.string.menu_after, R.string.menu_copy, R.string.menu_kind, R.string.back_track, R.string.menu_sort, R.string.menu_reverse, R.string.menu_pl_picks, R.string.menu_halt), { which -> 
    if (which == 0) {
        playFirstPicked()
    } else if (which == 1) {
    player!!.nudgeKeys(picked, -1)
} else if (which == 2) {
    player!!.nudgeKeys(picked, 1)
} else if (which == 3) {
    player!!.keysAfterCurrent(picked)
} else if (which == 4) {
    copyTitle(player!!.title())
} else if (which == 5) {
    confirmKeepKind()
} else if (which == 6) {
    returnToTrack()
} else if (which == 7) {
    player!!.sortByName()
} else if (which == 8) {
    player!!.reverse()
} else if (which == 9) {
    addPickedToPlaylist()
    return@showNamed
} else {
    armHalt()
}
    fillQueue()
})
    }
    private fun orderMenu() {
        if (!"menu:order".equals(pageName())) {
            openPage("menu:order")
            return
        }
        if (player == null) {
            return
        }
        // „Anulează ordonarea” apare în meniu doar cât se poate folosi, înaintea ultimului rând.
        var undo: Boolean = player!!.canUndoOrder()
        var items: IntArray = if (undo) intArrayOf(R.string.menu_sort, R.string.menu_sort_album, R.string.menu_sort_duration, R.string.menu_sort_date, R.string.menu_reverse, R.string.menu_dedupe, R.string.undo_order, R.string.menu_halt) else intArrayOf(R.string.menu_sort, R.string.menu_sort_album, R.string.menu_sort_duration, R.string.menu_sort_date, R.string.menu_reverse, R.string.menu_dedupe, R.string.menu_halt)
        showNamed(getString(R.string.order_menu), items, { which -> 
    if (which == 0) {
        player!!.sortByName()
    } else if (which == 1) {
    sortByFacts(TrackFacts.BY_ALBUM)
} else if (which == 2) {
    sortByFacts(TrackFacts.BY_DURATION)
} else if (which == 3) {
    sortByFacts(TrackFacts.BY_DATE)
} else if (which == 4) {
    player!!.reverse()
} else if (which == 5) {
    player!!.dedupe()
} else if (undo && which == 6) {
    undoOrder()
} else {
    armHalt()
}
    fillQueue()
})
    }
    // Ordonarea după album, durată sau dată citește fișierele pieselor pe firul de fundal al serviciului; la
    // listele mari (sau prima dată) poate dura câteva secunde pe telefoanele lente, deci se anunță. Răspunsul
    // vine prin contextul aplicației, ca serviciul să nu țină activitatea dacă ecranul se închide între timp;
    // Lista se reîmprospătează singură prin emit() al serviciului.
    private fun sortByFacts(by: Int) {
        val service: PlaybackService = player ?: return
        val app: android.content.Context = getApplicationContext()
        if (service.count() > 1) {
            Toast.makeText(app, if (by == TrackFacts.BY_DATE) R.string.facts_reading_date else R.string.facts_reading, Toast.LENGTH_SHORT).show()
        }
        service.sortByFacts(by, { known ->
            if (known == 0) {
                Toast.makeText(app, if (by == TrackFacts.BY_DATE) R.string.facts_none_date else R.string.facts_none, Toast.LENGTH_LONG).show()
            }
        })
    }
    private fun armHalt() {
        prefs!!.edit().putBoolean("haltOnce", true).apply()
        var halt: CompoundButton? = findViewById(R.id.cb_halt)
        if (halt != null && !halt.isChecked()) {
            halt.setChecked(true)
        }
    }
    // „Adaugă bifatele într-un playlist”: fără piese bifate, un mesaj în loc de lista de playlisturi.
    private fun addPickedToPlaylist() {
        if (player == null) {
            return
        }
        if (picked.isEmpty()) {
            Toast.makeText(this, R.string.pl_picks_none, Toast.LENGTH_SHORT).show()
            return
        }
        pickPlaylist(PL_PICKS)
    }
    private fun playFirstPicked() {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        for (i in 0 until list.getCount()) {
            var key: String = player!!.trackKey((list.getItemIdAtPosition(i)).toInt())
            if (picked.contains(key)) {
                player!!.playKey(key)
                if (prefs!!.getBoolean("menuClose", false)) {
                    if (isPage()) {
                        finish()
                    } else {
                        closeSheet()
                    }
                }
                return
            }
        }
    }
    private fun confirmKeepKind() {
        if (player == null) {
            return
        }
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setMessage(R.string.menu_kind_body).setPositiveButton(R.string.menu_kind, { dialog, which -> 
    player!!.keepCurrentKind()
    fillQueue()
}).setNegativeButton(R.string.not_now, null))
    }
    private fun copyTitle(name: String?) {
        var clipboard: ClipboardManager? = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        if (clipboard == null || name == null) {
            return
        }
        try {
            clipboard.setPrimaryClip(ClipData.newPlainText("Halovyn", name))
        } catch (refused: RuntimeException) {
            // Samsung Android 9/10 (beginBroadcast) și profilurile de lucru (SecurityException).
        }
    }
    private fun paintPicked() {
        var count: TextView? = findViewById(R.id.pick_count)
        if (count != null) {
            count.setText(getString(R.string.picked, picked.size))
        }
    }
    private fun pickVisible(on: Boolean) {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        if (!on) {
            picked.clear()
        } else {
            for (i in 0 until list.getCount()) {
                var key: String = player!!.trackKey((list.getItemIdAtPosition(i)).toInt())
                if (!key.isEmpty()) {
                    picked.add(key)
                }
            }
        }
        for (i in 0 until list.getChildCount()) {
            var row: View = list.getChildAt(i)
            var box: CheckBox? = row.findViewById(R.id.pick)
            var pos: Int = list.getPositionForView(row)
            if (box == null || pos < 0) {
                continue
            }
            var key: String = player!!.trackKey((list.getItemIdAtPosition(pos)).toInt())
            box.setOnCheckedChangeListener(null)
            box.setChecked(on && picked.contains(key))
            box.setOnCheckedChangeListener({ button, checked -> 
    if (checked) {
        picked.add(key)
    } else {
        picked.remove(key)
    }
    paintPicked()
})
        }
        paintPicked()
    }
    private fun playlistMenu() {
        if (!"menu:playlist".equals(pageName())) {
            openPage("menu:playlist")
            return
        }
        showNamed(getString(R.string.playlists), intArrayOf(R.string.pl_save, R.string.pl_add_current, R.string.pl_open, R.string.pl_rename, R.string.pl_copy, R.string.pl_trim, R.string.pl_delete, R.string.pl_export, R.string.pl_export_one, R.string.pl_export_all, R.string.pl_import, R.string.pl_import_saved, R.string.pl_order), { which -> 
    if (which == 0) {
        askPlaylistName(null, null, false)
    } else if (which == 1) {
    addCurrent()
} else if (which == 2) {
    pickPlaylist(PL_OPEN)
} else if (which == 3) {
    pickPlaylist(PL_RENAME)
} else if (which == 4) {
    pickPlaylist(PL_COPY)
} else if (which == 5) {
    pickPlaylist(PL_TRIM)
} else if (which == 6) {
    pickPlaylist(PL_DELETE)
} else if (which == 7) {
    askExport(null)
} else if (which == 8) {
    pickPlaylist(PL_EXPORT)
} else if (which == 9) {
    askExportAll()
} else if (which == 10) {
    askImport(false)
} else if (which == 11) {
    askImport(true)
} else {
    switchPlaylistOrder(which)
}
}, { id -> if (id == R.string.pl_order) playlistOrderLabel() else null })
    }
    // Ordinea în care apar playlisturile salvate în toate listele de alegere (deschide, redenumește, copiază,
    // scoate piese, șterge, exportă, adaugă piesa): după nume sau cele mai noi întâi (PlaylistOrder).
    private fun playlistOrder(): Int {
        try {
            return PlaylistOrder.valid(prefs?.getInt(PlaylistOrder.KEY, PlaylistOrder.BY_NAME) ?: PlaylistOrder.BY_NAME)
        } catch (ignored: ClassCastException) {
            // O valoare de alt tip (fișier de setări vechi sau stricat) nu oprește meniul: rămâne ordinea după nume.
            return PlaylistOrder.BY_NAME
        }
    }
    private fun playlistOrderLabel(): String {
        return getString(R.string.pl_order, getString(if (playlistOrder() == PlaylistOrder.NEWEST) R.string.pl_order_new else R.string.pl_order_name))
    }
    // O atingere (sau Enter pe tastatură) trece la cealaltă ordine; rândul se rescrie pe loc, iar mesajul scurt
    // spune noua ordine (citit și de TalkBack). Focusul rămâne pe același rând, ca la folosirea cu tastatura.
    private fun switchPlaylistOrder(row: Int) {
        var store: SharedPreferences = prefs ?: return
        store.edit().putInt(PlaylistOrder.KEY, PlaylistOrder.next(playlistOrder())).apply()
        Toast.makeText(this, playlistOrderLabel(), Toast.LENGTH_SHORT).show()
        playlistMenu()
        var list: ListView? = findViewById(R.id.menu_list)
        if (list != null && row >= 0 && row < list.getCount()) {
            list.setSelection(row)
        }
    }
    // Exportul ca .m3u (scris în UTF-8): utilizatorul alege locul și numele în selectorul de sistem (Android 4.4+,
    // fără permisiuni noi; merge și spre card SD, stick USB sau Google Drive). Fără selector (unele
    // telefoane Android Go sau fără „Fișiere”), un mesaj în loc de cădere. Cu name null se exportă lista
    // de acum, altfel playlistul salvat cu acel nume (iar fișierul propus poartă numele lui).
    private fun askExport(name: String?) {
        var service: PlaybackService? = player
        if (service == null || (name == null && service.count() == 0)) {
            Toast.makeText(this, R.string.state_empty, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            var intent: Intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.setType("audio/x-mpegurl")
            // „.m3u”, potrivit cu tipul: cu „.m3u8” selectorul de sistem mai adaugă o dată „.m3u” la nume.
            intent.putExtra(Intent.EXTRA_TITLE, (name ?: "Halovyn") + ".m3u")
            exportName = name
            startActivityForResult(intent, EXPORT)
        } catch (failed: RuntimeException) {
            exportName = null
            Toast.makeText(this, R.string.file_failed, Toast.LENGTH_LONG).show()
        }
    }
    // Exportul tuturor playlisturilor salvate odată: întâi se află dacă există vreunul (citire pe firul
    // playlisturilor, nu pe cel principal), apoi omul alege un dosar în selectorul de sistem (Android 5.0+,
    // fără permisiuni noi; card SD, stick USB). Fără selector de dosare (unele telefoane
    // Android Go sau fără „Fișiere”), un mesaj în loc de cădere.
    private fun askExportAll() {
        var service: PlaybackService = player ?: return
        val weak: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.playlistNames(PlaylistOrder.BY_NAME, { names, saved, counts ->
            var self: MainActivity? = weak.get()
            if (self != null && !self.isFinishing() && !self.isDestroyed()) {
                if (names.isEmpty()) {
                    Toast.makeText(self, R.string.pl_empty, Toast.LENGTH_SHORT).show()
                } else {
                    try {
                        self.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), EXPORT_ALL)
                    } catch (failed: RuntimeException) {
                        Toast.makeText(self, R.string.file_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        })
    }
    // Importul unui .m3u / .m3u8: tipurile sub care îl arată furnizorii diferă (audio/x-mpegurl,
    // application/vnd.apple.mpegurl, text/plain sau application/octet-stream pe telefoanele mai vechi).
    // Cu saved, fișierul devine un playlist salvat nou (cu numele fișierului), nu piese în coadă.
    private fun askImport(saved: Boolean) {
        if (player == null) {
            return
        }
        try {
            var intent: Intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.setType("*/*")
            intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/x-mpegurl", "application/vnd.apple.mpegurl", "audio/m3u", "text/plain", "application/octet-stream"))
            startActivityForResult(intent, if (saved) IMPORT_SAVED else IMPORT)
        } catch (failed: RuntimeException) {
            Toast.makeText(this, R.string.file_failed, Toast.LENGTH_LONG).show()
        }
    }
    // Rezultatul vine pe contextul serviciului (are limba aleasă), iar fereastra e ținută doar slab.
    private fun sendM3u(mode: Int, doc: Uri) {
        var service: PlaybackService? = player
        if (service == null) {
            pendingM3u = doc
            pendingMode = mode
            return
        }
        var app: android.content.Context = service
        if (mode == M3U_SAVED) {
            val weak: java.lang.ref.WeakReference<MainActivity> = weakSelf()
            var replace: String? = retryName
            retryName = null
            service.importM3uSaved(doc, replace, { name, result ->
                var code: Int = result[0]
                if (name != null && code == PlaylistImport.OK) {
                    var text: String = if (result[2] > 0) app.getString(R.string.pl_import_saved_missing, name, result[1], result[2]) else app.getString(R.string.pl_import_saved_done, name, result[1])
                    Toast.makeText(app, text, Toast.LENGTH_LONG).show()
                } else if (code == PlaylistImport.FULL) {
                    Toast.makeText(app, R.string.pl_limit, Toast.LENGTH_LONG).show()
                } else if (code == PlaylistImport.EMPTY) {
                    Toast.makeText(app, app.getString(R.string.pl_imported, 0, result[2]), Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
                }
                // Piese negăsite fără acces la muzică: aceeași explicație ca la importul în coadă.
                if (result[2] > 0 && (code == PlaylistImport.OK || code == PlaylistImport.EMPTY)) {
                    weak.get()?.offerLibraryAccess(doc, true, name)
                }
            })
            return
        }
        if (mode == M3U_ALL) {
            service.exportAllPlaylists(doc, { counts ->
                if (counts == null) {
                    Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
                } else if (counts[1] == 0) {
                    Toast.makeText(app, R.string.pl_empty, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(app, app.getString(R.string.pl_exported_all, counts[0], counts[1]), Toast.LENGTH_LONG).show()
                }
            })
            return
        }
        if (mode == M3U_EXPORT) {
            var named: String? = exportName
            exportName = null
            val told: (Int) -> Unit = { written ->
                if (written < 0) {
                    Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(app, app.getString(R.string.pl_exported, written), Toast.LENGTH_SHORT).show()
                }
            }
            if (named == null) {
                service.exportM3u(doc, told)
            } else {
                service.exportPlaylist(named, doc, told)
            }
            return
        }
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.importM3u(doc, { counts ->
            if (counts == null) {
                Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
            } else if (counts[1] > 0) {
                Toast.makeText(app, app.getString(R.string.pl_imported, counts[0], counts[1]), Toast.LENGTH_LONG).show()
                // Fără acces la muzică piesele nu pot fi căutate pe telefon: aceeași explicație ca la Bibliotecă.
                self.get()?.offerLibraryAccess(doc, false, null)
            } else {
                Toast.makeText(app, app.getString(R.string.pl_opened, counts[0]), Toast.LENGTH_SHORT).show()
            }
        })
    }
    // După acord, importul se reia pe același fișier (piesele deja adăugate nu se dublează), în loc să se
    // deschidă lista de albume ca la Bibliotecă. La importul ca playlist salvat (saved), reluarea înlocuiește
    // playlistul „named” salvat acum (cu mai puține piese), în loc să lase și o copie cu număr.
    private fun offerLibraryAccess(doc: Uri, saved: Boolean, named: String?) {
        if (isFinishing() || isDestroyed() || libraryAllowed()) {
            return
        }
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.library_title).setMessage(R.string.library_body).setPositiveButton(R.string.allow, { dialog, which ->
            retryImport = doc
            retrySaved = saved
            retryName = named
            askPermit(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE, LIBRARY_M3U)
        }).setNegativeButton(R.string.not_now, null))
    }
    // Cu from null salvează lista de acum ca playlist nou; altfel redenumește playlistul salvat „from”,
    // cu numele vechi deja scris în câmp (selectat, ca să fie înlocuit dintr-o tastare). „taken” sunt
    // numele citite când s-a deschis alegerea: o ciocnire se arată imediat lângă câmp, iar serviciul o
    // verifică din nou la scriere (alt playlist poate fi salvat între timp). Cu copy, „from” e playlistul
    // duplicat, iar câmpul pornește cu un nume liber propus („Rock 2”), tot selectat.
    private fun askPlaylistName(from: String?, taken: Array<String>?, copy: Boolean) {
        if (player == null) {
            return
        }
        var input: EditText = EditText(this)
        input.setHint(R.string.pl_name)
        input.setTextColor(0xFFF4F4F5.toInt())
        input.setHintTextColor(0xFF9A9AA3.toInt())
        var fieldPad: Int = ((12 * getResources().getDisplayMetrics().density)).toInt()
        input.setPadding(fieldPad, fieldPad, fieldPad, fieldPad)
        input.setBackgroundResource(R.drawable.bg_tray)
        // Creat din cod, câmpul era pe mai multe rânduri: Enter punea un rând nou în nume, iar salvarea
        // îl refuza și închidea dialogul cu numele pierdut. Acum e pe un rând, cu cel mult FormCheck.LIST
        // caractere, iar „Gata” / Enter salvează. Fără sugestii de completare automată peste dialog (26+).
        input.setInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        input.setSingleLine(true)
        input.setImeOptions(EditorInfo.IME_ACTION_DONE)
        input.setFilters(arrayOf<InputFilter>(InputFilter.LengthFilter(FormCheck.LIST)))
        if (Build.VERSION.SDK_INT >= 26) {
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO)
        }
        input.setOnEditorActionListener({ _, actionId, event ->
            if (!KeyNav.enter(actionId, if (event == null) -1 else event.getKeyCode(), if (event == null) -1 else event.getAction())) {
                // Ridicarea lui Enter o consumăm și pe ea, ca să nu ajungă mai departe ca tastă nefolosită.
                return@setOnEditorActionListener event != null && KeyNav.isEnter(event.getKeyCode())
            }
            var save: Button? = openDialog?.getButton(AlertDialog.BUTTON_POSITIVE)
            if (save != null && save.isEnabled()) {
                save.performClick()
            }
            true
        })
        // Butonul „Salvează” primește ascultătorul abia după afișare (mai jos): AlertDialog închide singur
        // dialogul la apăsare, iar un nume gol sau cu un semn nepermis se pierdea împreună cu dialogul.
        if (from != null) {
            input.setText(if (copy) PlaylistCopy.suggest(java.util.Arrays.asList(*(taken ?: arrayOf(from))), from) else from)
            input.selectAll()
        }
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(if (from == null) R.string.pl_save else if (copy) R.string.pl_copy else R.string.pl_rename).setView(input).setPositiveButton(R.string.pl_save, null).setNegativeButton(R.string.not_now, null))
        var shown: AlertDialog = openDialog ?: return
        var save: Button = shown.getButton(AlertDialog.BUTTON_POSITIVE) ?: return
        save.setOnClickListener({ _ ->
            if (if (from == null) savePlaylistNamed(input) else if (copy) copyPlaylistNamed(input, from, taken) else renamePlaylistNamed(input, from, taken)) {
                closeDialog()
            }
        })
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
            }
            override fun afterTextChanged(s: Editable?) {
                // Eroarea dispare de îndată ce numele scris e din nou bun.
                if (input.getError() != null && FormCheck.why(s?.toString() ?: "", FormCheck.LIST, true) == FormCheck.OK) {
                    input.setError(null)
                }
            }
        })
    }
    /**
     * Verifică numele scris și pornește salvarea. Întoarce false când numele nu e bun: eroarea apare
     * lângă câmp, iar dialogul rămâne deschis cu textul scris, ca utilizatorul să-l poată corecta.
     */
    private fun savePlaylistNamed(input: EditText): Boolean {
    var raw: String = input.getText()?.toString() ?: ""
    var why: Int = FormCheck.why(raw, FormCheck.LIST, false)
    if (why != FormCheck.OK) {
        try {
            input.setError(getString(formMessage(why)))
            input.requestFocus()
        } catch (ignored: RuntimeException) {
            Toast.makeText(this, formMessage(why), Toast.LENGTH_SHORT).show()
        }
        return false
    }
    var service: PlaybackService = player ?: return true
    var total: Int = service.count()
    // Scrierea se face în fundal; mesajul vine pe firul principal, cu contextul serviciului (are limba aleasă
    // în aplicație, iar activitatea poate fi închisă sau rotită între timp fără să fie ținută în viață).
    var app: android.content.Context = service
    service.savePlaylist(FormCheck.list(raw) ?: "", { saved ->
        if (saved > 0 && saved < total) {
            // Lista e mai lungă decât încape într-un playlist: spunem câte piese s-au salvat, nu doar „salvat”.
            Toast.makeText(app, app.getString(R.string.pl_saved_part, saved, total), Toast.LENGTH_LONG).show()
        } else {
            var message: Int = if (saved > 0) R.string.pl_saved else if (saved == PlaybackService.SAVE_FAILED) R.string.list_save_failed else if (saved < 0) R.string.pl_limit else R.string.library_empty
            Toast.makeText(app, message, if (saved == PlaybackService.SAVE_FAILED) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
        }
    })
    return true
    }
    /**
     * Verifică numele nou și pornește redenumirea. Întoarce false când numele nu e bun sau e al altui
     * playlist: eroarea apare lângă câmp, iar dialogul rămâne deschis cu textul scris.
     */
    private fun renamePlaylistNamed(input: EditText, from: String, taken: Array<String>?): Boolean {
        var raw: String = input.getText()?.toString() ?: ""
        var why: Int = FormCheck.why(raw, FormCheck.LIST, false)
        var verdict: Int = if (why != FormCheck.OK) PlaylistRename.BAD else PlaylistRename.decide(java.util.Arrays.asList(*(taken ?: arrayOf(from))), from, raw)
        if (verdict == PlaylistRename.BAD || verdict == PlaylistRename.TAKEN) {
            var message: Int = if (verdict == PlaylistRename.TAKEN) R.string.pl_name_taken else formMessage(why)
            try {
                input.setError(getString(message))
                input.requestFocus()
            } catch (ignored: RuntimeException) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
            return false
        }
        if (verdict == PlaylistRename.SAME) {
            return true
        }
        var service: PlaybackService = player ?: return true
        // Mesajul vine cu contextul serviciului (limba aleasă), fără să țină fereastra, ca la salvare.
        var app: android.content.Context = service
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.renamePlaylist(from, raw, { result ->
            // Lista de alegere arată din nou numele noi, dacă fereastra mai e pe ea.
            self.get()?.refreshPlaylists(PL_RENAME)
            var message: Int = if (result == PlaylistRename.OK || result == PlaylistRename.SAME) R.string.pl_renamed else if (result == PlaylistRename.TAKEN) R.string.pl_name_taken else if (result == PlaybackService.SAVE_FAILED) R.string.list_save_failed else R.string.file_failed
            Toast.makeText(app, message, if (result == PlaylistRename.OK || result == PlaylistRename.SAME) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
        })
        return true
    }
    /**
     * Verifică numele copiei și pornește duplicarea. Întoarce false când numele nu e bun, e al altui
     * playlist sau s-a atins limita de playlisturi: mesajul apare lângă câmp, cu dialogul deschis.
     */
    private fun copyPlaylistNamed(input: EditText, from: String, taken: Array<String>?): Boolean {
        var raw: String = input.getText()?.toString() ?: ""
        var why: Int = FormCheck.why(raw, FormCheck.LIST, false)
        var verdict: Int = if (why != FormCheck.OK) PlaylistCopy.BAD else PlaylistCopy.decide(java.util.Arrays.asList(*(taken ?: arrayOf(from))), from, raw)
        if (verdict == PlaylistCopy.BAD || verdict == PlaylistCopy.TAKEN || verdict == PlaylistCopy.FULL) {
            var message: Int = if (verdict == PlaylistCopy.TAKEN) R.string.pl_name_taken else if (verdict == PlaylistCopy.FULL) R.string.pl_limit else formMessage(why)
            try {
                input.setError(getString(message))
                input.requestFocus()
            } catch (ignored: RuntimeException) {
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
            }
            return false
        }
        var service: PlaybackService = player ?: return true
        // Mesajul vine cu contextul serviciului (limba aleasă), fără să țină fereastra, ca la redenumire.
        var app: android.content.Context = service
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.copyPlaylist(from, raw, { result ->
            // Lista de alegere arată și copia nouă, dacă fereastra mai e pe ea.
            self.get()?.refreshPlaylists(PL_COPY)
            var message: Int = if (result == PlaylistCopy.OK) R.string.pl_copied else if (result == PlaylistCopy.TAKEN) R.string.pl_name_taken else if (result == PlaylistCopy.FULL) R.string.pl_limit else if (result == PlaybackService.SAVE_FAILED) R.string.list_save_failed else R.string.file_failed
            Toast.makeText(app, message, if (result == PlaylistCopy.OK) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
        })
        return true
    }
    // „Adaugă piesa curentă”: fără piesă care cântă (listă goală, serviciu încă nelegat) nu are sens lista
    // de playlisturi, așa că un mesaj scurt (citit și de TalkBack) spune de ce nu se întâmplă nimic.
    private fun addCurrent() {
        var service: PlaybackService? = player
        if (service == null || service.index() < 0 || service.index() >= service.count()) {
            Toast.makeText(this, R.string.pl_add_nothing, Toast.LENGTH_SHORT).show()
            return
        }
        pickPlaylist(PL_ADD)
    }
    private fun pickPlaylist(mode: Int, given: String? = null) {
        var page: String = if (given != null) given else if (mode == PL_OPEN) "menu:plopen" else if (mode == PL_EXPORT) "menu:plexp" else if (mode == PL_RENAME) "menu:plren" else if (mode == PL_COPY) "menu:plcopy" else if (mode == PL_ADD) "menu:pladd" else if (mode == PL_PICKS) "menu:plpicks" else if (mode == PL_TRIM) "menu:pltrim" else "menu:pldel"
        if (!page.equals(pageName())) {
            openPage(page)
            return
        }
        if (player == null) {
            return
        }
        // Numele se citesc în fundal (fișierul cu playlisturi poate avea câțiva MB); lista de alegere apare
        // doar dacă activitatea mai e deschisă și pe aceeași pagină când vine rezultatul. Serviciul ține
        // fereastra doar slab (vezi weakSelf), ca o fereastră închisă să nu rămână în memorie.
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        player!!.playlistNames(playlistOrder(), { names, saved, counts -> self.get()?.showPlaylists(mode, page, names, saved, counts) })
    }
    private fun refreshPlaylists(mode: Int) {
        var page: String = if (mode == PL_RENAME) "menu:plren" else if (mode == PL_COPY) "menu:plcopy" else "menu:pldel"
        if (isFinishing() || isDestroyed() || !page.equals(pageName())) {
            return
        }
        pickPlaylist(mode)
    }
    private fun showPlaylists(mode: Int, page: String, names: Array<String>, saved: LongArray, counts: IntArray) {
        if (isFinishing() || isDestroyed() || player == null || !page.equals(pageName())) {
            return
        }
        if (names.size == 0) {
            Toast.makeText(this, R.string.pl_empty, Toast.LENGTH_SHORT).show()
            return
        }
        var detail: Array<String?> = arrayOfNulls<String>(names.size)
        var hint: String = getString(if (mode == PL_OPEN) R.string.d_pl_open_row else if (mode == PL_EXPORT) R.string.d_pl_export_row else if (mode == PL_RENAME) R.string.d_pl_rename_row else if (mode == PL_COPY) R.string.d_pl_copy_row else if (mode == PL_ADD) R.string.d_pl_add_row else if (mode == PL_TRACK) R.string.d_pl_add_track else if (mode == PL_PICKS) R.string.d_menu_pl_picks else if (mode == PL_TRIM) R.string.d_pl_trim_row else R.string.d_pl_delete_row)
        // Sub nume: data salvării (în limba aleasă în aplicație, de exemplu „Salvat pe 15 decembrie 2026”) și
        // numărul de piese („Piese: 12”), apoi explicația rândului. Playlisturile din versiunile vechi nu au
        // oră și arată doar numărul de piese.
        var day: java.text.DateFormat? = null
        try {
            day = java.text.DateFormat.getDateInstance(java.text.DateFormat.LONG, getResources().getConfiguration().getLocales().get(0) ?: Locale.getDefault())
        } catch (ignored: RuntimeException) {
        }
        for (i in 0 until names.size) {
            var time: Long = if (i < saved.size) saved[i] else 0L
            var stamp: String? = null
            if (time > 0L && day != null) {
                try {
                    stamp = getString(R.string.pl_saved_on, day.format(java.util.Date(time)))
                } catch (ignored: RuntimeException) {
                }
            }
            var tracks: String? = null
            if (i < counts.size) {
                try {
                    tracks = getString(R.string.pl_tracks, counts[i])
                } catch (ignored: RuntimeException) {
                }
            }
            var info: String? = if (stamp != null && tracks != null) stamp + " · " + tracks else stamp ?: tracks
            detail[i] = if (info == null) hint else info + "\n" + hint
        }
        showChoices(getString(if (mode == PL_OPEN) R.string.pl_open else if (mode == PL_EXPORT) R.string.pl_export_one else if (mode == PL_RENAME) R.string.pl_rename else if (mode == PL_COPY) R.string.pl_copy else if (mode == PL_ADD) R.string.pl_add_current else if (mode == PL_TRACK) R.string.pl_add_track else if (mode == PL_PICKS) R.string.menu_pl_picks else if (mode == PL_TRIM) R.string.pl_trim else R.string.pl_delete), names, detail, { which -> 
    var name = names[which]
    var service: PlaybackService = player ?: return@showChoices
    var app: android.content.Context = service
    if (mode == PL_RENAME || mode == PL_COPY) {
        askPlaylistName(name, names, mode == PL_COPY)
    } else if (mode == PL_EXPORT) {
        askExport(name)
    } else if (mode == PL_TRIM) {
        // Piesele playlistului se deschid ca pagină nouă: „Înapoi” revine la lista de playlisturi.
        openPage(PL_TRIM_PAGE + name)
    } else if (mode == PL_OPEN) {
        service.openPlaylist(name, { added -> Toast.makeText(app, app.getString(R.string.pl_opened, added), Toast.LENGTH_SHORT).show() })
    } else if (mode == PL_PICKS) {
        // Cheile bifate se copiază la atingere: lista de alegere rămâne deschisă, ca aceleași piese să poată
        // fi puse și în alt playlist. Mesajul vine cu contextul serviciului, fără să țină fereastra.
        service.addKeysToPlaylist(name, HashSet<String>(picked), { result -> Toast.makeText(app, picksMessage(app, result), if (result.size > 0 && (result[0] == PlaylistAdd.OK || result[0] == PlaylistAdd.ALREADY)) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show() })
    } else if (mode == PL_ADD || mode == PL_TRACK) {
        // Mesajul vine cu contextul serviciului (limba aleasă), fără să țină fereastra; lista de alegere
        // rămâne deschisă, ca aceeași piesă să poată fi pusă și în alt playlist.
        val nothing: Int = if (mode == PL_TRACK) R.string.pl_track_gone else R.string.pl_add_nothing
        val shown: (Int) -> Unit = { result ->
            var message: Int = if (result == PlaylistAdd.OK) R.string.pl_added_current else if (result == PlaylistAdd.ALREADY) R.string.pl_has_current else if (result == PlaylistAdd.FULL) R.string.pl_full else if (result == PlaylistAdd.NOTHING) nothing else if (result == PlaybackService.SAVE_FAILED) R.string.list_save_failed else R.string.file_failed
            Toast.makeText(app, message, if (result == PlaylistAdd.OK || result == PlaylistAdd.ALREADY) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
        }
        if (mode == PL_ADD) {
            service.addCurrentToPlaylist(name, shown)
        } else {
            // Pagina e „pltrack:<poziție>:<cheie>”; cheia (adresa piesei) poate conține și ea „:”.
            var rest: String = page.substring(PL_TRACK_PAGE.length)
            var cut: Int = rest.indexOf(':')
            var hint: Int = if (cut > 0) (rest.substring(0, cut).toIntOrNull() ?: 0) else 0
            service.addKeyToPlaylist(name, if (cut >= 0) rest.substring(cut + 1) else "", hint, shown)
        }
    } else {
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.deletePlaylist(name, { gone ->
            // Fără reîmprospătare, playlistul șters rămânea în listă, iar atingerea lui nu mai făcea nimic.
            self.get()?.refreshPlaylists(PL_DELETE)
            if (gone) {
                Toast.makeText(app, R.string.pl_removed, Toast.LENGTH_SHORT).show()
            }
        })
    }
})
    }
    // „Scoate o piesă dintr-un playlist”: piesele unui playlist salvat, citite în fundal; o atingere scoate piesa
    // din playlist (coada și fișierele rămân neatinse). Lista rămâne deschisă și se reface după fiecare
    // scoatere pe același loc (primul rând vizibil și distanța lui față de margine), ca mai multe piese să poată
    // fi scoase la rând. Serviciul ține fereastra doar slab (weakSelf), ca o fereastră închisă între timp să nu
    // rămână în memorie.
    private fun trimPlaylist(name: String, keep: Int, keepTop: Int) {
        var page: String = PL_TRIM_PAGE + name
        if (!page.equals(pageName())) {
            openPage(page)
            return
        }
        var service: PlaybackService = player ?: return
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        service.playlistTracks(name, { read -> self.get()?.showTrim(page, name, read, keep, keepTop) })
    }
    private fun showTrim(page: String, name: String, read: Array<ArrayList<String>>?, keep: Int, keepTop: Int) {
        if (isFinishing() || isDestroyed() || player == null || !page.equals(pageName())) {
            return
        }
        if (read == null) {
            // Playlistul a fost șters între timp (din altă fereastră) sau fișierul nu poate fi citit.
            Toast.makeText(this, R.string.file_failed, Toast.LENGTH_LONG).show()
            return
        }
        val uris: ArrayList<String> = read[0]
        val names: ArrayList<String> = read[1]
        // „Anulează ultima scoatere” stă primul în listă cât timp ultima piesă scoasă e din acest playlist.
        // Se ține doar în memorie, în fereastră: după închiderea aplicației nu mai apare.
        val undo: Array<String>? = trimUndo
        val off: Int = if (undo != null && undo[0].equals(name)) 1 else 0
        var labels: Array<String?> = arrayOfNulls<String>(names.size + off)
        var detail: Array<String?> = arrayOfNulls<String>(names.size + off)
        java.util.Arrays.fill(detail, getString(R.string.d_pl_trim_track))
        if (off == 1) {
            labels[0] = getString(R.string.pl_trim_undo)
            detail[0] = undo!![2]
        }
        for (i in 0 until names.size) {
            labels[i + off] = names.get(i)
        }
        showChoices(name, labels, detail, { row ->
    var service: PlaybackService = player ?: return@showChoices
    var app: android.content.Context = service
    val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
    var shown: ListView? = findViewById(R.id.menu_list)
    val first: Int = Math.max(0, (if (shown == null) 0 else shown.getFirstVisiblePosition()) - off)
    var head: View? = shown?.getChildAt(0)
    val top: Int = if (head == null) 0 else head.getTop()
    if (off == 1 && row == 0) {
        val back: Array<String> = undo!!
        // Un singur pas: a doua atingere, cât scrierea e în curs, nu mai pune piesa încă o dată.
        trimUndo = null
        val backAt: Int = trimUndoAt
        service.restoreToPlaylist(name, back[1], back[2], backAt, { result ->
            if (result == PlaylistTrim.OK) {
                Toast.makeText(app, R.string.pl_trim_undone, Toast.LENGTH_SHORT).show()
            } else if (result == PlaylistAdd.FULL) {
                Toast.makeText(app, R.string.pl_full, Toast.LENGTH_LONG).show()
            } else if (result == PlaybackService.SAVE_FAILED) {
                // Memorie plină sau card scos: anularea rămâne, ca să poată fi încercată din nou.
                Toast.makeText(app, R.string.list_save_failed, Toast.LENGTH_LONG).show()
                self.get()?.rememberTrim(name, back[1], back[2], backAt)
            } else {
                Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
            }
            self.get()?.refreshTrim(page, name, first, top)
        })
        return@showChoices
    }
    val which: Int = row - off
    if (which < 0 || which >= uris.size) {
        return@showChoices
    }
    val uri: String = uris.get(which)
    val label: String = names.get(which)
    service.removeFromPlaylist(name, uri, which, { result ->
        // Mesajul vine cu contextul serviciului (limba aleasă) și e citit și de TalkBack.
        if (result == PlaylistTrim.OK) {
            Toast.makeText(app, R.string.pl_trimmed, Toast.LENGTH_SHORT).show()
            self.get()?.rememberTrim(name, uri, label, which)
        } else if (result == PlaybackService.SAVE_FAILED) {
            Toast.makeText(app, R.string.list_save_failed, Toast.LENGTH_LONG).show()
        } else if (result == PlaylistTrim.MISSING) {
            Toast.makeText(app, R.string.file_failed, Toast.LENGTH_LONG).show()
        }
        // Și când piesa fusese deja scoasă (GONE), lista se reface după fișier.
        self.get()?.refreshTrim(page, name, first, top)
    })
})
        if (names.size == 0 && off == 0) {
            Toast.makeText(this, R.string.pl_no_tracks, Toast.LENGTH_SHORT).show()
            return
        }
        if (keep >= 0) {
            var list: ListView? = findViewById(R.id.menu_list)
            if (list != null) {
                list.setSelectionFromTop(Math.min(keep + off, labels.size - 1), keepTop)
            }
        }
    }
    private fun rememberTrim(name: String, uri: String, label: String, at: Int) {
        if (isFinishing() || isDestroyed()) {
            return
        }
        trimUndo = arrayOf(name, uri, label)
        trimUndoAt = at
    }
    private fun refreshTrim(page: String, name: String, keep: Int, keepTop: Int) {
        if (isFinishing() || isDestroyed() || !page.equals(pageName())) {
            return
        }
        trimPlaylist(name, keep, keepTop)
    }
    private fun returnToTrack() {
        prefs!!.edit().putBoolean("favOnly", false).apply()
        var search: EditText? = findViewById(R.id.search)
        if (search != null) {
            search.setText("")
        }
        revealCurrent()
    }
    private fun revealCurrent() {
        if (player == null) {
            return
        }
        if (isPage() && "queue".equals(pageName())) {
            fillQueue()
            scrollToCurrent()
            return
        }
        var intent: Intent = Intent(this, PageActivity::class.java)
        intent.putExtra("page", "queue")
        intent.putExtra("reveal", true)
        startActivity(intent)
        slide(true)
    }
    private fun balanceText(value: Int): String {
        if (value < -8) {
            return getString(R.string.balance_left)
        }
        if (value > 8) {
            return getString(R.string.balance_right)
        }
        return getString(R.string.balance_mid)
    }
    private fun jumpMs(): Int {
        return prefs!!.getInt("jump", 10) * 1000
    }
    private fun fillSpinner(row: LinearLayout?, labels: Array<out String?>?, selectedIn: Int, pick: java.util.function.IntConsumer): Spinner? {
        var selected = selectedIn
        if (row == null || labels == null || labels.size == 0) {
            return null
        }
        row.removeAllViews()
        // Rândul e orizontal în layout, iar lista ia toată lățimea: textul explicativ (d_…) pus după ea
        // primea lățime 0 și nu se vedea deloc. Vertical, explicația apare sub listă pe orice ecran.
        row.setOrientation(LinearLayout.VERTICAL)
        var spinner: Spinner = Spinner(this, Spinner.MODE_DROPDOWN)
        // Lista ia mereu lățimea rândului: o lățime fixă (320 dp) ieșea din ecran pe telefoanele mici,
        // în ecranul împărțit și în ferestrele înguste de pe tablete și pliabile, cu săgeata ascunsă.
        spinner.setLayoutParams(LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        spinner.setMinimumHeight(dp(48))
        spinner.setBackgroundResource(R.drawable.bg_tray)
        spinner.setPopupBackgroundResource(R.color.sheet)
        val texts = ArrayList<String>()
        for (label in labels) {
            texts.add(label ?: "")
        }
        var adapter: ArrayAdapter<String> = ArrayAdapter(this, R.layout.spin_item, android.R.id.text1, texts)
        adapter.setDropDownViewResource(R.layout.spin_item)
        spinner.setAdapter(adapter)
        if (selected < 0 || selected >= labels.size) {
            selected = 0
        }
        var keep: Int = selected
        spinner.setOnItemSelectedListener(object : AdapterView.OnItemSelectedListener {
    private var shown = keep
    override fun onItemSelected(parent: AdapterView<*>, view: View?, position: Int, id: Long) {
        if (position == shown) {
            return
        }
        shown = position
        pick.accept(position)
    }
    override fun onNothingSelected(parent: AdapterView<*>) {
    }
})
        spinner.setSelection(selected)
        row.addView(spinner)
        linkLabel(row!!, spinner)
        if (row.getId() != View.NO_ID) {
            var hint: Int = getResources().getIdentifier("d_" + (getResources().getResourceEntryName(row.getId())).toString(), "string", getPackageName())
            if (hint != 0) {
                var note: TextView = TextView(this)
                note.setText(hint)
                note.setTextColor(0xFFB7B8C2.toInt())
                note.setTextSize(13f)
                note.setPadding(0, dp(4), 0, 0)
                row.addView(note)
                spinner.setContentDescription(getString(hint))
            }
        }
        return spinner
    }
    private fun chainRow(ids: IntArray) {
        var rtl: Boolean = rtlLayout()
        for (i in 0 until ids.size) {
            var view: View? = findViewById(ids[i])
            if (view == null) {
                continue
            }
            sideFocus(view, if (i > 0) ids[i - 1] else View.NO_ID, if (i + 1 < ids.size) ids[i + 1] else View.NO_ID, rtl)
        }
    }
    // Direcția limbii afișate (arabă, persană, ebraică, urdu = de la dreapta la stânga).
    private fun rtlLayout(): Boolean {
        try {
            return getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    // Leagă un buton de vecinii lui din rând pentru săgețile ← / →. nextFocusLeft/Right înseamnă
    // stânga/dreapta pe ecran, iar în RTL rândul e oglindit: FocusSide alege vecinul văzut acolo.
    private fun sideFocus(view: View, before: Int, after: Int, rtl: Boolean) {
        var left: Int = FocusSide.left(before, after, rtl)
        var right: Int = FocusSide.right(before, after, rtl)
        if (left != View.NO_ID) {
            view.setNextFocusLeftId(left)
        }
        if (right != View.NO_ID) {
            view.setNextFocusRightId(right)
        }
    }
    // Vecinii ← / → scriși în activity_main.xml sunt pentru rândurile de la stânga la dreapta.
    // În RTL rândurile sunt oglindite, deci îi inversăm o singură dată, imediat după setContentView,
    // înainte ca rândurile construite din cod (sideFocus) să-și pună vecinii.
    private fun mirrorFocus(root: View?, rtl: Boolean) {
        if (root == null || !rtl) {
            return
        }
        var left: Int = root.getNextFocusLeftId()
        var right: Int = root.getNextFocusRightId()
        if (left != right) {
            root.setNextFocusLeftId(right)
            root.setNextFocusRightId(left)
        }
        if (root is ViewGroup) {
            for (i in 0 until root.getChildCount()) {
                mirrorFocus(root.getChildAt(i), rtl)
            }
        }
    }
    private fun chainColumn(column: ViewGroup) {
        var previous: Int = View.NO_ID
        for (i in 0 until column.getChildCount()) {
            var child: View = column.getChildAt(i)
            if (!(child is SeekBar)) {
                continue
            }
            if (previous != View.NO_ID) {
                child.setNextFocusUpId(previous)
                column.findViewById<android.view.View>(previous).setNextFocusDownId(child.getId())
            }
            previous = child.getId()
        }
    }
    private fun linkLabel(row: View, field: View) {
        if (!(row.getParent() is ViewGroup)) {
            return
        }
        var parent: ViewGroup = row.getParent() as ViewGroup
        var index: Int = parent.indexOfChild(row)
        if (index <= 0 || !(parent.getChildAt(index - 1) is TextView)) {
            return
        }
        var label: TextView = parent.getChildAt(index - 1) as TextView
        if (field.getId() == View.NO_ID) {
            field.setId(View.generateViewId())
        }
        label.setLabelFor(field.getId())
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO)
    }
    private fun buildJumps() {
        var current: Int = prefs!!.getInt("jump", 10)
        var back: Button? = findViewById(R.id.back10)
        var fwd: Button? = findViewById(R.id.fwd10)
        if (back != null) {
            back.setText(getString(R.string.jump_back).replace("10", current.toString()))
        }
        if (fwd != null) {
            fwd.setText(getString(R.string.jump_fwd).replace("10", current.toString()))
        }
        var values: IntArray = intArrayOf(5, 10, 15, 30)
        var labels: Array<String> = arrayOf("5s", "10s", "15s", "30s")
        var selected: Int = 1
        for (i in 0 until values.size) {
            if (values[i] == current) {
                selected = i
            }
        }
        fillSpinner(findViewById(R.id.jumps), labels, selected, { index -> 
    var seconds: Int = values[index]
    prefs!!.edit().putInt("jump", seconds).apply()
    var back: Button? = findViewById(R.id.back10)
    var fwd: Button? = findViewById(R.id.fwd10)
    if (back != null) {
        back.setText(getString(R.string.jump_back).replace("10", seconds.toString()))
    }
    if (fwd != null) {
        fwd.setText(getString(R.string.jump_fwd).replace("10", seconds.toString()))
    }
})
    }
    private fun buildIntros() {
        var current: Int = prefs!!.getInt("intro", 0)
        var values: IntArray = intArrayOf(0, 5000, 10000, 15000)
        var labels: Array<String> = arrayOf("0s", "5s", "10s", "15s")
        var selected: Int = 0
        for (i in 0 until values.size) {
            if (values[i] == current) {
                selected = i
            }
        }
        fillSpinner(findViewById(R.id.intros), labels, selected, { index -> prefs!!.edit().putInt("intro", values[index]).apply() })
    }
    private fun buildOutros() {
        var current: Int = prefs!!.getInt("outro", 0)
        var values: IntArray = intArrayOf(0, 5000, 10000, 15000)
        var labels: Array<String> = arrayOf("0s", "5s", "10s", "15s")
        var selected: Int = 0
        for (i in 0 until values.size) {
            if (values[i] == current) {
                selected = i
            }
        }
        fillSpinner(findViewById(R.id.outros), labels, selected, { index -> prefs!!.edit().putInt("outro", values[index]).apply() })
    }
    private fun buildColors() {
        var row: LinearLayout? = findViewById(R.id.colors)
        if (row == null) {
            return
        }
        row.removeAllViews()
        for (i in 0 until COLORS.size) {
            var swatch: Int = COLORS[i]
            var dot: Button = Button(this)
            var params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMarginEnd(dp(6))
            dot.setLayoutParams(params)
            dot.setMinWidth(0)
            dot.setMinimumWidth(0)
            dot.setMinHeight(dp(48))
            var pad: Int = dp(12)
            dot.setPadding(pad, 0, pad, 0)
            dot.setId(View.generateViewId())
            dot.setText(COLOR_NAMES[i])
            dot.setTextSize(12f)
            dot.setAllCaps(false)
            var picked: Boolean = swatch == color && !WaveTheme.on(waveTheme)
            speak(dot, getString(COLOR_NAMES[i]), if (picked) getString(R.string.color_state) else "", getString(R.string.d_color))
            var ink: Int = Contrast.ink(swatch)
            dot.setTextColor(ink)
            var shape: android.graphics.drawable.GradientDrawable = android.graphics.drawable.GradientDrawable()
            shape.setCornerRadius(dp(14).toFloat())
            shape.setColor(swatch)
            if (picked) {
                shape.setStroke(dp(2), ink)
            }
            dot.setBackground(shape)
            click(dot, { v -> 
    color = swatch
    waveTheme = WaveTheme.NONE
    prefs!!.edit().putInt("color", color).putInt(WaveTheme.KEY, waveTheme).apply()
    wave?.color = color
    wave?.theme = waveTheme
    buildColors()
})
            row.addView(dot)
        }
        // Temele în degrade, după culorile simple: butonul arată chiar degradeul (previzualizarea),
        // iar desenul de deasupra se schimbă pe loc la alegere.
        for (t in 1..WaveTheme.COUNT) {
            var theme: Int = t
            var name: String = getString(THEME_NAMES[theme - 1])
            var dot: Button = Button(this)
            var params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            params.setMarginEnd(dp(6))
            dot.setLayoutParams(params)
            dot.setMinWidth(0)
            dot.setMinimumWidth(0)
            dot.setMinHeight(dp(48))
            var pad: Int = dp(12)
            dot.setPadding(pad, 0, pad, 0)
            dot.setId(View.generateViewId())
            dot.setText(name)
            dot.setTextSize(12f)
            dot.setAllCaps(false)
            var picked: Boolean = waveTheme == theme
            speak(dot, name, if (picked) getString(R.string.color_state) else "", getString(R.string.d_theme))
            var ink: Int = Contrast.ink(WaveTheme.mid(theme, color))
            dot.setTextColor(ink)
            var first: Int = WaveTheme.start(theme, color)
            var last: Int = WaveTheme.end(theme, color)
            // În dreapta-stânga (arabă, ebraică) degradeul butonului urmează sensul rândului.
            var shape: android.graphics.drawable.GradientDrawable = android.graphics.drawable.GradientDrawable(
                if (rtlLayout()) android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT else android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(first, last))
            shape.setCornerRadius(dp(14).toFloat())
            if (picked) {
                shape.setStroke(dp(2), ink)
            }
            dot.setBackground(shape)
            click(dot, { v -> 
    waveTheme = theme
    prefs!!.edit().putInt(WaveTheme.KEY, waveTheme).apply()
    wave?.theme = waveTheme
    buildColors()
})
            row.addView(dot)
        }
        var dotsRtl: Boolean = rtlLayout()
        for (i in 0 until row.getChildCount()) {
            var dot: View = row.getChildAt(i)
            sideFocus(dot, if (i > 0) row.getChildAt(i - 1).getId() else View.NO_ID, if (i + 1 < row.getChildCount()) row.getChildAt(i + 1).getId() else View.NO_ID, dotsRtl)
            dot.setNextFocusUpId(R.id.mode_rings)
        }
        if (row.getChildCount() > 0) {
            findViewById<android.view.View>(R.id.mode_rings).setNextFocusDownId(row.getChildAt(0).getId())
        }
    }
    private fun buildMotions() {
        var labels: Array<String> = arrayOf(getString(R.string.motion_slide), getString(R.string.motion_fade), getString(R.string.motion_rise))
        var selected: Int = MotionPace.kind(prefs!!.getInt("motion", MotionPace.SLIDE))
        fillSpinner(findViewById(R.id.motions), labels, selected, { index -> 
    prefs!!.edit().putInt("motion", index).apply()
    paintMotion()
})
        var less: Switch? = findViewById(R.id.cb_less_motion)
        if (less != null) {
            less.setOnCheckedChangeListener(null)
            less.setChecked(prefs!!.getBoolean("lessMotion", false))
            less.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean("lessMotion", checked).apply()
    paintMotion()
})
        }
        paintMotion()
        paintContrast()
        paintHue()
    }
    private fun paintMotion() {
        var note: TextView? = findViewById(R.id.motion_note)
        if (note == null) {
            return
        }
        var kind: Int = motionKind()
        var name: String = if (kind == MotionPace.FADE) getString(R.string.motion_fade) else if (kind == MotionPace.RISE) getString(R.string.motion_rise) else getString(R.string.motion_slide)
        note.setText(getString(R.string.motion_line, name, MotionPace.token(kind, true), MotionPace.css(MotionPace.curve(kind, true)), MotionPace.enterMs(kind), MotionPace.token(kind, false), MotionPace.css(MotionPace.curve(kind, false)), MotionPace.exitMs(kind)))
        note.append("\n")
        note.append(getString(R.string.curve_note, MotionPace.percent(MotionPace.ENTER), MotionPace.percent(MotionPace.EMPH_ENTER), MotionPace.percent(MotionPace.LEGACY)))
    }
    private fun paintContrast() {
        var note: TextView? = findViewById(R.id.contrast_note)
        if (note == null) {
            return
        }
        var text: Double = Contrast.ratio(0xF4F4F5, 0x14141A)
        var muted: Double = Contrast.ratio(0x9A9AA3, 0x14141A)
        var track: Double = Contrast.ratio(0x66666A, 0x14141A)
        var rule: Double = Contrast.ratio(0x66666A, 0x101014)
        var tone: Double = Contrast.ratio(0x36343B, 0x101014)
        var edge: Double = Contrast.ratio(0x8E8E98, 0x36343B)
        note.setText(getString(R.string.contrast_note, one(text), Contrast.grade(text), one(muted), Contrast.grade(muted), one(track), Contrast.grade(track), one(rule), Contrast.grade(rule), one(tone), one(edge), Contrast.grade(edge)))
    }
    private fun paintHue() {
        var note: TextView? = findViewById(R.id.hue_note)
        if (note == null) {
            return
        }
        var accent: Int = 0xC4B5FD
        var opposite: Int = Hue.complement(accent)
        var oppositeRatio: Double = Contrast.ratio(opposite, 0x101014)
        var errorRatio: Double = Contrast.ratio(0xF2C6C6, 0x2A1818)
        note.setText(getString(R.string.hue_note, Hue.degrees(accent), Hue.hex(opposite), Hue.degrees(opposite), one(oppositeRatio), Contrast.grade(oppositeRatio), Hue.apart(0xE7C56A, accent), Hue.apart(0xF2C6C6, accent), one(errorRatio), Contrast.grade(errorRatio)))
        paintText()
    }
    private fun paintText() {
        var note: TextView? = findViewById(R.id.text_note)
        if (note == null) {
            return
        }
        note.setText(getString(R.string.text_note, one(Contrast.ratio(0x111113, 0xFF38BAAE.toInt())), one(Contrast.ratio(0xFFF4F4F5.toInt(), 0xFF36343B.toInt())), Hue.apart(0xFF7DDE92.toInt(), 0xFFC4B5FD.toInt())))
        paintAccess()
    }
    private fun paintAccess() {
        var note: TextView? = findViewById(R.id.access_note)
        if (note == null) {
            return
        }
        var edge: Double = Contrast.ratio(0xC4B5FD, 0x36343B)
        note.setText(getString(R.string.access_note, AccessRule.ANDROID_TARGET_DP, AccessRule.WCAG_TARGET_PX, one(edge)))
    }
    private fun curve(kind: Int, enter: Boolean): android.view.animation.Interpolator {
        try {
            var bezier: FloatArray = MotionPace.curve(kind, enter)
            return android.view.animation.PathInterpolator(bezier[0], bezier[1], bezier[2], bezier[3])
        } catch (ignored: Throwable) {
            return android.view.animation.LinearInterpolator()
        }
    }
    private fun buildSpeeds() {
        // Trepte de 0,05× între 0,5× și 2×, cu eticheta în limba aleasă („1,25×” în română, „1.25×” în engleză).
        var locale: Locale? = try {
            getResources().getConfiguration().getLocales().get(0)
        } catch (ignored: RuntimeException) {
            null
        }
        var labels: Array<String?> = arrayOfNulls<String>(SPEEDS.size)
        for (i in 0 until SPEEDS.size) {
            labels[i] = SpeedSteps.label(SPEEDS[i], locale)
        }
        var selected: Int = SpeedSteps.nearest(SPEEDS, prefs!!.getFloat("speed", 1f))
        paintSpeed(SPEEDS[selected])
        speedSpinner = null
        val row: LinearLayout? = findViewById(R.id.speeds)
        val nudges: Array<Button?> = arrayOfNulls<Button>(2)
        val spinner: Spinner? = fillSpinner(row, labels, selected, { index -> 
    if (index >= 0 && index < SPEEDS.size) {
        prefs!!.edit().putFloat("speed", SPEEDS[index]).apply()
        if (player != null) {
            player!!.setSpeed(SPEEDS[index])
        }
        paintNudges(nudges, labels, index)
        paintSpeed(SPEEDS[index])
    }
})
        if (row == null || spinner == null || spinner.getParent() !== row) {
            return
        }
        speedSpinner = spinner
        // Butoanele „−” și „+” mută viteza cu o treaptă (0,05×) fără să deschidă lista; ținute apăsat,
        // readuc 1×. Schimbarea trece prin listă (setSelection), deci se salvează și se aplică la fel.
        var at: Int = row.indexOfChild(spinner)
        row.removeView(spinner)
        var line: LinearLayout = LinearLayout(this)
        line.setOrientation(LinearLayout.HORIZONTAL)
        line.setGravity(Gravity.CENTER_VERTICAL)
        line.setLayoutParams(LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        spinner.setLayoutParams(LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        var one: Int = SpeedSteps.nearest(SPEEDS, 1f)
        for (side in 0 until 2) {
            var step: Int = if (side == 0) -1 else 1
            var button: Button = Button(this)
            button.setId(View.generateViewId())
            button.setText(if (side == 0) "\u2212" else "+")
            button.setAllCaps(false)
            button.setTextSize(22f)
            button.setTextColor(getColor(R.color.on_surface))
            button.setBackgroundResource(R.drawable.bg_chip)
            button.setMinWidth(dp(56))
            button.setMinimumWidth(dp(56))
            button.setMinHeight(dp(48))
            button.setMinimumHeight(dp(48))
            var params: LinearLayout.LayoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            params.setMargins(dp(4), 0, dp(4), 0)
            button.setLayoutParams(params)
            click(button, { v -> 
    var now: Int = spinner.getSelectedItemPosition()
    var next: Int = SpeedSteps.nudge(SPEEDS, now, prefs!!.getFloat("speed", 1f), step)
    if (next != now) {
        spinner.setSelection(next)
    }
})
            button.setOnLongClickListener({ v ->
                if (!isFinishing() && !isDestroyed() && spinner.getSelectedItemPosition() != one) {
                    spinner.setSelection(one)
                }
                true
            })
            nudges[side] = button
        }
        line.addView(nudges[0])
        line.addView(spinner)
        line.addView(nudges[1])
        row.addView(line, at)
        paintNudges(nudges, labels, selected)
        if (Build.VERSION.SDK_INT < 30) {
            // Regiunea „live” se pune după prima pictare, ca deschiderea Setărilor să nu anunțe nimic.
            for (button in nudges) {
                button?.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)
            }
        }
    }
    // Lista vitezelor din Setări, ținută ca butonul de pe ecranul principal s-o mute pe aceeași treaptă.
    private var speedSpinner: Spinner? = null
    // Viteza arătată acum pe butonul de pe ecranul principal (NaN până la prima pictare).
    private var speedShown: Float = Float.NaN
    private fun nowSpeed(): Float {
        return SpeedSteps.safe(if (player != null) player!!.speed() else (prefs?.getFloat("speed", 1f) ?: 1f))
    }
    // Aplică viteza aleasă din butonul de pe ecranul principal: se salvează, se aplică la redare și se
    // mută și lista din Setări (care, la rândul ei, ar aplica aceeași viteză, fără alt efect).
    private fun pickSpeed(value: Float) {
        var speed: Float = SpeedSteps.safe(value)
        prefs?.edit()?.putFloat("speed", speed)?.apply()
        if (player != null) {
            player!!.setSpeed(speed)
        }
        var spinner: Spinner? = speedSpinner
        var index: Int = SpeedSteps.nearest(SPEEDS, speed)
        if (spinner != null && spinner.getSelectedItemPosition() != index) {
            spinner.setSelection(index)
        }
        paintSpeed(speed)
    }
    // Eticheta butonului („1,25×” în limba aleasă), aprins când viteza nu e 1×; TalkBack spune
    // „Viteză” cu viteza de acum și indiciul pentru apăsarea lungă.
    private fun paintSpeed(value: Float) {
        var button: Button = findViewById(R.id.speed_chip) ?: return
        var speed: Float = SpeedSteps.safe(value)
        if (speed == speedShown) {
            return
        }
        var first: Boolean = speedShown.isNaN()
        speedShown = speed
        var locale: Locale? = try {
            getResources().getConfiguration().getLocales().get(0)
        } catch (ignored: RuntimeException) {
            null
        }
        var label: String = SpeedSteps.label(speed, locale)
        button.setText(label)
        paintChoice(R.id.speed_chip, speed != 1f, false)
        var name: String = getString(R.string.speed)
        if (Build.VERSION.SDK_INT < 30) {
            name = name + ", " + label
        }
        speak(button, name, label, getString(R.string.speed_hold))
        if (first && Build.VERSION.SDK_INT < 30) {
            // Regiunea „live” se pune după prima pictare, ca deschiderea ecranului să nu anunțe nimic.
            button.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE)
        }
    }
    // Starea butoanelor de viteză: „−” se stinge la 0,5×, „+” la 2×, iar TalkBack spune viteza nouă
    // (pe Android 11+ ca stare a butonului, mai devreme în numele lui, anunțat prin regiunea „live”).
    private fun paintNudges(nudges: Array<Button?>, labels: Array<String?>, index: Int) {
        var now: String = if (index >= 0 && index < labels.size) labels[index] ?: "" else ""
        for (side in 0 until nudges.size) {
            var button: Button = nudges[side] ?: continue
            var open: Boolean = if (side == 0) index > 0 else index < SPEEDS.size - 1
            button.setEnabled(open)
            button.setAlpha(if (open) 1f else 0.4f)
            var name: String = getString(if (side == 0) R.string.speed_down else R.string.speed_up)
            if (Build.VERSION.SDK_INT < 30) {
                name = name + ", " + now
            }
            speak(button, name, now, getString(R.string.speed_hold))
        }
    }
    private fun buildSleep() {
        // Etichetele vin din resurse (înainte „Off” și „ min” erau scrise în engleză, în toate limbile),
        // iar lista arată temporizatorul pornit din butoanele 15/30/60: altfel stătea pe „Off” și alegerea
        // lui nu oprea temporizatorul.
        var labels: Array<String?> = arrayOfNulls<String>(SLEEPS.size)
        var running: Int = if (player == null) 0 else player!!.sleepMinutes()
        var selected: Int = 0
        for (i in 0 until SLEEPS.size) {
            labels[i] = if (SLEEPS[i] == 0) getString(R.string.sleep_off) else getString(R.string.sleep_min, SLEEPS[i])
            if (SLEEPS[i] == running) {
                selected = i
            }
        }
        fillSpinner(findViewById(R.id.sleeps), labels, selected, { index -> 
    if (player != null) {
        player!!.sleep(SLEEPS[index])
    }
})
    }
    private fun buildDetails() {
        var current: Int = prefs!!.getInt("detail", 1)
        var values: IntArray = intArrayOf(0, 1, 2)
        var labels: Array<String> = arrayOf(getString(R.string.detail_low), getString(R.string.detail_mid), getString(R.string.detail_high))
        var selected: Int = 1
        for (i in 0 until values.size) {
            if (values[i] == current) {
                selected = i
            }
        }
        fillSpinner(findViewById(R.id.details), labels, selected, { index -> 
    prefs!!.edit().putInt("detail", values[index]).apply()
    if (wave != null) {
        wave!!.detail = RamPace.detail(values[index], heapMb, miui)
        wave!!.invalidate()
    }
})
    }
    private fun buildEq() {
        var eq: Switch? = findViewById(R.id.eq)
        if (eq == null) {
            return
        }
        var on: Boolean = if (player != null) player!!.eqOn() else prefs!!.getBoolean("eq", false)
        eq.setOnCheckedChangeListener(null)
        eq.setChecked(on)
        eq.setOnCheckedChangeListener({ button, checked -> 
    if (player != null) {
        player!!.setEq(checked)
    } else {
        prefs!!.edit().putBoolean("eq", checked).apply()
    }
    buildEq()
})
        var status: TextView? = findViewById(R.id.eq_status)
        if (status == null) {
            return
        }
        if (!on) {
            status.setText(R.string.eq_off)
        } else if (player != null && player!!.eqMissing()) {
    status.setText(R.string.eq_missing)
} else if (player == null || player!!.bandCount() == 0) {
    status.setText(R.string.eq_need)
} else {
    status.setText("")
}
        val presets: LinearLayout = findViewById<LinearLayout>(R.id.eq_presets) ?: return
        var current: String? = if (player != null) player!!.preset() else prefs!!.getString("preset", "flat")
        var labels: Array<String?> = arrayOfNulls<String>(PRESETS.size)
        var presetAt: Int = 0
        for (i in 0 until PRESETS.size) {
            labels[i] = getString(PRESET_NAMES[i])
            if (PRESETS[i].equals(current)) {
                presetAt = i
            }
        }
        fillSpinner(presets, labels, presetAt, { index -> 
    var id: String? = PRESETS[index]
    if (player != null) {
        player!!.setPreset(id)
    } else {
        prefs!!.edit().putString("preset", id).apply()
    }
})
        val bands: LinearLayout = findViewById<LinearLayout>(R.id.eq_bands) ?: return
        bands.removeAllViews()
        var count: Int = if (player == null) 0 else player!!.bandCount()
        for (i in 0 until count) {
            var label: TextView = TextView(this)
            label.setText(player!!.bandLabel(i))
            label.setTextColor(0xFF9A9AA3.toInt())
            bands.addView(label)
            var bar: SeekBar = SeekBar(this)
            bar.setId(View.generateViewId())
            bar.setMax(100)
            bar.setMinimumHeight(dp(48))
            bar.setContentDescription(player!!.bandLabel(i))
            bar.setProgress(player!!.bandProgress(i))
            bar.setProgressTintList(ColorStateList.valueOf(0xFFF4F4F5.toInt()))
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(0xFF66666A.toInt()))
            bar.setThumbTintList(ColorStateList.valueOf(0xFFF4F4F5.toInt()))
            var band: Int = i
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null) {
            if (prefs!!.getBoolean("eqLock", false)) {
                seekBar.setProgress(player!!.bandProgress(band))
            } else {
                player!!.setBand(band, progress)
            }
        }
    }
    override fun onStartTrackingTouch(seekBar: SeekBar) {
    }
    override fun onStopTrackingTouch(seekBar: SeekBar) {
    }
})
            bands.addView(bar)
        }
        chainColumn(bands)
        val bass: SeekBar = findViewById<SeekBar>(R.id.bass) ?: return
        bass.setOnSeekBarChangeListener(null)
        bass.setProgress(if (player != null) player!!.bass() else prefs!!.getInt("bass", 0) / 10)
        bass.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null) {
            player!!.setBass(progress)
        } else if (fromUser) {
    prefs!!.edit().putInt("bass", progress * 10).apply()
}
    }
    override fun onStartTrackingTouch(seekBar: SeekBar) {
    }
    override fun onStopTrackingTouch(seekBar: SeekBar) {
    }
})
        val space: SeekBar = findViewById<SeekBar>(R.id.space) ?: return
        space.setOnSeekBarChangeListener(null)
        space.setProgress(if (player != null) player!!.space() else prefs!!.getInt("space", 0) / 10)
        space.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
    override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
        if (fromUser && player != null) {
            player!!.setSpace(progress)
        } else if (fromUser) {
    prefs!!.edit().putInt("space", progress * 10).apply()
}
    }
    override fun onStartTrackingTouch(seekBar: SeekBar) {
    }
    override fun onStopTrackingTouch(seekBar: SeekBar) {
    }
})
        val echoes: LinearLayout = findViewById<LinearLayout>(R.id.echoes) ?: return
        echoes.removeAllViews()
        var echoValues: IntArray = intArrayOf(0, 1, 2, 3, 5)
        var echoNames: IntArray = intArrayOf(R.string.echo_off, R.string.echo_small, R.string.echo_medium, R.string.echo_large, R.string.echo_hall)
        var selected: Int = if (player != null) player!!.reverb() else prefs!!.getInt("reverb", 0)
        for (i in 0 until echoValues.size) {
            var value: Int = echoValues[i]
            var button: Button = Button(this)
            button.setId(View.generateViewId())
            button.setText(echoNames[i])
            button.setAllCaps(false)
            button.setTextColor(0xFFF4F4F5.toInt())
            button.setMinHeight(dp(48))
            button.setMinimumHeight(dp(48))
            var chosen: Boolean = value == selected
            var shape: android.graphics.drawable.GradientDrawable = android.graphics.drawable.GradientDrawable()
            shape.setCornerRadius(dp(14).toFloat())
            shape.setColor(if (chosen) 0xFF3A3348.toInt() else 0xFF36343B.toInt())
            shape.setStroke(if (chosen) dp(2) else 0, 0xFFC4B5FD.toInt())
            button.setBackground(shape)
            speak(button, getString(echoNames[i]), if (chosen) getString(R.string.state_on) else "", "")
            click(button, { v -> 
    if (player != null) {
        player!!.setReverb(value)
    } else {
        prefs!!.edit().putInt("reverb", value).apply()
    }
    buildEq()
})
            echoes.addView(button)
        }
        var echoRtl: Boolean = rtlLayout()
        for (i in 0 until echoes.getChildCount()) {
            var button: View = echoes.getChildAt(i)
            sideFocus(button, if (i > 0) echoes.getChildAt(i - 1).getId() else View.NO_ID, if (i + 1 < echoes.getChildCount()) echoes.getChildAt(i + 1).getId() else View.NO_ID, echoRtl)
        }
    }
    private fun setMode(next: Int) {
        mode = next
        prefs!!.edit().putInt("mode", mode).apply()
        if (wave != null) {
            wave!!.mode = mode
            wave!!.postInvalidateOnAnimation()
        }
        paintModes()
    }
    private fun paintModes() {
        paintChoice(R.id.mode_bars, mode == 0, false)
        paintChoice(R.id.mode_circle, mode == 1, false)
        paintChoice(R.id.mode_rings, mode == 2, false)
    }
    private fun paintMode(id: Int, on: Boolean) {
        paintChoice(id, on, false)
    }
    private fun markButton(id: Int, on: Boolean) {
        var view: View? = findViewById(id)
        if (view == null) {
            return
        }
        view.setAlpha(1f)
        paintChoice(id, on, false)
    }
    private fun paintChoice(id: Int, on: Boolean, both: Boolean) {
        var view: TextView? = findViewById(id)
        if (view == null) {
            return
        }
        var shape: android.graphics.drawable.GradientDrawable = android.graphics.drawable.GradientDrawable()
        shape.setCornerRadius(14f * getResources().getDisplayMetrics().density)
        shape.setColor(if (on) 0xFFD6F25A.toInt() else 0xFF173024.toInt())
        shape.setStroke(if (on) dp(2) else dp(1), if (on) 0xFF10210A.toInt() else 0xFF3D5C48.toInt())
        view.setBackground(shape)
        view.setTextColor(if (on) 0xFF10210A.toInt() else 0xFFF3F7EF.toInt())
        if (Build.VERSION.SDK_INT >= 26) {
            view.setDefaultFocusHighlightEnabled(true)
        }
        view.setOnFocusChangeListener({ v, focused -> shape.setStroke(if ((on || focused)) dp(2) else dp(1), if (on) 0xFF10210A.toInt() else 0xFFD6F25A.toInt()) })
        var state: String = if (on) getString(R.string.state_on) else if (both) getString(R.string.state_off) else ""
        speak(view, view.getText().toString(), state, "")
    }
    private fun speak(view: View?, name: String, state: String?, hint: String?) {
        if (view == null) {
            return
        }
        view.setContentDescription(name)
        if (Build.VERSION.SDK_INT >= 30) {
            view.setStateDescription(if (state == null) "" else state)
        }
        // View.getAccessibilityDelegate() există doar de la Android 10 (API 29): pe Android 7–9
        // arunca NoSuchMethodError și închidea aplicația la afișarea listei de piese. Marcăm
        // vizualizarea cu un tag, iar indiciul se citește la fiecare cerere (rândurile se refolosesc).
        var had: Boolean = view.getTag(R.id.spoken_hint) != null
        view.setTag(R.id.spoken_hint, if (hint == null) "" else hint)
        if (had) {
            return
        }
        view.setAccessibilityDelegate(object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.setContentDescription(host.getContentDescription())
        var shownHint: String? = host.getTag(R.id.spoken_hint) as? String
        if (Build.VERSION.SDK_INT >= 26 && shownHint != null && !shownHint.isEmpty()) {
            info.setHintText(shownHint)
        }
        if (Build.VERSION.SDK_INT >= 30) {
            info.setStateDescription(host.getStateDescription())
        }
    }
})
    }
    private fun paintToggle(id: Int, on: Boolean) {
        var view: View? = findViewById(id)
        if (view == null) {
            return
        }
        view.setAlpha(1f)
        paintChoice(id, on, true)
    }
    // Scurtătura de pe iconiță (ținută apăsat) care așteaptă legarea serviciului (vezi runShortcut).
    private var pendingShortcut: String = ""
    // Citește scurtătura din intenție o singură dată: acțiunea se scoate din intenție, ca revenirea din
    // Recente, refacerea ferestrei sau un al doilea onNewIntent să n-o repete.
    private fun takeShortcut(intent: Intent?) {
        if (isPage() || intent == null) {
            return
        }
        val action: String? = intent.getAction()
        if (action == null || !action.startsWith(SHORTCUT_PREFIX)) {
            return
        }
        val fromHistory: Boolean = (intent.getFlags() and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        try {
            setIntent(Intent(intent).setAction(Intent.ACTION_MAIN))
        } catch (ignored: RuntimeException) {
        }
        if (fromHistory) {
            return
        }
        pendingShortcut = action
        if (player != null) {
            runShortcut()
        }
    }
    private fun runShortcut() {
        val action: String = pendingShortcut
        pendingShortcut = ""
        val playing: PlaybackService? = player
        // Cât e deschis ghidul de început, scurtătura se ignoră: ghidul are întâietate.
        if (action.isEmpty() || playing == null || wizardOpen || isFinishing() || prefs == null || !prefs!!.getBoolean("wizardDone", false)) {
            return
        }
        try {
            if (action == SHORTCUT_QUEUE) {
                showSheet(true)
                return
            }
            askNotes()
            val mix: Boolean = action == SHORTCUT_SHUFFLE && !prefs!!.getBoolean(PrefKeys.LOCK_SHUFFLE, false)
            if (!playing.playAsked(mix) && !micOn) {
                openLibrary()
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun playOrPick() {
        askNotes()
        var playing: PlaybackService? = player
        if (playing == null) {
            connectPlayer()
            wantLibrary = true
            Toast.makeText(this, R.string.library_title, Toast.LENGTH_SHORT).show()
            return
        }
        if (playing.count() == 0 && !micOn) {
            openLibrary()
            return
        }
        playing.toggle()
    }
    private fun skipOrPick(forward: Boolean) {
        var playing: PlaybackService? = player
        if (playing == null || playing.count() == 0) {
            openFiles()
            return
        }
        if (forward) {
            playing.next()
        } else {
            playing.previous()
        }
        saySkip()
    }
    private fun openFiles() {
        try {
            var intent: Intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            intent.addCategory(Intent.CATEGORY_OPENABLE)
            intent.setType("audio/*")
            intent.putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("audio/*", "audio/flac", "audio/x-flac", "application/flac", "application/x-flac", "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/wav", "audio/x-wav", "audio/aiff", "audio/x-aiff", "audio/alac", "audio/dsd", "audio/x-dsf", "audio/x-dff", "application/dsd"))
            intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            intent.addFlags((Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
            startActivityForResult(intent, PICK)
        } catch (failed: Throwable) {
            try {
                var fallback: Intent = Intent(Intent.ACTION_GET_CONTENT)
                fallback.addCategory(Intent.CATEGORY_OPENABLE)
                fallback.setType("audio/*")
                fallback.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                startActivityForResult(Intent.createChooser(fallback, getString(R.string.load)), PICK)
            } catch (again: Throwable) {
                Toast.makeText(this, R.string.load, Toast.LENGTH_SHORT).show()
            }
        }
    }
    private fun libraryAllowed(): Boolean {
        var permission: String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }
    private fun openLibrary() {
        if (player == null) {
            connectPlayer()
            wantLibrary = true
            Toast.makeText(this, R.string.library_title, Toast.LENGTH_SHORT).show()
            return
        }
        if (!libraryAllowed()) {
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.library_title).setMessage(R.string.library_body).setPositiveButton(R.string.allow, { dialog, which -> askPermit(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE, LIBRARY) }).setNegativeButton(R.string.not_now, null))
            return
        }
        chooseLibrary()
    }
    private fun chooseLibrary() {
        if (player == null || loadingLibrary) {
            return
        }
        loadingLibrary = true
        Toast.makeText(this, R.string.library_title, Toast.LENGTH_SHORT).show()
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        player!!.libraryAlbums({ albums -> self.get()?.showAlbums(albums) })
    }
    // Lista albumelor găsite de serviciu; apare doar dacă fereastra mai e deschisă (showDialog verifică).
    private fun showAlbums(albums: ArrayList<String>) {
    loadingLibrary = false
    if (isFinishing() || isDestroyed()) {
        return
    }
    if (albums.isEmpty()) {
        Toast.makeText(this, R.string.library_empty, Toast.LENGTH_SHORT).show()
        return
    }
    var items: Array<CharSequence?> = arrayOfNulls<CharSequence>(albums.size + 1)
    items[0] = getString(R.string.library_all)
    for (i in 0 until albums.size) {
        items[i + 1] = albums.get(i)
    }
    showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.library_pick).setItems(items, { dialog, which -> loadLibrary(if (which == 0) null else albums.get(which - 1)) }).setNegativeButton(R.string.not_now, null))
    }
    private fun loadLibrary(album: String?) {
        if (player == null || loadingLibrary) {
            return
        }
        loadingLibrary = true
        // Rezultatul se arată și dacă fereastra s-a închis între timp (cu contextul aplicației și textele
        // în limba aleasă, din resursele ferestrei, care nu țin fereastra), dar serviciul nu o mai ține.
        val self: java.lang.ref.WeakReference<MainActivity> = weakSelf()
        val app: Context = getApplicationContext()
        val res: android.content.res.Resources = getResources()
        player!!.addLibrary(album, { added -> 
    self.get()?.loadingLibrary = false
    try {
        Toast.makeText(app, if (added > 0) res.getString(R.string.library_added, added) else res.getString(R.string.library_empty), Toast.LENGTH_SHORT).show()
    } catch (ignored: RuntimeException) {
    }
})
    }
    // Apelurile înapoi date serviciului de redare (care trăiește mai mult decât fereastra) țin fereastra
    // doar printr-o referință slabă: dacă ea se închide sau se reface cât se citește biblioteca muzicală
    // (mii de piese pe telefoanele lente pe 32 de biți) sau fișierul cu playlisturi, nu rămâne în memorie
    // până la sfârșitul citirii, iar rezultatul nu mai ajunge la o fereastră moartă.
    private fun weakSelf(): java.lang.ref.WeakReference<MainActivity> {
        return java.lang.ref.WeakReference<MainActivity>(this)
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if ((request == EXPORT || request == IMPORT || request == IMPORT_SAVED || request == EXPORT_ALL) && result == RESULT_OK) {
            var doc: Uri? = data?.getData()
            if (doc != null) {
                if (request == EXPORT_ALL) {
                    sendM3u(M3U_ALL, doc)
                    return
                }
                // Un fișier ales acum e un import nou: nu înlocuiește playlistul unei reluări neterminate.
                retryName = null
                sendM3u(if (request == EXPORT) M3U_EXPORT else if (request == IMPORT_SAVED) M3U_SAVED else M3U_IMPORT, doc)
            }
            return
        }
        if (request == EXPORT) {
            // Selectorul închis fără fișier: următorul export al listei nu mai ia playlistul ales acum.
            exportName = null
            return
        }
        if (request != PICK || result != RESULT_OK || data == null) {
            return
        }
        try {
            var clip: ArrayList<String> = ArrayList()
            val set = data.clipData
            if (set != null) {
                for (i in 0 until set.itemCount) {
                    var uri: Uri? = set.getItemAt(i).uri
                    if (uri == null) {
                        uri = set.getItemAt(i).intent?.data
                    }
                    if (uri != null) {
                        clip.add(uri.toString())
                    }
                }
            }
            var extra: ArrayList<String> = ArrayList()
            for (uri in streamUris(data)) {
                if (uri != null) {
                    extra.add(uri.toString())
                }
            }
            var picked: Array<String> = PickList.merge(clip.toTypedArray(), data.data?.toString(), extra.toTypedArray())
            var uris: ArrayList<Uri> = ArrayList()
            for (raw in picked) {
                uris.add(Uri.parse(raw))
            }
            if (player == null) {
                pendingPicks.addAll(uris)
                return
            }
            player!!.add(uris)
            closeSheet()
        } catch (ignored: Throwable) {
        }
    }
    private fun streamUris(data: Intent): ArrayList<Uri> {
        var out: ArrayList<Uri> = ArrayList()
        try {
            var list: ArrayList<Uri>? = data.getParcelableArrayListExtra<android.net.Uri>(Intent.EXTRA_STREAM)
            if (list != null) {
                out.addAll(list)
            } else {
                var one: Uri? = data.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)
                if (one != null) {
                    out.add(one)
                }
            }
        } catch (ignored: RuntimeException) {
        }
        return out
    }
    private fun askCapture() {
        if (askedCapture || micOn) {
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        askedCapture = true
        // „Nu acum” (sau refuzul din fereastra sistemului) se ține minte: fereastra nu mai apare la fiecare
        // pornire a aplicației (după ce sistemul o oprește în fundal, foarte des pe Xiaomi/HyperOS,
        // Tecno/Infinix/itel și Android Go), ci doar indiciul de pe vizualizator. Permisiunea se poate da
        // oricând din butonul Microfon.
        if (prefs != null && prefs!!.getBoolean("captureNo", false)) {
            captureDenied = true
            return
        }
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setMessage(R.string.capture_body).setPositiveButton(R.string.allow, { dialog, which -> askPermit(Manifest.permission.RECORD_AUDIO, CAPTURE) }).setNegativeButton(R.string.not_now, { dialog, which -> 
    captureDenied = true
    rememberCaptureNo(true)
}))
    }
    private fun rememberCaptureNo(no: Boolean) {
        try {
            if (prefs != null) {
                prefs!!.edit().putBoolean("captureNo", no).apply()
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun askMic() {
        if (micOn) {
            stopMic()
            applyVoiceGesture()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.mic).setMessage(R.string.mic_body).setPositiveButton(R.string.allow, { dialog, which -> askPermit(Manifest.permission.RECORD_AUDIO, MIC) }).setNegativeButton(R.string.not_now, null))
            return
        }
        startMic()
    }
    // Cere o permisiune prin fereastra sistemului. Unele ROM-uri (tablete și telefoane ieftine cu
    // controlorul de permisiuni scos sau înlocuit, Android Go modificat, profiluri de lucru blocate de
    // administrator) nu au ecranul care o afișează: ActivityCompat aruncă ActivityNotFoundException.
    // Din butonul unei ferestre („Permite”) asta închidea aplicația, iar din „Redă” oprea pornirea muzicii.
    // Acum cererea care nu poate fi arătată e tratată ca refuz definitiv: opțiunea se oprește ca la un
    // refuz, iar omul primește drumul spre Setări, unde poate acorda permisiunea.
    private fun askPermit(permission: String, request: Int) {
        var permissions: Array<String> = arrayOf(permission)
        try {
            ActivityCompat.requestPermissions(this, permissions, request)
            return
        } catch (ignored: RuntimeException) {
        }
        try {
            permitAnswer(request, permissions, PermitGate.unreachable(permissions.size), true)
        } catch (ignored: RuntimeException) {
        }
    }
    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        permitAnswer(request, permissions, results, false)
    }
    private fun permitAnswer(request: Int, permissions: Array<String>, results: IntArray, unreachable: Boolean) {
        // Refuz definitiv („Nu mai întreba” sau al doilea refuz pe Android 11+): sistemul nu mai
        // arată fereastra, deci oferim drumul spre setările aplicației în locul mesajului obișnuit.
        // La fel când telefonul nu are deloc fereastra de permisiuni (unreachable).
        permitBlocked = request != NOTES && (unreachable || noteRefusal(permissions, results))
        if (PermitGate.cancelled(results.size)) {
            // Cerere anulată de sistem (fereastră întreruptă, ferestre multiple, HyperOS/One UI care o
            // închid la schimbarea ecranului): nu e un refuz, deci nu oprim opțiunea și nu arătăm mesaj.
            return
        }
        if (request == MIC) {
            if (results.size > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                // Aceeași permisiune servește și vizualizatorul: indiciul de refuz dispare.
                captureDenied = false
                rememberCaptureNo(false)
                startMic()
            } else {
                sayMicDenied()
            }
        }
        if (request == CAPTURE) {
            captureDenied = results.size == 0 || results[0] != PackageManager.PERMISSION_GRANTED
            rememberCaptureNo(captureDenied)
            if (!captureDenied && player != null) {
                if (ownsPlayback() && started) {
                    player!!.visuals(true)
                }
            } else {
                sayMicDenied()
            }
        }
        if (request == LIBRARY) {
            if (results.size > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                chooseLibrary()
            } else {
                if (permitBlocked) {
                    askSettings()
                } else {
                    Toast.makeText(this, R.string.library_denied, Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (request == LIBRARY_M3U) {
            var doc: Uri? = retryImport
            var saved: Boolean = retrySaved
            retryImport = null
            retrySaved = false
            var granted: Boolean = results.size > 0 && results[0] == PackageManager.PERMISSION_GRANTED
            if (!granted || doc == null || !saved) {
                // Fără reluare ca playlist salvat, numele de înlocuit nu trebuie să rămână pentru alt import.
                retryName = null
            }
            if (granted) {
                // Numele playlistului de înlocuit (retryName) e citit și golit de sendM3u.
                if (doc != null) {
                    sendM3u(if (saved) M3U_SAVED else M3U_IMPORT, doc)
                }
            } else if (permitBlocked) {
                askSettings()
            } else {
                Toast.makeText(this, R.string.library_denied, Toast.LENGTH_SHORT).show()
            }
        }
        if (request == VOICE) {
            if (results.size > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                hearCommand()
            } else {
                sayMicDenied()
            }
        }
        if (request == GESTURE) {
            if (results.size > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                applyVoiceGesture()
            } else {
                // Refuzat: oprim și setarea salvată, nu doar bifa (care lipsește când pagina de setări
                // nu e încărcată), ca să nu se ceară din nou microfonul la fiecare deschidere.
                prefs!!.edit().putBoolean("voiceGesture", false).apply()
                var voiceBox: CompoundButton? = findViewById(R.id.cb_voice_gesture)
                if (voiceBox != null) {
                    voiceBox.setChecked(false)
                }
                sayMicDenied()
            }
        }
    }
    private fun sayMicDenied() {
        if (permitBlocked) {
            askSettings()
            return
        }
        Toast.makeText(this, R.string.mic_denied, Toast.LENGTH_LONG).show()
    }
    private var permitBlocked: Boolean = false
    // Ține minte refuzurile (în setări, ca să treacă și peste repornire) și spune dacă refuzul e definitiv.
    // O acordare ulterioară (din setări sau din fereastră) șterge marcajul.
    private fun noteRefusal(permissions: Array<String>, results: IntArray): Boolean {
        try {
            var store: SharedPreferences? = prefs
            if (store == null || permissions.size == 0) {
                return false
            }
            var permission: String = permissions[0]
            var answered: Boolean = results.size > 0
            var granted: Boolean = answered && results[0] == PackageManager.PERMISSION_GRANTED
            var key: String = PermitGate.key(permission)
            if (granted) {
                if (store.contains(key)) {
                    store.edit().remove(key).apply()
                }
                return false
            }
            if (!answered) {
                return false
            }
            var rationale: Boolean = true
            try {
                rationale = ActivityCompat.shouldShowRequestPermissionRationale(this, permission)
            } catch (ignored: RuntimeException) {
            }
            var before: Boolean = store.getBoolean(key, false)
            if (!before) {
                store.edit().putBoolean(key, true).apply()
            }
            return PermitGate.blocked(Build.VERSION.SDK_INT, answered, granted, rationale, before)
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    private fun askSettings() {
        if (isFinishing() || isDestroyed()) {
            return
        }
        showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setMessage(R.string.perm_blocked).setPositiveButton(R.string.settings, { dialog, which -> openAppSettings() }).setNegativeButton(R.string.not_now, null))
    }
    // Pagina aplicației din Setări (Permisiuni). Unele ROM-uri (Android Go, Huawei fără Google, tablete
    // vechi) nu o au sau o ascund: atunci deschidem Setările generale, iar la nevoie doar explicăm.
    private fun openAppSettings() {
        try {
            var page: Intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))
            startActivity(page)
            return
        } catch (ignored: RuntimeException) {
        }
        try {
            startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
            return
        } catch (ignored: RuntimeException) {
        }
        Toast.makeText(this, R.string.perm_blocked, Toast.LENGTH_LONG).show()
    }
    private val micLock = Any()
    private fun startMic() {
        stopVoiceGesture()
        if (player != null && player!!.isPlaying()) {
            player!!.pause()
        }
        synchronized(micLock) {
            if (micOn) {
                return
            }
            micOn = true
        }
        var boost: Float = if (player == null) 1.15f else player!!.sensitivity()
        micThread = FireStart.spawn("halovyn-mic", Runnable { runMic(boost) })
        if (micThread == null) {
            // Fără fir nou (memorie puțină): vizualizatorul rămâne pe muzică, aplicația nu se închide.
            synchronized(micLock) {
                micOn = false
            }
        }
    }
    private fun runMic(boost: Float) {
        var rate: Int = 44100
        var min: Int = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) {
            synchronized(micLock) {
                micOn = false
            }
            return
        }
        var record: AudioRecord? = null
        try {
            record = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
        } catch (ignored: RuntimeException) {
            // SecurityException fără permisiune; IllegalArgumentException când telefonul refuză formatul.
            synchronized(micLock) {
                micOn = false
            }
            return
        }
        if (record.getState() != AudioRecord.STATE_INITIALIZED) {
            record.release()
            synchronized(micLock) {
                micOn = false
            }
            return
        }
        synchronized(micLock) {
            if (!micOn) {
                record.release()
                return
            }
            mic = record
        }
        try {
            record.startRecording()
        } catch (ignored: RuntimeException) {
            // IllegalStateException când serverul audio a eliberat înregistrarea; SecurityException pe
            // ROM-urile care retrag accesul la microfon din AppOps (MIUI/HyperOS, ColorOS, Huawei).
            micBusy(record)
            return
        }
        if (record.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
            // Microfonul e ținut de altă aplicație (apel, asistent vocal, înregistrare). Pe Android 7.0–9
            // pornirea eșuează fără excepție: altfel butonul rămânea aprins, vizualizatorul înghețat, iar
            // înregistrarea neeliberată ținea microfonul ocupat până la ieșirea din aplicație.
            micBusy(record)
            return
        }
        ui.post(this::render)
        var buffer: ShortArray = ShortArray(2048)
        var next: FloatArray = FloatArray(48)
        while (micOn && record!!.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
            var read: Int = record!!.read(buffer, 0, buffer.size)
            if (read < 0) {
                // ERROR_DEAD_OBJECT după repornirea serverului audio (Xiaomi, Huawei, schimbare BT/USB):
                // citirea eșuează mereu, deci închidem microfonul în loc să ținem procesorul ocupat.
                var dead: AudioRecord? = record
                ui.post({
                    if (mic === dead) {
                        stopMic()
                    }
                })
                return
            }
            if (read == 0) {
                try {
                    Thread.sleep(20L)
                } catch (ignored: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
                continue
            }
            var chunk: Int = Math.max(1, read / next.size)
            for (i in 0 until next.size) {
                var sum: Double = (0).toDouble()
                var from: Int = i * chunk
                var to: Int = Math.min(read, from + chunk)
                for (s in from until to) {
                    sum += (buffer[s]).toDouble() * (buffer[s]).toDouble()
                }
                var rms: Float = (Math.sqrt(sum / (Math.max(1, to - from)).toDouble())).toFloat() / 8000f * boost
                next[i] = Math.max(0f, Math.min(1f, rms))
            }
            if (wave != null) {
                wave!!.push(next)
            }
            var gap: Int = BatteryPace.micGapMs(true, batPct, batCharging, prefs!!.getBoolean("batterySaver", false))
            if (gap > 0) {
                try {
                    Thread.sleep(gap.toLong())
                } catch (ignored: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
            }
        }
        // Înregistrarea s-a oprit fără să fi cerut-o noi (apel primit, sistemul a dat microfonul altei
        // aplicații): eliberăm microfonul și stingem butonul, în loc să rămână aprins peste un ecran înghețat.
        if (micOn) {
            micBusy(record!!)
        }
    }
    // Pe firul principal: oprește microfonul doar dacă e tot cel pornit de firul care a eșuat (un nou
    // „Microfon” apăsat între timp nu e atins), repune gestul vocal și anunță că microfonul e ocupat.
    private fun micBusy(record: AudioRecord) {
        ui.post({
            if (mic !== record) {
                return@post
            }
            stopMic()
            applyVoiceGesture()
            render()
            if (started && !isFinishing()) {
                Toast.makeText(this, R.string.mic_busy, Toast.LENGTH_SHORT).show()
            }
        })
    }
    private fun stopMic() {
        var current: AudioRecord? = null
        synchronized(micLock) {
            micOn = false
            current = mic
            mic = null
        }
        val record = current ?: return
        try {
            record.stop()
        } catch (ignored: IllegalStateException) {
        }
        record.release()
    }
    private fun syncEmpty(blank: Boolean) {
        var view: TextView = empty ?: return
        var want: Int = if (blank) View.VISIBLE else View.GONE
        if (view.getVisibility() != want) {
            view.setVisibility(want)
        }
    }
    private fun render(fillList: Boolean = true) {
        if (player == null || title == null || empty == null) {
            return
        }
        // Înaintea restului: o excepție mai jos nu mai poate lăsa textul de ecran gol peste vizualizator.
        syncEmpty(WaveHint.blank(micOn || player!!.isPlaying(), micOn, player!!.count()))
        try {
            var starting: Boolean = player!!.phase() == 1 && !player!!.isPlaying()
            var playing: Boolean = player!!.isPlaying()
            title!!.setText(NameEnd.show(player!!.title(), player!!.fileEnd(), prefs!!.getBoolean(PrefKeys.SHOW_EXT, false)))
            if (!starting) {
                var playButton: Button? = findViewById(R.id.play)
                var favButton: Button? = findViewById(R.id.fav)
                if (playButton != null) {
                    playButton.setText(if (playing) R.string.pause else R.string.play)
                }
                if (favButton != null) {
                    favButton.setText(if (player!!.favorite()) R.string.unfav else R.string.fav)
                }
            }
            noteTrack()
            markPlaying()
            var repeat: Int = player!!.repeatMode()
            var repeatButton: Button? = findViewById(R.id.repeat)
            if (repeatButton != null) {
                repeatButton.setText(if (repeat == 1) R.string.repeat_all else if (repeat == 2) R.string.repeat_one else R.string.repeat_off)
            }
            paintHalt()
            paintUndoOrder()
            paintSpeed(player!!.speed())
            if (playing) {
                askCapture()
            }
            findViewById<android.view.View>(R.id.shuffle).setAlpha(1f)
            findViewById<android.view.View>(R.id.repeat).setAlpha(1f)
            findViewById<android.view.View>(R.id.mic).setAlpha(1f)
            paintToggle(R.id.shuffle, player!!.shuffle())
            paintToggle(R.id.repeat, repeat != 0)
            paintToggle(R.id.mic!!, micOn)
            if (prefs!!.getBoolean(PrefKeys.LOCK_SHUFFLE, false)) {
                findViewById<android.view.View>(R.id.shuffle).setAlpha(0.45f)
            }
            if (prefs!!.getBoolean(PrefKeys.LOCK_REPEAT, false)) {
                findViewById<android.view.View>(R.id.repeat).setAlpha(0.45f)
            }
            applyWake()
            applyGlow()
            if (!starting) {
                paintState()
                paintFault()
                paintTime()
            }
            if (fillList && findViewById<android.view.View>(R.id.queue_page) != null && findViewById<android.view.View>(R.id.queue_page).getVisibility() == View.VISIBLE) {
                fillQueue()
            }
            followRow()
        } catch (ignored: Throwable) {
        }
    }
    private fun chooseMix(sec: Int) {
        prefs!!.edit().putInt("mixSec", sec).putBoolean("mix", true).apply()
        var box: CompoundButton? = findViewById(R.id.cb_mix)
        if (box != null && !box.isChecked()) {
            box.setChecked(true)
        }
        paintMixTime()
    }
    // Stingerea lină la pauză și la reluare (PauseFade): serviciul citește setarea la fiecare pauză și
    // reluare, deci alegerea se aplică de la următoarea apăsare, fără repornire și fără ascultător nou.
    private fun choosePauseFade(ms: Int) {
        prefs!!.edit().putInt(PauseFade.KEY, PauseFade.valid(ms)).apply()
        paintPauseFade()
    }
    private fun paintPauseFade() {
        var ids: IntArray = intArrayOf(R.id.fade_0, R.id.fade_1, R.id.fade_2)
        var chosen: Int = PauseFade.valid(prefs!!.getInt(PauseFade.KEY, PauseFade.OFF))
        var hint: String = getString(R.string.d_fade_pause)
        for (i in 0 until ids.size) {
            var button: Button? = findViewById(ids[i])
            if (button == null) {
                continue
            }
            var ms: Int = PauseFade.CHOICES[i]
            var label: String = if (ms <= 0) getString(R.string.fade_off) else if (ms == 1000) getString(R.string.fade_one) else getString(R.string.mix_sec, ms / 1000)
            button.setText(label)
            var picked: Boolean = ms == chosen
            button.setContentDescription(getString(R.string.fade_pause) + ". " + label + (if (picked) ", " + getString(R.string.color_state) else "") + ". " + hint)
            paintChoice(ids[i], picked, true)
        }
    }
    private fun paintMixTime() {
        var ids: IntArray = intArrayOf(R.id.mix_3, R.id.mix_6, R.id.mix_9, R.id.mix_12)
        var secs: IntArray = intArrayOf(3, 6, 9, 12)
        var chosen: Int = prefs!!.getInt("mixSec", 6)
        if (chosen != 3 && chosen != 6 && chosen != 9 && chosen != 12) {
            chosen = 6
        }
        var hint: String = getString(R.string.d_mix_time)
        for (i in 0 until ids.size) {
            var button: Button? = findViewById(ids[i])
            if (button == null) {
                continue
            }
            var label: String = getString(R.string.mix_sec, secs[i])
            button.setText(label)
            button.setContentDescription((getString(R.string.mix_time)).toString() + ". " + label + ". " + hint)
            paintChoice(ids[i], secs[i] == chosen, true)
        }
    }
    // „Anulează ordonarea” apare (în Coadă și în Setări > Listă) doar cât ultima sortare, inversare,
    // amestecare, mutare sus sau ultima ștergere ori mutare de mână se mai poate anula (până la 5 pași
    // la rând, vezi OrderSteps); se stinge singur după o piesă adăugată sau după golirea memoriei.
    private fun paintUndoOrder() {
        var open: Boolean = player != null && player!!.canUndoOrder()
        for (id in intArrayOf(R.id.undo_order, R.id.undo_order_set)) {
            var button: View = findViewById(id) ?: continue
            var want: Int = if (open) View.VISIBLE else View.GONE
            if (button.getVisibility() != want) {
                if (!open && button.hasFocus()) {
                    // Cu tastatura, focusul nu se pierde odată cu butonul ascuns: trece la rândul vecin.
                    button.focusSearch(View.FOCUS_UP)?.requestFocus()
                }
                button.setVisibility(want)
            }
        }
    }
    private fun undoOrder() {
        var edit: Boolean = player != null && player!!.undoIsEdit()
        if (player == null || !player!!.undoOrder()) {
            return
        }
        Toast.makeText(this, if (edit) R.string.edit_undone else R.string.order_undone, Toast.LENGTH_SHORT).show()
        fillQueue()
    }
    private fun paintHalt() {
        var halt: CompoundButton? = findViewById(R.id.cb_halt)
        if (halt == null) {
            return
        }
        var armed: Boolean = prefs!!.getBoolean("haltOnce", false)
        if (halt.isChecked() != armed) {
            halt.setChecked(armed)
        }
    }
    private var lastFault = ""
    private fun paintFault() {
        if (player == null) {
            return
        }
        var box: LinearLayout? = findViewById(R.id.fault_box)
        var name: String = player!!.faultName()
        if (box == null) {
            return
        }
        if (name.isEmpty()) {
            if (box.getVisibility() != View.GONE) {
                box.setVisibility(View.GONE)
            }
            lastFault = ""
            return
        }
        var code: String = player!!.faultCode()
        var detail: String = player!!.faultDetail()
        var stamp: String = name + "\n" + code + "\n" + detail
        if (stamp.equals(lastFault) && box.getVisibility() == View.VISIBLE) {
            return
        }
        lastFault = stamp
        var reason: Int = if ("open".equals(code)) R.string.fault_open else if ("gone".equals(code)) R.string.fault_gone else if ("decode".equals(code)) R.string.fault_decode else if ("dsd".equals(code)) R.string.fault_dsd else if ("aac".equals(code)) R.string.fault_aac else if ("start".equals(code)) R.string.fault_start else if ("focus".equals(code)) R.string.fault_focus else R.string.fault_read
        var faultTitle: TextView? = findViewById(R.id.fault_title)
        var faultReason: TextView? = findViewById(R.id.fault_reason)
        if (faultTitle != null) {
            faultTitle.setText(getString(R.string.fault_title, name))
        }
        if (faultReason != null) {
            faultReason.setText(if (detail.isEmpty()) getString(reason) else (getString(reason)).toString() + "\n" + detail)
        }
        box.setVisibility(View.VISIBLE)
    }
    private fun gestureMenu() {
        if (!"menu:gesture".equals(pageName())) {
            openPage("menu:gesture")
            return
        }
        showNamed(getString(R.string.gesture_menu), intArrayOf(R.string.cb_wave_tap, R.string.cb_wave_swipe, R.string.cb_wave_double, R.string.cb_wave_hold, R.string.cb_wave_volume, R.string.cb_wave_two, R.string.cb_skip_toast, R.string.cb_title_copy, R.string.cb_soft, R.string.cb_voice, R.string.cb_note_actions, R.string.cb_voice_gesture, R.string.cb_haptic, R.string.voice_phrases, R.string.voice_listen), { which -> 
    if (which == 0) {
        flipCheck("waveTap", R.id.cb_wave_tap)
    } else if (which == 1) {
    flipCheck("waveSwipe", R.id.cb_wave_swipe)
} else if (which == 2) {
    flipCheck("waveDouble", R.id.cb_wave_double)
} else if (which == 3) {
    flipCheck("waveHold", R.id.cb_wave_hold)
} else if (which == 4) {
    flipCheck("waveVolume", R.id.cb_wave_volume)
} else if (which == 5) {
    flipCheck("waveTwo", R.id.cb_wave_two)
} else if (which == 6) {
    flipCheck("skipToast", R.id.cb_skip_toast)
} else if (which == 7) {
    flipCheck("titleCopy", R.id.cb_title_copy)
} else if (which == 8) {
    flipCheck("softTheme", R.id.cb_soft)
} else if (which == 9) {
    flipCheck("voiceCmd", R.id.cb_voice)
} else if (which == 10) {
    flipCheck("noteActions", R.id.cb_note_actions)
} else if (which == 11) {
    // Fără pagina de setări încărcată nu există bifa care să pornească gestul: îl pornim de aici.
    if (!flipCheck("voiceGesture", R.id.cb_voice_gesture)) {
        applyVoiceGesture(true)
    }
} else if (which == 12) {
    flipCheck("hapticSkip", R.id.cb_haptic)
} else if (which == 13) {
    openPage("cat:15")
} else {
    hearCommand()
}
})
    }
    private fun applyGestures() {
        if (wave == null) {
            return
        }
        var tap: Boolean = prefs!!.getBoolean("waveTap", false)
        var swipe: Boolean = prefs!!.getBoolean("waveSwipe", false)
        var doubled: Boolean = prefs!!.getBoolean("waveDouble", false)
        var hold: Boolean = prefs!!.getBoolean("waveHold", false)
        var volume: Boolean = prefs!!.getBoolean("waveVolume", false)
        var two: Boolean = prefs!!.getBoolean("waveTwo", false)
        if (!tap && !swipe && !doubled && !hold && !volume && !two) {
            wave!!.setOnTouchListener(null)
            wave!!.setOnClickListener(null)
            wave!!.setClickable(false)
            return
        }
        if (waveGestures == null) {
            waveGestures = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
    override fun onDown(event: MotionEvent): Boolean {
        return true
    }
    override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
        if (!prefs!!.getBoolean("waveTap", false) || player == null) {
            return false
        }
        player!!.toggle()
        return true
    }
    override fun onDoubleTap(event: MotionEvent): Boolean {
        if (!prefs!!.getBoolean("waveDouble", false) || player == null) {
            return false
        }
        player!!.toggleFavorite()
        return true
    }
    override fun onLongPress(event: MotionEvent) {
        if (!prefs!!.getBoolean("waveHold", false) || player == null) {
            return
        }
        player!!.holdMark()
        Toast.makeText(this@MainActivity, R.string.mark_saved, Toast.LENGTH_SHORT).show()
    }
    override fun onFling(start: MotionEvent?, end: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
        if (gestureSent || player == null || start == null || end == null) {
            return gestureSent
        }
        var kind: Int = GestureRead.fling(end.getX() - start.getX(), end.getY() - start.getY(), dp(64).toFloat())
        if (applyKind(kind, false)) {
            gestureSent = true
            return true
        }
        return false
    }
})
        }
        wave!!.setClickable(true)
        wave!!.setOnClickListener(null)
        wave!!.setOnTouchListener({ view, event -> 
    var action: Int = event.getActionMasked()
    if (action == MotionEvent.ACTION_DOWN) {
        gestureSent = false
        gestureX = event.getX()
        gestureY = event.getY()
        gestureAt = event.getEventTime()
    }
    if (prefs!!.getBoolean("waveTwo", false) && player != null) {
        if (action == MotionEvent.ACTION_POINTER_DOWN && event.getPointerCount() >= 2) {
            twoDown = true
            twoStart = event.getX(0)
            twoAt = event.getEventTime()
        } else if (twoDown && (action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_UP)) {
    var dx: Float = event.getX(0) - twoStart
    var dt: Float = Math.max(1f, (event.getEventTime() - twoAt).toFloat())
    twoDown = false
    var kind: Int = GestureRead.early(dx, 0f, dp(64).toFloat(), Math.abs(dx) / dt * 1000f)
    if (!gestureSent && applyKind(kind, true)) {
        gestureSent = true
    }
    return@setOnTouchListener true
}
    }
    if (action == MotionEvent.ACTION_UP && !gestureSent) {
        var dt: Float = Math.max(1f, (event.getEventTime() - gestureAt).toFloat())
        var dx: Float = event.getX() - gestureX
        var dy: Float = event.getY() - gestureY
        var speed: Float = (((Math.hypot((dx).toDouble(), (dy).toDouble()) / dt).toDouble() * 1000.0)).toFloat()
        if (applyKind(GestureRead.early(dx, dy, dp(64).toFloat(), speed), false)) {
            gestureSent = true
        }
    }
    return@setOnTouchListener waveGestures!!.onTouchEvent(event)
})
    }
    private fun applyKind(kind: Int, two: Boolean): Boolean {
        if (player == null || kind == GestureRead.NONE) {
            return false
        }
        if (kind == GestureRead.NEXT || kind == GestureRead.PREV) {
            if (two) {
                if (!prefs!!.getBoolean("waveTwo", false)) {
                    return false
                }
            } else if (!prefs!!.getBoolean("waveSwipe", false)) {
    return false
}
            if (kind == GestureRead.NEXT) {
                player!!.next()
            } else {
                player!!.previous()
            }
            saySkip()
            return true
        }
        if (!two && (kind == GestureRead.UP || kind == GestureRead.DOWN) && prefs!!.getBoolean("waveVolume", false)) {
            player!!.setVolume(player!!.volume() + (if (kind == GestureRead.UP) 0.08f else -0.08f))
            return true
        }
        return false
    }
    private fun applyTheme() {
        var soft: Boolean = prefs!!.getBoolean("softTheme", false) || !prefs!!.getBoolean("darkMode", true)
        var root: View? = findViewById(R.id.root)
        var sheet: View? = findViewById(R.id.sheet)
        var playerBox: View? = findViewById(R.id.player)
        if (root != null) {
            root.setBackgroundColor(if (soft) 0xFF16131C.toInt() else 0xFF07070B.toInt())
        }
        if (sheet != null) {
            sheet.setBackgroundColor(if (soft) 0xFF1C1824.toInt() else 0xFF101014.toInt())
        }
        if (playerBox == null) {
            return
        }
        if (!soft) {
            playerBox.setBackgroundResource(R.drawable.bg_panel)
            return
        }
        var panel: GradientDrawable = GradientDrawable()
        panel.setColor(0xFF262230.toInt())
        panel.setCornerRadii(floatArrayOf((dp(28)).toFloat(), (dp(28)).toFloat(), (dp(28)).toFloat(), (dp(28)).toFloat(), (0).toFloat(), (0).toFloat(), (0).toFloat(), (0).toFloat()))
        playerBox.setBackground(panel)
    }
    // Gestul vocal pornește singur la revenirea în aplicație doar dacă microfonul e deja permis.
    // Fereastra de permisiune apare numai când omul pornește opțiunea (ask = true), nu la fiecare
    // deschidere: altfel, după ce Android 11+ retrage singur permisiunile aplicațiilor nefolosite
    // sau după un refuz definitiv, prima deschidere (și fiecare după ea) începea cu o fereastră.
    private fun applyVoiceGesture() {
        applyVoiceGesture(false)
    }
    private fun applyVoiceGesture(ask: Boolean) {
        if (!started || !prefs!!.getBoolean("voiceGesture", false) || isPage() || micOn) {
            stopVoiceGesture()
            return
        }
        if (voiceHold) {
            return
        }
        var allowed: Boolean = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!allowed) {
            if (PermitGate.askNow(ask, allowed)) {
                askPermit(Manifest.permission.RECORD_AUDIO, GESTURE)
            }
            return
        }
        var rate: Int = 8000
        var min: Int = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) {
            return
        }
        try {
            voiceMic = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 320 * 2))
        } catch (ignored: RuntimeException) {
            // SecurityException fără permisiune; IllegalArgumentException când telefonul refuză formatul.
            return
        }
        if (voiceMic!!.getState() != AudioRecord.STATE_INITIALIZED) {
            voiceMic!!.release()
            voiceMic = null
            return
        }
        voiceHold = true
        voiceWasLoud = false
        voiceBurst = (0).toLong()
        voiceGap = BatteryPace.voiceSleepMs(prefs!!.getBoolean("batterySaver", false), batteryPercent(), charging())
        var recording: Boolean = try {
            voiceMic!!.startRecording()
            voiceMic!!.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING
        } catch (ignored: RuntimeException) {
            // IllegalStateException / SecurityException (AppOps pe MIUI/HyperOS, ColorOS, Huawei).
            false
        }
        if (!recording) {
            // Microfonul e ținut de altă aplicație (pe Android 7.0–9 pornirea eșuează fără excepție).
            // Fără asta, gestul rămânea „pornit” fără să asculte și nu mai era încercat până la ieșire,
            // iar înregistrarea neeliberată ținea microfonul ocupat. Revenirea în aplicație îl reîncearcă.
            stopVoiceGesture()
            return
        }
        var record: AudioRecord? = voiceMic
        voiceThread = Thread({ 
    var buffer: ShortArray = ShortArray(320)
    while (voiceHold && record!!.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) {
        var read: Int = record!!.read(buffer, 0, buffer.size)
        if (read < 0) {
            // Serverul audio a repornit: oprim gestul vocal în loc de o buclă care consumă bateria.
            ui.post({
                if (voiceMic === record) {
                    stopVoiceGesture()
                }
            })
            return@Thread
        }
        if (read == 0) {
            try {
                Thread.sleep(20L)
            } catch (ignored: InterruptedException) {
                Thread.currentThread().interrupt()
                return@Thread
            }
            continue
        }
        var sum: Double = (0).toDouble()
        for (i in 0 until read) {
            sum += (buffer[i]).toDouble() * (buffer[i]).toDouble()
        }
        var rms: Double = Math.sqrt(sum / (read).toDouble())
        var loud: Boolean = VoiceGesture.loud(rms, 2200)
        var kind: Int = VoiceGesture.hear(loud, voiceWasLoud, android.os.SystemClock.uptimeMillis(), voiceBurst, 700)
        voiceWasLoud = loud
        if (kind == VoiceGesture.TAP) {
            voiceBurst = android.os.SystemClock.uptimeMillis()
        } else if (kind == VoiceGesture.SKIP) {
    voiceBurst = (0).toLong()
}
        if (kind != VoiceGesture.NONE) {
            ui.post({ 
    if (player == null) {
        return@post
    }
    if (kind == VoiceGesture.SKIP) {
        player!!.next()
        saySkip()
    } else {
        player!!.toggle()
    }
})
        }
        var gap: Int = voiceGap
        if (gap > 0) {
            try {
                Thread.sleep(gap.toLong())
            } catch (ignored: InterruptedException) {
                Thread.currentThread().interrupt()
                return@Thread
            }
        }
    }
    // Înregistrarea s-a oprit fără noi (apel, altă aplicație a luat microfonul): eliberăm microfonul,
    // ca gestul să poată reporni la revenirea în aplicație în loc să rămână „pornit” fără să asculte.
    if (voiceHold) {
        ui.post({
            if (voiceMic === record) {
                stopVoiceGesture()
            }
        })
    }
}, "halovyn-voice")
        if (!FireStart.go(voiceThread!!)) {
            // Fără fir nou (memorie puțină): eliberăm microfonul, gestul vocal se reîncearcă la revenire.
            voiceThread = null
            stopVoiceGesture()
        }
    }
    private fun stopVoiceGesture() {
        voiceHold = false
        if (voiceMic == null) {
            return
        }
        try {
            voiceMic!!.stop()
        } catch (ignored: IllegalStateException) {
        }
        voiceMic!!.release()
        voiceMic = null
    }
    private fun hearCommand() {
        if (!prefs!!.getBoolean("voiceCmd", false)) {
            Toast.makeText(this, R.string.voice_off, Toast.LENGTH_SHORT).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermit(Manifest.permission.RECORD_AUDIO, VOICE)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, R.string.voice_miss, Toast.LENGTH_SHORT).show()
            return
        }
        stopVoiceGesture()
        voiceDone = false
        if (ear == null) {
            try {
                ear = SpeechRecognizer.createSpeechRecognizer(this)
            } catch (ignored: RuntimeException) {
                Toast.makeText(this, R.string.voice_miss, Toast.LENGTH_SHORT).show()
                return
            }
        }
        try {
            ear!!.stopListening()
        } catch (ignored: RuntimeException) {
        }
        ear!!.setRecognitionListener(object : RecognitionListener {
    override fun onReadyForSpeech(params: Bundle?) {
    }
    override fun onBeginningOfSpeech() {
    }
    override fun onRmsChanged(rmsdB: Float) {
    }
    override fun onBufferReceived(buffer: ByteArray?) {
    }
    override fun onEndOfSpeech() {
    }
    override fun onError(error: Int) {
        if (voiceDone) {
            applyVoiceGesture()
            return
        }
        var kind: String = Hear.error(error)
        var text: Int = if ("timeout".equals(kind)) R.string.voice_timeout else if ("busy".equals(kind)) R.string.voice_busy else R.string.voice_miss
        Toast.makeText(this@MainActivity, text, Toast.LENGTH_SHORT).show()
        applyVoiceGesture()
    }
    override fun onResults(results: Bundle?) {
        if (voiceDone) {
            applyVoiceGesture()
            return
        }
        var act: Int = readAct(results)
        if (act == Hear.NONE) {
            Toast.makeText(this@MainActivity, R.string.voice_miss, Toast.LENGTH_SHORT).show()
        } else {
            acceptVoice(act)
        }
        applyVoiceGesture()
    }
    override fun onPartialResults(partialResults: Bundle?) {
        var act: Int = readAct(partialResults)
        if (act != Hear.NONE) {
            acceptVoice(act)
        }
    }
    override fun onEvent(eventType: Int, params: Bundle?) {
    }
})
        var intent: Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLocale())
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, Hear.guesses())
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, Hear.minSpeechMs())
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, Hear.silenceMs())
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, Hear.possibleMs())
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        try {
            ear!!.startListening(intent)
        } catch (ignored: RuntimeException) {
            Toast.makeText(this, R.string.voice_miss, Toast.LENGTH_SHORT).show()
            stopEar()
        }
    }
    private fun readAct(results: Bundle?): Int {
        if (results == null) {
            return Hear.NONE
        }
        var heard: ArrayList<String>? = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        var scores: FloatArray? = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
        if (heard == null) {
            return Hear.NONE
        }
        for (i in 0 until heard.size) {
            var score: Float = if (scores != null && i < scores.size) scores[i] else 0f
            if (!Hear.sure(score)) {
                continue
            }
            var act: Int = Hear.act(heard.get(i), phrase("phrasePause"), phrase("phrasePlay"), phrase("phraseNext"), phrase("phrasePrev"))
            if (act != Hear.NONE) {
                return act
            }
        }
        return Hear.NONE
    }
    private fun acceptVoice(act: Int) {
        if (voiceDone || act == Hear.NONE) {
            return
        }
        voiceDone = true
        runVoice(act)
        try {
            if (ear != null) {
                ear!!.stopListening()
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun runVoice(act: Int) {
        if (player == null || act == Hear.NONE) {
            return
        }
        if (act == Hear.PAUSE) {
            player!!.pause()
        } else if (act == Hear.PLAY) {
    player!!.toggle()
} else if (act == Hear.NEXT) {
    player!!.next()
    saySkip()
} else if (act == Hear.PREV) {
    player!!.previous()
    saySkip()
}
    }
    private fun phrase(key: String): String {
        return prefs!!.getString(key, "") ?: ""
    }
    private fun bindPhrases() {
        watchPhrase(R.id.phrase_pause, "phrasePause")
        watchPhrase(R.id.phrase_play, "phrasePlay")
        watchPhrase(R.id.phrase_next, "phraseNext")
        watchPhrase(R.id.phrase_prev, "phrasePrev")
    }
    private fun watchPhrase(id: Int, key: String) {
        var field: EditText? = findViewById(id)
        if (field == null) {
            return
        }
        if (field.getTag(id) != null) {
            return
        }
        field.setTag(id, true)
        field.setText(prefs!!.getString(key, "") ?: "")
        field.addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {
    }
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
        var raw: String = if (s == null) "" else s.toString()
        var why: Int = FormCheck.why(raw, FormCheck.PHRASE, true)
        if (why != FormCheck.OK) {
            field.setError(field.getContext().getString(formMessage(why)))
            return
        }
        field.setError(null)
        prefs!!.edit().putString(key, FormCheck.phrase(raw)).apply()
    }
    override fun afterTextChanged(s: Editable) {
    }
})
    }
    private fun formMessage(why: Int): Int {
        if (why == FormCheck.LONG) {
            return R.string.form_long
        }
        if (why == FormCheck.EMPTY) {
            return R.string.form_empty
        }
        return R.string.form_mark
    }
    private fun stopEar() {
        if (ear == null) {
            return
        }
        var gone: SpeechRecognizer? = ear
        ear = null
        voiceDone = true
        try {
            gone!!.destroy()
        } catch (ignored: RuntimeException) {
            // Unele servicii de recunoaștere (ROM-uri fără Google) aruncă „Service not registered”.
        }
    }
    private fun applyWaveTap() {
        applyGestures()
    }
    private fun stickyBattery(): Intent? {
        try {
            var filter: IntentFilter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                return registerReceiver(null, filter, Context.RECEIVER_NOT_EXPORTED)
            }
            return registerReceiver(null, filter)
        } catch (ignored: Throwable) {
            return null
        }
    }
    private fun batteryPercent(): Int {
        var battery: Intent? = stickyBattery()
        if (battery == null) {
            return 100
        }
        return BatteryPace.percent(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
    }
    private fun charging(): Boolean {
        var battery: Intent? = stickyBattery()
        if (battery == null) {
            return false
        }
        var status: Int = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }
    private var hapticIndex = Int.MIN_VALUE
    private var lastSession = SessionState.read(null)
    private var batSeenAt: Long = 0L
    private var batSeen = -1
    private var batChargeSeen: Boolean = false
    private fun freshBat(): Int {
        var now: Long = android.os.SystemClock.elapsedRealtime()
        if (batSeen < 0 || now - batSeenAt > 30000L) {
            batSeen = batteryPercent()
            batChargeSeen = charging()
            batSeenAt = now
        }
        return batSeen
    }
    private fun applySaveDraw() {
        if (wave == null || prefs == null) {
            return
        }
        var still: Boolean = prefs!!.getBoolean("stillWave", false)
        if (prefs!!.getBoolean(PrefKeys.SAVE_DRAW, false)) {
            freshBat()
            if (batSeen < 20 && !batChargeSeen) {
                still = true
            }
        }
        wave!!.still = still
    }
    private fun energyMenu() {
        if (!"menu:energy".equals(pageName())) {
            openPage("menu:energy")
            return
        }
        showNamed(getString(R.string.energy_menu), intArrayOf(R.string.cb_long, R.string.cb_show_bat, R.string.cb_show_ram, R.string.cb_save_draw, R.string.energy_room), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.LONG_TRACK, R.id.cb_long)
    } else if (which == 1) {
    flipCheck(PrefKeys.SHOW_BAT, R.id.cb_show_bat)
} else if (which == 2) {
    flipCheck(PrefKeys.SHOW_RAM, R.id.cb_show_ram)
} else if (which == 3) {
    flipCheck(PrefKeys.SAVE_DRAW, R.id.cb_save_draw)
} else {
    openBatteryRoom()
}
})
    }
    // „Lasă muzica să meargă în fundal”: deschide setările de baterie ale telefonului pentru Halovyn
    // (ordinea paginilor în BatteryRoom). Fără permisiunea sensibilă REQUEST_IGNORE_BATTERY_OPTIMIZATIONS:
    // omul alege singur „Fără restricții”. O pagină lipsă sau blocată de ROM (Huawei fără Google,
    // Android Go, tablete vechi, Samsung cu politici de firmă) trece la următoarea, fără cădere.
    private fun openBatteryRoom() {
        if (isFinishing() || isDestroyed()) {
            return
        }
        var ignoring: Boolean = false
        try {
            var power: android.os.PowerManager? = getSystemService(POWER_SERVICE) as? android.os.PowerManager
            ignoring = power != null && power.isIgnoringBatteryOptimizations(getPackageName())
        } catch (ignored: RuntimeException) {
        }
        for (step in BatteryRoom.order(Build.VERSION.SDK_INT, ignoring)) {
            try {
                var page: Intent = if (step == BatteryRoom.DETAILS) {
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))
                } else if (step == BatteryRoom.OPTIMIZE) {
                    Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                } else {
                    Intent(android.provider.Settings.ACTION_SETTINGS)
                }
                startActivity(page)
                // Indicația rămâne pe ecran peste pagina din Setări: ce trebuie ales acolo.
                Toast.makeText(this, R.string.d_energy_room, Toast.LENGTH_LONG).show()
                return
            } catch (ignored: RuntimeException) {
            }
        }
        Toast.makeText(this, R.string.d_energy_room, Toast.LENGTH_LONG).show()
    }
    private fun endMenu() {
        if (!"menu:end".equals(pageName())) {
            openPage("menu:end")
            return
        }
        showNamed(getString(R.string.end_menu), intArrayOf(R.string.cb_end_note, R.string.cb_end_rewind, R.string.cb_end_again), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.END_NOTE, R.id.cb_end_note)
    } else if (which == 1) {
    flipCheck(PrefKeys.END_REWIND, R.id.cb_end_rewind)
} else {
    flipCheck(PrefKeys.END_AGAIN, R.id.cb_end_again)
}
})
    }
    private fun driverMenu() {
        if (!"menu:driver".equals(pageName())) {
            openPage("menu:driver")
            return
        }
        showNamed(getString(R.string.driver_menu), intArrayOf(R.string.cb_driver_note, R.string.cb_dsd_hold, R.string.cb_spatial_off), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.DRIVER_NOTE, R.id.cb_driver_note)
    } else if (which == 1) {
    flipCheck(PrefKeys.DSD_HOLD, R.id.cb_dsd_hold)
} else {
    flipCheck(PrefKeys.SPATIAL_OFF, R.id.cb_spatial_off)
}
})
    }
    private fun genreMenu() {
        if (!"menu:genre".equals(pageName())) {
            openPage("menu:genre")
            return
        }
        showNamed(getString(R.string.genre_menu), intArrayOf(R.string.cb_only_flac, R.string.cb_genre_only, R.string.cb_show_genre, R.string.cb_show_title, R.string.cb_show_pub), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.ONLY_FLAC, R.id.cb_only_flac)
    } else if (which == 1) {
    flipCheck(PrefKeys.GENRE_ONLY, R.id.cb_genre_only)
} else if (which == 2) {
    flipCheck(PrefKeys.SHOW_GENRE, R.id.cb_show_genre)
} else if (which == 3) {
    flipCheck(PrefKeys.SHOW_TITLE, R.id.cb_show_title)
} else {
    flipCheck(PrefKeys.SHOW_PUB, R.id.cb_show_pub)
}
})
    }
    private fun findMenu() {
        if (!"menu:find".equals(pageName())) {
            openPage("menu:find")
            return
        }
        showNamed(getString(R.string.find_menu), intArrayOf(R.string.cb_seek_case, R.string.cb_seek_start, R.string.cb_seek_exact, R.string.cb_seek_fold, R.string.cb_seek_rank), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.SEEK_CASE, R.id.cb_seek_case)
    } else if (which == 1) {
    flipCheck(PrefKeys.SEEK_START, R.id.cb_seek_start)
} else if (which == 2) {
    flipCheck(PrefKeys.SEEK_EXACT, R.id.cb_seek_exact)
} else if (which == 3) {
    flipCheck(PrefKeys.SEEK_FOLD, R.id.cb_seek_fold)
} else {
    flipCheck(PrefKeys.SEEK_RANK, R.id.cb_seek_rank)
}
})
    }
    private fun guardMenu() {
        if (!"menu:guard".equals(pageName())) {
            openPage("menu:guard")
            return
        }
        showNamed(getString(R.string.guard_menu), intArrayOf(R.string.cb_lock_repeat, R.string.cb_lock_shuffle, R.string.cb_show_ext), { which -> 
    if (which == 0) {
        flipCheck(PrefKeys.LOCK_REPEAT, R.id.cb_lock_repeat)
    } else if (which == 1) {
    flipCheck(PrefKeys.LOCK_SHUFFLE, R.id.cb_lock_shuffle)
} else {
    flipCheck(PrefKeys.SHOW_EXT, R.id.cb_show_ext)
}
})
    }
    private fun sessionMenu() {
        if (!"menu:session".equals(pageName())) {
            openPage("menu:session")
            return
        }
        showNamed(getString(R.string.session_menu), intArrayOf(R.string.cb_mono, R.string.cb_haptic, R.string.cb_large_time, R.string.cb_pace), { which -> 
    if (which == 0) {
        flipCheck("monoMix", R.id.cb_mono)
    } else if (which == 1) {
    flipCheck("hapticSkip", R.id.cb_haptic)
} else if (which == 2) {
    flipCheck("largeTime", R.id.cb_large_time)
} else {
    flipCheck(PrefKeys.PACE, R.id.cb_pace)
}
})
    }
    private fun paintSession() {
        if (player == null || sub == null) {
            return
        }
        var session: SessionState = SessionState.read({ key -> prefs!!.getBoolean(key, false) })
        if (session !== lastSession) {
            lastSession = session
            sub!!.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, if (session.largeTime) 18f else 13f)
        }
        if (!session.haptic) {
            hapticIndex = player!!.index()
            return
        }
        var index: Int = player!!.index()
        var previous: Int = hapticIndex
        hapticIndex = index
        if (previous == Int.MIN_VALUE || previous == index || index < 0) {
            return
        }
        // Unele ROM-uri (Huawei/Honor fără Google, Samsung cu profil de lucru, Android Go) aruncă
        // SecurityException sau IllegalArgumentException din vibrate(); fără protecție se întrerupea
        // restul actualizării ecranului din același pas (ceas, ieșirea audio, codec, piesa următoare).
        try {
            var vibrator: android.os.Vibrator? = getSystemService(VIBRATOR_SERVICE) as? android.os.Vibrator
            if (vibrator == null || !vibrator.hasVibrator()) {
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(18, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(18)
            }
        } catch (ignored: RuntimeException) {
        }
    }
    private fun saySkip() {
        if (!prefs!!.getBoolean("skipToast", false) || player == null) {
            return
        }
        var at: Int = player!!.index()
        var names = player!!.names()
        if (at < 0 || at >= names.size) {
            return
        }
        Toast.makeText(this, names.get(at), Toast.LENGTH_SHORT).show()
    }
    private fun paceMenu() {
        if (!"menu:pace".equals(pageName())) {
            openPage("menu:pace")
            return
        }
        showNamed(getString(R.string.pace_menu), intArrayOf(R.string.cb_reuse, R.string.cb_lean, R.string.cb_noduck, R.string.cb_lean_buffer, R.string.cb_battery), { which -> 
    if (which == 0) {
        flipCheck("reusePlayer", R.id.cb_reuse)
    } else if (which == 1) {
    flipCheck("leanTick", R.id.cb_lean)
} else if (which == 2) {
    flipCheck("noDuck", R.id.cb_noduck)
} else if (which == 3) {
    flipCheck("leanBuffer", R.id.cb_lean_buffer)
} else {
    flipCheck("batterySaver", R.id.cb_battery)
}
})
    }
    // Întoarce true dacă bifa din setări a preluat schimbarea (și i-a rulat efectul), false dacă
    // s-a schimbat doar setarea salvată.
    private fun flipCheck(key: String, id: Int): Boolean {
        var next: Boolean = !prefs!!.getBoolean(key, false)
        var box: CompoundButton? = findViewById(id)
        if (box == null) {
            prefs!!.edit().putBoolean(key, next).apply()
            return false
        }
        box.setChecked(next)
        return true
    }
    private fun noteGc(level: Int, now: Long, used: Long, max: Long): Long {
        return used
    }
    private fun head(count: Int): String {
        var index: Int = player!!.index()
        var restored: Boolean = player!!.restored()
        var batOn: Boolean = prefs!!.getBoolean(PrefKeys.SHOW_BAT, false)
        var ramOn: Boolean = prefs!!.getBoolean(PrefKeys.SHOW_RAM, false)
        var cpuOn: Boolean = prefs!!.getBoolean(PrefKeys.PACE, false)
        if (index == headIndex && count == headCount && restored == headRestored && batOn == headBatOn && ramOn == headRamOn && cpuOn == headCpuOn && batLine === headBat && ramLine === headRam && cpuLine === headCpu) {
            return headLine
        }
        headIndex = index
        headCount = count
        headRestored = restored
        headBatOn = batOn
        headRamOn = ramOn
        headCpuOn = cpuOn
        headBat = batLine
        headRam = ramLine
        headCpu = cpuLine
        var place: String = if (count > 1) ((index + 1)).toString() + " / " + (count).toString() else "Halovyn"
        if (batOn && batLine != null && !batLine.isEmpty()) {
            place = place + " · " + batLine
        }
        if (ramOn && ramLine != null && !ramLine.isEmpty()) {
            place = place + " · " + ramLine
        }
        if (cpuOn && cpuLine != null && !cpuLine.isEmpty()) {
            place = place + " · " + cpuLine
        }
        if (restored) {
            place = place + " · " + (getString(R.string.saved)).toString()
        }
        headLine = place
        return headLine
    }
    private fun faultMenu() {
        if (!"menu:fault".equals(pageName())) {
            openPage("menu:fault")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.fault_menu), intArrayOf(R.string.fault_drop, R.string.fault_log, R.string.fault_clear), { which -> 
    if (which == 0) {
        player!!.dropFault()
        fillQueue()
    } else if (which == 1) {
    showFaultLog()
} else {
    player!!.clearFaultLog()
}
})
    }
    private fun showFaultLog() {
        if (!"menu:log".equals(pageName())) {
            openPage("menu:log")
            return
        }
        if (player == null) {
            return
        }
        var lines: Array<String> = player!!.faultLines()
        if (lines.size == 0) {
            Toast.makeText(this, R.string.fault_none, Toast.LENGTH_SHORT).show()
            return
        }
        showChoices(getString(R.string.fault_log), lines, { which -> 
})
    }
    private fun paintTime() {
        if (player == null) {
            return
        }
        if (player!!.phase() == 1 && !player!!.isPlaying()) {
            return
        }
        if (micOn) {
            sub!!.setText(R.string.live)
            sub!!.setVisibility(View.VISIBLE)
            paintClock()
            paintRoute()
            paintCodec()
            paintUpcoming()
            paintState()
            return
        }
        var count: Int = player!!.count()
        var place: String = head(count)
        var pos: Int = player!!.position()
        var dur: Int = player!!.duration()
        if (PlayPace.redrawTime(pos, dur, place, lastShownPos, lastShownDur, lastPlace)) {
            lastShownPos = pos
            lastShownDur = dur
            lastPlace = place
            var shown: String = if (prefs!!.getBoolean("remain", false) && dur > pos) clock(dur - pos) else clock(pos)
            if (prefs!!.getBoolean("remain", false) && dur > pos) {
                shown = "-" + shown
            }
            sub!!.setText(place + "   " + shown + " / " + clock(dur))
            sub!!.setVisibility(View.VISIBLE)
        }
        if (!seeking && dur > 0) {
            // În Long: la piesele de peste ~36 de minute (albume DSD/FLAC într-un fișier, mixuri, cărți audio)
            // pos * 1000 depășea Int și bara sărea la început.
            var bar: Int = SeekBarPos.of(pos, dur)
            if (bar != lastSeekBar) {
                lastSeekBar = bar
                seek!!.setProgress(bar)
            }
        }
        if (((drawTick++ and 7)) != 0) {
            return
        }
        applySaveDraw()
        paintSession()
        paintClock()
        paintRoute()
        paintCodec()
        paintUpcoming()
        paintState()
        if (playsView == null) {
            playsView = findViewById(R.id.plays)
        }
        var plays: Int = prefs!!.getInt("plays", 0)
        if (playsView != null && plays != lastPlays) {
            lastPlays = plays
            playsView!!.setText(getString(R.string.plays, plays))
        }
        if (heardView == null) {
            heardView = findViewById(R.id.heard)
        }
        var minutes: Int = player!!.heard() / 60
        if (heardView != null && minutes != lastHeard) {
            lastHeard = minutes
            heardView!!.setText(getString(R.string.heard, minutes))
        }
        if (memoryView == null) {
            memoryView = findViewById(R.id.memory)
        }
        if (memoryView != null && perfLine != null && !perfLine.equals(lastMemory)) {
            lastMemory = perfLine
            memoryView!!.setText(getString(R.string.memory, perfLine))
        }
    }
    private fun chooseLanguage() {
        showLanguage(false)
    }
    private fun openWizard() {
        try {
            if (isPage() || isFinishing() || prefs == null || prefs!!.getBoolean("wizardDone", false)) {
                return
            }
            if ("lang".equals(prefs!!.getString("wizardStep", ""))) {
                showWizardReady()
            } else {
                showLanguage(true)
            }
        } catch (ignored: Throwable) {
            wizardOpen = false
        }
    }
    // Limba telefonului pentru prima deschidere (vezi Langs.phone).
    private fun systemTongue(): String {
        return Langs.phone()
    }
    private fun applyTongue(tongue: Langs.Tongue, wizard: Boolean) {
        var previous: String = Langs.current(prefs!!.getString("lang", ""))
        var edit: android.content.SharedPreferences.Editor = prefs!!.edit().putString("lang", tongue.code)
        if (wizard) {
            edit.putBoolean("langPicked", true).putString("wizardStep", "lang")
        }
        // apply(): setarea e vizibilă imediat în proces (și pentru recreate()), scrierea pe disc se face în fundal.
        edit.apply()
        if (!tongue.code.equals(previous)) {
            recreate()
        } else if (wizard) {
    showWizardReady()
}
    }
    private fun showLanguage(wizard: Boolean) {
        var tongues: Array<Langs.Tongue> = Langs.all()
        var chosen: String? = if (prefs!!.contains("lang")) prefs!!.getString("lang", "ro") else systemTongue()
        var pick: IntArray = intArrayOf(0)
        for (i in 0 until tongues.size) {
            if (tongues[i].code.equals(chosen)) {
                pick[0] = i
            }
        }
        wizardOpen = wizard
        wizardReady = false
        try {
            onlyPage(R.id.menu_page)
            var stage: View? = findViewById(R.id.stage)
            if (stage != null) {
                stage.setVisibility(View.GONE)
            }
            findViewById<android.view.View>(R.id.sheet).setVisibility(View.VISIBLE)
            hide(R.id.queue_page)
            hide(R.id.settings_page)
            findViewById<android.view.View>(R.id.menu_page).setVisibility(View.VISIBLE)
            var heading: TextView? = findViewById(R.id.menu_title)
            if (heading != null) {
                heading.setText(if (wizard) "Alege limba\nChoose a language" else getString(R.string.language))
            }
            var note: TextView? = findViewById(R.id.menu_note)
            if (note != null) {
                note.setText(R.string.wizard_pick)
                note.setVisibility(View.VISIBLE)
            }
            if (wizard) {
                paintPickNote(tongues[pick[0]].code)
            }
            var back: Button? = findViewById(R.id.back)
            if (back != null) {
                back.setVisibility(View.GONE)
            }
            var go: Button? = findViewById(R.id.wizard_go)
            if (go != null) {
                go.setVisibility(View.VISIBLE)
            }
            click(if (go != null) go else back, { v -> 
    wizardOpen = false
    parkGo()
    applyTongue(tongues[pick[0]]!!, wizard)
})
            paintGo(tongues[pick[0]].code)
            val list: ListView = findViewById<ListView>(R.id.menu_list) ?: return
            list.setLayoutAnimation(null)
            list.setDivider(android.graphics.drawable.ColorDrawable(0))
            list.setDividerHeight(((4 * getResources().getDisplayMetrics().density)).toInt())
            list.setSelector(android.R.color.transparent)
            list.setCacheColorHint(0)
            var adapter: BaseAdapter = object : BaseAdapter() {
    override fun getCount(): Int {
        return tongues.size
    }
    override fun getItem(position: Int): Any {
        return tongues[position]!!
    }
    override fun getItemId(position: Int): Long {
        return (position).toLong()
    }
    override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
        var on: Boolean = position == pick[0]
        var spoken: String = tongues[position].row()
        try {
            var row: View = if (convert is ViewGroup) convert else getLayoutInflater().inflate(R.layout.track_row, parent, false)
            var label: TextView? = row.findViewById(R.id.label)
            var box: CheckBox? = row.findViewById(R.id.pick)
            if (label == null || box == null) {
                throw IllegalStateException("row")
            }
            label.setText(spoken)
            var widthDp: Int = getResources().getConfiguration().screenWidthDp
            label.setTextSize(if (widthDp < 340) 14f else if (widthDp >= 840) 18f else 16f)
            label.setMaxLines(2)
            label.setEllipsize(android.text.TextUtils.TruncateAt.END)
            var pad: Int = dp(if (widthDp < 360) 6 else 8)
            // Relativ la direcția textului: în RTL căsuța stă în dreapta, iar spațiul liber trece în stânga.
            label.setPaddingRelative(0, pad, pad, pad)
            box.setClickable(false)
            box.setFocusable(false)
            box.setChecked(on)
            row.setContentDescription(spoken)
            return row
        } catch (ignored: Throwable) {
            var label: TextView = if (convert is TextView) convert as TextView else TextView(this@MainActivity)
            label.setText((if (on) "☑  " else "☐  ") + spoken)
            label.setMaxLines(2)
            label.setEllipsize(android.text.TextUtils.TruncateAt.END)
            label.setTextColor(0xFFF4F4F5.toInt())
            label.setTextSize(16f)
            var pad: Int = ((16 * getResources().getDisplayMetrics().density)).toInt()
            label.setPadding(pad, pad, pad, pad)
            label.setContentDescription(spoken)
            return label
        }
    }
}
            list.setAdapter(adapter)
            list.setOnItemClickListener(later({ parent, view, position, id -> 
    pick[0] = position
    adapter.notifyDataSetChanged()
    paintGo(tongues[position].code)
    if (wizard) {
        paintPickNote(tongues[position].code)
    }
}))
            list.post({ list.setSelection(pick[0]) })
        } catch (ignored: Throwable) {
            wizardOpen = false
            closeSheet()
        }
    }
    private fun showWizardReady() {
        wizardOpen = true
        wizardReady = true
        try {
            onlyPage(R.id.menu_page)
            var stage: View? = findViewById(R.id.stage)
            if (stage != null) {
                stage.setVisibility(View.GONE)
            }
            findViewById<android.view.View>(R.id.sheet).setVisibility(View.VISIBLE)
            hide(R.id.queue_page)
            hide(R.id.settings_page)
            findViewById<android.view.View>(R.id.menu_page).setVisibility(View.VISIBLE)
            var heading: TextView? = findViewById(R.id.menu_title)
            if (heading != null) {
                heading.setText(R.string.wizard_ready_title)
            }
            var note: TextView? = findViewById(R.id.menu_note)
            if (note != null) {
                note.setText(R.string.wizard_ready)
                note.setVisibility(View.VISIBLE)
            }
            val list: ListView = findViewById<ListView>(R.id.menu_list) ?: return
            list.setAdapter(object : BaseAdapter() {
    override fun getCount(): Int {
        return 0
    }
    override fun getItem(position: Int): Any? {
        return null
    }
    override fun getItemId(position: Int): Long {
        return (position).toLong()
    }
    override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
        return View(this@MainActivity)
    }
})
            var back: Button? = findViewById(R.id.back)
            if (back != null) {
                back.setVisibility(View.GONE)
            }
            var go: Button? = findViewById(R.id.wizard_go)
            if (go != null) {
                go.setVisibility(View.VISIBLE)
                go.setText(R.string.wizard_go)
            }
            click(if (go != null) go else back, { v -> 
    wizardOpen = false
    parkGo()
    prefs!!.edit().putBoolean("wizardDone", true).putString("wizardStep", "2").apply()
    closeSheet()
})
        } catch (ignored: Throwable) {
            wizardOpen = false
            prefs!!.edit().putBoolean("wizardDone", true).putString("wizardStep", "2").apply()
            closeSheet()
        }
    }
    private fun paintPickNote(code: String?) {
        var note: TextView? = findViewById(R.id.menu_note)
        if (note == null || code == null) {
            return
        }
        var line: String = tongueLine(code!!, R.string.wizard_pick)
        var english: String = tongueLine("en", R.string.wizard_pick)
        note.setText(if ("en".equals(code) || line.equals(english)) line else line + "\n" + english)
    }
    private fun armSleep(minutes: Int) {
        if (player == null) {
            connectPlayer()
            Toast.makeText(this, R.string.load, Toast.LENGTH_SHORT).show()
            return
        }
        player!!.sleep(minutes)
        var left: Int = player!!.sleepLeft()
        lastSleep = if (left > 0) getString(R.string.sleep_left, left) else ""
        paintSleep(left)
        paintChoice(R.id.sleep_15, minutes == 15, true)
        paintChoice(R.id.sleep_30, minutes == 30, true)
        paintChoice(R.id.sleep_60, minutes == 60, true)
    }
    private fun paintSleep(left: Int) {
        var chip: TextView? = findViewById(R.id.player_sleep)
        if (chip != null) {
            chip.setText(if (left > 0) getString(R.string.sleep_left, left) else "")
            chip.setVisibility(if (left > 0) View.VISIBLE else View.GONE)
        }
        var cancel: Button? = findViewById(R.id.sleep_cancel)
        if (cancel != null) {
            cancel.setVisibility(if (left > 0) View.VISIBLE else View.GONE)
        }
        var chosen: Int = if (player == null) 0 else player!!.sleepMinutes()
        markSleep(R.id.sleep_15, chosen == 15)
        markSleep(R.id.sleep_30, chosen == 30)
        markSleep(R.id.sleep_60, chosen == 60)
    }
    private fun markSleep(id: Int, on: Boolean) {
        var button: Button? = findViewById(id)
        if (button != null) {
            button.setTextColor(if (on) 0xFFC4B5FD.toInt() else 0xFFF4F4F5.toInt())
        }
    }
    private fun paintGo(code: String?) {
        var go: Button? = findViewById(R.id.wizard_go)
        if (go == null || code == null) {
            return
        }
        var label: String = tongueLine(code!!, R.string.wizard_go)
        go.setText(label)
        go.setContentDescription(label)
        go.setVisibility(View.VISIBLE)
    }
    private fun parkGo() {
        var go: Button? = findViewById(R.id.wizard_go)
        var back: Button? = findViewById(R.id.back)
        if (go != null) {
            go.setVisibility(View.GONE)
        }
        if (back != null) {
            back.setVisibility(View.VISIBLE)
        }
    }
    // Textele ghidului în limba atinsă: fiecare limbă e citită o singură dată (ambele texte deodată),
    // nu la fiecare atingere; pe Android 7.0–8.1 un context de configurare nou recitește resursele APK-ului.
    private fun tongueLine(code: String, res: Int): String {
        try {
            val line: String? = tongueWords.line(code, res, TONGUE_WORDS, { tag, wanted ->
                val words: android.content.res.Resources = createConfigurationContext(TongueConfig.of(java.util.Locale.forLanguageTag(tag), true)).getResources()
                Array<String?>(wanted.size, { i -> words.getString(wanted[i]) })
            })
            return if (line != null) line else getString(res)
        } catch (ignored: RuntimeException) {
            return getString(res)
        }
    }
    private fun voiceLocale(): String {
        return Langs.speech(Langs.current(prefs!!.getString("lang", "")))
    }
    private fun twoLines(title: String, extra: String?): CharSequence {
        if (extra == null || extra.isEmpty()) {
            return title!!
        }
        var span: SpannableString = SpannableString(title + "\n" + extra)
        var at: Int = title!!.length + 1
        span.setSpan(RelativeSizeSpan(0.82f), at, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(ForegroundColorSpan(0xFFB7B8C2.toInt()), at, span.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return span
    }
    private val explainQueue = java.util.ArrayList<android.widget.CompoundButton>()
    private val walkQueue = java.util.ArrayList<android.view.View>()
    private fun explainAll(root: View?) {
        if (root == null) {
            return
        }
        explainQueue.clear()
        walkQueue.clear()
        walkQueue.add(root!!)
        ui.post(this::explainWalk)
    }
    private fun explainWalk() {
        var left: Int = OemPace.walkBudget(oem)
        while (left > 0 && !walkQueue.isEmpty()) {
            var node: View = walkQueue.removeAt(walkQueue.size - 1)
            if (node is CompoundButton) {
                explainQueue.add(node as CompoundButton)
            }
            if (node is ViewGroup) {
                var group: ViewGroup = node as ViewGroup
                var i: Int = group.getChildCount() - 1
                while (i >= 0) {
                    walkQueue.add(group.getChildAt(i))
                    i--
                }
            }
            left--
        }
        if (!walkQueue.isEmpty()) {
            ui.post(this::explainWalk)
        } else if (!explainQueue.isEmpty()) {
    ui.post(this::explainStep)
}
    }
    private fun explainStep() {
        var left: Int = OemPace.explainBudget(oem)
        while (left > 0 && !explainQueue.isEmpty()) {
            explain(explainQueue.removeAt(explainQueue.size - 1))
            left--
        }
        if (!explainQueue.isEmpty()) {
            ui.post(this::explainStep)
        }
    }
    private fun explain(box: CompoundButton) {
        if (box.getId() == View.NO_ID || "1".equals((box.getTag()))) {
            return
        }
        var hint: Int = getResources().getIdentifier("d_" + (getResources().getResourceEntryName(box.getId())).toString(), "string", getPackageName())
        if (hint == 0) {
            return
        }
        var title: String = box.getText().toString()
        var extra: String = getString(hint)
        box.setText(twoLines(title!!, extra))
        box.setContentDescription(title + ". " + extra)
        box.setTag("1")
    }
    private fun bindCheck(id: Int, key: String) {
        bindCheck(id, key, null)
    }
    private fun bindCheck(id: Int, key: String, after: java.util.function.Consumer<Boolean>?) {
        bindCheck(id, key, false, after)
    }
    private fun bindCheck(id: Int, key: String, def: Boolean, after: java.util.function.Consumer<Boolean>?) {
        var box: CompoundButton? = findViewById(id)
        if (box == null) {
            return
        }
        box.setChecked(prefs!!.getBoolean(key, def))
        box.setOnCheckedChangeListener({ button, checked -> 
    prefs!!.edit().putBoolean(key, checked).apply()
    if (after != null) {
        after.accept(checked)
    }
})
    }
    private fun askRemovePicked() {
        if (player == null || picked.isEmpty()) {
            return
        }
        if (prefs!!.getBoolean("confirmPick", false)) {
            showDialog(AlertDialog.Builder(this, R.style.Theme_Halovyn_Dialog).setTitle(R.string.pick_remove).setMessage(R.string.confirm_pick).setPositiveButton(R.string.pick_remove, { dialog, which -> removePicked() }).setNegativeButton(R.string.not_now, null))
        } else {
            removePicked()
        }
    }
    private fun removePicked() {
        if (player == null || picked.isEmpty()) {
            return
        }
        var drop: HashSet<String> = HashSet(picked)
        if (prefs!!.getBoolean("keepCurrent", false)) {
            drop.remove(player!!.trackKey(player!!.index()))
        }
        picked.clear()
        player!!.removeKeys(drop)
        fillQueue()
    }
    private fun followRow() {
        if (player == null || !prefs!!.getBoolean("followRow", false)) {
            return
        }
        var page: View? = findViewById(R.id.queue_page)
        if (page == null || page.getVisibility() != View.VISIBLE) {
            return
        }
        if (followed == player!!.index()) {
            return
        }
        followed = player!!.index()
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        for (i in 0 until list.getCount()) {
            if (list.getItemIdAtPosition(i) == player!!.index().toLong()) {
                list.setSelection(i)
                return
            }
        }
    }
    private fun markPlaying() {
        if (player == null || micOn || !player!!.isPlaying() || !prefs!!.getBoolean("markPlay", false)) {
            return
        }
        var key: String = player!!.trackKey(player!!.index())
        if (key.isEmpty() || !picked.add(key)) {
            return
        }
        paintPicked()
        var page: View? = findViewById(R.id.queue_page)
        if (page != null && page.getVisibility() == View.VISIBLE) {
            dropQueue()
            fillQueue()
        }
    }
    // Ca markPlaying, dar fără desenarea listei: aceasta se reface oricum în onStart.
    private fun markPlayingHidden() {
        if (player == null || micOn || !player!!.isPlaying() || !prefs!!.getBoolean("markPlay", false)) {
            return
        }
        var key: String = player!!.trackKey(player!!.index())
        if (!key.isEmpty() && picked.add(key)) {
            pickedHidden = true
        }
    }
    // La revenire: bifele adăugate cât fereastra era ascunsă apar în numărătoare și în coadă.
    private fun showHiddenPicks() {
        if (!pickedHidden) {
            return
        }
        pickedHidden = false
        paintPicked()
        var page: View? = findViewById(R.id.queue_page)
        if (page != null && page.getVisibility() == View.VISIBLE) {
            dropQueue()
            fillQueue()
        }
    }
    private fun noteTrack() {
        if (player == null || micOn || !prefs!!.getBoolean("trackNote", false)) {
            return
        }
        var name: String = player!!.title()
        if (notedTitle == null) {
            notedTitle = name
            return
        }
        if (name.equals(notedTitle) || !player!!.isPlaying()) {
            return
        }
        notedTitle = name
        Toast.makeText(this, name, Toast.LENGTH_SHORT).show()
    }
    private fun paintClock() {
        if (clockView == null) {
            clockView = findViewById(R.id.clock_face)
        }
        val face: TextView = clockView ?: return
        if (prefs == null || !prefs!!.getBoolean("showClock", false)) {
            if (face.getVisibility() != View.GONE) {
                face.setVisibility(View.GONE)
            }
            return
        }
        if (face.getVisibility() != View.VISIBLE) {
            face.setVisibility(View.VISIBLE)
        }
        var minute: Long = System.currentTimeMillis() / 60000L
        if (minute == clockMinute.toLong() && clockPattern != null) {
            return
        }
        clockMinute = minute.toInt()
        try {
            face.setText(android.text.format.DateFormat.format(clockPattern(), minute * 60000L))
        } catch (ignored: RuntimeException) {
            face.setText(android.text.format.DateFormat.format(ClockFace.fallback(true), minute * 60000L))
        }
    }
    // Formatul de 12/24 de ore și al limbii telefonului. Se calculează o singură dată și se
    // recalculează la revenirea în aplicație (onStart), dacă omul a schimbat ora, fusul orar sau limba.
    private fun clockPattern(): String {
        val known: String? = clockPattern
        if (known != null) {
            return known
        }
        var is24: Boolean = true
        try {
            is24 = android.text.format.DateFormat.is24HourFormat(this)
        } catch (ignored: RuntimeException) {
        }
        var pattern: String? = null
        try {
            pattern = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), ClockFace.skeleton(is24))
        } catch (ignored: RuntimeException) {
        }
        val chosen: String = if (ClockFace.usable(pattern)) pattern!! else ClockFace.fallback(is24)
        clockPattern = chosen
        return chosen
    }
    private fun paintRoute() {
        if (player == null) {
            return
        }
        if (routeView == null) {
            routeView = findViewById(R.id.route)
        }
        var name: String = player!!.outputName()
        var line: String = if (name.isEmpty()) "" else getString(R.string.route, name)
        if (!roomAsked) {
            roomAsked = true
            var room: Thread = Thread({ 
    var note: String? = roomNote()
    roomCached = if (note == null) "" else note
    ui.post({ lastRoute = "\u0000" })
}, "halovyn-room")
            // Nota despre cameră e doar informativă: dacă firul nu pornește, rămâne goală.
            FireStart.go(room)
        }
        var room: String = roomCached
        if (!room.isEmpty()) {
            line = if (line.isEmpty()) room else line + "\n" + room
        }
        if (line.equals(lastRoute)) {
            return
        }
        lastRoute = line
        showLine(routeView!!, line)
        if (getString(R.string.route_usb).contentEquals(name)) {
            askUsb()
        }
    }
    // Cere permisiunea pentru plăcile de sunet USB. Pe unele telefoane (Huawei/Honor fără Google,
    // Tecno/Infinix/itel, Samsung vechi) serviciul USB aruncă SecurityException, NullPointerException
    // sau IllegalArgumentException; atunci ne oprim fără să închidem aplicația și fără să sărim
    // restul pornirii (aranjarea ecranului pe tablete și modul imagine-în-imagine).
    private fun askUsb() {
        var usb: UsbManager? = null
        var devices: Collection<UsbDevice>? = null
        try {
            usb = getSystemService(USB_SERVICE) as? UsbManager
            if (usb == null) {
                return
            }
            devices = java.util.ArrayList<UsbDevice>(usb.getDeviceList().values)
        } catch (ignored: RuntimeException) {
            return
        }
        val manager: UsbManager = usb ?: return
        val found: Collection<UsbDevice> = devices ?: return
        for (device in found) {
            try {
                if (!audioUsb(device)) {
                    continue
                }
                var key: String = device.getDeviceName()
                if (!usbAsked.add(key) || manager.hasPermission(device)) {
                    continue
                }
                var flags: Int = PendingIntent.FLAG_UPDATE_CURRENT
                if (Build.VERSION.SDK_INT >= 31) {
                    flags = (flags or PendingIntent.FLAG_MUTABLE)
                }
                var grant: Intent = Intent(USB_GRANT).setPackage(getPackageName())
                var pending: PendingIntent = PendingIntent.getBroadcast(this, 7, grant, flags)
                manager.requestPermission(device, pending)
            } catch (ignored: RuntimeException) {
            }
        }
    }
    private fun listenUsb() {
        if (usbListening) {
            return
        }
        var filter: IntentFilter = IntentFilter(USB_GRANT)
        try {
            // Neexportat pe toate versiunile: pe Android 13+ cu RECEIVER_NOT_EXPORTED, iar pe 7.0–12
            // ContextCompat cere permisiunea de semnătură a aplicației, ca alte aplicații să nu poată
            // trimite un răspuns USB fals. Răspunsul real vine din PendingIntent-ul nostru, deci trece.
            androidx.core.content.ContextCompat.registerReceiver(this, usbPermit, filter, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            usbListening = true
        } catch (ignored: RuntimeException) {
            // Unele ROM-uri limitează numărul de receptoare; fără el doar răspunsul USB întârzie.
            usbListening = false
        }
    }
    private fun fitPane() {
        var stage: View? = findViewById(R.id.stage)
        var root: View? = findViewById(R.id.root)
        if (stage == null || !(stage.getLayoutParams() is FrameLayout.LayoutParams)) {
            return
        }
        var lp: FrameLayout.LayoutParams = stage.getLayoutParams() as FrameLayout.LayoutParams
        var density: Float = getResources().getDisplayMetrics().density
        if (density <= 0f) {
            return
        }
        var windowPx: Int = if (root != null && root.getWidth() > 0) root.getWidth() else getResources().getDisplayMetrics().widthPixels
        var windowH: Int = if (root != null && root.getHeight() > 0) root.getHeight() else getResources().getDisplayMetrics().heightPixels
        var widthDp: Int = Math.round((windowPx).toFloat() / density)
        var heightDp: Int = Math.round((windowH).toFloat() / density)
        var wide: Boolean = PaneFit.column(widthDp, heightDp)
        // Scena stă în interiorul marginilor lui root (barele de sistem, decupajul camerei): în peisaj
        // cu bara de navigare pe lateral, lățimea întreagă a lui root tăia marginea scenei.
        var inner: Int = if (root != null && root.getWidth() > 0) root.getWidth() - root.getPaddingLeft() - root.getPaddingRight() else windowPx
        var next: Int = if (wide) PaneFit.widthPx(Math.max(1, inner), density, true) else FrameLayout.LayoutParams.MATCH_PARENT
        var gravity: Int = if (wide) Gravity.CENTER_HORIZONTAL else Gravity.TOP
        if (lp.width == next && lp.gravity == gravity) {
            return
        }
        lp.width = next
        lp.gravity = gravity
        stage.setLayoutParams(lp)
        fitScroll()
    }
    private var inPip: Boolean = false
    private var pipArmed: Boolean = false
    // Titlul arătat de sistem pentru fereastra mică (Android 13+) și când l-am verificat ultima oară.
    // Înainte parametrii se refăceau doar când redarea pornea sau se oprea, deci după „Următoarea”
    // apăsat din fereastra mică (sau trecerea singură la piesa următoare) rămânea titlul piesei vechi.
    private var pipTitle: String? = null
    private var pipTitleAt: Long = 0L
    /**
     * Adevărat când piesa s-a schimbat cât muzica rulează în „imagine în imagine”. Se verifică doar în
     * fereastra mică și cel mult o dată pe secundă (ticul ceasului poate veni de zeci de ori pe secundă),
     * ca pe telefoanele lente pe 32 de biți să nu construim un text nou și un apel Binder la fiecare cadru.
     */
    private fun pipTitleStale(): Boolean {
        if (Build.VERSION.SDK_INT < 33 || !inPip || player == null) {
            return false
        }
        var now: Long = android.os.SystemClock.elapsedRealtime()
        if (now - pipTitleAt < 1000L) {
            return false
        }
        pipTitleAt = now
        return !player!!.title().equals(pipTitle)
    }
    private val pipWas = android.util.SparseIntArray()
    // Răspunsul sistemului nu se schimbă cât trăiește procesul. pipWanted() rulează la fiecare tic al
    // ceasului (până la zeci de ori pe secundă cu vizualizatorul), iar pe Android 8–10
    // hasSystemFeature e un apel Binder spre sistem de fiecare dată: îl întrebăm o singură dată.
    private var pipFeature: Int = -1
    private fun pipAllowed(): Boolean {
        if (Build.VERSION.SDK_INT < 26 || isPage() || isFinishing()) {
            return false
        }
        if (pipFeature < 0) {
            pipFeature = try {
                if (getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) 1 else 0
            } catch (ignored: Throwable) {
                0
            }
        }
        return pipFeature == 1
    }
    private fun pipWanted(): Boolean {
        if (!pipAllowed() || wizardOpen || micOn || player == null || !player!!.isPlaying()) {
            return false
        }
        var sheet: View? = findViewById(R.id.sheet)
        return sheet == null || sheet.getVisibility() != View.VISIBLE
    }
    private fun armPip() {
        if (!pipAllowed()) {
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        try {
            setPictureInPictureParams(pipParams())
        } catch (ignored: Throwable) {
        }
    }
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun pipParams(): android.app.PictureInPictureParams {
        var builder: android.app.PictureInPictureParams.Builder = android.app.PictureInPictureParams.Builder()
        var smallest: Int = getResources().getConfiguration().smallestScreenWidthDp
        var ratioW: Int = PipFit.width(smallest)
        var ratioH: Int = PipFit.height(smallest)
        if (!PipFit.legal(ratioW, ratioH)) {
            ratioW = 16
            ratioH = 9
        }
        builder.setAspectRatio(android.util.Rational(ratioW, ratioH))
        var playing: Boolean = pipWanted()
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(playing)
            builder.setSeamlessResizeEnabled(true)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            if (smallest >= 600) {
                builder.setExpandedAspectRatio(android.util.Rational(4, 3))
            }
            if (player != null) {
                var shown: String? = player!!.title()
                pipTitle = shown
                if (shown != null && !shown.isEmpty()) {
                    builder.setTitle(shown)
                }
            }
        }
        var anchor: View? = findViewById(R.id.player)
        if (anchor != null && anchor.isShown()) {
            var from: android.graphics.Rect = android.graphics.Rect()
            if (anchor.getGlobalVisibleRect(from) && from.width() > 1 && from.height() > 1) {
                builder.setSourceRectHint(from)
            }
        }
        var actions: ArrayList<android.app.RemoteAction> = ArrayList()
        actions.add(pipAction(if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, getString(if (playing) R.string.pause else R.string.play), if (playing) PlaybackService.ACTION_PAUSE else PlaybackService.ACTION_PLAY, 41))
        actions.add(pipAction(android.R.drawable.ic_media_next, getString(R.string.next), PlaybackService.ACTION_NEXT, 42))
        var max: Int = getMaxNumPictureInPictureActions()
        if (max > 0 && actions.size > max) {
            actions.subList(max, actions.size).clear()
        }
        builder.setActions(actions)
        return builder.build()
    }
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun pipAction(icon: Int, name: String, action: String, code: Int): android.app.RemoteAction {
        var intent: Intent = Intent(this, PlaybackService::class.java)
        intent.setAction(action)
        var flags: Int = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= 23) {
            flags = (flags or PendingIntent.FLAG_IMMUTABLE)
        }
        var pending: PendingIntent = PendingIntent.getService(this, code, intent, flags)
        return android.app.RemoteAction(android.graphics.drawable.Icon.createWithResource(this, icon), name, name, pending)
    }
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < 26 || Build.VERSION.SDK_INT >= 31) {
            return
        }
        if (!pipWanted()) {
            return
        }
        try {
            if (isInPictureInPictureMode()) {
                return
            }
            enterPictureInPictureMode(pipParams())
        } catch (ignored: Throwable) {
        }
    }
    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        try {
            applyPip(isInPictureInPictureMode)
        } catch (ignored: Throwable) {
        }
    }
    private fun applyPip(on: Boolean) {
        inPip = on
        for (id in PIP_HIDE) {
            var view: View? = findViewById(id)
            if (view == null) {
                continue
            }
            if (on) {
                // Doar prima dată: un al doilea semnal „intră în PiP” (unele ROM-uri îl trimit de două ori,
                // iar onStart îl reaplică după o reconstruire) ar salva GONE și elementele ar rămâne ascunse.
                if (pipWas.indexOfKey(id) < 0) {
                    pipWas.put(id, view.getVisibility())
                }
                view.setVisibility(View.GONE)
            } else if (pipWas.indexOfKey(id) >= 0) {
    view.setVisibility(pipWas.get(id))
}
        }
        var scroll: android.widget.ScrollView? = findViewById(R.id.player_scroll)
        if (on) {
            if (scroll != null) {
                var lp: ViewGroup.LayoutParams = scroll.getLayoutParams()
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                scroll.setLayoutParams(lp)
            }
            return
        }
        pipWas.clear()
        var root: View? = findViewById(R.id.root)
        if (root != null) {
            root.post(this::fitScroll)
        }
    }
    private fun fitScroll() {
        if (inPip) {
            return
        }
        var scroll: android.widget.ScrollView? = findViewById(R.id.player_scroll)
        if (scroll == null || scroll.getChildCount() == 0) {
            return
        }
        // CapScroll își limitează singur înălțimea la fiecare măsurare; aici doar ne asigurăm că
        // nu a rămas o înălțime fixă (de ex. dintr-o versiune veche sau după „imagine în imagine”).
        var lp: android.view.ViewGroup.LayoutParams = scroll.getLayoutParams()
        if (lp.height == ViewGroup.LayoutParams.WRAP_CONTENT) {
            return
        }
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        scroll.setLayoutParams(lp)
    }
    private fun roomNote(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) {
            return ""
        }
        try {
            var audio: android.media.AudioManager? = getSystemService(AUDIO_SERVICE) as? android.media.AudioManager
            if (audio == null) {
                return ""
            }
            var spatial: android.media.Spatializer? = audio.getSpatializer()
            var available: Boolean = spatial != null && spatial.isAvailable()
            var enabled: Boolean = available && spatial!!.isEnabled()
            var fits: Boolean = available && spatialFits(spatial!!)
            var state: Int = RoomMark.state(true, available, enabled, fits)
            var dolby: Boolean = dolbyOnPhone()
            if (state == RoomMark.ON && dolby) {
                return getString(R.string.atmos_fit)
            }
            if (state == RoomMark.ON) {
                return getString(R.string.atmos_on)
            }
            if (state == RoomMark.BLOCKED) {
                return getString(R.string.atmos_block)
            }
            if (state == RoomMark.OFF || dolby) {
                return getString(R.string.atmos_off)
            }
        } catch (ignored: Throwable) {
            return ""
        }
        return ""
    }
    @androidx.annotation.RequiresApi(Build.VERSION_CODES.S_V2)
    private fun spatialFits(spatial: android.media.Spatializer): Boolean {
        var format: android.media.AudioFormat = android.media.AudioFormat.Builder().setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).setSampleRate(48000).build()
        return spatial.canBeSpatialized(MusicOut.attributes(prefs!!.getBoolean(PrefKeys.SPATIAL_OFF, false)), format)
    }
    private fun dolbyOnPhone(): Boolean {
        if (dolbyPhone != null) {
            return dolbyPhone!!
        }
        var found: Boolean = false
        try {
            var list: Array<android.media.audiofx.AudioEffect.Descriptor>? = android.media.audiofx.AudioEffect.queryEffects()
            if (list != null) {
                for (item in list) {
                    if (item != null && (AtmosName.hit(item.name) || AtmosName.hit(item.implementor))) {
                        found = true
                        break
                    }
                }
            }
        } catch (ignored: Throwable) {
            found = false
        }
        dolbyPhone = found
        return found
    }
    private fun kindSuffix(name: String): String {
        if (!prefs!!.getBoolean("kindRow", false)) {
            return ""
        }
        var kind: String = kindOf(name)
        return if (kind.isEmpty()) "" else "  ." + kind
    }
    private fun pickSameKind(at: Int) {
        if (player == null || at < 0 || at >= player!!.names().size) {
            return
        }
        var kind: String = kindOf(player!!.names().get(at))
        if (kind.isEmpty()) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        for (i in 0 until list.getCount()) {
            var row: Int = (list.getItemIdAtPosition(i)).toInt()
            if (row < 0 || row >= player!!.names().size || !kind.equals(kindOf(player!!.names().get(row)))) {
                continue
            }
            var key: String = player!!.trackKey(row)
            if (!key.isEmpty()) {
                picked.add(key)
            }
        }
    }
    private var probeView: TextView? = null
    private var lastProbe = "\u0000"
    private var lastVolBar = -1
    private fun paintVolume() {
        if (player == null) {
            return
        }
        var shown: Int = Math.round(player!!.volume() * 100)
        if (shown == lastVolBar) {
            return
        }
        lastVolBar = shown
        var volumeBar: SeekBar? = findViewById(R.id.volume)
        if (volumeBar != null) {
            volumeBar.setProgress(shown)
        }
    }
    private fun volumeMenu() {
        if (!"menu:volume".equals(pageName())) {
            openPage("menu:volume")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.volume_menu), intArrayOf(R.string.vol_25, R.string.vol_50, R.string.vol_75, R.string.vol_100), { which -> 
    player!!.setVolume(NativePcm.of(which))
    paintVolume()
})
    }
    private fun paintProbe() {
        if (probeView == null) {
            probeView = findViewById(R.id.probe_line)
        }
        if (probeView == null) {
            return
        }
        if (!wantProbe && !wantSpectrum || player == null || player!!.probeDb() < -90) {
            if (!lastProbe.isEmpty()) {
                lastProbe = ""
                showLine(probeView!!, "")
            }
            return
        }
        var line: String = ""
        if (wantProbe) {
            line = if (wantHz && player!!.probeHz() > 0) getString(R.string.probe_both, player!!.probeDb(), player!!.probeHz()) else getString(R.string.probe_db, player!!.probeDb())
        }
        if (wantSpectrum) {
            var bands: String = getString(R.string.spectrum_line, player!!.probeLow(), player!!.probeMid(), player!!.probeHigh(), player!!.probeCenter())
            line = if (line.isEmpty()) bands else line + "\n" + bands
        }
        if (line.equals(lastProbe)) {
            return
        }
        lastProbe = line
        showLine(probeView!!, line)
    }
    private fun analyzeMenu() {
        if (!"menu:analyze".equals(pageName())) {
            openPage("menu:analyze")
            return
        }
        if (player == null) {
            return
        }
        showNamed(getString(R.string.analyze_menu), intArrayOf(R.string.loud_off, R.string.probe_level, R.string.probe_freq, R.string.spectrum_menu), { which -> 
    prefs!!.edit().putBoolean("probe", which == 1 || which == 2).putBoolean("probeHz", which == 2).putBoolean("spectrum", which == 3).apply()
    wantProbe = which == 1 || which == 2
    wantHz = which == 2
    wantSpectrum = which == 3
    var probeBox: CompoundButton? = findViewById(R.id.cb_probe)
    var hzBox: CompoundButton? = findViewById(R.id.cb_probe_hz)
    var spectrumBox: CompoundButton? = findViewById(R.id.cb_spectrum)
    if (probeBox != null) {
        probeBox.setChecked(which == 1 || which == 2)
    }
    if (hzBox != null) {
        hzBox.setChecked(which == 2)
    }
    if (spectrumBox != null) {
        spectrumBox.setChecked(which == 3)
    }
    player!!.setProbe()
    paintProbe()
})
    }
    private fun paintCodec() {
        if (player == null) {
            return
        }
        if (codecView == null) {
            codecView = findViewById(R.id.codec_line)
        }
        var note: String = player!!.codecNote()
        var rate: Int = player!!.codecRate()
        var line: String = if ("dsd".equals(note) && rate > 0) getString(R.string.codec_dsd, rate) else if ("mqa".equals(note)) getString(R.string.codec_mqa) else ""
        if ("dsd".equals(note) && rate > 0) {
            var dac: Int = player!!.dacKind()
            var which: Int = if (dac == DacPath.USB) R.string.codec_dac_usb else if (dac == DacPath.BT) R.string.codec_dac_bt else R.string.codec_dac_phone
            line = line + "\n" + (getString(which)).toString()
            if (player!!.driverShort()) {
                line = line + "\n" + (getString(R.string.dsd_driver)).toString()
            }
            if (prefs!!.getBoolean(PrefKeys.DRIVER_NOTE, false) && player!!.driverMs() > 0) {
                line = line + "\n" + (getString(R.string.dsd_kept, player!!.driverMs())).toString()
            }
        }
        if (line.isEmpty() && prefs!!.getBoolean("kindAll", false) && !micOn) {
            var fit: Int = CodecFit.of(player!!.title())
            var kind: String = kindOf(player!!.title())
            if (fit == CodecFit.DSD) {
                line = getString(R.string.codec_dsd_short)
            } else if (fit == CodecFit.MQA) {
    line = getString(R.string.codec_mqa)
} else if (!kind.isEmpty() && fit == CodecFit.PHONE) {
    line = getString(R.string.codec_phone, kind)
} else if (!kind.isEmpty()) {
    line = getString(R.string.codec_unknown, kind)
}
        }
        if ("dsd".equals(note) && prefs!!.getBoolean("eqWarn", false) && player!!.eqOn()) {
            line = line + "\n" + (getString(R.string.eq_dsd)).toString()
        }
        if (prefs!!.getBoolean("loudNote", false)) {
            line = (if (line.isEmpty()) "" else line + "\n") + (AudioChain.chain(player!!.eqOn(), player!!.loudOn())).toString()
        }
        if (prefs!!.getBoolean("losslessNote", false)) {
            line = if (line.isEmpty()) getString(R.string.lossless_note) else line + "\n" + (getString(R.string.lossless_note)).toString()
        }
        if (prefs!!.getBoolean("hires", false) && player!!.hiresRate() > 0) {
            var spec: String = if (player!!.hiresBits() > 0) getString(R.string.hires_line, player!!.hiresRate(), player!!.hiresBits()) else getString(R.string.hires_rate, player!!.hiresRate())
            if (player!!.hiresRate() >= 88200 || player!!.hiresBits() >= 24) {
                spec = (getString(R.string.hires_mark)).toString() + " " + spec
            }
            line = if (line.isEmpty()) spec else line + "\n" + spec
        }
        if (prefs!!.getBoolean(PrefKeys.SHOW_GENRE, false) || prefs!!.getBoolean(PrefKeys.SHOW_TITLE, false) || prefs!!.getBoolean(PrefKeys.SHOW_PUB, false)) {
            var genre: String = player!!.flacGenre()
            if (!genre.isEmpty()) {
                line = if (line.isEmpty()) genre else line + "\n" + genre
            }
        }
        if (prefs!!.getBoolean("markNote", false)) {
            var mark: Int = player!!.markAt()
            if (mark > 0) {
                line = (if (line.isEmpty()) "" else line + "\n") + (getString(R.string.mark_at, clock(mark))).toString()
            }
        }
        if (line.equals(lastCodec)) {
            return
        }
        lastCodec = line
        showLine(codecView!!, line)
    }
    private fun paintUpcoming() {
        if (player == null) {
            return
        }
        if (upcomingView == null) {
            upcomingView = findViewById(R.id.upcoming)
        }
        var next: String = if (micOn) "" else player!!.nextTitle()
        var line: String = if (next.isEmpty()) "" else if ("\u0001".equals(next)) getString(R.string.next_shuffle) else getString(R.string.next_up, next)
        if (line.equals(lastUpcoming)) {
            return
        }
        lastUpcoming = line
        showLine(upcomingView!!, line)
    }
    private fun placePicked(top: Boolean) {
        if (player == null || picked.isEmpty()) {
            return
        }
        player!!.placeKeys(HashSet<String>(picked) as Set<String>, top)
        fillQueue()
    }
    private fun applyText() {
        var big: Boolean = prefs!!.getBoolean("bigText", false)
        if (title != null) {
            title!!.setTextSize(TypeScale.titleSp(big).toFloat())
        }
        if (sub != null) {
            sub!!.setTextSize(TypeScale.bodySp(big).toFloat())
        }
    }
    private fun pickFromCurrent() {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        var fromHere: Boolean = false
        for (i in 0 until list.getCount()) {
            var at: Int = (list.getItemIdAtPosition(i)).toInt()
            if (at >= player!!.index()) {
                fromHere = true
            }
            if (!fromHere) {
                continue
            }
            var key: String = player!!.trackKey(at)
            if (!key.isEmpty()) {
                picked.add(key)
            }
        }
        dropQueue()
        fillQueue()
    }
    private fun invertPicked() {
        if (player == null) {
            return
        }
        val list: ListView = findViewById<ListView>(R.id.list) ?: return
        var next: HashSet<String> = HashSet<String>()
        for (i in 0 until list.getCount()) {
            var key: String = player!!.trackKey((list.getItemIdAtPosition(i)).toInt())
            if (!key.isEmpty() && !picked.contains(key)) {
                next.add(key)
            }
        }
        picked.clear()
        picked.addAll(next)
        dropQueue()
        fillQueue()
    }
    private fun paintState() {
        if (player == null) {
            return
        }
        if (stateView == null) {
            stateView = findViewById(R.id.state)
        }
        if (stateView == null) {
            return
        }
        if (stateBg == null) {
            stateBg = GradientDrawable()
            stateBg!!.setCornerRadius(dp(12).toFloat())
            stateView!!.setBackground(stateBg)
        }
        var phase: Int = if (micOn) -1 else player!!.phase()
        var text: Int = if (phase < 0) R.string.live else if (phase == 2) R.string.state_playing else if (phase == 1) R.string.state_loading else if (phase == 5) R.string.state_dsd else if (phase == 4) R.string.state_aac else if (phase == 3) R.string.state_paused else R.string.state_empty
        var label: String = getString(text)
        if (label.equals(lastState)) {
            return
        }
        lastState = label
        stateView!!.setText(label)
        stateView!!.setContentDescription(label)
        stateView!!.setVisibility(View.VISIBLE)
        var bg: Int = if (phase < 0 || phase == 2) 0xFFD6F25A.toInt() else if (phase == 1) 0xFF3A3A20.toInt() else if (phase == 5) 0xFF7DDE92.toInt() else if (phase == 4) 0xFF8FD3FF.toInt() else 0xFF2C2C31.toInt()
        var fg: Int = Contrast.ink(bg)
        stateBg!!.setColor(bg)
        stateView!!.setTextColor(fg)
    }
    private fun applyWake() {
        var on: Boolean = prefs!!.getBoolean("wake", false) && player != null && player!!.isPlaying()
        if (on) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    private fun dp(value: Int): Int {
        return Math.round(value * getResources().getDisplayMetrics().density)
    }
    companion object {
        // În companion, ca apelul înapoi din serviciu (addKeysToPlaylist) să nu țină fereastra.
        private fun picksMessage(app: android.content.Context, result: IntArray): String {
            var code: Int = if (result.size > 0) result[0] else PlaylistAdd.MISSING
            try {
                if (code == PlaylistAdd.OK) {
                    var text: String = app.getString(R.string.pl_picks_added, result[1], result[2])
                    return if (result[3] > 0) text + " " + app.getString(R.string.pl_full) else text
                }
                return app.getString(if (code == PlaylistAdd.ALREADY) R.string.pl_picks_have else if (code == PlaylistAdd.FULL) R.string.pl_full else if (code == PlaylistAdd.NOTHING) R.string.pl_picks_none else if (code == PlaybackService.SAVE_FAILED) R.string.list_save_failed else R.string.file_failed)
            } catch (ignored: RuntimeException) {
                return ""
            }
        }
        private val TONGUE_WORDS: IntArray = intArrayOf(R.string.wizard_pick, R.string.wizard_go)
        // Limba aplicației văzută ultima oară în Setările Android 13+ (vezi LangSync).
        private const val LANG_SYNCED = "langSystem"
        private const val SAVED_PAGE = "halovyn.page"
        // Acțiunile scurtăturilor din res/xml/shortcuts.xml.
        private const val SHORTCUT_PREFIX = "app.halovyn.visualizer.scurtatura."
        private const val SHORTCUT_SHUFFLE = SHORTCUT_PREFIX + "AMESTECA"
        private const val SHORTCUT_QUEUE = SHORTCUT_PREFIX + "LISTA"
        // Placa rapidă deschide aplicația cu scurtătura „Redare” când sistemul nu permite pornirea serviciului din fundal.
        const val TILE_PLAY = SHORTCUT_PREFIX + "REDARE"
        private const val SAVED_PAGES = "halovyn.pages"
        private const val SAVED_IMPORT = "halovyn.retryImport"
        private const val SAVED_IMPORT_SAVED = "halovyn.retryImportSaved"
        private const val SAVED_IMPORT_NAME = "halovyn.retryImportName"
        private const val SAVED_EXPORT_NAME = "halovyn.exportName"
        private const val PL_OPEN = 0
        private const val PL_DELETE = 1
        private const val PL_EXPORT = 2
        private const val PL_RENAME = 3
        private const val PICK = 4
        private const val MIC = 5
        private const val NOTES = 6
        private const val CAPTURE = 8
        private const val LIBRARY = 9
        private const val VOICE = 11
        private const val GESTURE = 13
        private const val EXPORT = 14
        private const val IMPORT = 15
        private const val IMPORT_SAVED = 21
        private const val EXPORT_ALL = 22
        private const val M3U_IMPORT = 0
        private const val M3U_EXPORT = 1
        private const val M3U_SAVED = 2
        private const val M3U_ALL = 3
        private const val PL_COPY = 17
        private const val PL_ADD = 18
        private const val PL_TRACK = 19
        private const val PL_TRACK_PAGE = "pltrack:"
        private const val PL_TRIM = 20
        // Piesele bifate din Coadă, puse odată într-un playlist salvat (rândul din „Meniu listă”).
        private const val PL_PICKS = 23
        private const val PL_TRIM_PAGE = "pltrim:"
        private const val LIBRARY_M3U = 16
        private val COLORS = intArrayOf(0xFFD6D8E0.toInt(), 0xFFC4C6CE.toInt(), 0xFFD6844E.toInt(), 0xFF38BAAE.toInt(), 0xFFCE607A.toInt(), 0xFF608AD6.toInt())
        private val THEME_NAMES = intArrayOf(R.string.theme_sunset, R.string.theme_ocean, R.string.theme_aurora, R.string.theme_ember)
        private val COLOR_NAMES = intArrayOf(R.string.color_silver, R.string.color_mist, R.string.color_amber, R.string.color_teal, R.string.color_rose, R.string.color_blue)
        private val PRESETS = arrayOf("flat", "pop", "rock", "jazz", "dance", "vocal", "classic", "bass", "treble")
        private val PRESET_NAMES = intArrayOf(R.string.preset_flat, R.string.preset_pop, R.string.preset_rock, R.string.preset_jazz, R.string.preset_dance, R.string.preset_vocal, R.string.preset_classic, R.string.preset_bass, R.string.preset_treble)
        private val SPEEDS: FloatArray = SpeedSteps.all()
        private val SLEEPS = intArrayOf(0, 15, 30, 45, 60)
        private const val USB_GRANT = "app.halovyn.visualizer.USB_GRANT"
        @JvmStatic private fun one(ratio: Double): String {
            return String.format(java.util.Locale.US, "%.1f", ratio)
        }
        @JvmStatic private fun audioUsb(device: UsbDevice): Boolean {
            if (device.getDeviceClass() == UsbConstants.USB_CLASS_AUDIO) {
                return true
            }
            for (i in 0 until device.getInterfaceCount()) {
                if (device.getInterface(i).getInterfaceClass() == UsbConstants.USB_CLASS_AUDIO) {
                    return true
                }
            }
            return false
        }
        private val PIP_HIDE = intArrayOf(R.id.wave_frame, R.id.shuffle_row, R.id.mode_row, R.id.color_label, R.id.color_row, R.id.tool_row, R.id.more_row)
        @JvmStatic private fun kindOf(name: String): String {
            var dot: Int = name.lastIndexOf('.')
            if (dot < 0 || dot >= name.length - 1 || name.length - dot > 6) {
                return ""
            }
            return name.substring(dot + 1).uppercase(Locale.ROOT)
        }
        @JvmStatic private fun clock(ms: Int): String {
            var seconds: Int = Math.max(0, ms / 1000)
            return (seconds / 60).toString() + ":" + (String.format(Locale.US, "%02d", seconds % 60)).toString()
        }
        @JvmStatic private fun showLine(view: TextView?, line: String?) {
            if (view == null) {
                return
            }
            var empty: Boolean = line == null || line.isEmpty()
            view.setText(if (empty) "" else line)
            var next: Int = if (empty) View.GONE else View.VISIBLE
            if (view.getVisibility() != next) {
                view.setVisibility(next)
            }
        }
    }
}
