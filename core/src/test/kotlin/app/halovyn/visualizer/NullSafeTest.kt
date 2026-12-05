package app.halovyn.visualizer

object NullSafeTest {
    @JvmStatic fun main(args: Array<String>) {
        check(LangHold.keep(null, null).isEmpty() && LangHold.keep(null, "ro").equals("ro") && LangHold.keep("", "ro").equals("ro") && LangHold.keep("en", null).equals("en"), "limba")
        var memory: UiMemory = UiMemory.unpack(null)
        check(memory.tab == 0 && memory.page.isEmpty() && memory.search.isEmpty(), "memorie goala")
        var blank: UiMemory = UiMemory(-3, null, null)
        check(blank.tab == 0 && blank.page.isEmpty() && blank.search.isEmpty() && blank.pack().equals("0\n\n"), "memorie nula")
        check(UiMemory.unpack("2\nqueue\ncaut").search.equals("caut"), "memorie citita")
        var off: SessionState = SessionState.read(null)
        check(!off.mono && off === SessionState.read(null), "sesiune nula")
        var silent: HiRes.Info = HiRes.read(null, 64)
        check(silent.rate == 0 && silent.bits == 0 && !silent.hires, "hires nul")
        check(HiRes.read(ByteArray(8), 64).rate == 0, "hires scurt")
        var quiet: SoundMath.Reading = SoundMath.read(null, 44100)
        check(quiet.db == -90 && quiet.hz == 0, "spectru nul")
        var thirds: IntArray = SoundMath.thirds(null)
        check(thirds.size == 3 && thirds[0] == 0 && thirds[1] == 0 && thirds[2] == 0, "benzi nule")
        check(ErrorText.of(null).isEmpty() && ErrorText.code(null).equals("open"), "eroare nula")
        check(ErrorText.code(SecurityException()).equals("gone") && ErrorText.of(IllegalStateException()).startsWith("IllegalStateException"), "eroare citita")
        check(FormCheck.why(null, FormCheck.PHRASE, true) == FormCheck.MARK && FormCheck.phrase(null) == null && FormCheck.list(null) == null, "formular nul")
        check(FormCheck.why("  ", FormCheck.PHRASE, false) == FormCheck.EMPTY && FormCheck.phrase("pauza").equals("pauza"), "formular gol")
        check(NameEnd.show(null, null, true).isEmpty() && NameEnd.ext(null).isEmpty() && NameEnd.show("Piesa", "flac", true).equals("Piesa · flac"), "nume nul")
        check(WaveHint.pick(false, false, null, null, null).isEmpty() && WaveHint.pick(true, true, null, null, null).isEmpty() && WaveHint.pick(false, true, "a", "b", "c").equals("b"), "hint nul")
        var rows: IntArray = QueueFilter.visible(0, -1, null, null, null, false, false, true)
        check(rows.size == 0, "lista nula")
        var pinned: IntArray = QueueFilter.visible(2, 0, null, arrayOf<String?>(null, "Jazz"), "jazz", false, false, true, false, false, false, true, true)
        check(pinned.size == 2 && pinned[0] == 1 && pinned[1] == 0, "nume lipsa")
        check(GenreRead.word(null).isEmpty() && GenreRead.fromFlac(null, 20).isEmpty() && GenreRead.word("Jazz nocturn").equals("jazz"), "gen nul")
        check(CodecFit.of(null) == CodecFit.UNKNOWN && CodecFit.of("a.dsf") == CodecFit.DSD, "codec nul")
        check(TextFind.has(null, null) && !TextFind.has(null, "a") && TextFind.fold(null).isEmpty() && TextFind.fold("Țară").equals("Tara"), "cautare nula")
        ChannelMix.write(0.2f, 0.8f, true, null)
        var ears: FloatArray = ChannelMix.pair(0.2f, 0.8f, false)
        check(ears.size == 2, "mix nul")
        System.out.println("nul ok")
    }
    @JvmStatic private fun check(ok: Boolean, name: String) {
        if (!ok) {
            throw AssertionError(name)
        }
    }
}
