package app.halovyn.visualizer

import java.util.ArrayList

object PickList {
    @JvmStatic fun merge(clip: Array<String>?, data: String?, extra: Array<String>?): Array<String> {
        var out: ArrayList<String> = ArrayList()
        add(out, clip)
        add(out, data)
        add(out, extra)
        return out.toArray(arrayOfNulls<String>(0))
    }
    @JvmStatic private fun add(out: ArrayList<String>, items: Array<String>?) {
        if (items == null) {
            return
        }
        for (item in items) {
            add(out, item)
        }
    }
    @JvmStatic private fun add(out: ArrayList<String>, item: String?) {
        if (item == null || item.isEmpty()) {
            return
        }
        for (i in 0 until out.size) {
            if (item.equals(out.get(i))) {
                return
            }
        }
        out.add(item)
    }
}
