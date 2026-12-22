package app.halovyn.visualizer

import java.util.Locale

object TrackAboutTest {
    private val failures = ArrayList<String>()

    private fun check(ok: Boolean, name: String) {
        if (!ok) {
            failures.add(name)
        }
    }

    @JvmStatic fun main(args: Array<String>) {
        // Formatul: extensia întâi (și cu cifre), apoi tipul MIME.
        check(TrackAbout.format("flac", "audio/flac") == "FLAC", "flac")
        check(TrackAbout.format("mp3", null) == "MP3", "mp3 din extensie")
        check(TrackAbout.format(".m4a", null) == "M4A", "m4a cu punct")
        check(TrackAbout.format("", "audio/mpeg") == "MP3", "mpeg")
        check(TrackAbout.format(null, "audio/mp4a-latm") == "AAC", "aac")
        check(TrackAbout.format(null, "audio/x-wav") == "WAV", "x-wav")
        check(TrackAbout.format("123", null) == "", "doar cifre")
        check(TrackAbout.format(null, null) == "", "nimic")
        // Frecvența, cu separatorul limbii.
        check(TrackAbout.khz(44100, Locale.forLanguageTag("ro")) == "44,1", "44,1 ro")
        check(TrackAbout.khz(44100, Locale.ENGLISH) == "44.1", "44.1 en")
        check(TrackAbout.khz(48000, Locale.forLanguageTag("ro")) == "48", "48")
        check(TrackAbout.khz(2822400, Locale.ENGLISH) == "2822.4", "dsd64")
        check(TrackAbout.khz(0, Locale.ENGLISH) == "", "zero")
        check(TrackAbout.khz(-5, null) == "", "negativ")
        // Debitul, biții, canalele.
        check(TrackAbout.kbps(320000L) == 320, "320 kbps")
        check(TrackAbout.kbps(127600L) == 128, "rotunjire")
        check(TrackAbout.kbps(0L) == 0 && TrackAbout.kbps(-1L) == 0 && TrackAbout.kbps(500_000_000L) == 0, "debit ciudat")
        check(TrackAbout.bits(24) == 24 && TrackAbout.bits(0) == 0 && TrackAbout.bits(200) == 0, "biti")
        check(TrackAbout.channels(2) == 2 && TrackAbout.channels(0) == 0 && TrackAbout.channels(99) == 0, "canale")
        // Dosarul din cale.
        check(TrackAbout.folder("/storage/emulated/0/Music/Album/a.flac") == "Music/Album", "memorie interna")
        check(TrackAbout.folder("/storage/emulated/0/a.mp3") == "", "radacina")
        check(TrackAbout.folder("/storage/1234-ABCD/Music/a.mp3") == "1234-ABCD/Music", "card sd")
        check(TrackAbout.folder("/sdcard/Download/a.mp3") == "Download", "sdcard")
        check(TrackAbout.folder("Music/Album/") == "Music/Album", "relative path")
        check(TrackAbout.folder("") == "" && TrackAbout.folder(null) == "", "gol")
        // Documentele alese din dosar.
        check(TrackAbout.docFolder("primary:Music/Album/a.flac") == "Music/Album", "doc primary")
        check(TrackAbout.docFolder("primary:a.flac") == "", "doc radacina")
        check(TrackAbout.docFolder("1234-ABCD:Music/a.flac") == "1234-ABCD/Music", "doc card")
        check(TrackAbout.docFolder("raw:/storage/emulated/0/Download/a.mp3") == "Download", "doc raw")
        check(TrackAbout.docFolder("msf:123") == "", "doc msf")
        check(TrackAbout.docFolder("123") == "" && TrackAbout.docFolder(null) == "", "doc fara volum")

        // Antetul DSF: DSD64 stereo.
        var dsf: ByteArray = ByteArray(92)
        for (i in 0 until 4) {
            dsf[i] = ("DSD ")[i].code.toByte()
            dsf[28 + i] = ("fmt ")[i].code.toByte()
        }
        dsf[52] = 2
        var rate: Int = 2822400
        for (i in 0 until 4) {
            dsf[56 + i] = ((rate shr (8 * i)) and 0xff).toByte()
        }
        var got: IntArray = TrackAbout.dsf(dsf, dsf.size)
        check(got[0] == 2822400 && got[1] == 2, "dsf64 stereo")
        check(TrackAbout.dsf(dsf, 40)[0] == 0, "dsf scurt")
        check(TrackAbout.dsf(ByteArray(92), 92)[0] == 0, "nu e dsf")
        check(TrackAbout.dsf(null, 0)[0] == 0, "dsf null")
        check(TrackAbout.ownFormat("DSF") && TrackAbout.ownFormat(".dff") && !TrackAbout.ownFormat("flac") && !TrackAbout.ownFormat(null), "formate proprii")

        if (failures.isNotEmpty()) {
            throw AssertionError(failures.joinToString("\n"))
        }
        println("despre piesa ok")
    }
}
