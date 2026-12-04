package app.halovyn.visualizer

object Voice {
    @JvmStatic fun label(name: String?): String {
        return if (name == null) "" else name.trim()
    }
    @JvmStatic fun stateApart(name: String, state: String): Boolean {
        var label: String = label(name)
        var value: String = label(state)
        return !label.isEmpty() && !value.isEmpty() && !label.equals(value) && !label.endsWith(value)
    }
    @JvmStatic fun hintApart(name: String, hint: String): Boolean {
        var label: String = label(name)
        var help: String = label(hint)
        return !label.isEmpty() && !help.isEmpty() && !help.equals(label) && !help.startsWith(label)
    }
    @JvmStatic fun chosen(on: Boolean, state: String?): Boolean {
        var spoken: Boolean = state != null && !state.trim().isEmpty()
        return on == spoken
    }
}
