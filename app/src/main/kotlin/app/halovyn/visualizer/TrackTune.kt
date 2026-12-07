package app.halovyn.visualizer

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build

/**
 * Construiește pista de redare PCM pentru DSD și AAC.
 *
 * AudioTrack.Builder.build() nu întoarce niciodată o pistă neinițializată: când sistemul o refuză
 * (rată prea mare pentru placa de sunet, ieșirea „deep buffer” lipsă sau ocupată, prea multe piste
 * deschise pe telefoanele cu 1–2 GB RAM, server audio repornit) aruncă UnsupportedOperationException,
 * iar pentru valori nepotrivite IllegalArgumentException. Aici întoarcem null în locul excepției, ca
 * apelantul să poată încerca altă rată în loc să sară piesa ca „stricată”.
 */
object TrackTune {
    @JvmStatic fun make(attributes: AudioAttributes, rate: Int, mask: Int, bytes: Int): AudioTrack? {
        if (rate <= 0 || bytes <= 0) {
            return null
        }
        // Întâi cu economie de energie (Android 8+, buffer mare, mai puține treziri ale procesorului).
        // Unele telefoane nu au ieșirea potrivită pentru modul acesta: încercăm o dată și fără el.
        var track: AudioTrack? = attempt(attributes, rate, mask, bytes, true)
        if (track == null && Build.VERSION.SDK_INT >= 26) {
            track = attempt(attributes, rate, mask, bytes, false)
        }
        return track
    }

    private fun attempt(attributes: AudioAttributes, rate: Int, mask: Int, bytes: Int, saving: Boolean): AudioTrack? {
        var made: AudioTrack? = null
        try {
            val format: AudioFormat = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(rate).setChannelMask(mask).build()
            val builder: AudioTrack.Builder = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setBufferSizeInBytes(bytes).setTransferMode(AudioTrack.MODE_STREAM)
            if (saving && Build.VERSION.SDK_INT >= 26) {
                builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING)
            }
            made = builder.build()
            if (made.getState() == AudioTrack.STATE_INITIALIZED) {
                return made
            }
        } catch (ignored: RuntimeException) {
        }
        if (made != null) {
            try {
                made.release()
            } catch (ignored: RuntimeException) {
            }
        }
        return null
    }
}
