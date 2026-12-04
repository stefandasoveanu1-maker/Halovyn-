package app.halovyn.visualizer

import java.util.Locale

object CodecFit {
    const val PHONE = 0
    const val DSD = 1
    const val MQA = 2
    const val UNKNOWN = 3
    @JvmStatic fun of(name: String?): Int {
        if (name == null) {
            return UNKNOWN
        }
        var dot: Int = name.lastIndexOf('.')
        if (dot < 0 || dot >= name.length - 1 || name.length - dot > 6) {
            return UNKNOWN
        }
        var ext: String = name.substring(dot + 1).lowercase(Locale.ROOT)
        if (ext.equals("dsf") || ext.equals("dff")) {
            return DSD
        }
        if (ext.equals("mqa")) {
            return MQA
        }
        if (ext.equals("mp3") || ext.equals("aac") || ext.equals("m4a") || ext.equals("flac") || ext.equals("wav") || ext.equals("ogg") || ext.equals("opus") || ext.equals("alac") || ext.equals("aiff") || ext.equals("aif")) {
            return PHONE
        }
        return UNKNOWN
    }
}
