package app.halovyn.visualizer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class AacPlayback {
    // Fiecare redare are propriul semnal de oprire: un fir vechi care încă nu s-a
    // oprit nu mai poate fi „trezit” de pornirea piesei următoare.
    @Volatile private var quit = AtomicBoolean(true)
    private val paused = AtomicBoolean()
    private val seekTo = AtomicInteger(-1)
    private var position: Int = 0
    private var duration: Int = 0
    @Volatile private var active: Boolean = false
    // Adevărat de la start() până când piesa chiar cântă (sau iese cu eroare / e oprită). Deschiderea
    // fișierului și a decodorului poate dura secunde (Google Drive, card SD, stick USB, telefoane lente),
    // iar serviciul își ține ceasul de redare pornit cât timp piesa încă pornește.
    @Volatile private var opening: Boolean = false
    private var originUs: Long = 0L
    private var left = 1f
    private var right = 1f
    private var thread: Thread? = null
    // Citită și de pe firul principal (pause/resume), de aceea @Volatile.
    @Volatile private var audio: AudioTrack? = null
    private var codec: MediaCodec? = null
    private var extractor: MediaExtractor? = null
    private var source: ParcelFileDescriptor? = null
    private var lean: Boolean = false
    private var wide: Boolean = false
    private var watch: Boolean = false
    private var spatialOff: Boolean = false
    private val pace = AacPace()
    private var stage = ""
    private var trackRate: Int = 0
    private var trackChannels: Int = 0
    private var trackBytes: Int = 0
    private var mixIn: ShortArray = ShortArray(0)
    private var mixOut: ShortArray = ShortArray(0)
    fun lean(on: Boolean) {
        this.lean = on
    }
    fun wide(on: Boolean) {
        this.wide = on
    }
    fun watch(on: Boolean) {
        this.watch = on
    }
    fun spatialOff(on: Boolean) {
        this.spatialOff = on
    }
    fun paceLabel(): String {
        var time: String = pace.label()
        if (stage.isEmpty()) {
            return time
        }
        return if (time.isEmpty()) stage else stage + " · " + time
    }
    fun active(): Boolean {
        return active
    }
    fun starting(): Boolean {
        return opening && !active && !paused.get()
    }
    // Piesa încă se deschide (Google Drive, card SD, stick USB), indiferent dacă e pe pauză. Pauza,
    // apelul sau pierderea focusului trebuie să ajungă și aici, altfel pista pornea singură după deschidere.
    fun pending(): Boolean {
        return opening && !active
    }
    fun playing(): Boolean {
        return active && !paused.get()
    }
    fun position(): Int {
        return position
    }
    fun duration(): Int {
        return duration
    }
    // Pauza oprește pista imediat. Înainte, pauza se aplica abia după ce firul termina de scris blocul
    // curent în pistă, iar cu bufferele mari (pista lungă, telefoane lente) muzica mai cânta o clipă.
    fun pause() {
        paused.set(true)
        var track: AudioTrack? = audio
        if (track != null) {
            try {
                track.pause()
            } catch (ignored: RuntimeException) {
            }
        }
    }
    // Reluarea pornește pista direct: firul poate sta într-o scriere pe pista oprită și n-ar ajunge
    // singur la play().
    fun resume() {
        paused.set(false)
        var track: AudioTrack? = audio
        if (track != null) {
            try {
                track.play()
            } catch (ignored: RuntimeException) {
            }
        }
    }
    // Poziția nouă se arată imediat, și în pauză, ca salturile repetate (±10 s) să se adune.
    fun seek(ms: Int) {
        var spot: Int = SeekSpot.at(ms, duration)
        seekTo.set(spot)
        position = spot
    }
    fun volume(leftGain: Float, rightGain: Float) {
        left = leftGain
        right = rightGain
        var track: AudioTrack? = audio
        if (track != null) {
            try {
                track.setStereoVolume(leftGain, rightGain)
            } catch (ignored: RuntimeException) {
            }
        }
    }
    // Un singur fir de redare folosește odată decodorul, AudioTrack-ul și bufferele (vezi DecodeTurn).
    private val turn = DecodeTurn()
    fun start(context: Context, uri: Uri, onEnd: Runnable, onError: Runnable) {
        stop()
        var stopFlag = AtomicBoolean(false)
        quit = stopFlag
        opening = true
        paused.set(false)
        seekTo.set(-1)
        position = 0
        duration = 0
        originUs = 0L
        thread = Thread({ 
    try {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
    } catch (ignored: Exception) {
    }
    var ended: Boolean = false
    var owns: Boolean = false
    try {
        // Firul vechi trebuie să-și elibereze decodorul înainte ca acesta să fie refolosit.
        owns = turn.claim(stopFlag)
        if (owns) {
            ended = decode(context, uri, stopFlag)
        }
    } catch (ignored: Exception) {
        ended = false
    } catch (ignored: OutOfMemoryError) {
        ended = false
    } finally {
        if (quit === stopFlag) {
            opening = false
        }
        if (owns) {
            try {
                release()
                active = false
            } finally {
                // Abia acum poate firul piesei următoare să folosească decodorul și AudioTrack-ul.
                turn.leave()
            }
        }
        if (!stopFlag.get()) {
            if (ended) {
                onEnd.run()
            } else {
                onError.run()
            }
        }
    }
}, "halovyn-aac")
        if (!FireStart.go(thread!!)) {
            // Sistemul n-a mai putut porni firul (memorie puțină, 32 de biți): piesa trece la eroare
            // prin serviciu, nu închide aplicația.
            thread = null
            opening = false
            onError.run()
        }
    }
    fun stop() {
        quit.set(true)
        var running: Thread? = thread
        var track: AudioTrack? = audio
        if (track != null) {
            try {
                // Deblochează o scriere în curs, ca firul să vadă oprirea imediat.
                track.pause()
                track.flush()
            } catch (ignored: RuntimeException) {
            }
        }
        // Fără join() pe firul principal: firul își vede oprirea și își eliberează singur resursele,
        // iar firul următoarei piese îl așteaptă în fundal (DecodeTurn.claim).
        if (running != null) {
            running.interrupt()
        }
        thread = null
        active = false
        opening = false
        // Dacă firul încă lucrează în decodor, nu eliberăm MediaCodec/MediaExtractor de sub el
        // (cădere nativă pe unele decodoare): firul le eliberează singur când iese.
        turn.ifIdle(Runnable { release() })
    }
    private fun decode(context: Context, uri: Uri, quit: AtomicBoolean): Boolean {
        source = context.getContentResolver().openFileDescriptor(uri, "r")
        // Deschiderea poate dura secunde (Google Drive, card SD, stick USB): dacă între timp s-a ales
        // altă piesă, ieșim înainte să creăm decodorul, ca firul nou să nu aștepte degeaba.
        if (source == null || quit.get()) {
            return false
        }
        extractor = MediaExtractor()
        extractor!!.setDataSource(source!!.getFileDescriptor())
        var track: Int = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor!!.getTrackCount()) {
            var candidate: MediaFormat = extractor!!.getTrackFormat(i)
            var mime: String? = candidate.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime != null && (mime.equals("audio/mp4a-latm") || mime.equals("audio/aac"))) {
                track = i
                format = candidate
                break
            }
        }
        if (track < 0 || format == null) {
            return false
        }
        extractor!!.selectTrack(track)
        if (format.containsKey(MediaFormat.KEY_DURATION)) {
            duration = ((format.getLong(MediaFormat.KEY_DURATION) / 1000L)).toInt()
        }
        if (!format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, AacSpan.inputBytes())
        }
        if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT) && PcmDown.needed(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))) {
            // Cerem decodorului amestec stereo; dacă îl ignoră, amestecăm noi la ieșire.
            format.setInteger("max-output-channel-count", 2)
            format.setInteger("aac-max-output-channel_count", 2)
        }
        var mime: String = format.getString(MediaFormat.KEY_MIME) ?: ""
        codec = openCodec(mime, format)
        active = true
        opening = false
        var info: MediaCodec.BufferInfo = MediaCodec.BufferInfo()
        var inputDone: Boolean = false
        var outputReady: Boolean = false
        var frames: Long = (0).toLong()
        var rate: Int = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        var channels: Int = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        while (!quit.get()) {
            // Saltul se face și în pauză: la „Redă” piesa pornește direct de la poziția aleasă.
            var jump: Int = seekTo.getAndSet(-1)
            if (jump >= 0) {
                extractor!!.seekTo((jump).toLong() * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec!!.flush()
                // Golește și sunetul vechi din pistă, altfel după salt se mai auzea o clipă din
                // locul de dinainte. flush() merge doar pe o pistă oprită; o repornim mai jos.
                var track: AudioTrack? = audio
                if (track != null) {
                    try {
                        track.pause()
                        track.flush()
                    } catch (ignored: RuntimeException) {
                    }
                }
                inputDone = false
                frames = (0).toLong()
                originUs = (jump).toLong() * 1000L
                position = jump
            }
            if (paused.get()) {
                if (audio != null && audio!!.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    audio!!.pause()
                }
                sleep()
                continue
            }
            if (audio != null && audio!!.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                audio!!.play()
            }
            if (!inputDone) {
                var `in`: Int = codec!!.dequeueInputBuffer(8000)
                if (`in` >= 0) {
                    pace.beginIn(watch)
                    var buffer: ByteBuffer? = codec!!.getInputBuffer(`in`)
                    var size: Int = if (buffer == null) -1 else extractor!!.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec!!.queueInputBuffer(`in`, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec!!.queueInputBuffer(`in`, 0, size, extractor!!.getSampleTime(), 0)
                        extractor!!.advance()
                    }
                    pace.endIn(watch)
                }
            }
            var out: Int = codec!!.dequeueOutputBuffer(info, 8000)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                var pcm: MediaFormat = codec!!.getOutputFormat()
                if (pcm.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    rate = pcm.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                }
                if (pcm.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = pcm.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                }
                outputReady = true
                openTrack(rate, channels)
            } else if (out >= 0) {
    if (!outputReady) {
        openTrack(rate, channels)
    }
    var buffer: ByteBuffer? = codec!!.getOutputBuffer(out)
    var track: AudioTrack? = audio
    if (buffer != null && info.size > 0 && track != null && ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG)) == 0) {
        pace.beginOut(watch)
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        writePcm(track, buffer, info.size, channels, quit)
        pace.endOut(watch)
        frames += (info.size).toLong() / ((Math.max(1, channels)).toLong() * 2L)
        position = AacClock.shown(((originUs / 1000L)).toInt(), frames, rate, info.presentationTimeUs)
    }
    codec!!.releaseOutputBuffer(out, false)
    if (((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)) != 0) {
        // Sfârșitul piesei: lăsăm pista să redea ce are deja în buffer înainte s-o eliberăm,
        // altfel ultimele 0,2–0,5 s s-ar pierde la golire (vezi TrackTail).
        TrackTail.drain(audio, trackBytes, trackChannels, trackRate, quit, paused)
        return true
    }
}
        }
        return false
    }
    // Încearcă fiecare decodor pe rând; un decodor hardware care refuză fișierul nu mai
    // oprește piesa, ci trecem la următorul (de obicei cel software).
    private fun openCodec(mime: String, format: MediaFormat): MediaCodec {
        var last: Exception? = null
        for (name in AacProbe.candidates(mime)) {
            var tried: MediaCodec? = null
            try {
                tried = MediaCodec.createByCodecName(name)
                tried.configure(format, null, null, 0)
                tried.start()
                return tried
            } catch (e: Exception) {
                last = e
                try {
                    tried?.release()
                } catch (ignored: RuntimeException) {
                }
            }
        }
        var any: MediaCodec = try {
            MediaCodec.createDecoderByType(mime)
        } catch (e: Exception) {
            throw last ?: e
        }
        try {
            any.configure(format, null, null, 0)
            any.start()
        } catch (e: Exception) {
            try {
                any.release()
            } catch (ignored: RuntimeException) {
            }
            throw e
        }
        return any
    }
    private fun openTrack(rate: Int, decoded: Int) {
        var channels: Int = PcmDown.outChannels(decoded)
        if (audio != null) {
            if (trackRate == rate && trackChannels == channels) {
                return
            }
            // Formatul s-a schimbat după deschidere (ex. HE-AAC dublează frecvența):
            // fără o pistă nouă piesa s-ar reda la viteză greșită.
            dropTrack()
        }
        var mask: Int = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        var min: Int = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        var trackBytes: Int = NativePcm.bytes(AudioBuffer.deviceMin(min), rate, channels, lean, wide)
        if (watch) {
            stage = (PcmWeight.note(rate, channels, 0, trackBytes, lean)).toString() + " · " + (JitterSpan.note(trackBytes, channels, rate, 0)).toString() + " · " + (AlsaConf.note(256, 2, rate)).toString() + " · " + (AndroidCpu.note()).toString()
        }
        var made: AudioTrack = TrackTune.make(MusicOut.attributes(spatialOff), rate, mask, trackBytes) ?: throw IllegalStateException("AudioTrack refuzat de sistem")
        audio = made
        trackRate = rate
        trackChannels = channels
        this.trackBytes = trackBytes
        made.setStereoVolume(left, right)
        // Pe pauză pista rămâne oprită: resume() o pornește când utilizatorul apasă „Redă”.
        if (!paused.get()) {
            made.play()
        }
    }
    private @Synchronized fun dropTrack() {
        var track: AudioTrack? = audio
        audio = null
        trackRate = 0
        trackChannels = 0
        trackBytes = 0
        if (track != null) {
            try {
                track.pause()
                track.flush()
                track.release()
            } catch (ignored: RuntimeException) {
            }
        }
    }
    // Scrie un bloc decodat; peste 2 canale îl amestecă în stereo înainte.
    private fun writePcm(track: AudioTrack, buffer: ByteBuffer, bytes: Int, channels: Int, quit: AtomicBoolean) {
        if (!PcmDown.needed(channels)) {
            // O pauză întrerupe scrierea în curs (sistemul întoarce 0 sau doar o parte): restul blocului
            // se scrie după „Redă”, nu se mai pierde (înainte se auzea un mic salt la reluare).
            var left: Int = bytes
            while (left > 0 && !quit.get()) {
                var wrote: Int = track.write(buffer, left, AudioTrack.WRITE_BLOCKING)
                if (wrote < 0) {
                    return
                }
                left -= wrote
                if (wrote == 0 && !waitResume(track, quit)) {
                    return
                }
            }
            return
        }
        var samples: Int = bytes / 2
        if (mixIn.size < samples) {
            mixIn = ShortArray(samples)
        }
        if (mixOut.size < (samples / channels) * 2) {
            mixOut = ShortArray((samples / channels) * 2)
        }
        buffer.order(ByteOrder.nativeOrder()).asShortBuffer().get(mixIn, 0, samples)
        var n: Int = PcmDown.toStereo(mixIn, samples, channels, mixOut)
        var off: Int = 0
        while (off < n && !quit.get()) {
            var wrote: Int = track.write(mixOut, off, n - off, AudioTrack.WRITE_BLOCKING)
            if (wrote < 0) {
                return
            }
            off += wrote
            if (wrote == 0 && !waitResume(track, quit)) {
                return
            }
        }
    }
    // Pista n-a primit nimic: în pauză așteptăm „Redă” (sau un salt, care golește oricum pista);
    // altfel o repornim. Întoarce false când restul blocului nu mai trebuie scris.
    private fun waitResume(track: AudioTrack, quit: AtomicBoolean): Boolean {
        while (paused.get() && !quit.get()) {
            if (seekTo.get() >= 0) {
                return false
            }
            sleep()
        }
        if (quit.get()) {
            return false
        }
        try {
            if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
        } catch (ignored: RuntimeException) {
            return false
        }
        sleep()
        return true
    }
    private fun sleep() {
        try {
            Thread.sleep(40)
        } catch (ignored: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
    private @Synchronized fun release() {
        active = false
        dropTrack()
        if (codec != null) {
            try {
                codec!!.stop()
                codec!!.release()
            } catch (ignored: RuntimeException) {
            }
            codec = null
        }
        if (extractor != null) {
            try {
                extractor!!.release()
            } catch (ignored: RuntimeException) {
            }
            extractor = null
        }
        if (source != null) {
            try {
                source!!.close()
            } catch (ignored: Exception) {
            }
            source = null
        }
    }
}
