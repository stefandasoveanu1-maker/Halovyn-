package app.halovyn.visualizer

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import java.util.ArrayList

class LinePlay {
    constructor(context: Context, sink: Sink) {
        this.sink = sink
        this.first = this.build(context)
        this.second = this.build(context)
        this.shareSession()
        this.watch(this.first)
        this.watch(this.second)
    }

    interface Sink {
        // `auto` = piesa s-a terminat singură și playerul a trecut la următoarea (sau a reluat-o la
        // „Repetă piesa”), fără să treacă prin serviciu; altfel e o alegere sau o căutare cerută.
        fun moved(index: Int, auto: Boolean)
        fun ended()
        fun ready()
        fun failed()
    }
    private val first: ExoPlayer
    private val second: ExoPlayer
    private val keys = ArrayList<String>()
    private val items = ArrayList<MediaItem>()
    private val sink: Sink
    private val clock: Handler = SafeHandler("trecere")
    private var primaryFirst = true
    private var alive: Boolean = false
    private var blending: Boolean = false
    private var blendReady: Boolean = false
    private var mainEnded: Boolean = false
    private var blendStart: Long = 0L
    private var rampStart: Long = 0L
    private var blendMs: Int = 0
    private var blendAt = -1
    private var blendGain = 1f
    private var blendDone: Runnable? = null
    // Playerul secundar are deja aceeași listă ca this.items (după o trecere lină, playerul care iese
    // o păstrează: stop() nu golește lista). Atunci trecerea următoare doar sare la piesă, fără să pună
    // din nou toată coada pe firul principal (mii de piese, telefoane lente pe 32 de biți).
    private var sideSynced: Boolean = false
    // Oprire la capătul piesei curente („Oprește după piesa curentă”, temporizatorul care termină
    // piesa, „O secundă între piese”): fără ea, ExoPlayer trece singur la următoarea și serviciul
    // nu mai apucă să oprească sau să aștepte. Se pune doar pe playerul principal, cât e nevoie,
    // ca în rest trecerea dintre piese să rămână fără pauză.
    private var endStop: Boolean = false
    // La ultima piesă, cu oprirea la capăt pornită, ExoPlayer trimite și pauza de la capăt, și starea
    // „terminat”: serviciul trebuie să afle o singură dată că piesa s-a terminat.
    private val endOnce: EndOnce = EndOnce()
    private fun build(context: Context): ExoPlayer {
        var load: DefaultLoadControl = DefaultLoadControl.Builder().setBufferDurationsMs(1000, 8000, 250, 500).setPrioritizeTimeOverSizeThresholds(true).setBackBuffer(1500, false).build()
        var player: ExoPlayer = ExoPlayer.Builder(context).setLoadControl(load).build()
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        player.setHandleAudioBecomingNoisy(false)
        player.setWakeMode(C.WAKE_MODE_NONE)
        return player
    }
    // Ambele playere folosesc aceeași sesiune audio, ca egalizatorul, efectele și vizualizatorul
    // să rămână atașate și în timpul trecerii line (fade) dintre piese.
    private fun shareSession() {
        try {
            var shared: Int = this.first.getAudioSessionId()
            if (shared != C.AUDIO_SESSION_ID_UNSET && shared != 0) {
                this.second.setAudioSessionId(shared)
            }
        } catch (ignored: RuntimeException) {
        }
    }
    fun auxEffect(id: Int, level: Float) {
        var info: AuxEffectInfo = AuxEffectInfo(id, if (id == AuxEffectInfo.NO_AUX_EFFECT_ID) 0f else level)
        try {
            this.first.setAuxEffectInfo(info)
            this.second.setAuxEffectInfo(info)
        } catch (ignored: RuntimeException) {
        }
    }
    private fun watch(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
    override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
        if (player !== main() || blending || !alive) {
            return
        }
        endOnce.reset()
        var auto: Boolean = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
        sink.moved(player.getCurrentMediaItemIndex(), auto)
    }
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady && player === main()) {
            // Redarea a pornit din nou: următorul sfârșit e unul nou.
            endOnce.reset()
        }
        if (!alive || playWhenReady || reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            return
        }
        if (blending) {
            // Piesa care iese s-a oprit la capăt: e totuna cu sfârșitul ei, trecerea se scurtează.
            if (player === main()) {
                mainEnded = true
                if (blendReady) {
                    blendMs = Math.min(blendMs, 400)
                }
            }
            return
        }
        if (player !== main()) {
            return
        }
        // Playerul s-a oprit la capătul piesei: serviciul decide (oprire, pauză între piese, următoarea).
        if (endOnce.pausedAtEnd()) {
            sink.ended()
        }
    }
    override fun onPlaybackStateChanged(state: Int) {
        if (!alive) {
            return
        }
        if (blending && player === side() && state == Player.STATE_READY) {
            blendReady = true
            rampStart = SystemClock.elapsedRealtime()
            if (mainEnded) {
                blendMs = Math.min(blendMs, 400)
            }
            return
        }
        if (blending && player === main() && state == Player.STATE_ENDED) {
            mainEnded = true
            if (blendReady) {
                blendMs = Math.min(blendMs, 400)
            }
            return
        }
        if (player !== main() || blending) {
            return
        }
        if (state == Player.STATE_READY) {
            sink.ready()
        }
        if (state == Player.STATE_ENDED && endOnce.stateEnded()) {
            sink.ended()
        }
    }
    override fun onPlayerError(error: PlaybackException) {
        if (!alive) {
            return
        }
        if (blending && player === side()) {
            cancelBlend()
            return
        }
        if (player !== main()) {
            return
        }
        sink.failed()
    }
})
    }
    private fun main(): ExoPlayer {
        return if (this.primaryFirst) this.first else this.second
    }
    private fun side(): ExoPlayer {
        return if (this.primaryFirst) this.second else this.first
    }
    fun active(): Boolean {
        return this.alive && this.main().getMediaItemCount() > 0
    }
    fun playing(): Boolean {
        return this.active() && (this.main().isPlaying() || (this.blending && this.side().isPlaying()))
    }
    fun blending(): Boolean {
        return this.blending
    }
    // Piesa trebuie să cânte, dar playerul încă o deschide sau își umple tamponul (sursă lentă:
    // Google Drive, card SD, stick USB, telefon lent la pornire la rece).
    fun starting(): Boolean {
        if (!this.active()) {
            return false
        }
        var player: ExoPlayer = this.main()
        return player.getPlayWhenReady() && player.getPlaybackState() == Player.STATE_BUFFERING
    }
    // Cheia (adresa) piesei din playerul principal, sau null dacă nu e nimic încărcat.
    fun currentKey(): String? {
        if (!this.alive) {
            return null
        }
        var at: Int = this.main().getCurrentMediaItemIndex()
        return if (at >= 0 && at < this.keys.size) this.keys.get(at) else null
    }
    fun stopAtEnd(on: Boolean) {
        this.endStop = on
        this.applyEndStop()
    }
    private fun applyEndStop() {
        try {
            this.main().setPauseAtEndOfMediaItems(this.endStop)
            this.side().setPauseAtEndOfMediaItems(false)
        } catch (ignored: RuntimeException) {
        }
    }
    private fun exoRepeat(mode: Int): Int {
        // 1 = toată lista, 2 = piesa curentă (ExoPlayer o reia singur, fără pauză), altfel oprit.
        return if (mode == 1) Player.REPEAT_MODE_ALL else if (mode == 2) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    fun position(): Int {
        var pos: Long = this.main().getCurrentPosition()
        if (pos < 0L || pos > (Int.MAX_VALUE).toLong()) {
            return 0
        }
        return (pos).toInt()
    }
    fun duration(): Int {
        var dur: Long = this.main().getDuration()
        if (dur <= 0L || dur > (Int.MAX_VALUE).toLong()) {
            return 0
        }
        return (dur).toInt()
    }
    fun session(): Int {
        try {
            var id: Int = this.main().getAudioSessionId()
            return if (id == C.AUDIO_SESSION_ID_UNSET) 0 else id
        } catch (ignored: RuntimeException) {
            return 0
        }
    }
    fun volume(gain: Float) {
        if (this.blending) {
            return
        }
        this.main().setVolume(Math.max(0f, Math.min(1f, gain)))
    }
    fun speed(value: Float) {
        var speed: Float = if (value <= 0f) 1f else value
        this.first.setPlaybackSpeed(speed)
        this.second.setPlaybackSpeed(speed)
    }
    private var repeatMode: Int = 0
    fun repeat(mode: Int) {
        this.repeatMode = mode
        var exo: Int = this.exoRepeat(mode)
        this.first.setRepeatMode(exo)
        this.second.setRepeatMode(exo)
        if (this.blending) {
            // În timpul trecerii, piesa care iese nu are voie să se reia.
            this.main().setRepeatMode(Player.REPEAT_MODE_OFF)
        }
    }
    fun play() {
        var player: ExoPlayer = this.main()
        // După o eroare (fișier de pe Drive fără rețea, card scos) ExoPlayer rămâne în IDLE și play()
        // singur nu face nimic: îl pregătim din nou, ca „Redă” să încerce iar piesa.
        if (player.getPlaybackState() == Player.STATE_IDLE && player.getMediaItemCount() > 0) {
            player.prepare()
        }
        // La sfârșitul listei (fără „Repetă”) ExoPlayer rămâne în starea „terminat”, iar play() singur
        // nu mai pornește nimic: „Redă” din aplicație, notificare sau căști reia piesa de la început.
        if (player.getPlaybackState() == Player.STATE_ENDED && player.getMediaItemCount() > 0) {
            player.seekToDefaultPosition(player.getCurrentMediaItemIndex())
        }
        player.play()
    }
    fun pause() {
        this.cancelBlend()
        this.main().pause()
    }
    fun seekTo(posIn: Long) {
        var pos = posIn
        this.cancelBlend()
        if (pos < 0L) {
            pos = 0L
        }
        this.endOnce.reset()
        this.main().seekTo(pos)
    }
    fun seekRatio(ratio: Float) {
        this.cancelBlend()
        var dur: Int = this.duration()
        if (dur <= 0) {
            return
        }
        this.main().seekTo(((Math.max(0f, Math.min(1f, ratio)) * (dur).toFloat())).toLong())
    }
    fun blend(index: Int, ms: Int, gain: Float, done: Runnable) {
        if (this.blending || index < 0 || index >= this.items.size || ms < 500) {
            return
        }
        this.blending = true
        this.blendReady = false
        this.mainEnded = false
        this.blendAt = index
        this.blendMs = ms
        this.blendGain = Math.max(0f, Math.min(1f, gain))
        this.blendDone = done
        this.blendStart = SystemClock.elapsedRealtime()
        this.rampStart = this.blendStart
        this.main().setRepeatMode(Player.REPEAT_MODE_OFF)
        var incoming: ExoPlayer = this.side()
        if (this.sideSynced && incoming.getMediaItemCount() == this.items.size) {
            incoming.seekTo(index, 0L)
        } else {
            incoming.setMediaItems(ArrayList<MediaItem>(this.items), index, 0L)
            this.sideSynced = true
        }
        incoming.setVolume(0f)
        incoming.prepare()
        incoming.play()
        this.clock.removeCallbacks(this.blendTick)
        this.clock.post(this.blendTick)
    }
    private val blendTick = object : Runnable {
    override fun run() {
        if (!blending) {
            return
        }
        if (!blendReady && SystemClock.elapsedRealtime() - blendStart > 3000L) {
            blendReady = true
            rampStart = SystemClock.elapsedRealtime()
        }
        if (!blendReady) {
            clock.postDelayed(this, 40L)
            return
        }
        var t: Float = (((SystemClock.elapsedRealtime() - rampStart)).toFloat() / (Math.max(1, blendMs)).toFloat()).toFloat()
        if (t > 1f) {
            t = 1f
        }
        var outGain: Float = 0f
        var inGain: Float = 0f
        var pair: FloatArray = NativeMix.pair()
        if (NativeMix.fill(t, pair)) {
            outGain = blendGain * pair[0]
            inGain = blendGain * pair[1]
        } else {
            var angle: Double = (t * Math.PI).toDouble() / 2.0
            outGain = blendGain * (Math.cos(angle)).toFloat()
            inGain = blendGain * (Math.sin(angle)).toFloat()
        }
        main().setVolume(outGain)
        side().setVolume(inGain)
        if (t < 1f) {
            clock.postDelayed(this, 80L)
            return
        }
        var old: ExoPlayer = main()
        primaryFirst = !primaryFirst
        old.setVolume(0f)
        old.pause()
        old.stop()
        // Playerul vechi primește înapoi repetarea aleasă: la trecerea următoare devine el principal,
        // iar înainte rămânea fără „Repetă lista”/„Repetă piesa” până schimbai butonul.
        old.setRepeatMode(exoRepeat(repeatMode))
        // Playerul vechi a rămas cu lista curentă: trecerea următoare îl folosește fără s-o pună din nou.
        sideSynced = true
        main().setVolume(blendGain)
        blending = false
        applyEndStop()
        var done: Runnable? = blendDone
        blendDone = null
        if (done != null) {
            done.run()
        }
        sink.ready()
    }
}
    private fun cancelBlend() {
        this.clock.removeCallbacks(this.blendTick)
        if (!this.blending) {
            return
        }
        this.blending = false
        this.blendReady = false
        this.mainEnded = false
        this.blendDone = null
        var extra: ExoPlayer = this.side()
        extra.setVolume(0f)
        extra.pause()
        extra.stop()
        this.main().setRepeatMode(this.exoRepeat(this.repeatMode))
        this.main().setVolume(this.blendGain)
    }
    fun stop() {
        this.sync(null, 0, false, false)
    }
    fun release() {
        this.cancelBlend()
        this.clock.removeCallbacksAndMessages(null)
        this.alive = false
        this.keys.clear()
        this.items.clear()
        try {
            this.first.release()
        } catch (ignored: RuntimeException) {
        }
        try {
            this.second.release()
        } catch (ignored: RuntimeException) {
        }
    }
    // Înlocuiește piesele dinaintea și de după piesa care cântă (la `playingAt` în player) cu cele din
    // this.items, ca piesa curentă să ajungă la `at` fără să fie scoasă din player. Dacă ceva nu iese
    // (excepție din player), întoarce false, iar lista se pune din nou întreagă, ca înainte.
    private fun aroundCurrent(player: ExoPlayer, playingAt: Int, oldCount: Int, at: Int): Boolean {
        try {
            if (playingAt + 1 < oldCount) {
                player.removeMediaItems(playingAt + 1, oldCount)
            }
            if (playingAt > 0) {
                player.removeMediaItems(0, playingAt)
            }
            if (at > 0) {
                player.addMediaItems(0, ArrayList<MediaItem>(this.items.subList(0, at)))
            }
            if (at + 1 < this.items.size) {
                player.addMediaItems(ArrayList<MediaItem>(this.items.subList(at + 1, this.items.size)))
            }
            return player.getMediaItemCount() == this.items.size && player.getCurrentMediaItemIndex() == at
        } catch (ignored: RuntimeException) {
            return false
        }
    }
    // `startMs` > 0: piesa începe de la poziția aceasta (locul la care ai rămas, „Sari peste intro”).
    fun sync(uris: kotlin.collections.List<Uri>?, index: Int, play: Boolean, fromStart: Boolean, startMs: Long = 0L) {
        this.cancelBlend()
        this.endOnce.reset()
        // Întâi doar cheile (Uri.toString() e ținut minte de Uri, deci nu alocă din nou): la trecerea automată
        // la piesa următoare sau la „Favorit” lista e aceeași, iar MediaItem-urile (10-15 obiecte pe piesă)
        // nu se mai construiesc pentru toată coada pe firul principal (mai puțin GC pe telefoanele lente).
        var nextKeys: ArrayList<String> = ArrayList<String>(if (uris != null) uris.size else 0)
        if (uris != null) {
            for (uri in uris) {
                nextKeys.add(uri.toString())
            }
        }
        if (nextKeys.isEmpty()) {
            this.sideSynced = false
            this.alive = false
            this.keys.clear()
            this.items.clear()
            this.first.stop()
            this.second.stop()
            this.first.clearMediaItems()
            this.second.clearMediaItems()
            return
        }
        var at: Int = index
        if (at < 0 || at >= nextKeys.size) {
            at = 0
        }
        var same: Boolean = nextKeys.equals(this.keys)
        var playingAt: Int = this.main().getCurrentMediaItemIndex()
        var playingKey: String? = if (this.alive && playingAt >= 0 && playingAt < this.keys.size) this.keys.get(playingAt) else null
        var oldCount: Int = this.main().getMediaItemCount()
        // Piesa care cântă rămâne aceeași (ștergi, muți sau sortezi alte piese, adaugi fișiere): lista se
        // schimbă în jurul ei, fără setMediaItems, care elibera și repregătea piesa curentă (pauză audibilă
        // la fiecare editare, mai lungă pe Google Drive, card SD sau pe telefoanele lente pe 32 de biți).
        var keepPlaying: Boolean = !same && !fromStart && startMs <= 0L && playingKey != null &&
            playingKey.equals(nextKeys.get(at)) && oldCount == this.keys.size &&
            this.main().getPlaybackState() != Player.STATE_IDLE && this.main().getPlaybackState() != Player.STATE_ENDED
        if (!same) {
            // `uris` nu e null aici: altfel nextKeys ar fi fost goală.
            var nextItems: ArrayList<MediaItem> = ArrayList<MediaItem>(nextKeys.size)
            for (uri in uris!!) {
                nextItems.add(MediaItem.fromUri(uri))
            }
            // Lista s-a schimbat: playerul secundar nu mai are lista bună până la trecerea următoare.
            this.sideSynced = false
            this.keys.clear()
            this.keys.addAll(nextKeys)
            this.items.clear()
            this.items.addAll(nextItems)
        }
        this.alive = true
        var player: ExoPlayer = this.main()
        if (keepPlaying && this.aroundCurrent(player, playingAt, oldCount, at)) {
            // Lista din player e acum aceeași cu cea nouă, iar piesa curentă a cântat mai departe.
        } else if (!same) {
            var pos: Long = 0L
            if (startMs > 0L) {
                pos = startMs
            } else if (!fromStart && playingKey != null && playingKey.equals(nextKeys.get(at))) {
                pos = Math.max(0L, (player.getCurrentPosition()).toLong())
            }
            player.setMediaItems(ArrayList<MediaItem>(this.items), at, pos)
            player.prepare()
        } else {
            if (startMs > 0L) {
                player.seekTo(at, startMs)
            } else if (fromStart || player.getCurrentMediaItemIndex() != at) {
                player.seekTo(at, 0L)
            }
            if (player.getPlaybackState() == Player.STATE_IDLE) {
                player.prepare()
            }
        }
        if (play) {
            player.play()
        }
    }
}
