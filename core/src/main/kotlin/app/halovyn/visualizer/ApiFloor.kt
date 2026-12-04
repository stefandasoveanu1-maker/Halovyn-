package app.halovyn.visualizer

object ApiFloor {
    const val MIN = 24
    const val VIBRATE_EFFECT = 26
    const val NOTIFY_CHANNEL = 26
    const val READ_MEDIA_AUDIO = 33
    const val POST_NOTIFICATIONS = 33
    const val RECEIVER_FLAG = 33
    @JvmStatic fun atLeast(sdk: Int, floor: Int): Boolean {
        return sdk >= floor
    }
    @JvmStatic fun vibrateOneShot(sdk: Int): Boolean {
        return atLeast(sdk, VIBRATE_EFFECT)
    }
    @JvmStatic fun notifyChannel(sdk: Int): Boolean {
        return atLeast(sdk, NOTIFY_CHANNEL)
    }
    @JvmStatic fun readAudio(sdk: Int): Boolean {
        return atLeast(sdk, READ_MEDIA_AUDIO)
    }
    @JvmStatic fun askNotifications(sdk: Int): Boolean {
        return atLeast(sdk, POST_NOTIFICATIONS)
    }
    @JvmStatic fun receiverFlag(sdk: Int): Boolean {
        return atLeast(sdk, RECEIVER_FLAG)
    }
}
