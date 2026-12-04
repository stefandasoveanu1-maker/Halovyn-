package app.halovyn.visualizer

class SessionState {
    private constructor(mono: Boolean, haptic: Boolean, largeTime: Boolean) {
        this.mono = mono
        this.haptic = haptic
        this.largeTime = largeTime
    }
    val mono: Boolean
    val haptic: Boolean
    val largeTime: Boolean
    fun same(other: SessionState): Boolean {
        return this === other
    }
    fun pack(): Int {
        var index: Int = 0
        if (mono) {
            index = (index or 1)
        }
        if (haptic) {
            index = (index or 2)
        }
        if (largeTime) {
            index = (index or 4)
        }
        return index
    }

    fun interface Flags {
        fun on(key: String): Boolean
    }
    companion object {
        private val ALL = arrayOfNulls<SessionState>(8)
        init {
            for (i in 0 until ALL.size) {
                ALL[i] = SessionState(((i and 1)) != 0, ((i and 2)) != 0, ((i and 4)) != 0)
            }
        }
        @JvmStatic fun read(flags: Flags?): SessionState {
            if (flags == null) {
                return ALL[0]!!
            }
            var index: Int = 0
            if (flags.on(PrefKeys.MONO)) {
                index = (index or 1)
            }
            if (flags.on(PrefKeys.HAPTIC)) {
                index = (index or 2)
            }
            if (flags.on(PrefKeys.LARGE_TIME)) {
                index = (index or 4)
            }
            return ALL[index]!!
        }
    }
}
