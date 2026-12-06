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
    private var active: Boolean = false
    private var originUs: Long = 0L
    private var left = 1f
    private var right = 1f
    private var thread: Thread? = null
    private var audio: AudioTrack? = null
    private var codec: MediaCodec? = null
    private var extractor: MediaExtractor? = null
    private var source: ParcelFileDescriptor? = null
    private var lean: Boolean = false
    private var wide: Boolean = false
    private var watch: Boolean = false
    private var spatialOff: Boolean = false
    private val pace = AacPace()
    private var stage = ""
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
    fun playing(): Boolean {
        return active && !paused.get()
    }
    fun position(): Int {
        return position
    }
    fun duration(): Int {
        return duration
    }
    fun pause() {
        paused.set(true)
    }
    fun resume() {
        paused.set(false)
    }
    fun seek(ms: Int) {
        seekTo.set(Math.max(0, ms))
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
    fun start(context: Context, uri: Uri, onEnd: Runnable, onError: Runnable) {
        var previous: Thread? = thread
        stop()
        var stopFlag = AtomicBoolean(false)
        quit = stopFlag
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
        owns = StopWait.after(previous, stopFlag)
        if (owns) {
            ended = decode(context, uri, stopFlag)
        }
    } catch (ignored: Exception) {
        ended = false
    } catch (ignored: OutOfMemoryError) {
        ended = false
    } finally {
        if (owns) {
            release()
            active = false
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
        thread!!.setDaemon(true)
        thread!!.start()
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
        if (running != null) {
            running.interrupt()
            try {
                running.join(500)
            } catch (ignored: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        thread = null
        active = false
        // Dacă firul încă lucrează în decodor, nu eliberăm MediaCodec/MediaExtractor de sub el
        // (cădere nativă pe unele decodoare): firul le eliberează singur când iese.
        if (running == null || !running.isAlive()) {
            release()
        }
    }
    private fun decode(context: Context, uri: Uri, quit: AtomicBoolean): Boolean {
        source = context.getContentResolver().openFileDescriptor(uri, "r")
        if (source == null) {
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
        var mime: String = format.getString(MediaFormat.KEY_MIME) ?: ""
        var name: String? = AacProbe.hardware(mime)
        codec = if (name == null) MediaCodec.createDecoderByType(mime) else MediaCodec.createByCodecName(name)
        codec!!.configure(format, null, null, 0)
        codec!!.start()
        active = true
        var info: MediaCodec.BufferInfo = MediaCodec.BufferInfo()
        var inputDone: Boolean = false
        var outputReady: Boolean = false
        var frames: Long = (0).toLong()
        var rate: Int = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
        var channels: Int = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
        while (!quit.get()) {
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
            var jump: Int = seekTo.getAndSet(-1)
            if (jump >= 0) {
                extractor!!.seekTo((jump).toLong() * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                codec!!.flush()
                inputDone = false
                frames = (0).toLong()
                originUs = (jump).toLong() * 1000L
                position = jump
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
    if (buffer != null && info.size > 0 && audio != null && ((info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG)) == 0) {
        pace.beginOut(watch)
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        audio!!.write(buffer, info.size, AudioTrack.WRITE_BLOCKING)
        pace.endOut(watch)
        frames += (info.size).toLong() / ((Math.max(1, channels)).toLong() * 2L)
        position = AacClock.shown(((originUs / 1000L)).toInt(), frames, rate, info.presentationTimeUs)
    }
    codec!!.releaseOutputBuffer(out, false)
    if (((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM)) != 0) {
        return true
    }
}
        }
        return false
    }
    private fun openTrack(rate: Int, channels: Int) {
        if (audio != null) {
            return
        }
        var mask: Int = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        var min: Int = AudioTrack.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT)
        var trackBytes: Int = NativePcm.bytes(AudioBuffer.deviceMin(min), rate, channels, lean, wide)
        if (watch) {
            stage = (PcmWeight.note(rate, channels, 0, trackBytes, lean)).toString() + " · " + (JitterSpan.note(trackBytes, channels, rate, 0)).toString() + " · " + (AlsaConf.note(256, 2, rate)).toString() + " · " + (AndroidCpu.note()).toString()
        }
        audio = TrackTune.tune(AudioTrack.Builder().setAudioAttributes(MusicOut.attributes(spatialOff)).setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build()).setBufferSizeInBytes(trackBytes).setTransferMode(AudioTrack.MODE_STREAM)).build()
        audio!!.setStereoVolume(left, right)
        audio!!.play()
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
        if (audio != null) {
            try {
                audio!!.pause()
                audio!!.flush()
                audio!!.release()
            } catch (ignored: RuntimeException) {
            }
            audio = null
        }
        if (codec != null) {
            try {
                codec!!.stop()
                codec!!.release()
            } catch (ignored: RuntimeException) {
            }
            codec = null
        }
        if (extractor != null) {
            extractor!!.release()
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
