package app.halovyn.visualizer

object PlayFixTest {
    @JvmStatic fun main(args: Array<String>) {
        check(AacClock.shown(30000, 0, 44100, 0L) == 30000, "aac păstrează căutarea")
        check(AacClock.shown(30000, 44100, 44100, 0L) == 31000, "aac adaugă cadrele după offset")
        check(AacClock.shown(0, 44100, 44100, 30000000L) == 30000, "aac folosește timestamp-ul")
        check(AacClock.shown(5000, 100, 0, 0L) == 5000, "aac fără rată")
        var ears: FloatArray = FloatArray(2)
        EarGain.write(0.5f, 1f, 1f, 0, false, ears)
        check(java.lang.Float.compare(ears[0], 0.5f) == 0 && java.lang.Float.compare(ears[1], 0.5f) == 0, "volum")
        EarGain.write(1f, 0.3f, 1f, 0, false, ears)
        check(ears[0] > 0.29f && ears[0] < 0.31f && java.lang.Float.compare(ears[1], ears[0]) == 0, "atenuare")
        EarGain.write(1f, 1f, 0.5f, 0, false, ears)
        check(java.lang.Float.compare(ears[0], 0.5f) == 0 && java.lang.Float.compare(ears[1], 0.5f) == 0, "fade")
        EarGain.write(1f, 1f, 1f, 100, false, ears)
        check(java.lang.Float.compare(ears[0], 0f) == 0 && java.lang.Float.compare(ears[1], 1f) == 0, "balans dreapta")
        EarGain.write(1f, 1f, 1f, -100, false, ears)
        check(java.lang.Float.compare(ears[0], 1f) == 0 && java.lang.Float.compare(ears[1], 0f) == 0, "balans stânga")
        var cd: HiRes.Info = HiRes.read(aiff(44100, 16), 64)
        check(cd.rate == 44100 && cd.bits == 16 && !cd.hires, "aiff 44,1 kHz")
        var wide: HiRes.Info = HiRes.read(aiff(96000, 24), 64)
        check(wide.rate == 96000 && wide.bits == 24 && wide.hires, "aiff 96 kHz")
        check(HiRes.read(ByteArray(20), 20).rate == 0, "antet scurt")
        var cut: ByteArray = ByteArray(30)
        cut[0] = 'F'.code.toByte()
        cut[1] = 'O'.code.toByte()
        cut[2] = 'R'.code.toByte()
        cut[3] = 'M'.code.toByte()
        cut[12] = 'C'.code.toByte()
        cut[13] = 'O'.code.toByte()
        cut[14] = 'M'.code.toByte()
        cut[15] = 'M'.code.toByte()
        check(HiRes.read(cut, 30).rate == 0, "COMM tăiat")
        check("content://a".equals(FavKeep.key("content://a", "Piesa.mp3")), "favorită pe uri")
        check(FavKeep.distinct("content://a", "content://b"), "nume identic, fișiere diferite")
        check(!FavKeep.distinct("content://a", "content://a"), "aceeași piesă")
        var started: HeardClock.Mark = HeardClock.advance(0, 0L, 0L, 1000L, true)
        check(started.heard == 0 && started.anchor == 1000L, "pornirea fixează ancora")
        var tick: HeardClock.Mark = HeardClock.advance(started.heard, started.carry, started.anchor, 2500L, true)
        check(tick.heard == 1 && tick.carry == 500L, "de la pornire până la primul tick")
        var paused: HeardClock.Mark = HeardClock.advance(tick.heard, tick.carry, tick.anchor, 4000L, false)
        check(paused.heard == 3 && paused.anchor == 0L, "pauza închide intervalul")
        var again: HeardClock.Mark = HeardClock.advance(paused.heard, paused.carry, paused.anchor, 9000L, true)
        check(again.heard == 3 && again.anchor == 9000L, "reluarea nu numără pauza")
        var held: HeardClock.Mark = HeardClock.advance(0, 0L, 0L, 1000L, true)
        var late: HeardClock.Mark = HeardClock.advance(held.heard, held.carry, held.anchor, 1000L + 90000L, true)
        check(late.heard == 90 && late.carry == 0L && late.anchor == 91000L, "tick întârziat numără tot intervalul")
        check(OpenKind.dsd("album/piesa.dsf") && !OpenKind.dsd("Roxana.mp3"), "dsd doar după nume")
        check(OpenKind.mqa("piesa.flac") && !OpenKind.mqa("piesa.mp3"), "mqa doar pe flac sau wav")
        check("en".equals(LangHold.keep("en", "ro")) && "ro".equals(LangHold.keep("", "ro")), "limba rămâne")
        var full: String = "Accesul la microfon a fost refuzat. Muzica poate fi redată în continuare. Vizualizatorul are nevoie de acces la microfon."
        var english: String = "Microphone access was denied. Music can still play. The visualizer needs microphone access."
        check("".equals(WaveHint.pick(true, false, "Niciun sunet", full, full)), "vizualizator cu sunet")
        check("Niciun sunet".equals(WaveHint.pick(false, false, "Niciun sunet", full, full)), "fără sunet")
        check(full.equals(WaveHint.pick(false, true, "Niciun sunet", full, "scurt")), "permisiune fără piesă")
        check(full.equals(WaveHint.pick(true, true, "Niciun sunet", full, full)), "piesă pornită, microfon refuzat")
        check(english.equals(WaveHint.pick(true, true, "No sound", english, english)), "piesă pornită, mesaj englez")
        var start: Long = 5000000L
        var end: Long = SleepClock.until(start, 15)
        check(end == start + 15L * 60000L, "termen pe ceasul real")
        check(SleepClock.minutesLeft(end, start + 30000L) == 15, "numărătoarea nu ține de ora sistemului")
        check(!SleepClock.due(end, start + 14L * 60000L) && SleepClock.due(end, end), "sfârșitul")
        check(java.lang.Float.compare(SleepClock.gain(end, end - 10000L, true), 0.5f) == 0, "estompare")
        check(java.lang.Float.compare(SleepClock.gain(end, end - 30000L, true), 1.0f) == 0, "înainte de estompare")
        check(!SleepClock.fading(end, start, false) && SleepClock.until(start, 0) == 0L, "oprit")
        var many: Array<String> = PickList.merge(arrayOf("a", "b"), "b", arrayOf("c", "a"))
        check(many.size == 3 && "a".equals(many[0]) && "b".equals(many[1]) && "c".equals(many[2]), "toate piesele alese")
        var one: Array<String> = PickList.merge(null, "doar", null)
        check(one.size == 1 && "doar".equals(one[0]), "o singură piesă")
        check(QueueStep.after(0, 2, 0) == 1, "după prima piesă urmează a doua")
        check(QueueStep.after(1, 2, 0) == -1, "ultima piesă oprește lista")
        check(QueueStep.after(1, 2, 1) == 0, "repetarea listei o ia de la capăt")
        check(QueueStep.after(0, 2, 2) == 1, "lista cu mai multe piese nu reia aceeași")
        check(QueueStep.after(0, 1, 2) == 0, "o singură piesă se reia")
        check(QueueStep.skip(0, 3, 1) == 1, "înainte trece la a doua")
        check(QueueStep.skip(0, 3, -1) == 2, "înapoi de la prima trece la ultima")
        check(QueueStep.skip(1, 3, -1) == 0, "înapoi trece la piesa dinainte")
        check(!SongName.file("content://a").equals(SongName.file("content://b")), "piesele diferite au fișiere diferite")
        check(".mp3".equals(SongName.ext("Album/Piesa.mp3")), "păstrează terminația")
        check(MixGate.start(5000, 6000), "amestecul începe în fereastră")
        check(!MixGate.start(9000, 6000), "amestecul așteaptă finalul")
        check(MixGate.next(0, 2, 0) == 1, "amestecul trece la piesa următoare")
        check(MixGate.next(1, 2, 0) == -1, "ultima piesă nu are ce amesteca")
        check(MixGate.next(1, 2, 1) == 0, "lista repetată se amestecă de la capăt")
        check(MixGate.next(0, 1, 0) == -1, "o singură piesă fără repetare se termină")
        check(MixGate.next(0, 1, 1) == 0, "o singură piesă repetată se amestecă în ea")
        mainThreadReads()
        pinBeforeSound()
        println("redare ok")
    }
    @JvmStatic private fun aiff(rate: Int, bits: Int): ByteArray {
        var head: ByteArray = ByteArray(64)
        head[0] = 'F'.code.toByte()
        head[1] = 'O'.code.toByte()
        head[2] = 'R'.code.toByte()
        head[3] = 'M'.code.toByte()
        head[8] = 'A'.code.toByte()
        head[9] = 'I'.code.toByte()
        head[10] = 'F'.code.toByte()
        head[11] = 'F'.code.toByte()
        head[12] = 'C'.code.toByte()
        head[13] = 'O'.code.toByte()
        head[14] = 'M'.code.toByte()
        head[15] = 'M'.code.toByte()
        head[19] = (18).toByte()
        head[21] = (2).toByte()
        head[26] = (((((bits shr 8)) and 0xff))).toByte()
        head[27] = (((bits and 0xff))).toByte()
        var highest: Int = 0
        var probe: Int = rate
        while (probe > 1) {
            probe = (probe shr 1)
            highest++
        }
        var biased: Int = highest + 16383
        head[28] = (((((biased shr 8)) and 0xff))).toByte()
        head[29] = (((biased and 0xff))).toByte()
        var mantissa: Long = (((rate).toLong()) shl (63 - highest))
        for (i in 0 until 8) {
            head[30 + i] = (((((mantissa shr (56 - i * 8))) and (0xff).toLong()))).toByte()
        }
        return head
    }
    // Funcțiile apelate din interfață nu au voie să deschidă fișierul piesei pe firul principal
    // (piesele din Google Drive sau de pe card SD pot bloca ecranul secunde întregi).
    @JvmStatic private fun mainThreadReads() {
        var file: java.io.File = java.io.File("src/main/kotlin/app/halovyn/visualizer/PlaybackService.kt")
        if (!file.exists()) {
            file = java.io.File("app/src/main/kotlin/app/halovyn/visualizer/PlaybackService.kt")
        }
        check(file.exists(), "sursa PlaybackService")
        var code: String = file.readText()
        for (name in arrayOf("fun flacGenre()", "fun readHiRes()", "private fun skipBroken()")) {
            var at: Int = code.indexOf(name)
            check(at >= 0, "lipsește " + name)
            var end: Int = code.indexOf("\n    }\n", at)
            check(end > at, "sfârșit " + name)
            var body: String = code.substring(at, end)
            var thread: Int = body.indexOf("Thread(")
            var direct: String = if (thread < 0) body else body.substring(0, thread)
            check(!direct.contains("openFileDescriptor") && !direct.contains("AacProbe.likely") && !direct.contains("readTags("), name + " citește fișierul pe firul principal")
        }
    }
    // Android 17 (API 37) refuză fără eroare sunetul și focusul audio cerute din fundal dacă serviciul nu e
    // deja în prim-plan: în fiecare funcție care pornește sunetul, prim-planul se cere înaintea lor.
    @JvmStatic private fun pinBeforeSound() {
        var file: java.io.File = java.io.File("src/main/kotlin/app/halovyn/visualizer/PlaybackService.kt")
        if (!file.exists()) {
            file = java.io.File("app/src/main/kotlin/app/halovyn/visualizer/PlaybackService.kt")
        }
        check(file.exists(), "sursa PlaybackService")
        var code: String = file.readText()
        val starts = arrayOf(
            arrayOf("private fun startPlayer()", "this.line!!.play()"),
            arrayOf("private fun startPlayer()", "this.player!!.start()"),
            arrayOf("private fun resumeDsd()", "this.dsd!!.resume()"),
            arrayOf("private fun resumeAac()", "this.aac!!.resume()"),
            arrayOf("private fun openLine()", "this.line!!.sync(")
        )
        for (pair in starts) {
            var at: Int = code.indexOf(pair[0])
            check(at >= 0, "lipsește " + pair[0])
            // Până la următoarea funcție a serviciului: corpul poate avea obiecte ascultătoare cu acolade proprii.
            var end: Int = code.indexOf("\n    private fun ", at + 1)
            check(end > at, "sfârșit " + pair[0])
            var body: String = code.substring(at, end)
            var sound: Int = body.indexOf(pair[1])
            check(sound >= 0, pair[0] + " nu mai conține " + pair[1])
            var pin: Int = body.lastIndexOf("this.pinBeforeSound()", sound)
            check(pin >= 0, pair[0] + ": prim-planul trebuie cerut înainte de " + pair[1])
            var focus: Int = body.lastIndexOf("this.askFocus()", sound)
            check(focus < 0 || focus > pin, pair[0] + ": focusul se cere înaintea prim-planului")
        }
        var open: Int = code.indexOf("    fun playIndex(")
        check(open >= 0, "lipsește playIndex")
        var openEnd: Int = code.indexOf("var open: Thread = Thread(", open)
        check(openEnd > open && code.substring(open, openEnd).contains("this.pinBeforeSound()"), "playIndex cere prim-planul înainte de deschidere")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
