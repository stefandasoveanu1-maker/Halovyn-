package app.halovyn.visualizer

import android.media.AudioTrack
import android.os.Build

object TrackTune {
    @JvmStatic fun tune(builder: AudioTrack.Builder): AudioTrack.Builder {
        if (Build.VERSION.SDK_INT >= 26) {
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
        }
        return builder
    }
}
