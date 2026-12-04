package app.halovyn.visualizer

import java.util.Locale

object AtmosName {
    @JvmStatic fun hit(name: String?): Boolean {
        if (name == null || name.isEmpty()) {
            return false
        }
        var lower: String = name.lowercase(Locale.ROOT)
        return lower.contains("dolby") || lower.contains("atmos")
    }
}
