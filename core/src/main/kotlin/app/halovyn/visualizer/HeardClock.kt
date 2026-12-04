package app.halovyn.visualizer

object HeardClock {

    class Mark {
        constructor(heard: Int, carry: Long, anchor: Long) {
            this.heard = heard
            this.carry = carry
            this.anchor = anchor
        }
        val heard: Int
        val carry: Long
        val anchor: Long
    }
    @JvmStatic fun advance(heard: Int, carry: Long, anchor: Long, now: Long, playing: Boolean): Mark {
        if (!playing) {
            if (anchor == 0L) {
                return Mark(heard, carry, 0L)
            }
            var closed: Mark = add(heard, carry, now - anchor)
            return Mark(closed.heard, closed.carry, 0L)
        }
        if (anchor == 0L) {
            return Mark(heard, carry, now)
        }
        var next: Mark = add(heard, carry, now - anchor)
        return Mark(next.heard, next.carry, now)
    }
    @JvmStatic private fun add(heardIn: Int, carryIn: Long, delta: Long): Mark {
        var heard = heardIn
        var carry = carryIn
        if (delta <= 0L) {
            return Mark(heard, carry, 0L)
        }
        carry += delta
        var gained: Int = ((carry / 1000L)).toInt()
        if (gained > 0) {
            carry -= (gained).toLong() * 1000L
            heard += gained
        }
        return Mark(heard, carry, 0L)
    }
}
