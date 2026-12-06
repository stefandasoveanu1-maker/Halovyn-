package app.halovyn.visualizer

import java.nio.ByteBuffer
import java.nio.ByteOrder

object NativeCore {
    private val LIVE: Boolean
    private val HEARD = LongArray(3)
    private val PULSE = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder())
    init {
        var ok: Boolean = false
        try {
            System.loadLibrary("halovyn")
            ok = true
        } catch (ignored: Throwable) {
        }
        LIVE = ok
    }
    /** Încarcă biblioteca (inițializarea obiectului) și spune dacă e disponibilă. */
    @JvmStatic fun ready(): Boolean {
        return LIVE
    }
    @JvmStatic fun after(index: Int, count: Int, repeat: Int): Int {
        if (!LIVE) {
            return QueueStep.after(index, count, repeat)
        }
        try {
            return afterNative(index, count, repeat)
        } catch (ignored: Throwable) {
            return QueueStep.after(index, count, repeat)
        }
    }
    @JvmStatic fun skip(index: Int, count: Int, direction: Int): Int {
        if (!LIVE) {
            return QueueStep.skip(index, count, direction)
        }
        try {
            return skipNative(index, count, direction)
        } catch (ignored: Throwable) {
            return QueueStep.skip(index, count, direction)
        }
    }
    @JvmStatic fun mixStart(left: Int, window: Int): Boolean {
        if (!LIVE) {
            return MixGate.start(left, window)
        }
        try {
            return mixStartNative(left, window)
        } catch (ignored: Throwable) {
            return MixGate.start(left, window)
        }
    }
    @JvmStatic fun mixNext(index: Int, count: Int, repeat: Int): Int {
        if (!LIVE) {
            return MixGate.next(index, count, repeat)
        }
        try {
            return mixNextNative(index, count, repeat)
        } catch (ignored: Throwable) {
            return MixGate.next(index, count, repeat)
        }
    }
    @JvmStatic fun until(now: Long, minutes: Int): Long {
        if (!LIVE) {
            return SleepClock.until(now, minutes)
        }
        try {
            return untilNative(now, minutes)
        } catch (ignored: Throwable) {
            return SleepClock.until(now, minutes)
        }
    }
    @JvmStatic fun due(until: Long, now: Long): Boolean {
        if (!LIVE) {
            return SleepClock.due(until, now)
        }
        try {
            return dueNative(until, now)
        } catch (ignored: Throwable) {
            return SleepClock.due(until, now)
        }
    }
    @JvmStatic fun fading(until: Long, now: Long, quiet: Boolean): Boolean {
        if (!LIVE) {
            return SleepClock.fading(until, now, quiet)
        }
        try {
            return fadingNative(until, now, quiet)
        } catch (ignored: Throwable) {
            return SleepClock.fading(until, now, quiet)
        }
    }
    @JvmStatic fun gain(until: Long, now: Long, quiet: Boolean): Float {
        if (!LIVE) {
            return SleepClock.gain(until, now, quiet)
        }
        try {
            return gainNative(until, now, quiet)
        } catch (ignored: Throwable) {
            return SleepClock.gain(until, now, quiet)
        }
    }
    @JvmStatic fun minutesLeft(until: Long, now: Long): Int {
        if (!LIVE) {
            return SleepClock.minutesLeft(until, now)
        }
        try {
            return minutesLeftNative(until, now)
        } catch (ignored: Throwable) {
            return SleepClock.minutesLeft(until, now)
        }
    }

    class Pulse {
        constructor(mark: HeardClock.Mark, fading: Boolean, due: Boolean, gain: Float) {
            this.mark = mark
            this.fading = fading
            this.due = due
            this.gain = gain
        }
        val mark: HeardClock.Mark
        val fading: Boolean
        val due: Boolean
        val gain: Float
    }
    @JvmStatic fun pulse(heard: Int, carry: Long, anchor: Long, now: Long, playing: Boolean, until: Long, quiet: Boolean): Pulse {
        if (LIVE) {
            try {
                if (pulseNative(PULSE, heard, carry, anchor, now, playing, until, quiet)) {
                    PULSE.position(0)
                    var heardNow: Int = PULSE.getInt()
                    PULSE.getInt()
                    var carryNow: Long = PULSE.getLong()
                    var anchorNow: Long = PULSE.getLong()
                    var flags: Int = PULSE.getInt()
                    var gainNow: Float = PULSE.getFloat()
                    return Pulse(HeardClock.Mark(heardNow, carryNow, anchorNow), ((flags and 1)) != 0, ((flags and 2)) != 0, gainNow)
                }
            } catch (ignored: Throwable) {
            }
        }
        return Pulse(HeardClock.advance(heard, carry, anchor, now, playing), SleepClock.fading(until, now, quiet), SleepClock.due(until, now), SleepClock.gain(until, now, quiet))
    }
    @JvmStatic fun heard(heard: Int, carry: Long, anchor: Long, now: Long, playing: Boolean): HeardClock.Mark {
        if (!LIVE) {
            return HeardClock.advance(heard, carry, anchor, now, playing)
        }
        try {
            heardNative(heard, carry, anchor, now, playing, HEARD)
            return HeardClock.Mark((HEARD[0]).toInt(), HEARD[1], HEARD[2])
        } catch (ignored: Throwable) {
            return HeardClock.advance(heard, carry, anchor, now, playing)
        }
    }
    @JvmStatic external fun afterNative(index: Int, count: Int, repeat: Int): Int
    @JvmStatic external fun skipNative(index: Int, count: Int, direction: Int): Int
    @JvmStatic external fun mixStartNative(left: Int, window: Int): Boolean
    @JvmStatic external fun mixNextNative(index: Int, count: Int, repeat: Int): Int
    @JvmStatic external fun untilNative(now: Long, minutes: Int): Long
    @JvmStatic external fun dueNative(until: Long, now: Long): Boolean
    @JvmStatic external fun fadingNative(until: Long, now: Long, quiet: Boolean): Boolean
    @JvmStatic external fun gainNative(until: Long, now: Long, quiet: Boolean): Float
    @JvmStatic external fun minutesLeftNative(until: Long, now: Long): Int
    @JvmStatic external fun heardNative(heard: Int, carry: Long, anchor: Long, now: Long, playing: Boolean, out: LongArray)
    @JvmStatic external fun pulseNative(buf: ByteBuffer, heard: Int, carry: Long, anchor: Long, now: Long, playing: Boolean, until: Long, quiet: Boolean): Boolean
}
