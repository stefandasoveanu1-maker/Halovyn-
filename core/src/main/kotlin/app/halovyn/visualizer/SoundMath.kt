package app.halovyn.visualizer

object SoundMath {

    class Reading {
        constructor(db: Int, hz: Int) {
            this.db = db
            this.hz = hz
        }
        val db: Int
        val hz: Int
    }
    @JvmStatic fun read(fft: ByteArray?, milliHertz: Int): Reading {
        if (fft == null || fft.size < 4) {
            return Reading(-90, 0)
        }
        var best: Double = (0).toDouble()
        var bin: Int = 1
        var sum: Double = (0).toDouble()
        var count: Int = 0
        var pairs: Int = fft.size / 2
        for (p in 1 until pairs) {
            var mag: Double = Math.hypot((fft[p * 2]).toDouble(), (fft[p * 2 + 1]).toDouble())
            sum += mag
            count++
            if (mag > best) {
                best = mag
                bin = p
            }
        }
        var avg: Double = (if (count == 0) 0 else sum / (count).toDouble()).toDouble()
        var rounded: Long = Math.round(20 * Math.log10(avg / 128.0))
        var db: Int = if (avg <= 0.5) -90 else (Math.max(-90L, Math.min(0L, rounded))).toInt()
        var rate: Int = Math.max(0, milliHertz) / 1000
        var hz: Int = if (rate <= 0) 0 else bin * rate / fft.size
        return Reading(db, hz)
    }
    @JvmStatic fun thirds(fft: ByteArray?): IntArray {
        var out: IntArray = intArrayOf(0, 0, 0)
        if (fft == null || fft.size < 4) {
            return out
        }
        var pairs: Int = fft.size / 2
        var energy: DoubleArray = DoubleArray(3)
        var total: Double = (0).toDouble()
        for (p in 1 until pairs) {
            var mag: Double = Math.hypot((fft[p * 2]).toDouble(), (fft[p * 2 + 1]).toDouble())
            var band: Int = if (p < pairs / 3) 0 else if (p < (pairs * 2) / 3) 1 else 2
            energy[band] += mag
            total += mag
        }
        if (total <= (0).toDouble()) {
            return out
        }
        for (i in 0 until 3) {
            out[i] = (Math.round(100.0 * energy[i] / total)).toInt()
        }
        return out
    }
    @JvmStatic fun centroid(fft: ByteArray?, milliHertz: Int): Int {
        if (fft == null || fft.size < 4) {
            return 0
        }
        var rate: Int = Math.max(0, milliHertz) / 1000
        if (rate <= 0) {
            return 0
        }
        var pairs: Int = fft.size / 2
        var weight: Double = (0).toDouble()
        var mass: Double = (0).toDouble()
        for (p in 1 until pairs) {
            var mag: Double = Math.hypot((fft[p * 2]).toDouble(), (fft[p * 2 + 1]).toDouble())
            weight += mag * (p).toDouble()
            mass += mag
        }
        if (mass <= (0).toDouble()) {
            return 0
        }
        var bin: Int = (Math.round(weight / mass)).toInt()
        return bin * rate / fft.size
    }

    class Scratch {
        var db = -90
        var hz: Int = 0
        var low: Int = 0
        var mid: Int = 0
        var high: Int = 0
        var center: Int = 0
    }
    @JvmStatic fun fill(fft: ByteArray?, milliHertz: Int, spectrum: Boolean, out: Scratch?) {
        if (out == null) {
            return
        }
        out.db = -90
        out.hz = 0
        out.low = 0
        out.mid = 0
        out.high = 0
        out.center = 0
        if (fft == null || fft.size < 4) {
            return
        }
        var pairs: Int = fft.size / 2
        var best: Double = (0).toDouble()
        var bin: Int = 1
        var sum: Double = (0).toDouble()
        var count: Int = 0
        var lowEnergy: Double = (0).toDouble()
        var midEnergy: Double = (0).toDouble()
        var highEnergy: Double = (0).toDouble()
        var weight: Double = (0).toDouble()
        var mass: Double = (0).toDouble()
        var lowCut: Int = pairs / 3
        var midCut: Int = (pairs * 2) / 3
        for (p in 1 until pairs) {
            var mag: Double = Math.hypot((fft[p * 2]).toDouble(), (fft[p * 2 + 1]).toDouble())
            sum += mag
            count++
            if (mag > best) {
                best = mag
                bin = p
            }
            if (!spectrum) {
                continue
            }
            if (p < lowCut) {
                lowEnergy += mag
            } else if (p < midCut) {
    midEnergy += mag
} else {
    highEnergy += mag
}
            weight += mag * (p).toDouble()
            mass += mag
        }
        var avg: Double = (if (count == 0) 0 else sum / (count).toDouble()).toDouble()
        if (avg > 0.5) {
            var rounded: Long = Math.round(20 * Math.log10(avg / 128.0))
            out.db = (Math.max(-90L, Math.min(0L, rounded))).toInt()
        }
        var rate: Int = Math.max(0, milliHertz) / 1000
        out.hz = if (rate <= 0) 0 else bin * rate / fft.size
        if (!spectrum || mass <= (0).toDouble()) {
            return
        }
        out.low = (Math.round(100.0 * lowEnergy / mass)).toInt()
        out.mid = (Math.round(100.0 * midEnergy / mass)).toInt()
        out.high = (Math.round(100.0 * highEnergy / mass)).toInt()
        var centerBin: Int = (Math.round(weight / mass)).toInt()
        out.center = if (rate <= 0) 0 else centerBin * rate / fft.size
    }
}
