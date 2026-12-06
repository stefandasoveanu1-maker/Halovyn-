package app.halovyn.visualizer

// Amestecă PCM pe 16 biți cu mai mult de 2 canale (AAC 5.1/7.1) în stereo.
// Multe telefoane nu deschid un AudioTrack cu 6 sau 8 canale, iar o pistă stereo
// care primește 6 canale redă piesa de 3 ori mai repede și distorsionat.
object PcmDown {
    private const val SIDE = 0.7071f

    // Câte canale primește pista audio: mono rămâne mono, restul devine stereo.
    @JvmStatic fun outChannels(channels: Int): Int {
        return if (channels == 1) 1 else 2
    }

    @JvmStatic fun needed(channels: Int): Boolean {
        return channels > 2
    }

    // Ponderile (stânga, dreapta) ale fiecărui canal, în ordinea canonică Android:
    // FL, FR, FC, LFE, BL, BR, SL, SR pentru 5.1 și 7.1.
    @JvmStatic fun weights(channels: Int): FloatArray {
        var count: Int = Math.max(0, channels)
        var out: FloatArray = FloatArray(count * 2)
        for (ch in 0 until count) {
            var l: Float
            var r: Float
            if (ch == 0) {
                l = 1f
                r = 0f
            } else if (ch == 1) {
                l = 0f
                r = 1f
            } else if (ch == 2 && (count == 3 || count == 6 || count == 8)) {
                l = SIDE
                r = SIDE
            } else if (ch == 3 && (count == 6 || count == 8)) {
                // Canalul de bas (LFE) nu intră în amestecul stereo.
                l = 0f
                r = 0f
            } else {
                // Canalele din spate/laterale: cele pare la stânga, cele impare la dreapta.
                l = if (ch % 2 == 0) SIDE else 0f
                r = if (ch % 2 == 0) 0f else SIDE
            }
            out[ch * 2] = l
            out[ch * 2 + 1] = r
        }
        return out
    }

    // Scrie în [out] eșantioanele stereo intercalate și întoarce câte au fost scrise.
    // Nu aruncă excepții la date lipsă sau tablouri prea mici.
    @JvmStatic fun toStereo(src: ShortArray?, samples: Int, channels: Int, out: ShortArray?): Int {
        if (src == null || out == null || channels < 1 || samples <= 0) {
            return 0
        }
        var frames: Int = Math.min(Math.min(samples, src.size) / channels, out.size / 2)
        if (frames <= 0) {
            return 0
        }
        var w: FloatArray = weights(channels)
        var sumL: Float = 0f
        var sumR: Float = 0f
        for (ch in 0 until channels) {
            sumL += w[ch * 2]
            sumR += w[ch * 2 + 1]
        }
        // Normalizăm ca suma ponderilor să fie 1 pe fiecare parte: fără tăieri (clipping).
        var scaleL: Float = if (sumL > 0f) 1f / sumL else 0f
        var scaleR: Float = if (sumR > 0f) 1f / sumR else 0f
        for (f in 0 until frames) {
            var base: Int = f * channels
            var l: Float = 0f
            var r: Float = 0f
            for (ch in 0 until channels) {
                var s: Float = (src[base + ch]).toFloat()
                l += s * w[ch * 2]
                r += s * w[ch * 2 + 1]
            }
            out[f * 2] = clamp(l * scaleL)
            out[f * 2 + 1] = clamp(r * scaleR)
        }
        return frames * 2
    }

    @JvmStatic private fun clamp(v: Float): Short {
        if (v >= 32767f) {
            return 32767
        }
        if (v <= -32768f) {
            return -32768
        }
        return Math.round(v).toShort()
    }
}
