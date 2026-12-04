package app.halovyn.visualizer

class UiMemory {
    constructor(tab: Int, page: String?, search: String?) {
        this.tab = Math.max(0, tab)
        this.page = if (page == null) "" else page
        this.search = if (search == null) "" else search.replace('\n', ' ')
    }
    val tab: Int
    val page: String
    val search: String
    fun pack(): String {
        return (tab).toString() + "\n" + page + "\n" + search
    }
    companion object {
        @JvmStatic fun unpack(raw: String?): UiMemory {
            if (raw == null || raw.isEmpty()) {
                return UiMemory(0, "", "")
            }
            var parts: Array<String> = (raw.split("\n".toRegex(), 3)).toTypedArray()
            var tab: Int = 0
            try {
                tab = java.lang.Integer.parseInt(parts[0])
            } catch (ignored: NumberFormatException) {
                tab = 0
            }
            var page: String? = if (parts.size > 1) parts[1] else ""
            var search: String? = if (parts.size > 2) parts[2] else ""
            return UiMemory(tab, page, search)
        }
    }
}
