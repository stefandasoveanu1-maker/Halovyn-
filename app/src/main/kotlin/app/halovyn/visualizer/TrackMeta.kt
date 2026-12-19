package app.halovyn.visualizer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

/**
 * Cache-ul cu durata, albumul și numărul pieselor (files/track-meta.txt, vezi TrackFacts), folosit la
 * ordonarea Listei după album, după durată sau după dată. Toate funcțiile citesc fișiere, deci se cheamă DOAR pe
 * firul de fundal al serviciului (metaWork), niciodată pe firul principal.
 *
 * Pe telefoanele reale MediaMetadataRetriever poate arunca orice (IllegalArgumentException,
 * SecurityException după o permisiune pierdută, RuntimeException la fișiere stricate sau la
 * decodoarele unor producători): fiecare piesă se citește separat, iar una ilizibilă rămâne doar
 * fără informații. Piesele de pe Google Drive și alte servicii din rețea se sar, ca citirea să nu
 * descarce fișiere întregi.
 */
object TrackMeta {
    private fun file(context: Context): File {
        return File(context.getFilesDir(), TrackFacts.FILE)
    }

    fun load(context: Context): LinkedHashMap<String, TrackFacts.Facts> {
        try {
            val f = file(context)
            if (!f.isFile() || f.length() <= 0L || f.length() > TrackFacts.MAX_BYTES) {
                return LinkedHashMap()
            }
            return TrackFacts.parse(String(f.readBytes(), java.nio.charset.StandardCharsets.UTF_8))
        } catch (ignored: Exception) {
            return LinkedHashMap()
        } catch (ignored: OutOfMemoryError) {
            return LinkedHashMap()
        }
    }

    fun save(context: Context, map: LinkedHashMap<String, TrackFacts.Facts>) {
        TrackFacts.trim(map)
        val f = file(context)
        val tmp = File(f.getPath() + ".tmp")
        try {
            val raw = TrackFacts.write(map).toByteArray(java.nio.charset.StandardCharsets.UTF_8)
            java.io.FileOutputStream(tmp, false).use { out ->
                out.write(raw)
                try {
                    out.getFD().sync()
                } catch (ignored: Exception) {
                }
            }
            if (!tmp.renameTo(f)) {
                java.io.FileOutputStream(f, false).use { out -> out.write(raw) }
                tmp.delete()
            }
        } catch (ignored: Exception) {
            tmp.delete()
        } catch (ignored: OutOfMemoryError) {
            tmp.delete()
        }
    }

    /** Piesele din rețea (Google Drive, alte servicii de documente) nu se citesc: s-ar descărca întregi. */
    fun local(uri: Uri?): Boolean {
        if (uri == null) {
            return false
        }
        val scheme = uri.getScheme()
        if ("file".equals(scheme, ignoreCase = true)) {
            return true
        }
        if (!"content".equals(scheme, ignoreCase = true)) {
            return false
        }
        val authority = uri.getAuthority() ?: return false
        return !authority.contains("google.android.apps.docs") && !authority.contains("dropbox") && !authority.contains("onedrive") && !authority.contains("microsoft.skydrive")
    }

    /**
     * Data la care fișierul a ajuns pe telefon, în ms (0 dacă nu se știe). Nu deschide fișierul: o
     * singură interogare a furnizorului (MediaStore: data adăugării, altfel data schimbării; document
     * ales cu „Încarcă o piesă” sau dintr-un dosar: data documentului; file://: data fișierului).
     * Furnizorii unor producători aruncă la coloane necunoscute sau după o permisiune pierdută, deci
     * orice excepție înseamnă doar „fără dată”.
     */
    fun date(context: Context, uri: Uri): Long {
        if (!local(uri)) {
            return 0L
        }
        try {
            if ("file".equals(uri.getScheme(), ignoreCase = true)) {
                val path = uri.getPath() ?: return 0L
                val at = File(path).lastModified()
                return if (at > 0L) at else 0L
            }
            val document = try {
                DocumentsContract.isDocumentUri(context, uri)
            } catch (ignored: Exception) {
                false
            }
            if (document) {
                return column(context, uri, DocumentsContract.Document.COLUMN_LAST_MODIFIED, 1L)
            }
            if (MediaStore.AUTHORITY.equals(uri.getAuthority())) {
                val added = column(context, uri, MediaStore.MediaColumns.DATE_ADDED, 1000L)
                return if (added > 0L) added else column(context, uri, MediaStore.MediaColumns.DATE_MODIFIED, 1000L)
            }
        } catch (ignored: Exception) {
        } catch (ignored: OutOfMemoryError) {
        }
        return 0L
    }

    private fun column(context: Context, uri: Uri, name: String, scale: Long): Long {
        try {
            context.getContentResolver().query(uri, arrayOf(name), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst() && cursor.getColumnCount() > 0 && !cursor.isNull(0)) {
                    val value = cursor.getLong(0)
                    // Valorile de după anul 2200 sunt greșite (unele telefoane scriu ms în loc de secunde).
                    if (value > 0L && value < 7258118400000L / scale) {
                        return value * scale
                    }
                }
            }
        } catch (ignored: Exception) {
        }
        return 0L
    }

    /** Citește o piesă; întoarce întotdeauna un rezultat (gol dacă fișierul nu se poate citi). */
    fun read(context: Context, uri: Uri): TrackFacts.Facts {
        if (!local(uri)) {
            return TrackFacts.Facts(0L, 0, "", 0L)
        }
        val date = date(context, uri)
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.trim()?.toLongOrNull() ?: 0L
            val album = TrackFacts.clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
            val number = TrackFacts.number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
            return TrackFacts.Facts(if (duration > 0L) duration else 0L, number, album, date)
        } catch (ignored: Exception) {
            return TrackFacts.Facts(0L, 0, "", date)
        } catch (ignored: OutOfMemoryError) {
            return TrackFacts.Facts(0L, 0, "", date)
        } finally {
            try {
                retriever?.release()
            } catch (ignored: Throwable) {
            }
        }
    }
}
