package app.halovyn.visualizer

object TypeScale {
    const val HEADLINE = 28
    const val TITLE = 22
    const val TITLE_SMALL = 16
    const val BODY = 16
    const val BODY_SMALL = 14
    const val LABEL = 14
    const val LABEL_SMALL = 12
    @JvmStatic fun titleSp(big: Boolean): Int {
        return if (big) HEADLINE else TITLE
    }
    @JvmStatic fun bodySp(big: Boolean): Int {
        return if (big) BODY else BODY_SMALL
    }
}
