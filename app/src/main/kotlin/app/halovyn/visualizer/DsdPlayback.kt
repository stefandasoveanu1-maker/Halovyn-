package app.halovyn.visualizer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class DsdPlayback {
    // Fiecare redare are propriul semnal de oprire (vezi DecodeTurn).
    @Volatile private var quit = AtomicBoolean(true)
    private val paused = AtomicBoolean()
    private val seekTo = AtomicInteger(-1)
    private var position: Int = 0
    private var duration: Int = 0
    private var pcmRate: Int = 0
    @Volatile private var active: Boolean = false
    // Adevărat de la start() până când piesa chiar cântă (sau iese cu eroare / e oprită). Deschiderea
    // fișierului și a decodorului poate dura secunde (Google Drive, card SD, stick USB, telefoane lente),
    // iar serviciul își ține ceasul de redare pornit cât timp piesa încă pornește.
    @Volatile private var opening: Boolean = false
    private var driverShort: Boolean = false
    private var left = 1f
    private var right = 1f
    private var thread: Thread? = null
    // Citită și de pe firul principal (pause/resume), de aceea @Volatile.
    @Volatile private var audio: AudioTrack? = null
    private var source: ParcelFileDescriptor? = null
    private var lean: Boolean = false
    private var wide: Boolean = false
    private var watch: Boolean = false
    private var trim: Boolean = false
    private var hold: Boolean = false
    private var spatialOff: Boolean = false
    private var driverMs: Int = 0
    private val cache = SoundCache()
    private val pace = PaceMark()
    private var stage = ""
    fun lean(on: Boolean) {
        this.lean = on
    }
    fun wide(on: Boolean) {
        this.wide = on
    }
    fun trim(on: Boolean) {
        this.trim = on
    }
    fun freeIdle() {
        cache.tighten(active)
    }
    fun watch(on: Boolean) {
        this.watch = on
    }
    fun hold(on: Boolean) {
        this.hold = on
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
    fun pcmRate(): Int {
        return pcmRate
    }
    fun driverShort(): Boolean {
        return driverShort
    }
    fun driverMs(): Int {
        return driverMs
    }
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
    // Un singur fir de redare folosește odată AudioTrack-ul și bufferele (vezi DecodeTurn).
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
        thread = Thread({ 
    try {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
    } catch (ignored: Exception) {
    }
    var ended: Boolean = false
    var owns: Boolean = false
    try {
        // Firul vechi trebuie să elibereze AudioTrack-ul și bufferele comune înainte de refolosire.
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
                // Abia acum poate firul piesei următoare să folosească AudioTrack-ul și bufferele.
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
}, "halovyn-dsd")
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
        // Rata de ieșire a piesei DSD oprite nu mai apare ca „DSD … kHz” la piesa MP3/FLAC de după.
        pcmRate = 0
        // Firul încă activ își eliberează singur resursele când iese.
        turn.ifIdle(Runnable { release() })
    }
    private fun decode(context: Context, uri: Uri, quit: AtomicBoolean): Boolean {
        driverShort = false
        driverMs = 0
        source = context.getContentResolver().openFileDescriptor(uri, "r")
        // Deschiderea poate dura secunde (Google Drive, card SD, stick USB): dacă între timp s-a ales
        // altă piesă, ieșim înainte să pregătim redarea, ca firul nou să nu aștepte degeaba.
        if (source == null || quit.get()) {
            return false
        }
        var stream: FileInputStream = FileInputStream(source!!.getFileDescriptor())
        var channel: FileChannel = stream.getChannel()
        var mark: ByteArray = ByteArray(4)
        if (HeadFill.fill(channel, mark) != 4) {
            return false
        }
        channel.position(0)
        var info: Stream? = if ((mark[0]).toInt() == ('D').code) openDsf(channel) else openDff(channel)
        if (info == null || info.channels < 1 || info.channels > 2) {
            return false
        }
        var mask: Int = if (info.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        var outRate: Int = openable(info.rate, mask)
        if (outRate == 0) {
            return false
        }
        var step: Int = info.rate / outRate
        if (!quit.get()) {
            pcmRate = outRate
        }
        duration = (Math.min((Int.MAX_VALUE).toLong(), info.samples * 1000L / info.rate)).toInt()
        var min: Int = AudioTrack.getMinBufferSize(outRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        var floor: Int = AudioBuffer.deviceMin(min)
        var fit: IntArray = fit(outRate, info.channels, floor)
        audio = buildTrack(outRate, mask, fit[1])
        // Sistemul a refuzat pista la rata aleasă (ex. 88,2 kHz pe plăcile de sunet care merg doar
        // până la 48 kHz): încercăm 44,1 kHz în loc să sărim piesa.
        if (audio == null) {
            var second: Int = DsdRate.fallback(info.rate, outRate)
            if (second == 0 || !DsdRate.plays(AudioTrack.getMinBufferSize(second, mask, AudioFormat.ENCODING_PCM_16BIT))) {
                return false
            }
            outRate = second
            step = info.rate / outRate
            if (!quit.get()) {
                pcmRate = outRate
            }
            duration = (Math.min((Int.MAX_VALUE).toLong(), info.samples * 1000L / info.rate)).toInt()
            min = AudioTrack.getMinBufferSize(outRate, mask, AudioFormat.ENCODING_PCM_16BIT)
            floor = AudioBuffer.deviceMin(min)
            fit = fit(outRate, info.channels, floor)
            audio = buildTrack(outRate, mask, fit[1])
            if (audio == null) {
                return false
            }
        }
        var chunk: Int = fit[0]
        var sized: Int = fit[1]
        audio!!.setStereoVolume(left, right)
        var keptFrames: Int = 0
        try {
            keptFrames = audio!!.getBufferSizeInFrames()
        } catch (ignored: IllegalStateException) {
            keptFrames = 0
        }
        var kept: Int = DriverFit.kept(keptFrames, info.channels)
        driverMs = DriverMs.of(kept, info.channels, outRate)
        driverShort = !DriverFit.holds(floor, kept, info.channels * 2)
        if (driverShort && hold) {
            dropAudio()
            return false
        }
        if (keptFrames > 0 && keptFrames < chunk) {
            chunk = Math.max(1, keptFrames)
        }
        // Pe pauză (apăsată cât piesa se deschidea) pista rămâne oprită până la resume().
        if (!paused.get()) {
            audio!!.play()
        }
        active = true
        opening = false
        if (watch) {
            stage = (PcmWeight.note(outRate, info.channels, chunk * info.channels, sized, lean)).toString() + " · " + (DsdSum.note(step)).toString() + " · " + (TrackLag.note(sized, info.channels, outRate, chunk)).toString() + " · " + (JitterSpan.note(sized, info.channels, outRate, chunk)).toString() + " · " + (AlsaConf.note(256, 2, outRate)).toString() + " · " + (AndroidCpu.note()).toString()
        }
        var groupSize: Int = info.block * info.channels
        var group: ByteArray = cache.bytes(groupSize)
        var pcm: ShortArray = cache.pcm(chunk * info.channels)
        var level: ShortArray = DsdLevel.table(step)
        var pair: IntArray = IntArray(2)
        var held: LongArray = longArrayOf((-1).toLong())
        while (!quit.get() && info.bitPos < info.samples) {
            var jump: Int = seekTo.getAndSet(-1)
            if (jump >= 0) {
                info.bitPos = Math.min((info.samples).toLong(), (jump).toLong() * (info.rate).toLong() / 1000L)
                held[0] = (-1).toLong()
                // flush() golește doar o pistă oprită; pe una care cântă nu făcea nimic și după salt
                // se mai auzea o clipă din locul de dinainte. O repornim imediat dacă nu e pauză.
                var track: AudioTrack? = audio
                if (track != null) {
                    try {
                        track.pause()
                        track.flush()
                        if (!paused.get()) {
                            track.play()
                        }
                    } catch (ignored: RuntimeException) {
                    }
                }
            }
            if (paused.get()) {
                Thread.sleep(40)
                continue
            }
            pace.begin(watch)
            var frames: Int = 0
            var blockBits: Long = (info.block).toLong() * 8L
            while (frames < chunk && info.bitPos < info.samples) {
                if (info.channels == 2 && fillPair(channel, info, group, groupSize, step, blockBits, held, pair)) {
                    var at: Int = frames * 2
                    pcm[at] = DsdLevel.at(level, pair[0])
                    pcm[at + 1] = DsdLevel.at(level, pair[1])
                } else {
                    for (ch in 0 until info.channels) {
                        var ones: Int = countOnes(channel, info, group, groupSize, ch, step, blockBits, held)
                        if (ones < 0) {
                            return false
                        }
                        pcm[frames * info.channels + ch] = DsdLevel.at(level, ones)
                    }
                }
                info.bitPos += step
                frames++
            }
            if (frames == 0) {
                break
            }
            var off: Int = 0
            var total: Int = frames * info.channels
            while (off < total && !quit.get()) {
                var wrote: Int = audio!!.write(pcm, off, total - off, AudioTrack.WRITE_BLOCKING)
                if (wrote < 0) {
                    return false
                }
                if (wrote == 0) {
                    // Pauza întrerupe scrierea: restul bucății se scrie după „Redă”, nu se mai pierde.
                    // Un salt cerut în pauză golește oricum pista, deci renunțăm la rest.
                    if (paused.get() && seekTo.get() < 0) {
                        Thread.sleep(40)
                        continue
                    }
                    break
                }
                off += wrote
            }
            position = (Math.min((Int.MAX_VALUE).toLong(), info.bitPos * 1000L / info.rate)).toInt()
            pace.end(watch)
        }
        if (!quit.get()) {
            // Sfârșitul piesei: lăsăm pista să redea ce are deja în buffer înainte s-o eliberăm,
            // altfel ultimele 0,2–0,5 s s-ar pierde (vezi TrackTail).
            TrackTail.drain(audio, sized, info.channels, outRate, quit, paused)
        }
        return !quit.get()
    }
    private fun fillPair(channel: FileChannel, info: Stream, group: ByteArray, groupSize: Int, step: Int, blockBits: Long, held: LongArray, pair: IntArray): Boolean {
        if (!NativeDsd.fast(info.bitPos, step)) {
            return false
        }
        var blockIndex: Long = info.bitPos / blockBits
        if ((info.bitPos + step).toLong() > (blockIndex + 1L) * blockBits) {
            return false
        }
        if (held[0] != blockIndex && !loadBlock(channel, info, groupSize, blockIndex)) {
            return false
        }
        held[0] = blockIndex
        return NativeDsd.both(group, groupSize, info.interleaved, info.block, info.bitPos, step, blockBits, pair)
    }
    private fun countOnes(channel: FileChannel, info: Stream, group: ByteArray, groupSize: Int, ch: Int, step: Int, blockBits: Long, held: LongArray): Int {
        var blockIndex: Long = info.bitPos / blockBits
        if (NativeDsd.fast(info.bitPos, step) && (info.bitPos + step).toLong() <= (blockIndex + 1L) * blockBits) {
            if (held[0] != blockIndex && !loadBlock(channel, info, groupSize, blockIndex)) {
                return -1
            }
            held[0] = blockIndex
            var sum: Int = NativeDsd.sum(group, groupSize, info.interleaved, info.channels, ch, info.block, info.bitPos, step, blockBits)
            if (sum >= 0) {
                return sum
            }
        }
        var ones: Int = 0
        var at: Long = info.bitPos
        var end: Long = at + (step).toLong()
        while (at < end) {
            var index: Long = at / blockBits
            if (held[0] != index) {
                if (!loadBlock(channel, info, groupSize, index)) {
                    return -1
                }
                held[0] = index
            }
            var stop: Long = Math.min(end, (index + 1L) * blockBits)
            while (at < stop) {
                var local: Int = ((at % blockBits)).toInt()
                var offset: Int = if (info.interleaved) local / 8 * info.channels + ch else ch * info.block + local / 8
                var bit: Int = if (info.msb) 7 - ((local and 7)) else (local and 7)
                if (offset >= 0 && offset < groupSize && (((((group[offset]).toInt() shr bit)) and 1)) == 1) {
                    ones++
                }
                at++
            }
        }
        return ones
    }
    private fun loadBlock(channel: FileChannel, info: Stream, groupSize: Int, blockIndex: Long): Boolean {
        channel.position(info.dataStart + blockIndex * (groupSize).toLong())
        var window: ByteBuffer = cache.window()
        window.limit(groupSize)
        window.position(0)
        return readWindow(channel, window)
    }
    private fun openDsf(channel: FileChannel): Stream? {
        var head: ByteArray = ByteArray(92)
        channel.position(0)
        if (!readFully(channel, head)) {
            return null
        }
        if (!ascii(head, 0, "DSD ") || !ascii(head, 28, "fmt ") || !ascii(head, 80, "data")) {
            return null
        }
        var info: Stream = Stream()
        info.channels = u32(head, 52)
        info.rate = u32(head, 56)
        info.samples = u64(head, 64)
        info.block = u32(head, 72)
        info.dataStart = 92
        info.msb = false
        info.interleaved = false
        if (info.block < 64 || info.rate < 1000000 || info.samples <= 0) {
            return null
        }
        return info
    }
    private fun openDff(channel: FileChannel): Stream? {
        var lead: ByteArray = ByteArray(16)
        channel.position(0)
        if (!readFully(channel, lead) || !ascii(lead, 0, "FRM8") || !ascii(lead, 12, "DSD ")) {
            return null
        }
        var info: Stream = Stream()
        info.msb = true
        info.interleaved = true
        info.block = 4096
        var raw: Boolean = false
        var guard: Long = (channel.size()).toLong()
        while ((channel.position() + 12).toLong() <= guard) {
            var chunk: ByteArray = ByteArray(12)
            if (!readFully(channel, chunk)) {
                return null
            }
            var id: String = String(chunk, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)
            var size: Long = u64be(chunk, 4)
            var start: Long = channel.position()
            if ("PROP".equals(id)) {
                if (!readProp(channel, start + size, info)) {
                    return null
                }
                raw = "DSD ".equals(info.compression)
            } else if ("DSD ".equals(id)) {
    info.dataStart = start
    if (info.samples <= 0 && info.channels > 0) {
        info.samples = size / info.channels * 8L
    }
    break
}
            var next: Long = start + size + ((size and 1L))
            if (next <= start) {
                return null
            }
            channel.position(next)
        }
        if (!raw || info.rate < 1000000 || info.channels < 1 || info.samples <= 0) {
            return null
        }
        return info
    }
    private fun readProp(channel: FileChannel, end: Long, info: Stream): Boolean {
        var kind: ByteArray = ByteArray(4)
        if (!readFully(channel, kind) || !ascii(kind, 0, "SND ")) {
            return false
        }
        while ((channel.position() + 12).toLong() <= end) {
            var chunk: ByteArray = ByteArray(12)
            if (!readFully(channel, chunk)) {
                return false
            }
            var id: String = String(chunk, 0, 4, java.nio.charset.StandardCharsets.US_ASCII)
            var size: Long = u64be(chunk, 4)
            var start: Long = channel.position()
            if ("FS  ".equals(id) && size >= (4).toLong()) {
                var rate: ByteArray = ByteArray(4)
                if (!readFully(channel, rate)) {
                    return false
                }
                info.rate = (((((((rate[0]).toInt() and 255)) shl 24) or ((((rate[1]).toInt() and 255)) shl 16)) or ((((rate[2]).toInt() and 255)) shl 8)) or (((rate[3]).toInt() and 255)))
            } else if ("CHNL".equals(id) && size >= (2).toLong()) {
    var count: ByteArray = ByteArray(2)
    if (!readFully(channel, count)) {
        return false
    }
    info.channels = (((((count[0]).toInt() and 255)) shl 8) or (((count[1]).toInt() and 255)))
} else if ("CMPR".equals(id) && size >= (4).toLong()) {
    var name: ByteArray = ByteArray(4)
    if (!readFully(channel, name)) {
        return false
    }
    info.compression = String(name, java.nio.charset.StandardCharsets.US_ASCII)
}
            var next: Long = start + size + ((size and 1L))
            if (next < channel.position()) {
                next = channel.position()
            }
            channel.position(Math.min(end, next))
        }
        channel.position(end)
        return true
    }
    private fun fit(outRate: Int, channels: Int, floor: Int): IntArray {
        var trackBytes: Int = if (lean || wide) NativePcm.bytes(floor, outRate, channels, lean, wide) else NativeDsd.track(floor, outRate, channels)
        var chunk: Int = NativePcm.frames(trackBytes, channels, lean)
        return intArrayOf(chunk, Math.max(chunk * channels * 2, trackBytes))
    }
    private fun buildTrack(outRate: Int, mask: Int, sized: Int): AudioTrack? {
        return TrackTune.make(MusicOut.attributes(spatialOff), outRate, mask, sized)
    }
    private fun dropAudio() {
        var track: AudioTrack? = audio
        audio = null
        if (track == null) {
            return
        }
        try {
            track.release()
        } catch (ignored: RuntimeException) {
        }
    }
    private @Synchronized fun release() {
        var track: AudioTrack? = audio
        audio = null
        if (track != null) {
            try {
                track.release()
            } catch (ignored: RuntimeException) {
            }
        }
        if (source != null) {
            try {
                source!!.close()
            } catch (ignored: Exception) {
            }
            source = null
        }
        if (trim) {
            cache.trim()
        }
    }

    class Stream {
        var channels: Int = 0
        var rate: Int = 0
        var block: Int = 0
        var samples: Long = 0L
        var dataStart: Long = 0L
        var bitPos: Long = 0L
        var msb: Boolean = false
        var interleaved: Boolean = false
        var compression = ""
    }
    companion object {
        @JvmStatic private fun openable(dsd: Int, mask: Int): Int {
            var first: Int = DsdRate.prefer(dsd)
            if (first == 0) {
                return 0
            }
            var min: Int = AudioTrack.getMinBufferSize(first, mask, AudioFormat.ENCODING_PCM_16BIT)
            if (DsdRate.plays(min)) {
                return first
            }
            var second: Int = DsdRate.fallback(dsd, first)
            if (second == 0) {
                return 0
            }
            return if (DsdRate.plays(AudioTrack.getMinBufferSize(second, mask, AudioFormat.ENCODING_PCM_16BIT))) second else 0
        }
        @JvmStatic private fun readWindow(channel: FileChannel, buffer: ByteBuffer?): Boolean {
            if (buffer == null) {
                return false
            }
            while (buffer.hasRemaining()) {
                if (channel.read(buffer) < 0) {
                    return false
                }
            }
            return true
        }
        @JvmStatic private fun readFully(channel: FileChannel, dest: ByteArray): Boolean {
            return HeadFill.exact(channel, dest)
        }
        @JvmStatic private fun ascii(data: ByteArray, at: Int, text: String): Boolean {
            for (i in 0 until text.length) {
                if (data[at + i] != (text[i]).toByte()) {
                    return false
                }
            }
            return true
        }
        @JvmStatic private fun u32(data: ByteArray, at: Int): Int {
            return ByteBuffer.wrap(data, at, 4).order(ByteOrder.LITTLE_ENDIAN).getInt()
        }
        @JvmStatic private fun u64(data: ByteArray, at: Int): Long {
            return ByteBuffer.wrap(data, at, 8).order(ByteOrder.LITTLE_ENDIAN).getLong()
        }
        @JvmStatic private fun u64be(data: ByteArray, at: Int): Long {
            return ByteBuffer.wrap(data, at, 8).order(ByteOrder.BIG_ENDIAN).getLong()
        }
    }
}
