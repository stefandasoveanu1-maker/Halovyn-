package app.halovyn.visualizer

import java.io.FileNotFoundException

object ErrorText {
    @JvmStatic fun of(error: Throwable?): String {
        if (error == null) {
            return ""
        }
        var type: String = error.javaClass.simpleName
        var message: String? = error.message
        if (message == null) {
            return type
        }
        message = message.replace('\n', ' ').replace('\t', ' ').trim()
        if (message.isEmpty()) {
            return type
        }
        if (message.length > 80) {
            message = message.substring(0, 80)
        }
        return type + ": " + message
    }
    @JvmStatic fun code(error: Throwable?): String {
        if (error == null) {
            return "open"
        }
        if (error is SecurityException || error is FileNotFoundException) {
            return "gone"
        }
        if (error is IllegalStateException) {
            return "start"
        }
        return "open"
    }
}
