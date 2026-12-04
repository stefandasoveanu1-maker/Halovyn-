package app.halovyn.visualizer

object TalkCheck {
    const val NAME = "name"
    const val ROLE = "role"
    const val STATE = "state"
    const val ORDER = "order"
    @JvmStatic fun named(label: String?): Boolean {
        return label != null && !label.trim().isEmpty()
    }
    @JvmStatic fun itemName(name: String, generic: String): Boolean {
        return named(name) && !name.equals(generic)
    }
    @JvmStatic fun selected(spoken: String, bare: String): Boolean {
        return named(spoken) && named(bare) && spoken.startsWith(bare) && spoken.length > bare.length
    }
    @JvmStatic fun inOrder(covered: Boolean): Boolean {
        return !covered
    }
}
