package app.halovyn.visualizer

// O copie a listei de redare predată firului de scriere. Firul principal doar copiază listele
// (o copiere de tablou, sub o milisecundă și la mii de piese); textul JSON, compararea cu ultima
// versiune scrisă și scrierea pe disc se fac pe firul de fundal. Înainte, la fiecare trecere între
// piese, firul principal construia tot JSON-ul (de două ori) și ținea permanent în memorie un șir
// cât toată lista: sacadări și memorie pierdută pe telefoanele lente pe 32 de biți cu 1-2 GB RAM.
class QueueSnap(val keys: List<String>, val names: List<String>, val index: Int, val seq: Long) {

    // Același conținut ca o versiune scrisă deja: nu mai e nevoie de o scriere.
    fun sameAs(other: QueueSnap?): Boolean {
        return other != null && index == other.index && keys == other.keys && names == other.names
    }

    // Același format pe care îl citește PlaybackService.readSavedFile: {"u":[...],"n":[...],"i":N}.
    // Numele lipsă (liste de lungimi diferite) se scriu goale; la citire se iau din adresă.
    fun json(): String {
        var size = 32
        for (key in keys) {
            size += key.length + 3
        }
        for (i in keys.indices) {
            size += (if (i < names.size) names[i].length else 0) + 3
        }
        val out = StringBuilder(size)
        out.append("{\"u\":[")
        for (i in keys.indices) {
            if (i > 0) {
                out.append(',')
            }
            quote(out, keys[i])
        }
        out.append("],\"n\":[")
        for (i in keys.indices) {
            if (i > 0) {
                out.append(',')
            }
            quote(out, if (i < names.size) names[i] else "")
        }
        out.append("],\"i\":").append(index).append('}')
        return out.toString()
    }

    companion object {
        // Ce se află deja în queue.json, exact cum l-ar scrie json(): numele lipsă devin goale,
        // iar cele în plus (fără adresă) nu se scriu. Cu ea, lista citită la pornire nu mai e
        // rescrisă identic pe disc la fiecare deschidere a aplicației; o scriere se face doar
        // dacă lista, poziția sau numele completate între timp diferă de fișier.
        @JvmStatic fun onDisk(keys: List<String>, names: List<String>, index: Int): QueueSnap {
            val full = ArrayList<String>(keys.size)
            for (i in keys.indices) {
                full.add(if (i < names.size) names[i] else "")
            }
            return QueueSnap(ArrayList(keys), full, index, 0L)
        }

        @JvmStatic fun quote(out: StringBuilder, text: String) {
            out.append('"')
            for (c in text) {
                when {
                    c == '"' -> out.append("\\\"")
                    c == '\\' -> out.append("\\\\")
                    c == '\n' -> out.append("\\n")
                    c == '\r' -> out.append("\\r")
                    c == '\t' -> out.append("\\t")
                    c < ' ' || c == ' ' || c == ' ' -> {
                        out.append("\\u")
                        val hex = Integer.toHexString(c.code)
                        for (pad in hex.length until 4) {
                            out.append('0')
                        }
                        out.append(hex)
                    }
                    else -> out.append(c)
                }
            }
            out.append('"')
        }
    }
}
