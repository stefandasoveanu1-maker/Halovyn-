package app.halovyn.visualizer

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

/**
 * Cache-ul cu durata, albumul și numărul pieselor (files/track-meta.txt, vezi TrackFacts), folosit la
 * ordonarea Listei după album sau după durată. Toate funcțiile citesc fișiere, deci se cheamă DOAR pe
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

    /** Citește o piesă; întoarce întotdeauna un rezultat (gol dacă fișierul nu se poate citi). */
    fun read(context: Context, uri: Uri): TrackFacts.Facts {
        if (!local(uri)) {
            return TrackFacts.Facts(0L, 0, "")
        }
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.trim()?.toLongOrNull() ?: 0L
            val album = TrackFacts.clean(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
            val number = TrackFacts.number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
            return TrackFacts.Facts(if (duration > 0L) duration else 0L, number, album)
        } catch (ignored: Exception) {
            return TrackFacts.Facts(0L, 0, "")
        } catch (ignored: OutOfMemoryError) {
            return TrackFacts.Facts(0L, 0, "")
        } finally {
            try {
                retriever?.release()
            } catch (ignored: Throwable) {
            }
        }
    }
}
