package app.halovyn.visualizer

import java.util.ArrayList
import java.util.Collections

class FaultLog {

    class Item {
        constructor(code: String?, name: String?, detail: String?) {
            this.code = if (code == null || code.isEmpty()) "read" else code
            this.name = if (name == null) "" else name
            this.detail = if (detail == null) "" else detail
        }
        val code: String
        val name: String
        val detail: String
        fun line(): String {
            return if (detail.isEmpty()) (name).toString() + " · " + (code).toString() else (name).toString() + " · " + (code).toString() + " — " + (detail).toString()
        }
    }
    private val items = ArrayList<Item>()
    fun add(code: String, name: String?, detail: String?) {
        if (name == null || name.isEmpty()) {
            return
        }
        var item: Item = Item(code, name.replace('\n', ' ').replace('\t', ' '), if (detail == null) "" else detail.replace('\n', ' ').replace('\t', ' '))
        if (!items.isEmpty()) {
            var head: Item = items.get(0)
            if (head.code.equals(item.code) && head.name.equals(item.name) && head.detail.equals(item.detail)) {
                return
            }
        }
        items.add(0, item)
        while (items.size > 4) {
            items.removeAt(items.size - 1)
        }
    }
    fun items(): List<Item> {
        return Collections.unmodifiableList(items)
    }
    fun clear() {
        items.clear()
    }
    fun pack(): String {
        var out: StringBuilder = StringBuilder()
        for (i in 0 until items.size) {
            var item: Item = items.get(i)
            out.append(item.code).append('\t').append(item.name).append('\t').append(item.detail).append('\n')
        }
        return out.toString()
    }
    fun load(text: String?) {
        items.clear()
        if (text == null || text.isEmpty()) {
            return
        }
        var rows: Array<String> = (text.split("\n".toRegex())).toTypedArray()
        // Fiecare rând se consumă, chiar și cel gol de după ultimul „\n” sau unul stricat.
        // Altfel bucla nu se mai termina și serviciul de redare bloca pornirea (ANR).
        for (row in rows) {
            if (items.size >= 4) {
                break
            }
            var part: Array<String> = (row.split("\t".toRegex(), 3)).toTypedArray()
            if (part.size < 2 || part[1].isEmpty()) {
                continue
            }
            items.add(Item(part[0], part[1], if (part.size > 2) part[2] else ""))
        }
    }
}
