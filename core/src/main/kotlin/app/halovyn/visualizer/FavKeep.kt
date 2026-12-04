package app.halovyn.visualizer

object FavKeep {
    @JvmStatic fun key(uri: String?, name: String?): String {
        if (uri != null && !uri.isEmpty()) {
            return uri!!
        }
        return if (name == null) "" else name
    }
    @JvmStatic fun distinct(uriA: String?, uriB: String?): Boolean {
        return uriA != null && uriB != null && !uriA.isEmpty() && !uriA.equals(uriB)
    }
}
