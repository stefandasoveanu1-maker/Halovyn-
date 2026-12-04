package app.halovyn.visualizer

import java.nio.ByteBuffer

class SoundCache {
    private var raw = ByteArray(0)
    private var pcm = ShortArray(0)
    private var window: ByteBuffer? = null
    private var reused: Int = 0
    private var grown: Int = 0
    private var lastRaw: Int = 0
    private var lastPcm: Int = 0
    fun bytes(size: Int): ByteArray {
        var need: Int = Math.max(0, size)
        lastRaw = need
        if (raw.size < need) {
            raw = ByteArray(need)
            window = ByteBuffer.wrap(raw)
            grown++
        } else {
            if (window == null) {
                window = ByteBuffer.wrap(raw)
            }
            reused++
        }
        window!!.limit(need)
        window!!.position(0)
        return raw
    }
    fun window(): ByteBuffer {
        return window!!
    }
    fun pcm(size: Int): ShortArray {
        var need: Int = Math.max(0, size)
        lastPcm = need
        var tooBig: Boolean = need > 0 && pcm.size > need * 4
        if (pcm.size < need || tooBig) {
            pcm = ShortArray(need)
            grown++
        } else {
            reused++
        }
        return pcm
    }
    fun reused(): Int {
        return reused
    }
    fun grown(): Int {
        return grown
    }
    fun trim() {
        tighten(true)
    }
    fun tighten(keep: Boolean) {
        if (keep) {
            var rawKeep: Int = Math.max(lastRaw, 0)
            if (raw.size > Math.max(rawKeep, 1) * 4) {
                raw = ByteArray(rawKeep)
                window = ByteBuffer.wrap(raw)
                grown++
            }
            var pcmKeep: Int = Math.max(lastPcm, 0)
            if (pcm.size > Math.max(pcmKeep, 1) * 4) {
                pcm = ShortArray(pcmKeep)
                grown++
            }
            return
        }
        if (raw.size > 0) {
            raw = ByteArray(0)
            window = null
            grown++
        }
        if (pcm.size > 0) {
            pcm = ShortArray(0)
            grown++
        }
        lastRaw = 0
        lastPcm = 0
    }
}
