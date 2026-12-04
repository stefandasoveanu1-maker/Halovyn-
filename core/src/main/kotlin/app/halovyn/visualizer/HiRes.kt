package app.halovyn.visualizer

object HiRes {

    class Info {
        constructor(rate: Int, bits: Int) {
            this.rate = Math.max(0, rate)
            this.bits = Math.max(0, bits)
            this.hires = this.rate >= 88200 || this.bits >= 24
        }
        val rate: Int
        val bits: Int
        val hires: Boolean
    }
    @JvmStatic fun read(head: ByteArray?, length: Int): Info {
        if (head == null || length < 16) {
            return Info(0, 0)
        }
        var n: Int = Math.min(length, head.size)
        if ((head[0]).toInt() == ('f').code && (head[1]).toInt() == ('L').code && (head[2]).toInt() == ('a').code && (head[3]).toInt() == ('C').code) {
            return flac(head!!, n)
        }
        if ((head[0]).toInt() == ('R').code && (head[1]).toInt() == ('I').code && (head[2]).toInt() == ('F').code && (head[3]).toInt() == ('F').code) {
            return wav(head!!, n)
        }
        if ((head[0]).toInt() == ('F').code && (head[1]).toInt() == ('O').code && (head[2]).toInt() == ('R').code && (head[3]).toInt() == ('M').code) {
            return aiff(head!!, n)
        }
        return Info(0, 0)
    }
    @JvmStatic private fun wav(head: ByteArray, n: Int): Info {
        var i: Int = 12
        while (i + 24 < n) {
            if ((head[i]).toInt() != ('f').code || (head[i + 1]).toInt() != ('m').code || (head[i + 2]).toInt() != ('t').code || (head[i + 3]).toInt() != (' ').code) {
                continue
            }
            var rate: Int = le(head, i + 12)
            var bits: Int = if (n > i + 22) ((((head[i + 22]).toInt() and 0xff)) or (((((head[i + 23]).toInt() and 0xff)) shl 8))) else 0
            return Info(rate, bits)
            i++
        }
        return Info(0, 0)
    }
    @JvmStatic private fun flac(head: ByteArray, n: Int): Info {
        if (n < 22 || (((head[4]).toInt() and 0x7f)) != 0) {
            return Info(0, 0)
        }
        var rate: Int = (((((((head[18]).toInt() and 0xff)) shl 12)) or (((((head[19]).toInt() and 0xff)) shl 4))) or (((((head[20]).toInt() and 0xf0)) shr 4)))
        var bits: Int = (((((((head[20]).toInt() and 0x01)) shl 4)) or (((((head[21]).toInt() and 0xf0)) shr 4)))) + 1
        return Info(rate, bits)
    }
    @JvmStatic private fun aiff(head: ByteArray, n: Int): Info {
        var i: Int = 12
        while (i + 8 <= n) {
            var size: Int = be(head, i + 4)
            if (size < 0) {
                return Info(0, 0)
            }
            var data: Int = i + 8
            var comm: Boolean = (head[i]).toInt() == ('C').code && (head[i + 1]).toInt() == ('O').code && (head[i + 2]).toInt() == ('M').code && (head[i + 3]).toInt() == ('M').code
            if (comm) {
                if (data + 18 > n) {
                    return Info(0, 0)
                }
                var bits: Int = ((((((head[data + 6]).toInt() and 0xff)) shl 8)) or (((head[data + 7]).toInt() and 0xff)))
                var rate: Int = extended(head, data + 8)
                return Info(rate, bits)
            }
            var next: Long = (data).toLong() + (size).toLong() + (((size and 1))).toLong()
            if (next <= (i).toLong() || next > (n).toLong()) {
                return Info(0, 0)
            }
            i = (next).toInt()
        }
        return Info(0, 0)
    }
    @JvmStatic private fun be(head: ByteArray, at: Int): Int {
        if (at < 0 || at + 4 > head.size) {
            return -1
        }
        return ((((((((head[at]).toInt() and 0xff)) shl 24)) or (((((head[at + 1]).toInt() and 0xff)) shl 16))) or (((((head[at + 2]).toInt() and 0xff)) shl 8))) or (((head[at + 3]).toInt() and 0xff)))
    }
    @JvmStatic private fun le(head: ByteArray, at: Int): Int {
        return ((((((head[at]).toInt() and 0xff)) or (((((head[at + 1]).toInt() and 0xff)) shl 8))) or (((((head[at + 2]).toInt() and 0xff)) shl 16))) or (((((head[at + 3]).toInt() and 0xff)) shl 24)))
    }
    @JvmStatic private fun extended(head: ByteArray?, at: Int): Int {
        if (head == null || at < 0 || at + 10 > head.size) {
            return 0
        }
        var exp: Int = ((((((head[at]).toInt() and 0xff)) shl 8)) or (((head[at + 1]).toInt() and 0xff)))
        var unbiased: Int = ((exp and 0x7fff)) - 16383
        if (((exp and 0x7fff)) == 0 || unbiased < -63 || unbiased > 63) {
            return 0
        }
        var mantissa: Long = (0).toLong()
        for (i in 0 until 8) {
            mantissa = (((mantissa shl 8)) or (((head[at + 2 + i]).toLong() and 0xffL)))
        }
        var shift: Int = unbiased - 63
        if (shift >= 0) {
            return if (shift > 16) 0 else (((mantissa shl shift))).toInt()
        }
        return (((mantissa ushr -shift))).toInt()
    }
}
