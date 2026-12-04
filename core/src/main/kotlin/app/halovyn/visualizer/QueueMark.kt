package app.halovyn.visualizer

object QueueMark {
    @JvmStatic fun mix(mark: Long, value: Int): Long {
        return ((mark xor (value).toLong())) * 1099511628211L
    }
    @JvmStatic fun start(count: Int, index: Int, favOnly: Boolean, query: String?): Long {
        var mark: Long = 1469598103934665603L
        mark = mix(mark, count)
        mark = mix(mark, index)
        mark = mix(mark, if (favOnly) 1 else 0)
        return mix(mark, if (query == null) 0 else query.hashCode())
    }
}
