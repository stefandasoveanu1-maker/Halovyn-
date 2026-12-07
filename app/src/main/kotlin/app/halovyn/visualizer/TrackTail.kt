package app.halovyn.visualizer

import android.media.AudioTrack
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lasă sunetul deja scris într-o pistă AudioTrack să se audă până la capăt, la sfârșitul natural
 * al unei piese AAC/M4A sau DSD, înainte ca pista să fie golită și eliberată.
 *
 * Rulează doar pe firul de redare. Așteptarea e scurtă (cât bufferul pistei, vezi [TailWait]) și se
 * oprește imediat dacă se alege altă piesă sau se oprește redarea. O pauză apăsată chiar în acest
 * moment e respectată: pista stă pe loc și continuă la „Redă”, iar timpul de pauză nu se numără.
 * Nu folosește poziția de redare a pistei, pe care unele plăci de sunet (mai ales pe Android 7–9)
 * o raportează greșit după un salt în piesă.
 */
object TrackTail {
    @JvmStatic fun drain(track: AudioTrack?, knownBytes: Int, channels: Int, rate: Int, quit: AtomicBoolean, paused: AtomicBoolean) {
        if (track == null || quit.get()) {
            return
        }
        var size = 0
        try {
            size = track.getBufferSizeInFrames()
        } catch (ignored: RuntimeException) {
            size = 0
        }
        var left = TailWait.ms(size, TailWait.frames(knownBytes, channels), rate).toLong()
        try {
            while (left > 0L && !quit.get()) {
                if (paused.get()) {
                    if (track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                    }
                } else {
                    if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                        track.play()
                    }
                    left -= TailWait.STEP_MS
                }
                Thread.sleep(TailWait.STEP_MS)
            }
        } catch (ignored: InterruptedException) {
            // Oprirea redării întrerupe firul: ieșim fără să mai așteptăm.
            Thread.currentThread().interrupt()
        } catch (ignored: RuntimeException) {
            // Pista a fost eliberată sau refuzată de sistem între timp: nu mai e nimic de așteptat.
        }
    }
}
