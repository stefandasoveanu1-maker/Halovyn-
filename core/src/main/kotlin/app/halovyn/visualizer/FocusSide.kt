package app.halovyn.visualizer

/**
 * Vecinii unui buton pentru săgețile ← / → de pe tastatură.
 *
 * Android are doar nextFocusLeft / nextFocusRight, care înseamnă mereu stânga / dreapta pe ecran.
 * În limbile scrise de la dreapta la stânga (arabă, persană, ebraică, urdu) rândurile de butoane
 * sunt oglindite: butonul „dinainte” stă în dreapta, iar cel „de după” în stânga. Aici alegem
 * vecinul corect după direcția textului, ca săgeata să ducă mereu la butonul văzut în partea aceea.
 */
object FocusSide {
    /** Butonul la care duce săgeata ←: cel dinainte (LTR) sau cel de după (RTL). */
    @JvmStatic fun left(before: Int, after: Int, rtl: Boolean): Int {
        return if (rtl) after else before
    }
    /** Butonul la care duce săgeata →: cel de după (LTR) sau cel dinainte (RTL). */
    @JvmStatic fun right(before: Int, after: Int, rtl: Boolean): Int {
        return if (rtl) before else after
    }
}
