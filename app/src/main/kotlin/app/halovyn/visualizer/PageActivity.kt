package app.halovyn.visualizer

class PageActivity : MainActivity() {
    override fun isPage(): Boolean {
        return true
    }
    override fun ownsPlayback(): Boolean {
        return false
    }
    override fun finish() {
        super.finish()
        slide(false)
    }
}
