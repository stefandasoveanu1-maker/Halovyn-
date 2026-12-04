package app.halovyn.visualizer

object JitterSpan {
    const val ALSA_LOW_MS = 11
    const val PULSE_MS = 100
    @JvmStatic fun slackMs(trackBytes: Int, channels: Int, rate: Int): Int {
        return TrackLag.fullMs(trackBytes, channels, rate)
    }
    @JvmStatic fun lateChunks(slackMs: Int, chunkMs: Int): Int {
        if (chunkMs <= 0) {
            return 0
        }
        return Math.max(0, slackMs) / chunkMs
    }
    @JvmStatic fun note(trackBytes: Int, channels: Int, rate: Int, frames: Int): String {
        var slack: Int = slackMs(trackBytes, channels, rate)
        var chunk: Int = TrackLag.openMs(frames, rate)
        var body: String = "jitter " + (slack).toString() + " ms"
        if (chunk > 0) {
            body += " · " + (lateChunks(slack, chunk)).toString() + " bucăți"
        }
        return body + " · ALSA " + (ALSA_LOW_MS).toString() + " ms · Pulse " + (PULSE_MS).toString() + " ms"
    }
}
