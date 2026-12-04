package app.halovyn.visualizer

import android.media.AudioAttributes
import android.os.Build

object MusicOut {
    @JvmStatic fun attributes(): AudioAttributes {
        return attributes(false)
    }
    @JvmStatic fun attributes(off: Boolean): AudioAttributes {
        var builder: AudioAttributes.Builder = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        if (Build.VERSION.SDK_INT >= 32) {
            builder.setSpatializationBehavior(if (off) AudioAttributes.SPATIALIZATION_BEHAVIOR_NEVER else AudioAttributes.SPATIALIZATION_BEHAVIOR_AUTO)
        }
        return builder.build()
    }
}
